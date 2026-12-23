package com.ecsite.module.payment.domain.payment;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static com.ecsite.module.payment.support.TestPayments.ORDERED_AT;
import static com.ecsite.module.payment.support.TestPayments.PAGE;
import static com.ecsite.module.payment.support.TestPayments.authorizationExpired;
import static com.ecsite.module.payment.support.TestPayments.authorized;
import static com.ecsite.module.payment.support.TestPayments.captured;
import static com.ecsite.module.payment.support.TestPayments.refundPending;
import static com.ecsite.module.payment.support.TestPayments.unpaid;
import static com.ecsite.module.payment.support.TestPayments.voided;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * 支払の取消と返金の単体テスト
 *
 * <p>注文のキャンセルによる取消、与信の取消済み、返金の遷移を、登録するイベントを含めて確認する。
 *
 * <p>支払 ID と注文 ID は準備で毎回作るので、準備した支払から取り出して比べる。
 */
class PaymentReversalTest {

    // ============================== テスト ==============================

    @Nested
    @DisplayName("取消（注文のキャンセル）")
    class Cancel {

        @Test
        @DisplayName("AC-162 与信済み → 与信の取消待ち。取消の依頼が登録される")
        void requestsVoidOfAuthorized() {
            // 準備：与信済みの支払
            var payment = authorized();

            // 操作：取り消す
            var changed = payment.cancel(ORDERED_AT);

            // 確認：状態を変えたので true。取消待ちで、この支払の取消の依頼が 1 件
            assertThat(changed).isTrue();
            assertThat(payment.status()).isEqualTo(PaymentStatus.VOID_PENDING);
            assertThat(payment.pullEvents()).singleElement().isInstanceOfSatisfying(VoidRequested.class,
                    event -> assertThat(event.paymentId()).isEqualTo(payment.id()));
        }

        @Test
        @DisplayName("DC-604-2 支払画面のない未払い → 支払なし。取り消す与信も閉じる画面もないので、イベントは出ない")
        void cancelsUnpaid() {
            // 準備：支払画面のない未払いの支払
            var payment = unpaid();

            // 操作：取り消す
            var changed = payment.cancel(ORDERED_AT);

            // 確認：状態を変えたので true。支払なしで、イベントはない
            assertThat(changed).isTrue();
            assertThat(payment.status()).isEqualTo(PaymentStatus.NOT_PAID);
            assertThat(payment.pullEvents()).isEmpty();
        }

        @Test
        @DisplayName("DC-604-1 支払画面のある未払い → 支払なし。支払画面を閉じる依頼が登録される")
        void requestsPageCloseOfUnpaidWithPage() {
            // 準備：支払画面を記録した未払いの支払
            var payment = unpaid();
            payment.openPage(PAGE);

            // 操作：取り消す
            var changed = payment.cancel(ORDERED_AT);

            // 確認：状態を変えたので true。支払なしで、この支払の支払画面を閉じる依頼が、取消の時刻で 1 件
            assertThat(changed).isTrue();
            assertThat(payment.status()).isEqualTo(PaymentStatus.NOT_PAID);
            assertThat(payment.pullEvents()).singleElement().isInstanceOfSatisfying(PageCloseRequested.class,
                    event -> {
                        assertThat(event.paymentId()).isEqualTo(payment.id());
                        assertThat(event.occurredAt()).isEqualTo(ORDERED_AT);
                    });
        }

        @Test
        @DisplayName("AC-166 与信の取消待ちに重ねて取り消しても、何も変わらない")
        void ignoresRepeatedCancelWhenVoidPending() {
            // 準備：与信の取消待ちの支払
            var payment = authorized();
            payment.cancel(ORDERED_AT);
            payment.pullEvents();

            // 操作：重ねて取り消す
            var changed = payment.cancel(ORDERED_AT);

            // 確認：状態を変えなかったので false。取消待ちのまま、取消の依頼も出ない
            assertThat(changed).isFalse();
            assertThat(payment.status()).isEqualTo(PaymentStatus.VOID_PENDING);
            assertThat(payment.pullEvents()).isEmpty();
        }

        @Test
        @DisplayName("AC-166 与信の取消済みに重ねて取り消しても、何も変わらない")
        void ignoresRepeatedCancelWhenVoided() {
            // 準備：与信が取消済みの支払
            var payment = voided();

            // 操作：重ねて取り消す
            payment.cancel(ORDERED_AT);

            // 確認：取消済みのまま、取消の依頼も出ない
            assertThat(payment.status()).isEqualTo(PaymentStatus.VOIDED);
            assertThat(payment.pullEvents()).isEmpty();
        }
    }

