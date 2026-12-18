package com.ecsite.support.config;

import com.ecsite.support.http.Mailpit;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.Network;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.lifecycle.Startables;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;

import java.net.URI;
import java.util.Map;

/**
 * 統合テストの全ての Spring のコンテキストで共有するコンテナ
 *
 * <p>PostgreSQL、SeaweedFS（画像の置き場所。S3 互換）、imgproxy（画像の変換）、Mailpit（メールの受け手）。
 * イメージは docker/compose.yaml と同じ。
 *
 * <p>このクラスを初めて使うときに、全てのコンテナを並列に起動する。起動は JVM で 1 回だけで、
 * 停止する処理は持たない（JVM が終わると Testcontainers が削除する）。
 *
 * <p>Spring の Bean にすると、コンテキストが閉じるときにコンテナも止まるので、static のフィールドに持つ。
 */
public final class SharedContainers {

    // ============================== 定数 ==============================

    /**
     * SeaweedFS の資格情報
     *
     * <p>テスト専用。resources/seaweedfs/s3.json。
     */
    static final String ACCESS_KEY_ID = "integration-test";

    /**
     * SeaweedFS の資格情報のシークレット
     *
     * <p>テスト専用。
     */
    static final String SECRET_ACCESS_KEY = "integration-test-secret";

    /**
     * imgproxy の URL の署名の鍵
     *
     * <p>16 進。テスト専用。
     */
    static final String IMGPROXY_KEY = "696e746567726174696f6e2d746573742d6b6579";

    /**
     * imgproxy の URL の署名のソルト
     *
     * <p>16 進。テスト専用。
     */
    static final String IMGPROXY_SALT = "696e746567726174696f6e2d746573742d73616c74";

    /**
     * PostgreSQL の接続数の上限
     *
     * <p>コンテキストごとの接続プールが 1 台に集まり、PostgreSQL の既定の上限を超えるため、大きくする。
     */
    private static final int MAX_CONNECTIONS = 500;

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
     * コンテナ同士のネットワークの中での SeaweedFS の名前
     */
    private static final String SEAWEEDFS_ALIAS = "seaweedfs";

    /**
     * imgproxy のポート
     */
    private static final int IMGPROXY_PORT = 8080;

    // ============================== コンテナ ==============================

    /**
     * PostgreSQL コンテナ
     */
    public static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer(DockerImageName.parse(TestcontainersConfig.POSTGRES_IMAGE))
                    // withCommand は Testcontainers の既定のコマンドを置き換えるので、既定にある fsync=off も指定する
                    .withCommand("postgres", "-c", "fsync=off", "-c", "max_connections=" + MAX_CONNECTIONS);

    /**
     * Mailpit コンテナ
     */
    static final GenericContainer<?> MAILPIT =
            new GenericContainer<>(DockerImageName.parse(ComposeImages.of("axllent/mailpit")))
                    .withExposedPorts(Mailpit.SMTP_PORT, Mailpit.HTTP_PORT)
                    .waitingFor(Wait.forHttp("/livez").forPort(Mailpit.HTTP_PORT));

    /**
     * コンテナ同士のネットワーク
     *
     * <p>imgproxy が SeaweedFS を名前で参照する。
     */
    private static final Network NETWORK = Network.newNetwork();

    /**
     * SeaweedFS コンテナ
     *
     * <p>資格情報を検証させる（署名付き URL の署名・期限を確認するため）。
     */
    private static final GenericContainer<?> SEAWEEDFS =
            new GenericContainer<>(DockerImageName.parse(ComposeImages.of("chrislusf/seaweedfs")))
                    // ボリュームの数の上限は「空きの容量 ÷ ボリュームの大きさ（既定 30GB）」になる。空きの少ない CI の
                    // 環境では 2 つ目のバケットにボリュームを割り当てられず 500 になるので、ボリュームを小さくする
                    .withCommand("server", "-dir=/data", "-s3", "-s3.port=" + S3_PORT, "-s3.config=/etc/seaweedfs/s3.json",
                            "-master.volumeSizeLimitMB=" + VOLUME_SIZE_LIMIT_MB)
                    .withCopyFileToContainer(MountableFile.forClasspathResource("seaweedfs/s3.json"), "/etc/seaweedfs/s3.json")
                    .withNetwork(NETWORK)
                    .withNetworkAliases(SEAWEEDFS_ALIAS)
                    .withExposedPorts(S3_PORT)
                    // 認証のないリクエストは 403 になるが、応答があれば S3 のエンドポイントの準備ができている
                    .waitingFor(Wait.forHttp("/").forPort(S3_PORT).forStatusCode(403));

