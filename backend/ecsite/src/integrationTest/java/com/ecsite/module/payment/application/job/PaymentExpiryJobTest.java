package com.ecsite.module.payment.application.job;

import com.ecsite.common.model.id.OrderId;
import com.ecsite.module.payment.api.PaymentApi;
import com.ecsite.module.payment.api.model.PaymentSummary;
import com.ecsite.module.payment.application.PaymentCommandService;
import com.ecsite.module.payment.application.PaymentGatewayService;
import com.ecsite.module.payment.application.PaymentProperties;
import com.ecsite.module.payment.application.PaymentQueryService;
import com.ecsite.module.payment.application.model.Authorization;
import com.ecsite.module.payment.application.model.view.CaptureReconcileView;
import com.ecsite.module.payment.application.model.view.PastDeadlinePaymentView;
import com.ecsite.module.payment.domain.PaymentErrorCode;
import com.ecsite.module.payment.domain.payment.Payment;
import com.ecsite.module.payment.domain.payment.PaymentStatus;
import com.ecsite.module.payment.domain.payment.VoidRequested;
import com.ecsite.module.payment.domain.payment.port.PaymentRepository;
import com.ecsite.module.payment.event.PaymentAuthorized;
import com.ecsite.module.payment.event.PaymentExpired;
import com.ecsite.module.payment.infrastructure.mock.MockPaymentGateway;
import com.ecsite.module.payment.infrastructure.mock.TestPaymentGateway;
import com.ecsite.support.LogCapture;
import com.ecsite.support.MutableClock;
import com.ecsite.support.config.IntegrationTest;
import com.ecsite.support.data.PaymentTestData;
import org.jooq.DSLContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.slf4j.event.Level;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.BeanExpressionContext;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.context.ApplicationContext;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;

import static com.ecsite.jooq.payment.Tables.PAYMENT_;
import static com.ecsite.support.BusinessErrorAssertions.assertSystemError;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 支払の期限切れのジョブの統合テスト
 *
 * <p>ジョブはテストから呼ぶ。ほかのテストの支払も期限切れになるので、イベントは注文 ID で絞って確認する。
 * 与信の反映を待つ支払が 1 回の件数を超えてたまる場合は、検索のテスト（{@code JooqPaymentRepositoryTest}）で確認する。
 */
@IntegrationTest
@RecordApplicationEvents
class PaymentExpiryJobTest {

    // ============================== 定数 ==============================

    /**
     * 注文日時
     *
     * <p>日本時間の 2026-10-08 00:30。
     */
    private static final Instant ORDERED_AT = Instant.parse("2026-10-07T15:30:00Z");

    /**
     * 支払の期限（注文日時 ＋ 30 分）
     */
    private static final Instant DEADLINE = Instant.parse("2026-10-07T16:00:00Z");

    /**
     * 決済サービスで支払を済ませた時刻（期限の 1 分前）
     */
    private static final Instant PAID_AT = Instant.parse("2026-10-07T15:59:00Z");

    /**
     * 支払を済ませた後にジョブが動く時刻（期限の 3 時間後）
     */
    private static final Instant JOB_TIME = Instant.parse("2026-10-07T19:00:00Z");

    /**
     * 通知を受けた時刻（期限の 2 分後）
     */
    private static final Instant NOTIFIED_AT = Instant.parse("2026-10-07T16:02:00Z");

    /**
     * 与信の有効期間（既定）
     */
    private static final Duration AUTHORIZATION_TERM = Duration.ofDays(7);

    /**
     * 期限切れの確認の間隔の上限
     */
    private static final Duration MAX_INTERVAL = Duration.ofMinutes(5);

    /**
     * 与信の取得を打ち切る、接続の失敗の連続の件数
     */
    private static final int UNAVAILABLE_LIMIT = 3;

    /**
     * 期限切れの処理が 1 件失敗したときの warn の文
     */
    private static final String EXPIRE_FAILED_LOG = "支払の期限切れに失敗したので、次の回に回す";

    /**
     * 与信の取得が 1 件失敗したときの warn の文
     */
    private static final String AUTHORIZE_FAILED_LOG = "与信を取得できないので、次の回で再試行する";

    // ============================== Bean ==============================

    /**
     * 確認するジョブ
     */
    @Autowired
    PaymentExpiryJob job;

    /**
     * 支払の参照のサービス
     */
    @Autowired
    PaymentQueryService queryService;

    /**
     * 支払の状態と時刻を読むリポジトリ
     */
    @Autowired
    PaymentRepository paymentRepository;

    /**
     * 決済ゲートウェイサービス
     */
    @Autowired
    PaymentGatewayService gatewayService;

    /**
     * 決済の API
     */
    @Autowired
    PaymentApi paymentApi;

    /**
     * 支払の更新のサービス
     */
    @Autowired
    PaymentCommandService commandService;

    /**
     * 決済の設定
     */
    @Autowired
    PaymentProperties properties;

    /**
     * テスト用の決済サービス
     */
    @Autowired
    TestPaymentGateway gateway;

    /**
     * テストの時計
     */
    @Autowired
    MutableClock clock;

    /**
     * 発行されたイベント
     */
    @Autowired
    ApplicationEvents events;

    /**
     * スケジュールの設定を解決する Bean の工場
     */
    @Autowired
    ConfigurableListableBeanFactory beanFactory;

    /**
     * ジョブを繰り返す補助に渡す Spring のコンテキスト
     */
    @Autowired
    ApplicationContext context;

    /**
     * テストで復元できない形に書き換えた支払の、注文 ID（テストの後に削除する）
     */
    final List<UUID> corruptedOrderIds = new ArrayList<>();

    /**
     * 支払の行を直接書き換えるための jOOQ
     */
    @Autowired
    DSLContext dsl;

    /**
     * 支払の更新のサービスのログ
     */
    @RegisterExtension
    final LogCapture logs = LogCapture.of(PaymentCommandService.class);

    /**
     * 売上確定の照合が出力したログ（ジョブと、ジョブが呼ぶ決済ゲートウェイサービス）
     */
    @RegisterExtension
    final LogCapture reconcileLogs = LogCapture.of(PaymentExpiryJob.class, PaymentGatewayService.class);

    /**
     * 支払を進める補助
     */
    PaymentTestData payments;

    /**
     * 支払の操作を、呼んだ側のトランザクションに加えるためのテンプレート
     */
    @Autowired
    TransactionTemplate transactionTemplate;

    /**
     * 決済サービスで支払を済ませた（通知は届いていない）支払の、注文 ID ごとの支払画面 ID
     */
    final Map<UUID, String> pageIds = new HashMap<>();

    @BeforeEach
    void setUp() {
        payments = new PaymentTestData(paymentApi, gateway, paymentRepository, transactionTemplate);
        clock.setInstant(ORDERED_AT);
    }

    // ============================== テスト ==============================

    @Nested
    @DisplayName("期限を過ぎた未払いの支払")
    class Expiry {

        @Test
        @DisplayName("AC-153 期限を過ぎた未払いの支払は、支払なしになる")
        void becomesNotPaid() {
            // 準備：画面を開いた未払いの支払が、期限を過ぎる
            var orderId = payments.created(ORDERED_AT);
            payments.openPage(orderId);
            clock.setInstant(DEADLINE);

            // 操作：この支払を処理するまでジョブを動かす
            expireUntil(() -> settled(orderId));

            // 確認：支払なし
            assertThat(payments.statusOf(orderId)).isEqualTo(PaymentSummary.Status.NOT_PAID);
        }

        @Test
        @DisplayName("AC-153 期限を過ぎた未払いの支払は、支払画面を閉じる")
        void closesPage() {
            // 準備：画面を開いた未払いの支払が、期限を過ぎる
            var orderId = payments.created(ORDERED_AT);
            var pageId = payments.openPage(orderId);
            clock.setInstant(DEADLINE);

            // 操作：この支払を処理するまでジョブを動かす
            expireUntil(() -> settled(orderId));

            // 確認：支払画面が閉じている
            assertThat(gateway.page(pageId).orElseThrow().status()).isEqualTo(MockPaymentGateway.PageStatus.CLOSED);
        }

        @Test
        @DisplayName("AC-153 期限を過ぎた未払いの支払は、期限切れのイベントを 1 件発行する")
        void publishesExpiredEvent() {
            // 準備：画面を開いた未払いの支払が、期限を過ぎる
            var orderId = payments.created(ORDERED_AT);
            payments.openPage(orderId);
            clock.setInstant(DEADLINE);

            // 操作：この支払を処理するまでジョブを動かす
            expireUntil(() -> settled(orderId));

            // 確認：期限切れのイベントが 1 件
            assertThat(expiredEvents(orderId)).isEqualTo(1);
        }

