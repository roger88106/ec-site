package com.ecsite.support.config;

import com.ecsite.support.http.Mailpit;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.Network;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;

import java.net.URI;
import java.sql.SQLException;
import java.util.Map;

/**
 * 統合テストのコンテナの設定
 *
 * <p>起動するコンテナ：
 * <ul>
 *   <li>PostgreSQL：接続設定（spring.datasource.*）を {@code DynamicPropertyRegistrar} で与える。設定 {@code test.database} があれば、その名前の専用のデータベースにつなぐ。スキーマは Flyway のマイグレーションで作る（profile {@code integration-test}）</li>
 *   <li>SeaweedFS（画像の置き場所。S3 互換）：受付・配信のバケットを作って接続設定を与える</li>
 *   <li>imgproxy（画像の変換）：同じネットワークから SeaweedFS を読ませる</li>
 *   <li>Mailpit：メールを受ける</li>
 * </ul>
 *
 * <p>コンテナはテスト JVM 内で一度だけ起動され、全テストクラスで共有される。
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfig {

    /**
     * 専用のデータベースの名前を指定する設定
     *
     * <p>テストクラスが {@code @TestPropertySource} で与える。
     */
    public static final String DATABASE_PROPERTY = "test.database";

    /**
     * アップロードのバケット
     */
    public static final String INCOMING_BUCKET = "images-incoming";

    /**
     * 配信のバケット
     */
    public static final String PUBLIC_BUCKET = "images";

    /**
     * SeaweedFS の資格情報
     *
     * <p>テスト専用。resources/seaweedfs/s3.json。
     */
    private static final String ACCESS_KEY_ID = "integration-test";

    /**
     * SeaweedFS の資格情報のシークレット
     *
     * <p>テスト専用。
     */
    private static final String SECRET_ACCESS_KEY = "integration-test-secret";

    /**
     * SeaweedFS の S3 のポート
     */
    private static final int S3_PORT = 8333;

    /**
     * SeaweedFS のボリュームの大きさ
     *
     * <p>単位は MB。docker/compose.yaml と同じ。
     */
    private static final int VOLUME_SIZE_LIMIT_MB = 100;

    /**
     * PostgreSQL のイメージ
     *
     * <p>docker/compose.yaml から読む。
     */
    public static final String POSTGRES_IMAGE = ComposeImages.of("postgres");

    /**
     * コンテナ同士のネットワークの中での SeaweedFS の名前
     */
    private static final String SEAWEEDFS_ALIAS = "seaweedfs";

    /**
     * imgproxy のポート
     */
    private static final int IMGPROXY_PORT = 8080;

    /**
     * imgproxy の URL の署名の鍵
     *
     * <p>16 進。テスト専用。
     */
    private static final String IMGPROXY_KEY = "696e746567726174696f6e2d746573742d6b6579";

    /**
     * imgproxy の URL の署名のソルト
     *
     * <p>16 進。テスト専用。
     */
    private static final String IMGPROXY_SALT = "696e746567726174696f6e2d746573742d73616c74";

    /**
     * PostgreSQL コンテナ。
     *
     * <p>docker/compose.yaml と同じイメージを使う。
     *
     * @return PostgreSQL コンテナ
     */
    @Bean
    PostgreSQLContainer postgres() {
        return new PostgreSQLContainer(DockerImageName.parse(POSTGRES_IMAGE));
    }

    /**
     * データベースの接続設定（spring.datasource.*）を、PostgreSQL コンテナに向ける。
     *
     * <p>設定 {@value #DATABASE_PROPERTY} がなければ、コンテナの既定のデータベースにつなぐ。
     * あれば、同じコンテナの中にその名前のデータベースを作ってつなぐ（同じ名前があれば、作らずにそのまま使う）。
     * 他のテストと同じデータベースを使うと結果が変わるテストが、専用のデータベースを使うための設定である。
     *
     * @param postgres    PostgreSQL コンテナ
     * @param environment 設定（テストクラスの {@code @TestPropertySource} を含む）
     * @return 接続設定
     */
    @Bean
    DynamicPropertyRegistrar databaseProperties(PostgreSQLContainer postgres, Environment environment) {
        return registry -> {
            var name = environment.getProperty(DATABASE_PROPERTY);
            var url = postgres.getJdbcUrl();
            if (name != null) {
                try {
                    TestDatabases.createIfAbsent(postgres, name);
                } catch (SQLException e) {
                    throw new IllegalStateException("データベースを作れない: " + name, e);
                }
                url = TestDatabases.jdbcUrl(postgres, name);
            }
            var datasourceUrl = url;
            registry.add("spring.datasource.url", () -> datasourceUrl);
            registry.add("spring.datasource.username", postgres::getUsername);
            registry.add("spring.datasource.password", postgres::getPassword);
        };
    }

    /**
     * SeaweedFS コンテナ。
     *
     * <p>docker/compose.yaml と同じイメージを使い、資格情報を検証させる（署名付き URL の署名・期限を確認するため）。
     *
     * <p>起動したら、受付・配信のバケットを作り、配信のバケットをだれでも読めるようにする。
     *
     * @param network コンテナ同士のネットワーク
     * @return SeaweedFS コンテナ
     */
    @Bean
    GenericContainer<?> seaweedfs(Network network) {
        var container = new GenericContainer<>(DockerImageName.parse(ComposeImages.of("chrislusf/seaweedfs")))
                // ボリュームの数の上限は「空きの容量 ÷ ボリュームの大きさ（既定 30GB）」になる。空きの少ない CI の
                // 環境では 2 つ目のバケットにボリュームを割り当てられず 500 になるので、ボリュームを小さくする
                .withCommand("server", "-dir=/data", "-s3", "-s3.port=" + S3_PORT, "-s3.config=/etc/seaweedfs/s3.json",
                        "-master.volumeSizeLimitMB=" + VOLUME_SIZE_LIMIT_MB)
                .withCopyFileToContainer(MountableFile.forClasspathResource("seaweedfs/s3.json"), "/etc/seaweedfs/s3.json")
                .withNetwork(network)
                .withNetworkAliases(SEAWEEDFS_ALIAS)
                .withExposedPorts(S3_PORT)
                // 認証のないリクエストは 403 になるが、応答があれば S3 の口の準備ができている
                .waitingFor(Wait.forHttp("/").forPort(S3_PORT).forStatusCode(403));
        container.start();
        createBuckets(endpoint(container));
        return container;
    }

    /**
     * 画像の置き場所の接続設定（application-local.yml と同じ項目）を、SeaweedFS コンテナに向ける。
     *
     * @param seaweedfs SeaweedFS コンテナ
     * @return 接続設定
     */
    @Bean
    DynamicPropertyRegistrar imageStorageProperties(GenericContainer<?> seaweedfs) {
        return registry -> {
            var endpoint = endpoint(seaweedfs);
            registry.add("ecsite.media.storage.endpoint", endpoint::toString);
            registry.add("ecsite.media.storage.region", () -> "us-east-1");
            registry.add("ecsite.media.storage.path-style-access", () -> "true");
            registry.add("ecsite.media.storage.access-key-id", () -> ACCESS_KEY_ID);
            registry.add("ecsite.media.storage.secret-access-key", () -> SECRET_ACCESS_KEY);
            registry.add("ecsite.media.storage.incoming-bucket", () -> INCOMING_BUCKET);
            registry.add("ecsite.media.storage.public-bucket", () -> PUBLIC_BUCKET);
            registry.add("ecsite.media.storage.public-base-url", () -> endpoint + "/" + PUBLIC_BUCKET);
        };
    }

    /**
     * メールの受け手（Mailpit）。
     *
     * <p>docker/compose.yaml と同じイメージを使う。
     *
     * @return Mailpit
     */
    @Bean(destroyMethod = "close")
    Mailpit mailpit() {
        return new Mailpit();
    }

    /**
     * メールの送り先（Spring Boot の設定 spring.mail.*）を、Mailpit コンテナの SMTP に向ける。
     *
     * @param mailpit Mailpit
     * @return 接続設定
     */
    @Bean
    DynamicPropertyRegistrar mailProperties(Mailpit mailpit) {
        return registry -> {
            registry.add("spring.mail.host", mailpit::smtpHost);
            registry.add("spring.mail.port", mailpit::smtpPort);
        };
    }

    /**
     * コンテナ同士のネットワーク（imgproxy が SeaweedFS を名前で読む）
     *
     * @return ネットワーク
     */
    @Bean(destroyMethod = "close")
    Network network() {
        return Network.newNetwork();
    }

    /**
     * imgproxy コンテナ（画像の変換）。
     *
     * <p>docker/compose.yaml と同じイメージと設定を使う。
     *
     * <p>アップロードのバケットを、読むだけの資格情報で、SeaweedFS のネットワークの中の名前で読む。
     *
     * @param network   コンテナ同士のネットワーク
     * @param seaweedfs SeaweedFS コンテナ（先に起動しておく）
     * @return imgproxy コンテナ
     */
    @Bean
    GenericContainer<?> imgproxy(Network network, GenericContainer<?> seaweedfs) {
        var container = new GenericContainer<>(DockerImageName.parse(ComposeImages.of("darthsim/imgproxy")))
                .withNetwork(network)
                .withEnv(Map.ofEntries(
                        Map.entry("IMGPROXY_KEY", IMGPROXY_KEY),
                        Map.entry("IMGPROXY_SALT", IMGPROXY_SALT),
                        Map.entry("IMGPROXY_USE_S3", "true"),
                        Map.entry("IMGPROXY_S3_ENDPOINT", "http://" + SEAWEEDFS_ALIAS + ":" + S3_PORT),
                        Map.entry("IMGPROXY_S3_ENDPOINT_USE_PATH_STYLE", "true"),
                        Map.entry("IMGPROXY_S3_REGION", "us-east-1"),
                        Map.entry("AWS_ACCESS_KEY_ID", "integration-test-imgproxy"),
                        Map.entry("AWS_SECRET_ACCESS_KEY", "integration-test-imgproxy-secret"),
                        Map.entry("IMGPROXY_ALLOWED_SOURCES", "s3://" + INCOMING_BUCKET + "/"),
                        Map.entry("IMGPROXY_MAX_SRC_FILE_SIZE", "10485760"),
                        Map.entry("IMGPROXY_MAX_SRC_RESOLUTION", "60"),
                        Map.entry("IMGPROXY_TIMEOUT", "30"),
                        Map.entry("IMGPROXY_WORKERS", "2"),
                        Map.entry("IMGPROXY_AUTO_ROTATE", "true"),
                        Map.entry("IMGPROXY_STRIP_METADATA", "true")))
                .withExposedPorts(IMGPROXY_PORT)
                .waitingFor(Wait.forHttp("/health").forPort(IMGPROXY_PORT));
        container.start();
        return container;
    }

    /**
     * 画像の変換の接続設定（application-local.yml と同じ項目）を、imgproxy コンテナに向ける。
     *
     * @param imgproxy imgproxy コンテナ
     * @return 接続設定
     */
    @Bean
    DynamicPropertyRegistrar imageConverterProperties(GenericContainer<?> imgproxy) {
        return registry -> {
            registry.add("ecsite.media.converter.base-url",
                    () -> "http://" + imgproxy.getHost() + ":" + imgproxy.getMappedPort(IMGPROXY_PORT));
            registry.add("ecsite.media.converter.key", () -> IMGPROXY_KEY);
            registry.add("ecsite.media.converter.salt", () -> IMGPROXY_SALT);
        };
    }

    /**
     * テストの JVM から見た、SeaweedFS の S3 の口の URL（割り当てられたポート）
     */
    private static URI endpoint(GenericContainer<?> container) {
        return URI.create("http://" + container.getHost() + ":" + container.getMappedPort(S3_PORT));
    }

    /**
     * 受付・配信のバケットを作り、配信のバケットをだれでも読めるようにする（docker/seaweedfs/init.sh と同じ）。
     */
    private static void createBuckets(URI endpoint) {
        try (var s3 = S3Client.builder()
                .endpointOverride(endpoint)
                .region(Region.US_EAST_1)
                .forcePathStyle(true)
                .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create(ACCESS_KEY_ID, SECRET_ACCESS_KEY)))
                .build()) {
            s3.createBucket(request -> request.bucket(INCOMING_BUCKET));
            s3.createBucket(request -> request.bucket(PUBLIC_BUCKET));
            s3.putBucketPolicy(request -> request.bucket(PUBLIC_BUCKET).policy("""
                    {"Version": "2012-10-17", "Statement": [{"Effect": "Allow", "Principal": "*",
                     "Action": ["s3:GetObject"], "Resource": ["arn:aws:s3:::%s/*"]}]}""".formatted(PUBLIC_BUCKET)));
        }
    }
}
