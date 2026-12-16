package com.ecsite.support.config;

import com.ecsite.support.http.Mailpit;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;
import org.springframework.test.context.DynamicPropertyRegistrar;

import java.sql.SQLException;

/**
 * 統合テストのコンテナの接続先の設定
 *
 * <p>コンテキストごとに読み込まれ、起動済みの共有のコンテナ（{@link SharedContainers}）の接続先を、
 * {@code DynamicPropertyRegistrar} で与える。コンテナは Bean にしないので、コンテキストが閉じても止まらない。
 *
 * <p>接続先を与えるもの：
 * <ul>
 *   <li>PostgreSQL：接続設定（spring.datasource.*）。設定 {@code test.database} を指定しない全てのコンテキストが、同じデータベースを共有する。スキーマは Flyway のマイグレーションで作る（profile {@code integration-test}）</li>
 *   <li>SeaweedFS（画像の置き場所。S3 互換）</li>
 *   <li>imgproxy（画像の変換）</li>
 *   <li>Mailpit：メールを受ける</li>
 * </ul>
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
     * PostgreSQL のイメージ
     *
     * <p>docker/compose.yaml から読む。
     */
    public static final String POSTGRES_IMAGE = ComposeImages.of("postgres");

    /**
     * データベースの接続設定（spring.datasource.*）を、PostgreSQL コンテナに向ける。
     *
     * <p>設定 {@value #DATABASE_PROPERTY} がなければ、コンテナの既定のデータベースにつなぐ。
     * あれば、同じコンテナの中にその名前のデータベースを作ってつなぐ（同じ名前があれば、作らずにそのまま使う）。
     * 他のテストと同じデータベースを使うと結果が変わるテストが、専用のデータベースを使うための設定である。
     *
     * @param environment 設定（テストクラスの {@code @TestPropertySource} を含む）
     * @return 接続設定
     */
    @Bean
    DynamicPropertyRegistrar databaseProperties(Environment environment) {
        return registry -> {
            var postgres = SharedContainers.POSTGRES;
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
     * 画像の置き場所の接続設定（application-local.yml と同じ項目）を、SeaweedFS コンテナに向ける。
     *
     * @return 接続設定
     */
    @Bean
    DynamicPropertyRegistrar imageStorageProperties() {
        return registry -> {
            var endpoint = SharedContainers.seaweedfsEndpoint();
            registry.add("ecsite.media.storage.endpoint", endpoint::toString);
            registry.add("ecsite.media.storage.region", () -> "us-east-1");
            registry.add("ecsite.media.storage.path-style-access", () -> "true");
            registry.add("ecsite.media.storage.access-key-id", () -> SharedContainers.ACCESS_KEY_ID);
            registry.add("ecsite.media.storage.secret-access-key", () -> SharedContainers.SECRET_ACCESS_KEY);
            registry.add("ecsite.media.storage.incoming-bucket", () -> INCOMING_BUCKET);
            registry.add("ecsite.media.storage.public-bucket", () -> PUBLIC_BUCKET);
            registry.add("ecsite.media.storage.public-base-url", () -> endpoint + "/" + PUBLIC_BUCKET);
        };
    }

    /**
     * 画像の変換の接続設定（application-local.yml と同じ項目）を、imgproxy コンテナに向ける。
     *
     * @return 接続設定
     */
    @Bean
    DynamicPropertyRegistrar imageConverterProperties() {
        return registry -> {
            registry.add("ecsite.media.converter.base-url", () -> SharedContainers.imgproxyEndpoint().toString());
            registry.add("ecsite.media.converter.key", () -> SharedContainers.IMGPROXY_KEY);
            registry.add("ecsite.media.converter.salt", () -> SharedContainers.IMGPROXY_SALT);
        };
    }

    /**
     * Mailpit コンテナで受けたメールを読む補助を作る。
     *
     * @return メールの受け手
     */
    @Bean
    Mailpit mailpit() {
        return new Mailpit(SharedContainers.MAILPIT);
    }

    /**
     * メールの送り先（Spring Boot の設定 spring.mail.*）を、Mailpit コンテナの SMTP に向ける。
     *
     * @param mailpit メールの受け手
     * @return 接続設定
     */
    @Bean
    DynamicPropertyRegistrar mailProperties(Mailpit mailpit) {
        return registry -> {
            registry.add("spring.mail.host", mailpit::smtpHost);
            registry.add("spring.mail.port", mailpit::smtpPort);
        };
    }
}