    @Nested
    @DisplayName("取消済みにする")
    class MarkVoided {

        @Test
        @DisplayName("与信の取消待ち → 与信の取消済み")
        void marksVoided() {
            // 準備：与信の取消待ちの支払
            var payment = authorized();
            payment.cancel(ORDERED_AT);

            // 操作：取消済みにする
            var changed = payment.markVoided();

            // 確認：状態を変えたので true。取消済み
            assertThat(changed).isTrue();
            assertThat(payment.status()).isEqualTo(PaymentStatus.VOIDED);
        }

        @Test
        @DisplayName("与信の取消待ちでなければ、何も変わらない")
        void ignoresWhenNotPending() {
            // 準備：与信済みの支払
            var payment = authorized();

            // 操作：取消済みにする
            var changed = payment.markVoided();

            // 確認：状態を変えなかったので false。与信済みのまま
            assertThat(changed).isFalse();
            assertThat(payment.status()).isEqualTo(PaymentStatus.AUTHORIZED);
        }
    }

    @Nested
    @DisplayName("返金")
    class Refund {

        @Test
        @DisplayName("BR-21 売上確定済み → 返金待ち。返金の依頼が登録される")
        void requestsRefundOfCaptured() {
            // 準備：売上確定済みの支払
            var payment = captured();

            // 操作：取り消す
            var changed = payment.cancel(ORDERED_AT);

            // 確認：状態を変えたので true。返金待ちで、この支払の返金の依頼が 1 件
            assertThat(changed).isTrue();
            assertThat(payment.status()).isEqualTo(PaymentStatus.REFUND_PENDING);
            assertThat(payment.pullEvents()).singleElement().isInstanceOfSatisfying(RefundRequested.class,
                    event -> assertThat(event.paymentId()).isEqualTo(payment.id()));
        }

        @Test
        @DisplayName("BR-21 返金待ち → 返金済み")
        void marksRefunded() {
            // 準備：返金待ちの支払
            var payment = refundPending();

            // 操作：返金済みにする
            var changed = payment.markRefunded();

            // 確認：状態を変えたので true。返金済み
            assertThat(changed).isTrue();
            assertThat(payment.status()).isEqualTo(PaymentStatus.REFUNDED);
        }

        @Test
        @DisplayName("BR-21 返金待ちでなければ、返金済みにしない")
        void ignoresMarkRefundedWhenNotPending() {
            // 準備：売上確定済みの支払
            var payment = captured();

            // 操作：返金済みにする
            var changed = payment.markRefunded();

            // 確認：状態を変えなかったので false。売上確定済みのまま
            assertThat(changed).isFalse();
            assertThat(payment.status()).isEqualTo(PaymentStatus.CAPTURED);
        }

        @Test
        @DisplayName("BR-21 返金待ちに重ねて取り消しても、何も変わらず、返金の依頼も出ない")
        void ignoresRepeatedCancelWhenRefundPending() {
            // 準備：返金待ちの支払
            var payment = refundPending();

            // 操作：重ねて取り消す
            payment.cancel(ORDERED_AT);

            // 確認：返金待ちのまま、返金の依頼も出ない
            assertThat(payment.status()).isEqualTo(PaymentStatus.REFUND_PENDING);
            assertThat(payment.pullEvents()).isEmpty();
        }

        @Test
        @DisplayName("BR-21 返金済みに重ねて取り消しても、何も変わらず、返金の依頼も出ない")
        void ignoresRepeatedCancelWhenRefunded() {
            // 準備：返金済みの支払
            var payment = refundPending();
            payment.markRefunded();

            // 操作：重ねて取り消し、重ねて返金済みにする
            payment.cancel(ORDERED_AT);
            payment.markRefunded();

            // 確認：返金済みのまま、返金の依頼も出ない
            assertThat(payment.status()).isEqualTo(PaymentStatus.REFUNDED);
            assertThat(payment.pullEvents()).isEmpty();
        }

        @Test
        @DisplayName("BR-21 与信期限切れの支払を取り消しても、何もしない（取消も返金の依頼も出ない）")
        void doesNothingForAuthorizationExpired() {
            // 準備：与信期限切れの支払
            var payment = authorizationExpired();

            // 操作：取り消す
            payment.cancel(ORDERED_AT);

            // 確認：与信期限切れのまま、イベントもない
            assertThat(payment.status()).isEqualTo(PaymentStatus.AUTHORIZATION_EXPIRED);
            assertThat(payment.pullEvents()).isEmpty();
        }
    }
}