        @Test
        @DisplayName("AC-153 支払画面を開かなかった支払も、期限を過ぎたら支払なしになり、期限切れのイベントを発行する")
        void expiresWithoutPage() {
            // 準備：画面を開かなかった支払が、期限を過ぎる
            var orderId = payments.created(ORDERED_AT);
            clock.setInstant(DEADLINE);

            // 操作：この支払を処理するまでジョブを動かす
            expireUntil(() -> settled(orderId));

            // 確認：支払なしで、期限切れのイベントが 1 件
            assertThat(payments.statusOf(orderId)).isEqualTo(PaymentSummary.Status.NOT_PAID);
            assertThat(expiredEvents(orderId)).isEqualTo(1);
        }

        @Test
        @DisplayName("ジョブが読んだ後に支払画面が記録された支払は、その回では未払いのまま残り、画面も閉じない")
        void keepsUnpaidWhenPageRecordedAfterRead() {
            // 準備：期限の後に、画面のない支払の一覧を読み、その後に、期限の前の時刻で画面が記録された
            var orderId = payments.created(ORDERED_AT);
            var pastDeadline = readPastDeadlineWithoutPage(orderId);
            var pageId = recordPageBeforeDeadline(orderId);

            // 操作：期限の後に、読んだ一覧の支払を処理する
            clock.setInstant(DEADLINE);
            gatewayService.expire(pastDeadline);

            // 確認：未払いのままで、画面は開いたまま、期限切れのイベントもない
            assertThat(payments.statusOf(orderId)).isEqualTo(PaymentSummary.Status.UNPAID);
            assertThat(gateway.page(pageId).orElseThrow().status()).isEqualTo(MockPaymentGateway.PageStatus.OPEN);
            assertThat(expiredEvents(orderId)).isZero();
        }

        @Test
        @DisplayName("ジョブが読んだ後に支払画面が記録された支払を見送ったら、その支払 ID を含む info のログが 1 件出る")
        void logsSkipWhenPageRecordedAfterRead() {
            // 準備：期限の後に、画面のない支払の一覧を読み、その後に、期限の前の時刻で画面が記録された
            var orderId = payments.created(ORDERED_AT);
            var pastDeadline = readPastDeadlineWithoutPage(orderId);
            recordPageBeforeDeadline(orderId);
            clock.setInstant(DEADLINE);
            logs.clear();

            // 操作：読んだ一覧の支払を処理する
            gatewayService.expire(pastDeadline);

            // 確認：見送った支払の info のログが 1 件
            assertThat(logs.messages(Level.INFO)).filteredOn(message -> message.contains(pastDeadline.id().toString()))
                    .hasSize(1);
        }

        @Test
        @DisplayName("ジョブが読んだ後に支払画面が記録され、行ロックまでに与信済みになった支払は、見送りのログを出さない")
        void doesNotLogSkipWhenNoLongerUnpaid() {
            // 準備：期限の後に、画面のない支払の一覧を読み、その後に、画面が記録されて支払が済んだ
            var orderId = payments.created(ORDERED_AT);
            var pastDeadline = readPastDeadlineWithoutPage(orderId);
            var pageId = recordPageBeforeDeadline(orderId);
            gateway.pay(pageId);
            clock.setInstant(DEADLINE);
            logs.clear();

            // 操作：読んだ一覧の支払を処理する
            gatewayService.expire(pastDeadline);

            // 確認：その支払 ID を含む info のログがなく、与信済みのまま
            assertThat(logs.messages(Level.INFO)).noneMatch(message -> message.contains(pastDeadline.id().toString()));
            assertThat(payments.statusOf(orderId)).isEqualTo(PaymentSummary.Status.AUTHORIZED);
        }

        @Test
        @DisplayName("ジョブが読んだ後に支払画面が記録された支払は、次の回で画面を閉じてから支払なしになる")
        void closesPageAndExpiresNextRun() {
            // 準備：読んだ後に画面が記録され、その回は見送った支払
            var orderId = payments.created(ORDERED_AT);
            var pastDeadline = readPastDeadlineWithoutPage(orderId);
            var pageId = recordPageBeforeDeadline(orderId);
            clock.setInstant(DEADLINE);
            gatewayService.expire(pastDeadline);

            // 操作：次のジョブの実行を 1 回
            job.expire();

            // 確認：画面が閉じ、支払なしで、期限切れのイベントが 1 件
            assertThat(gateway.page(pageId).orElseThrow().status()).isEqualTo(MockPaymentGateway.PageStatus.CLOSED);
            assertThat(payments.statusOf(orderId)).isEqualTo(PaymentSummary.Status.NOT_PAID);
            assertThat(expiredEvents(orderId)).isEqualTo(1);
        }

        @Test
        @DisplayName("期限の前の支払は、期限切れにしない")
        void keepsBeforeDeadline() {
            // 準備：期限の 1 秒前
            var orderId = payments.created(ORDERED_AT);
            payments.openPage(orderId);
            clock.setInstant(DEADLINE.minusSeconds(1));

            // 操作：ジョブを動かし、期限を過ぎた支払がなくなるまで続ける
            job.expire();
            expireUntil(() -> queryService.findPastDeadline(1).isEmpty());

            // 確認：未払いのままで、イベントもない
            assertThat(payments.statusOf(orderId)).isEqualTo(PaymentSummary.Status.UNPAID);
            assertThat(expiredEvents(orderId)).isZero();
        }

        @Test
        @DisplayName("NFR-7 ジョブを 2 回実行しても、期限切れのイベントは 1 回だけ")
        void expiresOnlyOnce() {
            // 準備：期限切れにした支払
            var orderId = payments.created(ORDERED_AT);
            payments.openPage(orderId);
            clock.setInstant(DEADLINE);
            expireUntil(() -> settled(orderId));

            // 操作：もう一度ジョブを動かす
            job.expire();

            // 確認：期限切れのイベントは 1 件のまま
            assertThat(expiredEvents(orderId)).isEqualTo(1);
        }

        @Test
        @DisplayName("AC-154 期限切れの確認の間隔の既定は 5 分以内")
        void runsWithinFiveMinutes() throws Exception {
            // 準備：ジョブのスケジュールの設定
            var scheduled = PaymentExpiryJob.class.getDeclaredMethod("expire").getAnnotation(Scheduled.class);

            // 操作：設定の値を解決する
            var interval = Duration.parse(String.valueOf(beanFactory.getBeanExpressionResolver().evaluate(
                    beanFactory.resolveEmbeddedValue(scheduled.fixedDelayString()), new BeanExpressionContext(beanFactory, null))));

            // 確認：5 分以内
            assertThat(interval).isLessThanOrEqualTo(MAX_INTERVAL);
        }
    }

    @Nested
    @DisplayName("復元できない行がある支払")
    class UnrestorableRow {

        /**
         * 他のテストにも、後のジョブの実行にも影響しないように、復元できない形にした行を削除する。
         */
        @AfterEach
        void deleteCorrupted() {
            dsl.deleteFrom(PAYMENT_).where(PAYMENT_.ORDER_ID.in(corruptedOrderIds)).execute();
            corruptedOrderIds.clear();
        }

        @Test
        @DisplayName("AC-310 期限切れの支払の検索の対象に復元できない行があっても、他の支払は支払なしになり、その行は未払いのまま残り、支払 ID を含む warn のログが出る")
        void expiresOthersWhenPastDeadlineRowUnrestorable() {
            // 準備：期限を過ぎた、支払画面のない未払いの支払を 2 件作る。1 件は復元できない形（未払いで与信の参照がある）にし、もう 1 件は普通のままにする
            var broken = payments.created(ORDERED_AT);
            var other = payments.created(ORDERED_AT);
            corrupt(broken);
            clock.setInstant(DEADLINE);

            // 操作：普通の支払が処理され、復元できない行の warn が出るまで、ジョブを繰り返す
            expireUntilSettledAndWarned(other, broken, EXPIRE_FAILED_LOG);

            // 確認：普通の支払は支払なしで、復元できない行は未払いのまま。最後の実行で、復元できない行の支払 ID を含む warn が 1 件出る
            assertThat(payments.statusOf(other)).isEqualTo(PaymentSummary.Status.NOT_PAID);
            assertThat(payments.statusOf(broken)).isEqualTo(PaymentSummary.Status.UNPAID);
            assertThat(reconcileLogs.messages(Level.WARN)).filteredOn(line -> line.contains(rawPaymentIdOf(broken).toString()) && line.contains(EXPIRE_FAILED_LOG))
                    .hasSize(1);
        }

