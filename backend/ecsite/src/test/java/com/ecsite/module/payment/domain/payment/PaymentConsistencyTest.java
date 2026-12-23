package com.ecsite.module.payment.domain.payment;

import com.ecsite.common.model.id.OrderId;
import com.ecsite.module.payment.support.TestPayments;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Stream;

import static com.ecsite.module.payment.support.TestPayments.AMOUNT;
import static com.ecsite.module.payment.support.TestPayments.AUTHORIZATION_REF;
import static com.ecsite.module.payment.support.TestPayments.DEADLINE;
import static com.ecsite.module.payment.support.TestPayments.ORDERED_AT;
import static com.ecsite.module.payment.support.TestPayments.PAGE;
import static com.ecsite.module.payment.support.TestPayments.expired;
import static com.ecsite.module.payment.support.TestPayments.unpaid;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 支払の状態と項目の整合の単体テスト
 *
 * <p>復元のときの状態と項目の整合と、遷移のメソッドで作った支払がそのまま復元できることを確認する。
 */
class PaymentConsistencyTest {

    // ============================== テスト ==============================

    @Nested
    @DisplayName("状態と項目の整合（復元）")
    class Consistency {

        /**
         * 整合する、状態と項目の組
         *
         * <p>列は、状態、与信の参照があるか、与信の時刻があるか。
         */
        private static final String CONSISTENT_ITEMS = """
            # 状態, 与信の参照, 与信の時刻
            UNPAID,                false, false
            NOT_PAID,              false, false
            AUTHORIZED,            true,  true
            CAPTURED,              true,  true
            AUTHORIZATION_EXPIRED, true,  true
            # 支払なしの後に届いた与信から進んだ支払は、与信の時刻を持たない
            VOID_PENDING,          true,  true
            VOID_PENDING,          true,  false
            VOIDED,                true,  true
            VOIDED,                true,  false
            REFUND_PENDING,        true,  true
            REFUND_PENDING,        true,  false
            REFUNDED,              true,  true
            REFUNDED,              true,  false
            """;

        /**
         * 整合する、状態・与信の参照・与信の時刻の組に、支払画面と待ち始めた時刻の有無の全ての組を掛ける。
         *
         * <p>支払画面と待ち始めた時刻は未払いのときに付き、遷移で消えないので、どの状態でもあってもなくてもよい。
         *
         * @return 状態、与信の参照・与信の時刻・支払画面・待ち始めた時刻があるか
         */
        static Stream<Arguments> consistentItems() {
            var rows = CONSISTENT_ITEMS.lines()
                    .filter(line -> !line.startsWith("#"))
                    .map(line -> line.split(","));
            // 表示名で値が引用符に囲まれないように、文字列は型に変換して渡す
            return rows.flatMap(row -> Stream.of(true, false).flatMap(hasPage -> Stream.of(true, false)
                    .map(isAwaiting -> Arguments.of(PaymentStatus.valueOf(row[0].strip()),
                            Boolean.parseBoolean(row[1].strip()), Boolean.parseBoolean(row[2].strip()), hasPage, isAwaiting))));
        }

        @ParameterizedTest(name = "「{0}」与信の参照 {1}、与信の時刻 {2}、支払画面 {3}、待ち始めた時刻 {4}")
        @MethodSource("consistentItems")
        @DisplayName("状態と項目が整合すれば、復元でき、同じ値を持つ")
        void restoresConsistentItems(PaymentStatus status, boolean hasRef, boolean hasAuthorizedAt, boolean hasPage,
                                     boolean isAwaiting) {
            // 準備：整合する支払のスナップショット
            var snapshot = snapshotOf(status, hasRef, hasAuthorizedAt, hasPage, isAwaiting);

            // 操作：復元する
            var payment = Payment.restore(snapshot);

            // 確認：全ての項目が同じ
            assertThat(payment.toSnapshot()).usingRecursiveComparison().isEqualTo(snapshot);
        }

