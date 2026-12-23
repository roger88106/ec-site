package com.ecsite.support.config;

import com.ecsite.config.security.ErrorCodeCheckConfig;
import com.ecsite.support.async.AsyncEvents;
import com.ecsite.support.persistence.SqlCounter;
import com.ecsite.support.security.TestSecurityConfig;
import com.ecsite.support.security.TestTokens;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 統合テストの共通設定
 *
 * <p>Spring コンテキストを起動し、Testcontainers の PostgreSQL に Flyway のマイグレーションを適用する。
 * API は MockMvc で呼ぶ。
 * アプリの時計は、テストから時刻を決められる時計に差し替える（{@link TestClockConfig}）。
 * 共有する変えられる部品（時計、決済の mock、税率のキャッシュ）は、毎回のテストの前に最初の状態に戻す（{@link SharedStateReset}）。
 * 認証は、IdP を起動せずにテストの鍵で確認する（{@link TestTokens}）。
 * 非同期の処理を待つ補助（{@link AsyncEvents}）と、SQL の実行回数を数える補助（{@link SqlCounter}）を登録する。
 * 決済の mock は、テスト用の操作を追加した実装で包む（{@link TestPaymentGatewayConfig}）。
 * 物流の mock は、追跡を始めた送り状番号を記録する実装で包む（{@link TestCarrierTrackingConfig}）。
 * MockMvc のエラーの応答のコードが、契約のその操作の一覧か共通のエラーにあることを、毎回確認する（{@link ErrorCodeCheckConfig}）。
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@SpringBootTest
@ExtendWith(SharedStateReset.class)
@AutoConfigureMockMvc
@Import({TestcontainersConfig.class, TestSecurityConfig.class, TestClockConfig.class, AsyncEvents.class,
        TestPaymentGatewayConfig.class, TestCarrierTrackingConfig.class, ErrorCodeCheckConfig.class,
        SqlCounter.class})
@ActiveProfiles("integration-test")
public @interface IntegrationTest {
}