        @Test
        @DisplayName("AC-310 与信の反映を待つ支払の検索の対象に復元できない行があっても、他の支払は与信済みになり、支払 ID を含む warn のログが出る")
        void authorizesOthersWhenAwaitingRowUnrestorable() {
            // 準備：与信の反映を待つ未払いの支払が 2 件。後で与信を取得できるようにし、1 件を復元できない形（未払いで与信の参照がある）にする
            var broken = awaitingAfterRejectedFetch();
            clock.setInstant(ORDERED_AT);
            var other = awaitingAfterRejectedFetch();
            gateway.reset();
            corrupt(broken);

            // 操作：普通の支払が与信済みになり、復元できない行の warn が出るまで、ジョブを繰り返す
            expireUntilSettledAndWarned(other, broken, AUTHORIZE_FAILED_LOG);

            // 確認：普通の支払は与信済みで、復元できない行は未払いのまま。最後の実行で、復元できない行の支払 ID を含む warn が 1 件出る
            assertThat(payments.statusOf(other)).isEqualTo(PaymentSummary.Status.AUTHORIZED);
            assertThat(payments.statusOf(broken)).isEqualTo(PaymentSummary.Status.UNPAID);
            assertThat(reconcileLogs.messages(Level.WARN)).filteredOn(line -> line.contains(rawPaymentIdOf(broken).toString()) && line.contains(AUTHORIZE_FAILED_LOG))
                    .hasSize(1);
        }
    }

    @Nested
    @DisplayName("期限の前に支払が済み、通知が届いていない支払")
    class PaidWithoutNotification {

        @Test
        @DisplayName("AC-156 期限の直前に支払が済み、通知がまだ届いていなければ、期限切れにしない")
        void doesNotExpire() {
            // 準備：支払を済ませ、通知が届いていない支払が、期限を過ぎる
            var orderId = paidWithoutNotification();
            clock.setInstant(DEADLINE);

            // 操作：この支払を処理するまでジョブを動かす
            expireUntil(() -> settled(orderId));

            // 確認：期限切れのイベントがない
            assertThat(expiredEvents(orderId)).isZero();
        }

        @Test
        @DisplayName("AC-156、AC-409-1 期限切れのジョブが決済サービスで支払済みと確認した支払は、与信済みになり、与信の参照を持つ")
        void authorizes() {
            // 準備：支払を済ませ、通知が届いていない支払が、期限を過ぎる
            var orderId = paidWithoutNotification();
            clock.setInstant(DEADLINE);

            // 操作：この支払を処理するまでジョブを動かす
            expireUntil(() -> settled(orderId));

            // 確認：決済サービスの与信の参照を持つ
            assertThat(payments.statusOf(orderId)).isEqualTo(PaymentSummary.Status.AUTHORIZED);
            assertThat(paymentOf(orderId).authorizationRef()).isEqualTo(gateway.authorizationRefOf(pageIds.get(orderId)));
        }

        @Test
        @DisplayName("AC-409-1 期限切れのジョブで与信済みになった支払は、与信の成功のイベントを 1 件発行する")
        void publishesAuthorizedEvent() {
            // 準備：支払を済ませ、通知が届いていない支払が、期限を過ぎる
            var orderId = paidWithoutNotification();
            clock.setInstant(DEADLINE);

            // 操作：この支払を処理するまでジョブを動かす
            expireUntil(() -> settled(orderId));

            // 確認：与信の成功のイベントが 1 件
            assertThat(authorizedEvents(orderId)).isEqualTo(1);
        }

        @Test
        @DisplayName("AC-409-2 与信の時刻は、ジョブの時刻ではなく、支払を済ませた時刻")
        void authorizedAtIsPaidAt() {
            // 準備：期限の 1 分前に支払い、期限の 3 時間後にジョブが動く
            var orderId = paidAt(PAID_AT);
            clock.setInstant(JOB_TIME);

            // 操作：この支払を処理するまでジョブを動かす
            expireUntil(() -> settled(orderId));

            // 確認：与信の時刻が、支払を済ませた時刻
            assertThat(paymentOf(orderId).authorizedAt()).contains(PAID_AT);
        }

        @Test
        @DisplayName("AC-409-2 与信期限は、支払を済ませた時刻から計算する")
        void deadlineFromPaidAt() {
            // 準備：期限の 1 分前に支払い、期限の 3 時間後にジョブが動く
            var orderId = paidAt(PAID_AT);
            clock.setInstant(JOB_TIME);

            // 操作：この支払を処理するまでジョブを動かす
            expireUntil(() -> settled(orderId));

            // 確認：支払を済ませた時刻の 7 日後で、ジョブの時刻の 7 日後ではない
            var deadline = paymentOf(orderId).authorizationDeadline(properties.authorizationTerm()).orElseThrow();
            assertThat(deadline).isEqualTo(PAID_AT.plus(AUTHORIZATION_TERM));
            assertThat(deadline).isNotEqualTo(JOB_TIME.plus(AUTHORIZATION_TERM));
        }

        @Test
        @DisplayName("AC-409-2 期限切れのジョブで与信済みにしたときの、与信の成功のイベントの時刻は、ジョブの時刻")
        void eventOccursAtJobTime() {
            // 準備：期限の 1 分前に支払い、期限の 3 時間後にジョブが動く
            var orderId = paidAt(PAID_AT);
            clock.setInstant(JOB_TIME);

            // 操作：この支払を処理するまでジョブを動かす
            expireUntil(() -> settled(orderId));

            // 確認：与信の成功のイベントがこの支払に 1 件で、時刻がジョブの時刻
            assertThat(events.stream(PaymentAuthorized.class).filter(event -> event.orderId().equals(new OrderId(orderId))))
                    .singleElement().satisfies(event -> assertThat(event.occurredAt()).isEqualTo(JOB_TIME));
        }

        @Test
        @DisplayName("NFR-409-3 与信の取得は、データベースのトランザクションの外で決済サービスを呼ぶ")
        void fetchesOutsideTransaction() {
            // 準備：与信の取得の時点で、トランザクションがあるかを記録する
            var orderId = paidWithoutNotification();
            var transactionActive = new CopyOnWriteArrayList<Boolean>();
            gateway.onFetchAuthorization(() -> transactionActive.add(TransactionSynchronizationManager.isActualTransactionActive()));
            clock.setInstant(DEADLINE);

            // 操作：この支払を処理するまでジョブを動かす
            expireUntil(() -> settled(orderId));

            // 確認：与信済みになり、取得は全てトランザクションの外
            assertThat(payments.statusOf(orderId)).isEqualTo(PaymentSummary.Status.AUTHORIZED);
            assertThat(transactionActive).isNotEmpty().containsOnly(false);
        }
    }

    @Nested
    @DisplayName("通知とジョブの重なり")
    class NotificationAndJob {

        @Test
        @DisplayName("AC-409-4 ジョブで与信済みになった後に通知が届いても、状態と与信の時刻は変わらない")
        void keepsStateWhenNotifiedAfterJob() {
            // 準備：ジョブで与信済みにした
            var orderId = paidWithoutNotification();
            clock.setInstant(DEADLINE);
            expireUntil(() -> settled(orderId));
            var authorizedAt = paymentOf(orderId).authorizedAt();

            // 操作：10 分後に通知が届く
            clock.setInstant(DEADLINE.plusSeconds(600));
            gateway.notifyAuthorized(pageIds.get(orderId));

            // 確認：与信済みのままで、与信の時刻はジョブで与信済みにした時刻のまま
            assertThat(payments.statusOf(orderId)).isEqualTo(PaymentSummary.Status.AUTHORIZED);
            assertThat(paymentOf(orderId).authorizedAt()).isEqualTo(authorizedAt);
        }

        @Test
        @DisplayName("AC-409-4 ジョブで与信済みになった後に通知が届いても、与信の成功のイベントは 1 回")
        void publishesOnceWhenNotifiedAfterJob() {
            // 準備：ジョブで与信済みにした
            var orderId = paidWithoutNotification();
            clock.setInstant(DEADLINE);
            expireUntil(() -> settled(orderId));

            // 操作：10 分後に通知が届く
            clock.setInstant(DEADLINE.plusSeconds(600));
            gateway.notifyAuthorized(pageIds.get(orderId));

            // 確認：与信の成功のイベントは 1 件のまま
            assertThat(authorizedEvents(orderId)).isEqualTo(1);
        }