        /**
         * 整合しない、状態と項目の組
         *
         * <p>列は、状態、与信の参照があるか、与信の時刻があるか。
         */
        private static final String INCONSISTENT_ITEMS = """
            # 状態, 与信の参照, 与信の時刻
            # 与信がない状態は、与信の参照も与信の時刻も持たない
            UNPAID,                true,  false
            UNPAID,                false, true
            UNPAID,                true,  true
            NOT_PAID,              true,  false
            NOT_PAID,              false, true
            NOT_PAID,              true,  true
            # 未払いから与信済みにした支払と、そこから進んだ支払は、両方を持つ
            AUTHORIZED,            false, false
            AUTHORIZED,            true,  false
            AUTHORIZED,            false, true
            CAPTURED,              false, false
            CAPTURED,              true,  false
            CAPTURED,              false, true
            AUTHORIZATION_EXPIRED, false, false
            AUTHORIZATION_EXPIRED, true,  false
            AUTHORIZATION_EXPIRED, false, true
            # 与信を取り消す・返金する状態は、与信の参照を持つ
            VOID_PENDING,          false, false
            VOID_PENDING,          false, true
            VOIDED,                false, false
            VOIDED,                false, true
            REFUND_PENDING,        false, false
            REFUND_PENDING,        false, true
            REFUNDED,              false, false
            REFUNDED,              false, true
            """;

        @ParameterizedTest(name = "「{0}」与信の参照 {1}、与信の時刻 {2}")
        @CsvSource(textBlock = INCONSISTENT_ITEMS)
        @DisplayName("状態と与信の参照・与信の時刻が整合しなければ、復元できず、メッセージに値が出ない")
        void rejectsInconsistentItems(PaymentStatus status, boolean hasRef, boolean hasAuthorizedAt) {
            // 準備：整合しない支払のスナップショット（支払画面と待ち始めた時刻は持たせる）
            var snapshot = snapshotOf(status, hasRef, hasAuthorizedAt, true, true);

            // 操作と確認：例外になり、与信の参照と時刻がない
            assertThatThrownBy(() -> Payment.restore(snapshot))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageNotContaining(AUTHORIZATION_REF)
                    .hasMessageNotContaining(ORDERED_AT.toString());
        }