    /**
     * imgproxy コンテナ
     *
     * <p>設定は docker/compose.yaml と同じ。
     * アップロードのバケットを、読むだけの資格情報で、SeaweedFS のネットワークの中の名前で読む。
     */
    private static final GenericContainer<?> IMGPROXY =
            new GenericContainer<>(DockerImageName.parse(ComposeImages.of("darthsim/imgproxy")))
                    .withNetwork(NETWORK)
                    .withEnv(Map.ofEntries(
                            Map.entry("IMGPROXY_KEY", IMGPROXY_KEY),
                            Map.entry("IMGPROXY_SALT", IMGPROXY_SALT),
                            Map.entry("IMGPROXY_USE_S3", "true"),
                            Map.entry("IMGPROXY_S3_ENDPOINT", "http://" + SEAWEEDFS_ALIAS + ":" + S3_PORT),
                            Map.entry("IMGPROXY_S3_ENDPOINT_USE_PATH_STYLE", "true"),
                            Map.entry("IMGPROXY_S3_REGION", "us-east-1"),
                            Map.entry("AWS_ACCESS_KEY_ID", "integration-test-imgproxy"),
                            Map.entry("AWS_SECRET_ACCESS_KEY", "integration-test-imgproxy-secret"),
                            Map.entry("IMGPROXY_ALLOWED_SOURCES", "s3://" + TestcontainersConfig.INCOMING_BUCKET + "/"),
                            Map.entry("IMGPROXY_MAX_SRC_FILE_SIZE", "10485760"),
                            Map.entry("IMGPROXY_MAX_SRC_RESOLUTION", "60"),
                            Map.entry("IMGPROXY_TIMEOUT", "30"),
                            Map.entry("IMGPROXY_WORKERS", "2"),
                            Map.entry("IMGPROXY_AUTO_ROTATE", "true"),
                            Map.entry("IMGPROXY_STRIP_METADATA", "true")))
                    .withExposedPorts(IMGPROXY_PORT)
                    .waitingFor(Wait.forHttp("/health").forPort(IMGPROXY_PORT));

    // コンテナの起動は別のスレッドで動く。そのスレッドがこのクラスを使うと、クラスの初期化を互いに待ち合ってデッドロックするので、
    // 上のコンテナの設定に、このクラスのメソッドやラムダ式を渡さない
    static {
        Startables.deepStart(POSTGRES, SEAWEEDFS, IMGPROXY, MAILPIT).join();
        createBuckets(seaweedfsEndpoint());
    }

    /**
     * インスタンスを作らない。
     */
    private SharedContainers() {
    }

    // ============================== 接続先 ==============================

    /**
     * テストの JVM から見た、SeaweedFS の S3 のエンドポイントの URL を返す。
     *
     * @return SeaweedFS の S3 のエンドポイントの URL（割り当てられたポート）
     */
    static URI seaweedfsEndpoint() {
        return URI.create("http://" + SEAWEEDFS.getHost() + ":" + SEAWEEDFS.getMappedPort(S3_PORT));
    }

    /**
     * テストの JVM から見た、imgproxy の URL を返す。
     *
     * @return imgproxy の URL（割り当てられたポート）
     */
    static URI imgproxyEndpoint() {
        return URI.create("http://" + IMGPROXY.getHost() + ":" + IMGPROXY.getMappedPort(IMGPROXY_PORT));
    }

    // ============================== 起動の補助 ==============================

    /**
     * 受付・配信のバケットを作り、配信のバケットをだれでも読めるようにする。
     *
     * <p>docker/seaweedfs/init.sh と同じ。
     *
     * @param endpoint SeaweedFS の S3 のエンドポイントの URL
     */
    private static void createBuckets(URI endpoint) {
        try (var s3 = S3Client.builder()
                .endpointOverride(endpoint)
                .region(Region.US_EAST_1)
                .forcePathStyle(true)
                .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create(ACCESS_KEY_ID, SECRET_ACCESS_KEY)))
                .build()) {
            s3.createBucket(request -> request.bucket(TestcontainersConfig.INCOMING_BUCKET));
            s3.createBucket(request -> request.bucket(TestcontainersConfig.PUBLIC_BUCKET));
            s3.putBucketPolicy(request -> request.bucket(TestcontainersConfig.PUBLIC_BUCKET).policy("""
                    {"Version": "2012-10-17", "Statement": [{"Effect": "Allow", "Principal": "*",
                     "Action": ["s3:GetObject"], "Resource": ["arn:aws:s3:::%s/*"]}]}""".formatted(TestcontainersConfig.PUBLIC_BUCKET)));
        }
    }
}