        @Test
        @DisplayName("AC-409-5 ジョブが待つ支払にした後、取得の前に通知が届いたら、取得した与信は反映せず、与信の時刻は通知を受けた時刻のまま")
        void keepsNotificationTimeWhenNotifiedBeforeFetch() {
            // 準備：通知で与信済みになった、待つ支払
            var orderId = notifiedWhileAwaiting();

            // 操作：次のジョブの後、行ロックの時点で通知が先に届いていた形で、取得した与信を反映する
            clock.setInstant(DEADLINE.plus(Duration.ofHours(1)));
            job.expire();
            var reflected = commandService.authorizeFromGateway(paymentOf(orderId).id(),
                    new Authorization("pi_other", DEADLINE.plus(Duration.ofHours(1))));

            // 確認：反映せず、与信の時刻と参照は通知のもの
            assertThat(reflected).isFalse();
            assertThat(payments.statusOf(orderId)).isEqualTo(PaymentSummary.Status.AUTHORIZED);
            assertThat(paymentOf(orderId).authorizedAt()).contains(NOTIFIED_AT);
            assertThat(paymentOf(orderId).authorizationRef()).isEqualTo(gateway.authorizationRefOf(pageIds.get(orderId)));
        }

        @Test
        @DisplayName("AC-409-5 ジョブが待つ支払にした後、取得の前に通知が届いたら、与信の成功のイベントは 1 回")
        void publishesOnceWhenNotifiedBeforeFetch() {
            // 準備：通知で与信済みになった、待つ支払
            var orderId = notifiedWhileAwaiting();

            // 操作：次のジョブの後、行ロックの時点で通知が先に届いていた形で、取得した与信を反映する
            clock.setInstant(DEADLINE.plus(Duration.ofHours(1)));
            job.expire();
            var reflected = commandService.authorizeFromGateway(paymentOf(orderId).id(),
                    new Authorization("pi_other", DEADLINE.plus(Duration.ofHours(1))));

            // 確認（前提）：取得した与信は反映しない
            assertThat(reflected).isFalse();

            // 確認：与信の成功のイベントは、通知の 1 件だけ
            assertThat(authorizedEvents(orderId)).isEqualTo(1);
        }

        @Test
        @DisplayName("AC-409-5 ジョブが待つ支払にした後、取得の前に通知が届いたら、支払のバージョンは進まない")
        void keepsVersionWhenNotifiedBeforeFetch() {
            // 準備：通知で与信済みになった、待つ支払と、そのときの支払のバージョン
            var orderId = notifiedWhileAwaiting();
            clock.setInstant(DEADLINE.plus(Duration.ofHours(1)));
            job.expire();
            var versionBefore = payments.versionOf(orderId);

            // 操作：行ロックの時点で通知が先に届いていた形で、取得した与信を反映する
            commandService.authorizeFromGateway(paymentOf(orderId).id(),
                    new Authorization("pi_other", DEADLINE.plus(Duration.ofHours(1))));

            // 確認：リポジトリから再取得した支払のバージョンが同じ
            assertThat(payments.versionOf(orderId)).isEqualTo(versionBefore);
        }
    }

    @Nested
    @DisplayName("取得した与信の反映")
    class AuthorizeFromGateway {

        @Test
        @DisplayName("AC-409-5 与信の反映を待つ未払いの支払に反映すると、与信済みになり、true を返す")
        void authorizesAwaitingPayment() {
            // 準備：取得に失敗して待つ、未払いの支払
            var orderId = awaitingAfterRejectedFetch();

            // 操作：取得した与信を反映する
            var reflected = commandService.authorizeFromGateway(paymentOf(orderId).id(),
                    new Authorization("pi_fetched", DEADLINE));

            // 確認：与信済みになり、true を返す
            assertThat(reflected).isTrue();
            assertThat(payments.statusOf(orderId)).isEqualTo(PaymentSummary.Status.AUTHORIZED);
        }

        @Test
        @DisplayName("AC-409-5 行ロックの前に支払なしになった支払に反映すると、与信の取消待ちにして取消を依頼し、false を返す")
        void requestsVoidWhenAlreadyNotPaid() {
            // 準備：待つ支払が、行ロックの前に支払なしになった（注文の取消など）
            var orderId = awaitingAfterRejectedFetch();
            var paymentId = paymentOf(orderId).id();
            commandService.expire(paymentId, pageIds.get(orderId));
            assertThat(payments.statusOf(orderId)).isEqualTo(PaymentSummary.Status.NOT_PAID);

            // 操作：取得した与信を反映する
            var reflected = commandService.authorizeFromGateway(paymentId, new Authorization("pi_late", DEADLINE));

            // 確認：false を返し、与信の取消の依頼を 1 件登録する。取消の依頼は非同期で処理されるので、取消済みまで進んでいてもよい
            assertThat(reflected).isFalse();
            assertThat(events.stream(VoidRequested.class).filter(event -> event.paymentId().equals(paymentId)))
                    .hasSize(1);
            assertThat(payments.statusOf(orderId))
                    .isIn(PaymentSummary.Status.VOID_PENDING, PaymentSummary.Status.VOIDED);
        }
    }

    @Nested
    @DisplayName("与信を取得できない支払")
    class FetchFailure {

        @Test
        @DisplayName("AC-409-3 前から与信の反映を待っていた支払（取得に失敗して待ったまま）も、次のジョブの実行で与信済みになる")
        void authorizesPaymentAlreadyAwaiting() {
            // 準備：取得に失敗して待つ支払
            var orderId = awaitingAfterRejectedFetch();

            // 操作：取得できるようにして、次のジョブを動かす
            gateway.reset();
            job.expire();

            // 確認：与信済み
            assertThat(payments.statusOf(orderId)).isEqualTo(PaymentSummary.Status.AUTHORIZED);
        }

        @Test
        @DisplayName("AC-409-3 前から与信の反映を待っていた支払が与信済みになると、与信の成功のイベントを 1 件発行する")
        void publishesEventForPaymentAlreadyAwaiting() {
            // 準備：取得に失敗して待つ支払
            var orderId = awaitingAfterRejectedFetch();

            // 操作：取得できるようにして、次のジョブを動かす
            gateway.reset();
            job.expire();

            // 確認：与信の成功のイベントが 1 件
            assertThat(authorizedEvents(orderId)).isEqualTo(1);
        }

        @Test
        @DisplayName("AC-409-6 与信を取得できない支払は、未払いで、与信の反映を待つ支払のまま残る")
        void keepsAwaitingWhenFetchFails() {
            // 準備：与信を取得できない支払が、期限を過ぎる
            var failing = paidWithRejectedFetch();
            clock.setInstant(DEADLINE.plusSeconds(60));

            // 操作：この支払を処理するまでジョブを動かす
            expireUntil(() -> processed(failing));

            // 確認：未払いで、待つ支払のまま
            assertThat(payments.statusOf(failing)).isEqualTo(PaymentSummary.Status.UNPAID);
            assertThat(paymentOf(failing).awaitingAuthorizationSince()).isPresent();
        }

        @Test
        @DisplayName("AC-409-6 与信を取得できない支払があっても、残りの支払は与信済みになる")
        void authorizesOthersWhenFetchFails() {
            // 準備：取得できない支払と、取得できる支払
            var failing = paidWithRejectedFetch();
            var other = paidWithoutNotification(ORDERED_AT.plusSeconds(1));
            clock.setInstant(DEADLINE.plusSeconds(60));

            // 操作：2 つの支払を処理するまでジョブを動かす
            expireUntil(() -> processed(failing) && settled(other));

            // 確認：取得できる支払は与信済み
            assertThat(payments.statusOf(other)).isEqualTo(PaymentSummary.Status.AUTHORIZED);
        }

        @Test
        @DisplayName("AC-409-6 与信を取得できなかった支払は、次のジョブの実行で再試行して与信済みになる")
        void retriesNextRun() {
            // 準備：取得できずに待つ支払
            var failing = paidWithRejectedFetch();
            clock.setInstant(DEADLINE.plusSeconds(60));
            expireUntil(() -> processed(failing));

            // 操作：取得できるようにして、次のジョブを動かす
            gateway.reset();
            job.expire();

            // 確認：与信済み
            assertThat(payments.statusOf(failing)).isEqualTo(PaymentSummary.Status.AUTHORIZED);
        }

        @Test
        @DisplayName("AC-409-10 接続の失敗が 3 回続いたら、その回は取得を打ち切り、4 件とも未払いで待つ支払のまま残る")
        void stopsAfterConsecutiveUnavailable() {
            // 準備：支払済みの 4 件のうち、初めの 3 件の取得で接続できない
            var orderIds = fourPaidWithUnavailableFetches();

            // 操作：ジョブを 1 回動かす
            job.expire();

            // 確認：取得の呼び出しは 3 回で、4 件とも待つ支払
            assertThat(gateway.fetchAuthorizationCalls()).isEqualTo(UNAVAILABLE_LIMIT);
            assertThat(allAwaitingAuthorization(orderIds)).isTrue();
            assertThat(paymentApi.find(orderIds.stream().map(OrderId::new).toList())).extracting(PaymentSummary::status)
                    .containsOnly(PaymentSummary.Status.UNPAID);
        }

