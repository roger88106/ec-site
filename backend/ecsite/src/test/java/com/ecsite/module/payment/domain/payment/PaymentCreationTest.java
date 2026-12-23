package com.ecsite.module.payment.domain.payment;

import com.ecsite.common.model.id.OrderId;
import com.ecsite.module.payment.support.TestPayments;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static com.ecsite.module.payment.support.TestPayments.AMOUNT;
import static com.ecsite.module.payment.support.TestPayments.DEADLINE;
import static com.ecsite.module.payment.support.TestPayments.ORDERED_AT;
import static com.ecsite.module.payment.support.TestPayments.authorized;
import static com.ecsite.module.payment.support.TestPayments.unpaid;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * 支払の作成と支払画面の単体テスト
 *
 * <p>作った支払の状態と項目、支払画面を開く操作と、支払えるかどうかの判定を確認する。
 */
class PaymentCreationTest {

    // ============================== テスト ==============================

    @Nested
    @DisplayName("支払の作成")
    class Create {

        @Test
        @DisplayName("BR-15 支払は「未払い」で作られ、支払画面はまだない")
        void createsUnpaid() {
            // 準備：注文 ID
            var orderId = new OrderId(UUID.randomUUID());

            // 操作：支払を作る
            var payment = Payment.create(new PaymentId(UUID.randomUUID()), orderId, AMOUNT, DEADLINE);

            // 確認：未払いで、渡した値を持ち、画面もイベントもない
            assertCreatedUnpaid(payment, orderId);
        }
    }

    @Nested
    @DisplayName("支払画面")
    class Page {

        @Test
        @DisplayName("未払いで期限の前なら支払える")
        void payableBeforeDeadline() {
            // 操作と確認：期限の 1 秒前は支払える
            assertThat(unpaid().isPayable(DEADLINE.minusSeconds(1))).isTrue();
        }

        @Test
        @DisplayName("開いた支払画面を覚える")
        void opensPage() {
            // 準備：未払いの支払と、開いた画面
            var payment = unpaid();
            var page = new PaymentPage("cs_test_1", "https://pay.example/cs_test_1");

            // 操作：画面を開く
            payment.openPage(page);

            // 確認：画面を覚えている
            assertThat(payment.page()).contains(page);
        }

        @Test
        @DisplayName("期限の時刻を過ぎたら、未払いでも支払えない")
        void notPayableAfterDeadline() {
            // 操作と確認：期限の時刻ちょうどは支払えない
            assertThat(unpaid().isPayable(DEADLINE)).isFalse();
        }

        @Test
        @DisplayName("与信済みの支払は、支払えない")
        void notPayableWhenAuthorized() {
            // 操作と確認：期限の前でも支払えない
            assertThat(authorized().isPayable(ORDERED_AT)).isFalse();
        }
    }

    // ============================== 確認の補助 ==============================

    /**
     * 作ったばかりの、未払いの支払であることを確認する。
     *
     * <p>確認すること：
     * <ul>
     *   <li>状態が「未払い」</li>
     *   <li>注文 ID が渡した値</li>
     *   <li>金額が {@link TestPayments#AMOUNT}</li>
     *   <li>支払の期限が {@link TestPayments#DEADLINE}</li>
     *   <li>支払画面がない</li>
     *   <li>イベントがない</li>
     * </ul>
     *
     * @param payment 確認する支払
     * @param orderId 渡した注文 ID（実行ごとに作るので、定数にできない）
     */
    private static void assertCreatedUnpaid(Payment payment, OrderId orderId) {
        assertThat(payment.status()).isEqualTo(PaymentStatus.UNPAID);
        assertThat(payment.orderId()).isEqualTo(orderId);
        assertThat(payment.amount()).isEqualTo(AMOUNT);
        assertThat(payment.deadline()).isEqualTo(DEADLINE);
        assertThat(payment.page()).isEmpty();
        assertThat(payment.pullEvents()).isEmpty();
    }
}