        /**
         * 遷移のメソッドをたどって、状態と項目の整合の表の各行に至る支払を作る経路
         *
         * <p>支払なしの後に届いた与信は、与信の時刻を持たずに与信の取消待ちに進む。
         *
         * @return 経路の名前、至る状態、支払を作る処理
         */
        static Stream<Arguments> transitionPaths() {
            return Stream.of(
                    Arguments.of("作成", PaymentStatus.UNPAID, (Supplier<Payment>) TestPayments::unpaid),
                    Arguments.of("支払画面を開き、与信の反映を待つ", PaymentStatus.UNPAID, (Supplier<Payment>) () -> {
                        var payment = unpaid();
                        payment.openPage(PAGE);
                        payment.awaitAuthorization(DEADLINE);
                        return payment;
                    }),
                    Arguments.of("支払の期限切れ", PaymentStatus.NOT_PAID, (Supplier<Payment>) TestPayments::expired),
                    Arguments.of("支払画面を開いた後の注文のキャンセル", PaymentStatus.NOT_PAID, (Supplier<Payment>) () -> {
                        var payment = unpaid();
                        payment.openPage(PAGE);
                        payment.cancel(ORDERED_AT);
                        return payment;
                    }),
                    Arguments.of("与信", PaymentStatus.AUTHORIZED, (Supplier<Payment>) TestPayments::authorized),
                    Arguments.of("売上確定", PaymentStatus.CAPTURED, (Supplier<Payment>) TestPayments::captured),
                    Arguments.of("与信の期限切れ", PaymentStatus.AUTHORIZATION_EXPIRED,
                            (Supplier<Payment>) TestPayments::authorizationExpired),
                    Arguments.of("与信済みの取消", PaymentStatus.VOID_PENDING, (Supplier<Payment>) TestPayments::voidPending),
                    Arguments.of("支払なしの後に届いた与信", PaymentStatus.VOID_PENDING, (Supplier<Payment>) Consistency::lateAuthorized),
                    Arguments.of("与信済みの取消の完了", PaymentStatus.VOIDED, (Supplier<Payment>) TestPayments::voided),
                    Arguments.of("支払なしの後に届いた与信の取消の完了", PaymentStatus.VOIDED, (Supplier<Payment>) () -> {
                        var payment = lateAuthorized();
                        payment.markVoided();
                        return payment;
                    }),
                    Arguments.of("売上確定済みの取消", PaymentStatus.REFUND_PENDING, (Supplier<Payment>) TestPayments::refundPending),
                    Arguments.of("支払なしの後に届いた与信の売上確定", PaymentStatus.REFUND_PENDING, (Supplier<Payment>) () -> {
                        var payment = lateAuthorized();
                        payment.capture(DEADLINE);
                        return payment;
                    }),
                    Arguments.of("返金", PaymentStatus.REFUNDED, (Supplier<Payment>) TestPayments::refunded),
                    Arguments.of("支払なしの後に届いた与信の返金", PaymentStatus.REFUNDED, (Supplier<Payment>) () -> {
                        var payment = lateAuthorized();
                        payment.capture(DEADLINE);
                        payment.markRefunded();
                        return payment;
                    }));
        }

        @ParameterizedTest(name = "「{0}」")
        @MethodSource("transitionPaths")
        @DisplayName("遷移のメソッドで作った支払のスナップショットは、そのまま復元でき、同じ値を持つ")
        void restoresAfterTransitions(String path, PaymentStatus expected, Supplier<Payment> transition) {
            // 準備：遷移のメソッドをたどった支払のスナップショット
            var snapshot = transition.get().toSnapshot();

            // 確認（前提）：経路が狙った状態に至っている
            assertThat(snapshot.status()).isEqualTo(expected);

            // 操作：復元する
            var restored = Payment.restore(snapshot);

            // 確認：全ての項目が同じ
            assertThat(restored.toSnapshot()).usingRecursiveComparison().isEqualTo(snapshot);
        }

        /**
         * 期限切れで支払なしにした後に与信が届いた、与信の取消待ちの支払を作る。
         *
         * @return 支払
         */
        private static Payment lateAuthorized() {
            var payment = expired();
            payment.authorize(AUTHORIZATION_REF, DEADLINE);
            return payment;
        }

        /**
         * 支払のスナップショットを作る。
         *
         * <p>持たせる項目は、与信の参照が {@link TestPayments#AUTHORIZATION_REF}、与信の時刻が注文日時、支払画面が {@link TestPayments#PAGE}、
         * 待ち始めた時刻が支払の期限。
         *
         * @param status          状態
         * @param hasRef          与信の参照を持たせるか
         * @param hasAuthorizedAt 与信の時刻を持たせるか
         * @param hasPage         支払画面を持たせるか
         * @param isAwaiting      待ち始めた時刻を持たせるか
         * @return スナップショット
         */
        private static Payment.Snapshot snapshotOf(PaymentStatus status, boolean hasRef, boolean hasAuthorizedAt,
                                                   boolean hasPage, boolean isAwaiting) {
            return new Payment.Snapshot(new PaymentId(UUID.randomUUID()), new OrderId(UUID.randomUUID()), AMOUNT, DEADLINE, status,
                    hasPage ? PAGE : null, hasRef ? AUTHORIZATION_REF : null, hasAuthorizedAt ? ORDERED_AT : null,
                    isAwaiting ? DEADLINE : null, null, 0);
        }
    }
}