        @Test
        @DisplayName("AC-409-10 取得を打ち切った支払は、次のジョブの実行で 4 件とも与信済みになる")
        void retriesAfterStop() {
            // 準備：取得を打ち切った回の後
            var orderIds = fourPaidWithUnavailableFetches();
            job.expire();

            // 操作：次のジョブを動かす
            job.expire();

            // 確認：4 件とも与信済み
            assertThat(allAuthorized(orderIds)).isTrue();
        }
    }

    @Nested
    @DisplayName("売上確定の結果が分からない支払の照合")
    class CaptureReconcile {

        @Test
        @DisplayName("AC-423-1 売上確定の応答が届かなかった支払は、照合を始めるまでの時間が過ぎた後のジョブで、売上確定済みになる")
        void capturesWhenResponseLost() {
            // 準備：売上確定の応答が届かなかった支払。照合を始めるまでの時間ちょうどの後にジョブが動く
            var orderId = captureResponseLostAt(ORDERED_AT);
            clock.setInstant(ORDERED_AT.plus(properties.captureReconcileDelay()));

            // 操作：この支払を処理するまでジョブを動かす
            expireUntil(() -> status(orderId) == PaymentStatus.CAPTURED);

            // 確認：売上確定済み
            assertThat(payments.statusOf(orderId)).isEqualTo(PaymentSummary.Status.CAPTURED);
        }

        @Test
        @DisplayName("AC-423-1 照合は決済サービスに売上確定を求めず、状態を読むだけ")
        void doesNotRequestCapture() {
            // 準備：売上確定の応答が届かなかった支払。売上確定の呼び出しは 1 回
            var orderId = captureResponseLostAt(ORDERED_AT);
            clock.setInstant(ORDERED_AT.plus(properties.captureReconcileDelay()));

            // 操作：この支払を処理するまでジョブを動かす
            expireUntil(() -> status(orderId) == PaymentStatus.CAPTURED);

            // 確認：売上確定の呼び出しは、応答が届かなかった 1 回のまま
            assertThat(gateway.captureCallsOf(orderId)).isEqualTo(1);
        }

        @Test
        @DisplayName("AC-423-2 売上確定の後、反映の前にインスタンスが止まった支払も、売上確定済みになる")
        void capturesWhenStoppedBeforeReflection() {
            // 準備：決済サービスが確定した後、反映の前に止まった支払
            var orderId = payments.authorized(ORDERED_AT);
            gateway.duringNextCapture(() -> {
                throw new IllegalStateException("インスタンスが止まった");
            });
            assertThatThrownBy(() -> paymentApi.capture(new OrderId(orderId))).isInstanceOf(IllegalStateException.class);
            assertThat(payments.statusOf(orderId)).isEqualTo(PaymentSummary.Status.AUTHORIZED);
            clock.setInstant(ORDERED_AT.plus(properties.captureReconcileDelay()));

            // 操作：この支払を処理するまでジョブを動かす
            expireUntil(() -> status(orderId) == PaymentStatus.CAPTURED);

            // 確認：売上確定済み
            assertThat(payments.statusOf(orderId)).isEqualTo(PaymentSummary.Status.CAPTURED);
        }

        @Test
        @DisplayName("AC-423-3 照合で売上確定済みにしたら、その支払 ID を含む warn のログが 1 件出る")
        void warnsWhenCaptured() {
            // 準備：売上確定の応答が届かなかった支払
            var orderId = captureResponseLostAt(ORDERED_AT);
            clock.setInstant(ORDERED_AT.plus(properties.captureReconcileDelay()));
            reconcileLogs.clear();

            // 操作：この支払を処理するまでジョブを動かす
            expireUntil(() -> status(orderId) == PaymentStatus.CAPTURED);

            // 確認：支払 ID を含む warn が 1 件
            assertThat(warnLinesOf(orderId)).hasSize(1);
        }

        @Test
        @DisplayName("AC-423-4 照合を始めるまでの時間の前は、その支払を照合しない")
        void doesNotReconcileBeforeDelay() {
            // 準備：売上確定の応答が届かなかった支払。照合を始めるまでの時間の 1 秒前にジョブが動く
            clearOtherReconciliation();
            var orderId = captureResponseLostAt(ORDERED_AT);
            clock.setInstant(ORDERED_AT.plus(properties.captureReconcileDelay()).minusSeconds(1));

            // 操作：ジョブを動かす
            job.expire();

            // 確認：決済サービスから状態を読まず、与信済みのままで、求めた時刻も残る
            assertThat(gateway.fetchCaptureStateCallsOf(authorizationRefOf(orderId))).isZero();
            assertThat(payments.statusOf(orderId)).isEqualTo(PaymentSummary.Status.AUTHORIZED);
            assertThat(paymentOf(orderId).captureRequestedAt()).contains(ORDERED_AT);
        }

        @Test
        @DisplayName("AC-423-5 決済サービスで売上を確定していなかった支払は、与信済みのままで、売上確定を求めた時刻を削除する")
        void clearsRequestWhenNotCaptured() {
            // 準備：決済サービスに接続できず、売上を確定していない支払
            var orderId = captureUnreachableAt(ORDERED_AT);
            clock.setInstant(ORDERED_AT.plus(properties.captureReconcileDelay()));

            // 操作：この支払を照合するまでジョブを動かす
            expireUntil(() -> fetched(orderId));

            // 確認：与信済みのままで、売上確定を求めた時刻は削除された。warn のログは出ない
            assertThat(payments.statusOf(orderId)).isEqualTo(PaymentSummary.Status.AUTHORIZED);
            assertThat(paymentOf(orderId).captureRequestedAt()).isEmpty();
            assertThat(warnLinesOf(orderId)).isEmpty();
        }

        @Test
        @DisplayName("AC-423-5 決済サービスで売上を確定していなかった支払は、以降のジョブの実行では照合しない")
        void doesNotReconcileAgainWhenNotCaptured() {
            // 準備：決済サービスで売上を確定していないと照合された支払
            clearOtherReconciliation();
            var orderId = captureUnreachableAt(ORDERED_AT);
            clock.setInstant(ORDERED_AT.plus(properties.captureReconcileDelay()));
            expireUntil(() -> fetched(orderId));

            // 操作：時間が過ぎた後に、ジョブをもう一度動かす
            clock.setInstant(ORDERED_AT.plus(Duration.ofHours(2)));
            job.expire();

            // 確認：状態を読んだのは 1 回だけ
            assertThat(gateway.fetchCaptureStateCallsOf(authorizationRefOf(orderId))).isEqualTo(1);
        }

        @Test
        @DisplayName("決済サービスで売上を確定していなかった支払は、その後の売上確定で確定できる")
        void capturesAfterNotCaptured() {
            // 準備：決済サービスで売上を確定していないと照合された支払
            var orderId = captureUnreachableAt(ORDERED_AT);
            clock.setInstant(ORDERED_AT.plus(properties.captureReconcileDelay()));
            expireUntil(() -> fetched(orderId));

            // 操作：出荷の登録で売上を確定する
            paymentApi.capture(new OrderId(orderId));

            // 確認：売上確定済みで、決済サービスで確定した
            assertThat(payments.statusOf(orderId)).isEqualTo(PaymentSummary.Status.CAPTURED);
            assertThat(gateway.captured()).contains(orderId);
        }

        @Test
        @DisplayName("AC-423-6 決済サービスで与信が切れていた支払は、与信期限切れになる")
        void expiresAuthorizationWhenExpired() {
            // 準備：売上を確定できなかった後、決済サービスで与信が切れた支払
            var orderId = captureUnreachableAt(ORDERED_AT);
            gateway.expireAuthorization(authorizationRefOf(orderId));
            clock.setInstant(ORDERED_AT.plus(properties.captureReconcileDelay()));

            // 操作：この支払を処理するまでジョブを動かす
            expireUntil(() -> status(orderId) == PaymentStatus.AUTHORIZATION_EXPIRED);

            // 確認：与信期限切れ
            assertThat(payments.statusOf(orderId)).isEqualTo(PaymentSummary.Status.AUTHORIZATION_EXPIRED);
        }

