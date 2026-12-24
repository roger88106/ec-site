package com.ecsite.module.payment.support;

import com.ecsite.common.model.id.OrderId;
import com.ecsite.common.model.value.Money;
import com.ecsite.module.payment.domain.payment.Payment;
import com.ecsite.module.payment.domain.payment.PaymentId;
import com.ecsite.module.payment.domain.payment.PaymentPage;
import com.ecsite.module.payment.domain.payment.PaymentStatus;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 支払の単体テストの準備と確認の補助
 *
 * <p>準備のデータと確認の期待値は、同じ定数から作る（準備したオブジェクトから期待値を取り出さない）。
 */
public final class TestPayments {

    // ============================== 定数 ==============================

    /**
     * 注文日時
     *
     * <p>日本時間の 2026-10-08 00:30。
     */
    public static final Instant ORDERED_AT = Instant.parse("2026-10-07T15:30:00Z");

    /**
     * 支払の期限（注文日時 ＋ 30 分）
     */
    public static final Instant DEADLINE = ORDERED_AT.plus(Duration.ofMinutes(30));

    /**
     * 支払の金額
     */
    public static final Money AMOUNT = Money.of(6940);

    /**
     * 与信の参照
     */
    public static final String AUTHORIZATION_REF = "pi_test_1";

    /**
     * 後から届いた別の与信の参照
     */
    public static final String OTHER_AUTHORIZATION_REF = "pi_test_other";

    /**
     * 支払画面
     */
    public static final PaymentPage PAGE = new PaymentPage("cs_test_1", "https://pay.example/cs_test_1");

    /**
     * インスタンスを作らない。
     */
    private TestPayments() {
    }

    // ============================== 確認の補助 ==============================

    /**
     * 操作の前から何も変わっていないことを確認する。
     *
     * <p>確認すること：
     * <ul>
     *   <li>スナップショット（状態、支払画面、与信の参照、与信の時刻、待ち始めた時刻）が操作の前と同じ</li>
     *   <li>イベントがない</li>
     * </ul>
     *
     * @param payment 確認する支払
     * @param before  操作の前のスナップショット（状態ごとに作るので、定数にできない）
     */
    public static void assertUnchanged(Payment payment, Payment.Snapshot before) {
        assertThat(payment.toSnapshot()).isEqualTo(before);
        assertThat(payment.pullEvents()).isEmpty();
    }

    // ============================== 準備の補助 ==============================

    /**
     * 未払いの支払を作る。
     *
     * @return 支払
     */
    public static Payment unpaid() {
        return Payment.create(new PaymentId(UUID.randomUUID()), new OrderId(UUID.randomUUID()), AMOUNT, DEADLINE);
    }

    /**
     * 注文日時に与信済みにした支払を作る（イベントは取り出し済み）。
     *
     * @return 支払
     */
    public static Payment authorized() {
        return authorizedAt(ORDERED_AT);
    }

    /**
     * 期限切れで「支払なし」になった支払を作る（イベントは取り出し済み）。
     *
     * @return 支払
     */
    public static Payment expired() {
        var payment = unpaid();
        payment.expire(DEADLINE);
        payment.pullEvents();
        return payment;
    }

    /**
     * 指定の時刻に与信済みにした支払を作る（イベントは取り出し済み）。
     *
     * @param authorizedAt 与信の時刻
     * @return 支払
     */
    public static Payment authorizedAt(Instant authorizedAt) {
        var payment = unpaid();
        payment.authorize(AUTHORIZATION_REF, authorizedAt);
        payment.pullEvents();
        return payment;
    }

    /**
     * 売上確定済みの支払を作る（イベントは取り出し済み）。
     *
     * @return 支払
     */
    public static Payment captured() {
        var payment = authorized();
        payment.capture(ORDERED_AT);
        payment.pullEvents();
        return payment;
    }

    /**
     * 与信期限切れの支払を作る（イベントは取り出し済み）。
     *
     * @return 支払
     */
    public static Payment authorizationExpired() {
        var payment = authorized();
        payment.expireAuthorization();
        payment.pullEvents();
        return payment;
    }

    /**
     * 返金待ちの支払を作る（イベントは取り出し済み）。
     *
     * @return 支払
     */
    public static Payment refundPending() {
        var payment = captured();
        payment.cancel(ORDERED_AT);
        payment.pullEvents();
        return payment;
    }

    /**
     * 与信が取消済みの支払を作る（イベントは取り出し済み）。
     *
     * @return 支払
     */
    public static Payment voided() {
        var payment = voidPending();
        payment.markVoided();
        return payment;
    }

    /**
     * 与信の取消待ちの支払を作る（イベントは取り出し済み）。
     *
     * @return 支払
     */
    public static Payment voidPending() {
        var payment = authorized();
        payment.cancel(ORDERED_AT);
        payment.pullEvents();
        return payment;
    }

    /**
     * 返金済みの支払を作る（イベントは取り出し済み）。
     *
     * @return 支払
     */
    public static Payment refunded() {
        var payment = refundPending();
        payment.markRefunded();
        return payment;
    }

    /**
     * 指定の状態の支払を、状態遷移図の遷移をたどって作る（イベントは取り出し済み）。
     *
     * @param status 状態
     * @return 支払
     */
    public static Payment inState(PaymentStatus status) {
        return switch (status) {
            case UNPAID -> unpaid();
            case AUTHORIZED -> authorized();
            case VOID_PENDING -> voidPending();
            case VOIDED -> voided();
            case NOT_PAID -> expired();
            case CAPTURED -> captured();
            case AUTHORIZATION_EXPIRED -> authorizationExpired();
            case REFUND_PENDING -> refundPending();
            case REFUNDED -> refunded();
        };
    }
}