        @Test
        @DisplayName("AC-423-7 照合が決済サービスを読んでいる間に売上確定を再実行し、その応答も届かなかった支払は、売上確定を求めた時刻を削除せず、与信済みのまま残る")
        void keepsRequestWhenRetriedDuringFetch() {
            // 準備：売上を確定していない支払。照合が決済サービスの状態を取得する間に、売上確定を再実行して応答が届かない
            clearOtherReconciliation();
            var orderId = captureUnreachableAt(ORDERED_AT);
            var retriedAt = ORDERED_AT.plus(properties.captureReconcileDelay()).plusSeconds(1);
            clock.setInstant(ORDERED_AT.plus(properties.captureReconcileDelay()));
            gateway.duringNextCaptureStateFetch(() -> {
                clock.setInstant(retriedAt);
                gateway.loseNextCaptureResponses(1);
                assertSystemError(() -> paymentApi.capture(new OrderId(orderId)), PaymentErrorCode.PAYMENT_GATEWAY_UNAVAILABLE);
            });

            // 操作：ジョブを動かす
            job.expire();

            // 確認：与信済みのままで、再実行の時刻が残る
            assertThat(payments.statusOf(orderId)).isEqualTo(PaymentSummary.Status.AUTHORIZED);
            assertThat(paymentOf(orderId).captureRequestedAt()).contains(retriedAt);
        }

        @Test
        @DisplayName("AC-423-7 照合が決済サービスを読んでいる間に再実行した支払は、次のジョブの実行でも照合の対象になり、売上確定済みになる")
        void reconcilesRetriedPaymentNextRun() {
            // 準備：照合が決済サービスを読んでいる間に売上確定を再実行し、その応答も届かなかった支払
            clearOtherReconciliation();
            var orderId = captureUnreachableAt(ORDERED_AT);
            var retriedAt = ORDERED_AT.plus(properties.captureReconcileDelay()).plusSeconds(1);
            clock.setInstant(ORDERED_AT.plus(properties.captureReconcileDelay()));
            gateway.duringNextCaptureStateFetch(() -> {
                clock.setInstant(retriedAt);
                gateway.loseNextCaptureResponses(1);
                assertSystemError(() -> paymentApi.capture(new OrderId(orderId)), PaymentErrorCode.PAYMENT_GATEWAY_UNAVAILABLE);
            });
            job.expire();

            // 操作：再実行から照合を始めるまでの時間が過ぎた後に、ジョブを動かす
            clock.setInstant(retriedAt.plus(properties.captureReconcileDelay()));
            expireUntil(() -> status(orderId) == PaymentStatus.CAPTURED);

            // 確認：売上確定済み
            assertThat(payments.statusOf(orderId)).isEqualTo(PaymentSummary.Status.CAPTURED);
        }

        @Test
        @DisplayName("AC-423-8 状態を取得できない支払は、warn のログに支払 ID を出力し、与信済みのまま売上確定を求めた時刻も残す")
        void keepsPaymentWhenFetchFails() {
            // 準備：照合の対象が 2 件で、1 件目の状態の取得が接続の失敗になる
            var failing = twoLostCaptures().getFirst();
            reconcileLogs.clear();

            // 操作：ジョブを動かす
            job.expire();

            // 確認：1 件目は与信済みのままで求めた時刻も残り、支払 ID を含む warn が 1 件
            assertThat(payments.statusOf(failing)).isEqualTo(PaymentSummary.Status.AUTHORIZED);
            assertThat(paymentOf(failing).captureRequestedAt()).isPresent();
            assertThat(warnLinesOf(failing)).hasSize(1);
        }

        @Test
        @DisplayName("AC-423-8 状態を取得できない支払があっても、残りの支払を照合して売上確定済みにする")
        void reconcilesOthersWhenFetchFails() {
            // 準備：照合の対象が 2 件で、1 件目の状態の取得が接続の失敗になる
            var other = twoLostCaptures().getLast();

            // 操作：ジョブを動かす
            job.expire();

            // 確認：2 件目は売上確定済み
            assertThat(payments.statusOf(other)).isEqualTo(PaymentSummary.Status.CAPTURED);
        }

        @Test
        @DisplayName("AC-423-8 状態を取得できなかった支払は、次のジョブの実行で再試行して売上確定済みになる")
        void retriesNextRun() {
            // 準備：1 回目の状態の取得に失敗した支払
            var failing = twoLostCaptures().getFirst();
            job.expire();

            // 操作：次のジョブを動かす
            job.expire();

            // 確認：売上確定済み
            assertThat(payments.statusOf(failing)).isEqualTo(PaymentSummary.Status.CAPTURED);
        }

        @Test
        @DisplayName("AC-423-8 接続の失敗が 3 回続いたら、その回は照合を打ち切り、4 件とも与信済みのまま残る")
        void stopsAfterConsecutiveUnavailable() {
            // 準備：照合の対象が 4 件で、初めの 3 件の状態の取得で接続できない
            var orderIds = fourLostCapturesWithUnavailableFetches();
            reconcileLogs.clear();

            // 操作：ジョブを 1 回動かす
            job.expire();

            // 確認：状態の取得は 3 回で、4 件とも与信済み。打ち切りの warn が 1 件
            assertThat(gateway.fetchCaptureStateCalls()).isEqualTo(UNAVAILABLE_LIMIT);
            assertThat(paymentApi.find(orderIds.stream().map(OrderId::new).toList())).extracting(PaymentSummary::status)
                    .containsOnly(PaymentSummary.Status.AUTHORIZED);
            assertThat(reconcileLogs.messages(Level.WARN).stream()
                    .filter(line -> line.contains("売上確定の照合を打ち切る") && line.contains("count=3")))
                    .hasSize(1);
        }

        @Test
        @DisplayName("AC-423-8 照合を打ち切った支払は、次のジョブの実行で 4 件とも売上確定済みになる")
        void retriesAfterStop() {
            // 準備：照合を打ち切った回の後
            var orderIds = fourLostCapturesWithUnavailableFetches();
            job.expire();

            // 操作：次のジョブを動かす
            job.expire();

            // 確認：4 件とも売上確定済み
            assertThat(paymentApi.find(orderIds.stream().map(OrderId::new).toList())).extracting(PaymentSummary::status)
                    .containsOnly(PaymentSummary.Status.CAPTURED);
        }

        @Test
        @DisplayName("BR-423-1 売上確定済みにした支払は、照合の対象から外れ、以降のジョブの実行では照合しない")
        void leavesReconcileTargetWhenCaptured() {
            // 準備：照合で売上確定済みにした支払
            clearOtherReconciliation();
            var orderId = captureResponseLostAt(ORDERED_AT);
            clock.setInstant(ORDERED_AT.plus(properties.captureReconcileDelay()));
            expireUntil(() -> status(orderId) == PaymentStatus.CAPTURED);

            // 操作：ジョブをもう一度動かす
            job.expire();

            // 確認：状態を読んだのは 1 回だけ
            assertThat(gateway.fetchCaptureStateCallsOf(authorizationRefOf(orderId))).isEqualTo(1);
        }

        @Test
        @DisplayName("NFR-423-3 同じ照合の対象を重ねて照合しても、売上確定済みのままで、warn のログは 1 件だけ")
        void reconcilesCapturedOnce() {
            // 準備：売上確定の応答が届かなかった支払の、同じ照合の対象
            var orderId = captureResponseLostAt(ORDERED_AT);
            clock.setInstant(ORDERED_AT.plus(properties.captureReconcileDelay()));
            var target = reconcileTargetOf(orderId);
            reconcileLogs.clear();

            // 操作：同じ対象を 2 回照合する
            gatewayService.reconcileCapture(target);
            gatewayService.reconcileCapture(target);

            // 確認：売上確定済みで、支払 ID を含む warn が 1 件
            assertThat(payments.statusOf(orderId)).isEqualTo(PaymentSummary.Status.CAPTURED);
            assertThat(warnLinesOf(orderId)).hasSize(1);
        }

        @Test
        @DisplayName("NFR-423-3 同じ照合の対象を重ねて照合しても、売上を確定していない支払は、1 回目の後の状態のまま変わらない")
        void reconcilesNotCapturedOnce() {
            // 準備：売上を確定していない支払の、同じ照合の対象。1 回目の照合の後の状態を読む
            var orderId = captureUnreachableAt(ORDERED_AT);
            clock.setInstant(ORDERED_AT.plus(properties.captureReconcileDelay()));
            var target = reconcileTargetOf(orderId);
            gatewayService.reconcileCapture(target);
            var afterFirst = paymentOf(orderId);

            // 操作：同じ対象をもう一度照合する
            gatewayService.reconcileCapture(target);

            // 確認：与信済みで、売上確定を求めた時刻の削除も、1 回目の後のまま
            assertThat(afterFirst.status()).isEqualTo(PaymentStatus.AUTHORIZED);
            assertThat(afterFirst.captureRequestedAt()).isEmpty();
            assertThat(paymentOf(orderId).status()).isEqualTo(afterFirst.status());
            assertThat(paymentOf(orderId).captureRequestedAt()).isEqualTo(afterFirst.captureRequestedAt());
        }

        @Test
        @DisplayName("NFR-423-3 同じ照合の対象を重ねて照合しても、与信が切れた支払は、与信期限切れのまま")
        void reconcilesExpiredOnce() {
            // 準備：売上を確定できず、決済サービスで与信が切れた支払の、同じ照合の対象
            var orderId = captureUnreachableAt(ORDERED_AT);
            gateway.expireAuthorization(authorizationRefOf(orderId));
            clock.setInstant(ORDERED_AT.plus(properties.captureReconcileDelay()));
            var target = reconcileTargetOf(orderId);

            // 操作：同じ対象を 2 回照合する
            gatewayService.reconcileCapture(target);
            gatewayService.reconcileCapture(target);

            // 確認：与信期限切れのまま
            assertThat(payments.statusOf(orderId)).isEqualTo(PaymentSummary.Status.AUTHORIZATION_EXPIRED);
        }

        @Test
        @DisplayName("照合の取得の最中に注文がキャンセルされた支払は、返金待ちにして、返金に進めた文の warn のログを出力する")
        void warnsRefundWhenCancelledDuringFetch() {
            // 準備：売上確定の応答が届かなかった支払。照合が状態を取得する間に、注文がキャンセルされる。
            // 取消の依頼の非同期の処理が先に支払を進めないよう、与信の取消は失敗させる
            clearOtherReconciliation();
            var orderId = captureResponseLostAt(ORDERED_AT);
            clock.setInstant(ORDERED_AT.plus(properties.captureReconcileDelay()));
            var target = reconcileTargetOf(orderId);
            gateway.failNextVoids(1);
            gateway.duringNextCaptureStateFetch(
                    () -> transactionTemplate.executeWithoutResult(status -> paymentApi.cancel(new OrderId(orderId))));
            reconcileLogs.clear();

            // 操作：照合する
            gatewayService.reconcileCapture(target);

            // 確認：返金に進み（返金は非同期で済んでいてもよい）、売上確定済みにした文でなく、返金に進めた文の warn が 1 件
            assertThat(payments.statusOf(orderId))
                    .isIn(PaymentSummary.Status.REFUND_PENDING, PaymentSummary.Status.REFUNDED);
            assertThat(warnLinesOf(orderId)).hasSize(1).allMatch(line -> line.contains("返金に進めた"));
        }
    }

    // ============================== 確認の補助 ==============================

    /**
     * 注文の支払の、照合の対象を読む。
     *
     * @param orderId 注文 ID（照合を始めるまでの時間が過ぎている）
     * @return 照合の対象
     */
    private CaptureReconcileView reconcileTargetOf(UUID orderId) {
        var paymentId = paymentOf(orderId).id();
        return queryService.findForCaptureReconcile(Integer.MAX_VALUE).stream()
                .filter(view -> view.id().equals(paymentId))
                .findFirst().orElseThrow();
    }

    /**
     * 注文の支払の状態（ドメインの状態）を返す。
     *
     * @param orderId 注文 ID
     * @return 状態
     */
    private PaymentStatus status(UUID orderId) {
        return paymentOf(orderId).status();
    }

    /**
     * 注文の与信について、決済サービスから売上確定の状態を読んだか。
     *
     * @param orderId 注文 ID
     * @return 読んでいれば true
     */
    private boolean fetched(UUID orderId) {
        return gateway.fetchCaptureStateCallsOf(authorizationRefOf(orderId)) > 0;
    }

    /**
     * 注文の与信の参照を返す。
     *
     * @param orderId 注文 ID
     * @return 与信の参照
     */
    private String authorizationRefOf(UUID orderId) {
        return gateway.authorizationRefOf(payments.pageIdOf(orderId));
    }

    /**
     * 注文の支払 ID を含む warn のログの文を返す。
     *
     * @param orderId 注文 ID
     * @return 文の一覧
     */
    private List<String> warnLinesOf(UUID orderId) {
        var paymentId = paymentOf(orderId).id().toString();
        return reconcileLogs.messages(Level.WARN).stream().filter(line -> line.contains(paymentId)).toList();
    }

    /**
     * 指定の注文の支払が、未払いでなくなったか（支払なしか与信済みになったか）を返す。
     *
     * @param orderId 注文 ID
     * @return 未払いでなければ true
     */
    private boolean settled(UUID orderId) {
        return paymentOf(orderId).status() != PaymentStatus.UNPAID;
    }

    /**
     * 指定の注文の支払を、期限切れの処理が扱ったか（未払いでなくなったか、与信の反映を待つ支払になったか）を返す。
     *
     * @param orderId 注文 ID
     * @return 扱っていれば true
     */
    private boolean processed(UUID orderId) {
        return settled(orderId) || paymentOf(orderId).awaitingAuthorizationSince().isPresent();
    }

    /**
     * 指定の注文の支払が、全て与信の反映を待つ支払になっているかを返す。
     *
     * @param orderIds 注文 ID の一覧
     * @return 全て待っていれば true
     */
    private boolean allAwaitingAuthorization(List<UUID> orderIds) {
        var found = paymentRepository.findByOrderIds(orderIds.stream().map(OrderId::new).toList());
        return found.size() == orderIds.size()
                && found.stream().allMatch(payment -> payment.awaitingAuthorizationSince().isPresent());
    }

    /**
     * 指定の注文の支払が、全て与信済みかを返す。
     *
     * @param orderIds 注文 ID の一覧
     * @return 全て与信済みなら true
     */
    private boolean allAuthorized(List<UUID> orderIds) {
        var found = paymentRepository.findByOrderIds(orderIds.stream().map(OrderId::new).toList());
        return found.size() == orderIds.size()
                && found.stream().allMatch(payment -> payment.status() == PaymentStatus.AUTHORIZED);
    }

    /**
     * 注文の支払の行から、復元せずに支払 ID を読む。
     *
     * @param orderId 注文 ID
     * @return 支払 ID
     */
    private UUID rawPaymentIdOf(UUID orderId) {
        return dsl.select(PAYMENT_.ID).from(PAYMENT_).where(PAYMENT_.ORDER_ID.eq(orderId)).fetchSingle(PAYMENT_.ID);
    }

    /**
     * 注文の支払を読む。
     *
     * @param orderId 注文 ID
     * @return 支払
     */
    private Payment paymentOf(UUID orderId) {
        return paymentRepository.findByOrderId(new OrderId(orderId)).orElseThrow();
    }

    /**
     * 注文の与信の成功のイベントの数を返す。
     *
     * @param orderId 注文 ID
     * @return イベントの数
     */
    private long authorizedEvents(UUID orderId) {
        return events.stream(PaymentAuthorized.class).filter(event -> event.orderId().equals(new OrderId(orderId))).count();
    }

    /**
     * 注文の期限切れのイベントの数を返す。
     *
     * @param orderId 注文 ID
     * @return イベントの数
     */
    private long expiredEvents(UUID orderId) {
        return events.stream(PaymentExpired.class).filter(event -> event.orderId().equals(new OrderId(orderId))).count();
    }

    // ============================== 準備の補助 ==============================

    /**
     * 注文の支払の行を、復元できない形（未払いで与信の参照がある）に直接書き換える。テストの後に削除する。
     *
     * @param orderId 注文 ID（未払い）
     */
    private void corrupt(UUID orderId) {
        corruptedOrderIds.add(orderId);
        dsl.update(PAYMENT_).set(PAYMENT_.AUTHORIZATION_REF, "pi_corrupted").where(PAYMENT_.ORDER_ID.eq(orderId)).execute();
    }

    /**
     * 普通の支払が処理され、復元できない行の warn が出るまで、ジョブを繰り返す。warn の確認は最後の実行のログだけを対象にするので、実行の前にログを消す。
     *
     * @param other  普通の支払の注文 ID
     * @param broken 復元できない行の注文 ID
     * @param failedLog 復元できない行が 1 件失敗したときの warn の文
     */
    private void expireUntilSettledAndWarned(UUID other, UUID broken, String failedLog) {
        var brokenId = rawPaymentIdOf(broken).toString();
        expireUntil(() -> {
            if (settled(other) && reconcileLogs.messages(Level.WARN).stream().anyMatch(line -> line.contains(brokenId) && line.contains(failedLog))) {
                return true;
            }
            reconcileLogs.clear();
            return false;
        });
    }

    /**
     * 指定の時刻に売上確定を求め、決済サービスでは売上を確定したが、応答が届かなかった支払を作る。
     *
     * @param requestedAt 売上確定を求めた時刻（時計をこの時刻にする）
     * @return 注文 ID
     */
    private UUID captureResponseLostAt(Instant requestedAt) {
        clock.setInstant(requestedAt);
        var orderId = payments.authorized(ORDERED_AT);
        gateway.loseNextCaptureResponses(1);
        assertSystemError(() -> paymentApi.capture(new OrderId(orderId)), PaymentErrorCode.PAYMENT_GATEWAY_UNAVAILABLE);
        return orderId;
    }

    /**
     * 指定の時刻に売上確定を求めたが、決済サービスに接続できず、売上を確定していない支払を作る。
     *
     * @param requestedAt 売上確定を求めた時刻（時計をこの時刻にする）
     * @return 注文 ID
     */
    private UUID captureUnreachableAt(Instant requestedAt) {
        clock.setInstant(requestedAt);
        var orderId = payments.authorized(ORDERED_AT);
        gateway.failNextCaptures(1);
        assertSystemError(() -> paymentApi.capture(new OrderId(orderId)), PaymentErrorCode.PAYMENT_GATEWAY_UNAVAILABLE);
        return orderId;
    }

    /**
     * 他のテストが残した、照合の対象の支払を先に処理し、テスト用の決済サービスの呼び出しの記録を初期化する。<br />
     * 状態の取得の回数と、取得の最中の処理が、このテストの支払だけが対象になるようにする。時計は注文日時になる。
     */
    private void clearOtherReconciliation() {
        clock.setInstant(ORDERED_AT.plus(Duration.ofDays(365)));
        expireUntil(() -> queryService.findForCaptureReconcile(1).isEmpty());
        gateway.reset();
        clock.setInstant(ORDERED_AT);
    }

    /**
     * 売上確定の応答が届かなかった 2 件の支払を、求めた時刻の順に作り、1 件目の状態の取得を接続の失敗にする。<br />
     * 時計は、2 件目の照合を始める時刻になる。
     *
     * @return 注文 ID（求めた時刻の順）
     */
    private List<UUID> twoLostCaptures() {
        clearOtherReconciliation();
        var first = captureResponseLostAt(ORDERED_AT);
        var second = captureResponseLostAt(ORDERED_AT.plusSeconds(1));
        gateway.failNextCaptureStateFetches(1);
        clock.setInstant(ORDERED_AT.plusSeconds(1).plus(properties.captureReconcileDelay()));
        return List.of(first, second);
    }

    /**
     * 売上確定の応答が届かなかった 4 件の支払を作り、次の状態の取得を 3 回続けて接続の失敗にする。<br />
     * 時計は、4 件目の照合を始める時刻になる。
     *
     * @return 注文 ID（求めた時刻の順）
     */
    private List<UUID> fourLostCapturesWithUnavailableFetches() {
        clearOtherReconciliation();
        var orderIds = new ArrayList<UUID>();
        for (int i = 0; i < 4; i++) {
            orderIds.add(captureResponseLostAt(ORDERED_AT.plusSeconds(i)));
        }
        gateway.failNextCaptureStateFetches(UNAVAILABLE_LIMIT);
        clock.setInstant(ORDERED_AT.plusSeconds(3).plus(properties.captureReconcileDelay()));
        return orderIds;
    }

    /**
     * 期限の後の時刻で、ジョブと同じ検索で支払画面のない一覧を読み、指定の注文の支払を返す。<br />
     * 時計は期限の後になる。
     *
     * @param orderId 注文 ID（支払画面はまだない）
     * @return 読んだ一覧の中の、指定の注文の支払
     */
    private PastDeadlinePaymentView readPastDeadlineWithoutPage(UUID orderId) {
        clock.setInstant(DEADLINE);
        var paymentId = paymentOf(orderId).id();
        var found = queryService.findPastDeadline(Integer.MAX_VALUE).stream()
                .filter(view -> view.id().equals(paymentId))
                .findFirst().orElseThrow();
        assertThat(found.page()).isNull();
        return found;
    }

    /**
     * 期限の前の時刻に戻して支払画面を記録する（記録が、ジョブの読み取りより後にコミットした状態）。
     *
     * @param orderId 注文 ID
     * @return 支払画面 ID
     */
    private String recordPageBeforeDeadline(UUID orderId) {
        clock.setInstant(DEADLINE.minusSeconds(1));
        return payments.openPage(orderId);
    }

    /**
     * テストの支払が処理されるまで、ジョブを繰り返し実行する（上限つき）。
     *
     * @param done テストの支払が処理されたか
     */
    private void expireUntil(BooleanSupplier done) {
        PaymentJobs.expireUntil(context, done);
    }

    /**
     * 注文日時に作り、画面を開いて決済サービスで支払を済ませた（通知は届いていない）支払を作る。
     *
     * @return 注文 ID
     */
    private UUID paidWithoutNotification() {
        return paidWithoutNotification(ORDERED_AT);
    }

    /**
     * 画面を開いて決済サービスで支払を済ませた（通知は届いていない）支払を作る。
     *
     * @param orderedAt 注文日時
     * @return 注文 ID
     */
    private UUID paidWithoutNotification(Instant orderedAt) {
        var orderId = payments.created(orderedAt);
        var pageId = payments.openPage(orderId);
        pageIds.put(orderId, pageId);
        gateway.markPaid(pageId);
        return orderId;
    }

    /**
     * 指定の時刻に決済サービスで支払を済ませた（通知は届いていない）支払を作る。<br />
     * 時計は支払った時刻になる。
     *
     * @param paidAt 支払った時刻
     * @return 注文 ID
     */
    private UUID paidAt(Instant paidAt) {
        var orderId = payments.created(ORDERED_AT);
        var pageId = payments.openPage(orderId);
        pageIds.put(orderId, pageId);
        clock.setInstant(paidAt);
        gateway.markPaid(pageId);
        return orderId;
    }

    /**
     * 決済サービスで支払を済ませたが、与信を取得できない支払を作る。
     *
     * @return 注文 ID
     */
    private UUID paidWithRejectedFetch() {
        var orderId = paidWithoutNotification();
        gateway.rejectAuthorizationFetch(pageIds.get(orderId));
        return orderId;
    }

    /**
     * 期限を過ぎてジョブが与信を取得できず、与信の反映を待つ未払いの支払を作る。
     *
     * @return 注文 ID
     */
    private UUID awaitingAfterRejectedFetch() {
        var orderId = paidWithRejectedFetch();
        clock.setInstant(DEADLINE);
        expireUntil(() -> processed(orderId));
        assertThat(payments.statusOf(orderId)).isEqualTo(PaymentSummary.Status.UNPAID);
        assertThat(paymentOf(orderId).awaitingAuthorizationSince()).isPresent();
        return orderId;
    }

    /**
     * ジョブが待つ支払にした後、取得の前に通知が届いて与信済みになった支払を作る。<br />
     * 通知を受けた時刻は {@link #NOTIFIED_AT}。
     *
     * @return 注文 ID
     */
    private UUID notifiedWhileAwaiting() {
        var orderId = paidWithoutNotification();
        gateway.failNextAuthorizationFetches(1);
        clock.setInstant(DEADLINE);
        expireUntil(() -> processed(orderId));
        assertThat(paymentOf(orderId).awaitingAuthorizationSince()).isPresent();
        clock.setInstant(NOTIFIED_AT);
        gateway.notifyAuthorized(pageIds.get(orderId));
        return orderId;
    }

    /**
     * 決済サービスで支払を済ませた 4 件の支払を作り、次の与信の取得を 3 回続けて接続の失敗にする。<br />
     * 時計は期限になる。
     *
     * <p>他のテストが残した、与信の反映を待つ支払を先に解消して、取得の呼び出しの回数に影響しないようにする。
     *
     * @return 注文 ID の一覧
     */
    private List<UUID> fourPaidWithUnavailableFetches() {
        clock.setInstant(DEADLINE);
        expireUntil(() -> queryService.findAwaitingAuthorization(1).isEmpty());
        gateway.reset();
        clock.setInstant(ORDERED_AT);
        var orderIds = new ArrayList<UUID>();
        for (int i = 0; i < 4; i++) {
            orderIds.add(paidWithoutNotification());
        }
        gateway.failNextAuthorizationFetches(UNAVAILABLE_LIMIT);
        clock.setInstant(DEADLINE);
        return orderIds;
    }
}
