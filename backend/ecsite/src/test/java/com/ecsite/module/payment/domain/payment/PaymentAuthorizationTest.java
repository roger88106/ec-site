package com.ecsite.module.payment.domain.payment;

import com.ecsite.module.payment.event.PaymentAuthorized;
import com.ecsite.module.payment.event.PaymentExpired;
import com.ecsite.module.payment.support.TestPayments;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;

import static com.ecsite.module.payment.support.TestPayments.AUTHORIZATION_REF;
import static com.ecsite.module.payment.support.TestPayments.DEADLINE;
import static com.ecsite.module.payment.support.TestPayments.ORDERED_AT;
import static com.ecsite.module.payment.support.TestPayments.OTHER_AUTHORIZATION_REF;
import static com.ecsite.module.payment.support.TestPayments.authorizationExpired;
import static com.ecsite.module.payment.support.TestPayments.authorized;
import static com.ecsite.module.payment.support.TestPayments.authorizedAt;
import static com.ecsite.module.payment.support.TestPayments.captured;
import static com.ecsite.module.payment.support.TestPayments.expired;
import static com.ecsite.module.payment.support.TestPayments.unpaid;
import static com.ecsite.module.payment.support.TestPayments.voided;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * 支払の与信と期限の単体テスト
 *
 * <p>与信の成功の通知、支払の期限切れ、与信の反映の待ち、与信の期限切れと、与信期限の計算を、登録するイベントを含めて確認する。
 *
 * <p>支払 ID と注文 ID は準備で毎回作るので、準備した支払から取り出して比べる。
 */
class PaymentAuthorizationTest {

    // ============================== テスト ==============================

    @Nested
    @DisplayName("与信の成功の通知")
    class Authorize {

        @Test
        @DisplayName("AC-146 未払い → 与信済み。与信の参照を覚え、与信の成功のイベントが登録される")
        void authorizesUnpaid() {
            // 準備：未払いの支払
            var payment = unpaid();

            // 操作：与信の成功を反映する
            var authorized = payment.authorize(AUTHORIZATION_REF, ORDERED_AT);

            // 確認：与信済みになり、与信の成功のイベントが 1 件
            assertThat(authorized).isTrue();
            assertAuthorized(payment);
            assertThat(payment.pullEvents()).singleElement().isInstanceOfSatisfying(PaymentAuthorized.class,
                    event -> assertThat(event.orderId()).isEqualTo(payment.orderId()));
        }

        @Test
        @DisplayName("BR-17 与信済みに重ねて届いても、何も変わらず、イベントも出ない")
        void ignoresDuplicate() {
            // 準備：与信済みの支払
            var payment = authorized();

            // 操作：別の与信の成功を反映する
            var authorized = payment.authorize(OTHER_AUTHORIZATION_REF, ORDERED_AT);

            // 確認：反映せず、最初の与信のまま、イベントもない
            assertThat(authorized).isFalse();
            assertAuthorized(payment);
            assertThat(payment.pullEvents()).isEmpty();
        }

        @Test
        @DisplayName("AC-157 支払なし（期限切れ）の後に届いたら、与信の取消待ちになり、取消の依頼が登録される。与信の成功のイベントは出ない")
        void voidsLateAuthorization() {
            // 準備：期限切れで支払なしの支払
            var payment = expired();

            // 操作：与信の成功を反映する
            var changed = payment.authorize(AUTHORIZATION_REF, ORDERED_AT);

            // 確認：状態を変えたので true。与信済みにせず、届いた与信の取消を依頼する
            assertThat(changed).isTrue();
            assertThat(payment.status()).isEqualTo(PaymentStatus.VOID_PENDING);
            assertThat(payment.authorizationRef()).isEqualTo(AUTHORIZATION_REF);
            assertThat(payment.pullEvents()).singleElement().isInstanceOf(VoidRequested.class);
        }

        @Test
        @DisplayName("AC-157 支払なしの支払に与信の時刻を付けて反映しても、与信の取消待ちになり、与信の時刻は覚えず、与信の成功のイベントも出ない")
        void voidsLateAuthorizationWithAuthorizedAt() {
            // 準備：期限切れで支払なしの支払
            var payment = expired();

            // 操作：与信の時刻を付けて反映する
            var changed = payment.authorize(AUTHORIZATION_REF, ORDERED_AT.plusSeconds(10), ORDERED_AT.plusSeconds(20));

            // 確認：状態を変えたので true。取消待ちで、与信の時刻はなく、取消の依頼だけ
            assertThat(changed).isTrue();
            assertThat(payment.status()).isEqualTo(PaymentStatus.VOID_PENDING);
            assertThat(payment.authorizedAt()).isEmpty();
            assertThat(payment.pullEvents()).singleElement().isInstanceOf(VoidRequested.class);
        }

        @Test
        @DisplayName("AC-409-2 与信の時刻を渡すと、未払い → 与信済みで、与信の時刻は渡した時刻、イベントの発生時刻は現在時刻")
        void authorizesWithAuthorizedAt() {
            // 準備：未払いの支払と、決済サービスの与信の時刻・現在時刻
            var payment = unpaid();
            var authorizedAt = ORDERED_AT.plusSeconds(10);
            var now = ORDERED_AT.plus(Duration.ofHours(1));

            // 操作：与信の時刻を付けて反映する
            var changed = payment.authorize(AUTHORIZATION_REF, authorizedAt, now);

            // 確認：状態を変えたので true。与信済みで、与信の時刻は渡した時刻、イベントは現在時刻
            assertThat(changed).isTrue();
            assertAuthorized(payment);
            assertThat(payment.authorizedAt()).contains(authorizedAt);
            assertThat(payment.pullEvents()).singleElement().isInstanceOfSatisfying(PaymentAuthorized.class,
                    event -> assertThat(event.occurredAt()).isEqualTo(now));
        }

        @Test
        @DisplayName("AC-409-4 与信済みの支払に、別の与信を再度反映しても、状態・参照・与信の時刻は変わらず、イベントも出ない")
        void keepsFirstAuthorizationWithAuthorizedAt() {
            // 準備：与信の時刻を付けて与信済みにした支払
            var authorizedAt = ORDERED_AT.plusSeconds(10);
            var payment = unpaid();
            payment.authorize(AUTHORIZATION_REF, authorizedAt, ORDERED_AT.plusSeconds(20));
            payment.pullEvents();

            // 操作：別の与信を、別の時刻で反映する
            var changed = payment.authorize(OTHER_AUTHORIZATION_REF, ORDERED_AT.plusSeconds(30), ORDERED_AT.plusSeconds(40));

            // 確認：状態を変えなかったので false。最初の与信のまま、イベントもない
            assertThat(changed).isFalse();
            assertAuthorized(payment);
            assertThat(payment.authorizedAt()).contains(authorizedAt);
            assertThat(payment.pullEvents()).isEmpty();
        }

        @Test
        @DisplayName("BR-17 与信の取消済みに届いても（順序の入れ替わり）、何も変わらない")
        void ignoresAfterVoided() {
            // 準備：与信が取消済みの支払
            var payment = voided();

            // 操作：与信の成功を反映する
            payment.authorize(AUTHORIZATION_REF, ORDERED_AT);

            // 確認：取消済みのまま、イベントもない
            assertThat(payment.status()).isEqualTo(PaymentStatus.VOIDED);
            assertThat(payment.pullEvents()).isEmpty();
        }
    }

    @Nested
    @DisplayName("期限切れ")
    class Expire {

        @Test
        @DisplayName("AC-153 未払い → 支払なし。支払の期限切れのイベントが登録される")
        void expiresUnpaid() {
            // 準備：未払いの支払
            var payment = unpaid();

            // 操作：期限切れにする
            var changed = payment.expire(DEADLINE);

            // 確認：支払なしで、この注文の期限切れのイベントが 1 件
            assertThat(changed).isTrue();
            assertThat(payment.status()).isEqualTo(PaymentStatus.NOT_PAID);
            assertThat(payment.pullEvents()).singleElement().isInstanceOfSatisfying(PaymentExpired.class,
                    event -> assertThat(event.orderId()).isEqualTo(payment.orderId()));
        }

        @Test
        @DisplayName("AC-156 与信済みの支払は、期限切れにしない")
        void doesNotExpireAuthorized() {
            // 準備：与信済みの支払
            var payment = authorized();

            // 操作：期限切れにする
            var changed = payment.expire(DEADLINE);

            // 確認：与信済みのまま、イベントもない
            assertThat(changed).isFalse();
            assertThat(payment.status()).isEqualTo(PaymentStatus.AUTHORIZED);
            assertThat(payment.pullEvents()).isEmpty();
        }

        @Test
        @DisplayName("NFR-7 支払なしを重ねて期限切れにしても、イベントは出ない")
        void expiresOnlyOnce() {
            // 準備：期限切れで支払なしの支払
            var payment = expired();

            // 操作：重ねて期限切れにする
            var changed = payment.expire(DEADLINE);

            // 確認：変わらず、イベントもない
            assertThat(changed).isFalse();
            assertThat(payment.pullEvents()).isEmpty();
        }
    }

    @Nested
    @DisplayName("与信の反映を待つ")
    class AwaitAuthorization {

        /**
         * 期限切れのジョブが、決済サービスで支払済みと知った時刻
         */
        private static final Instant AWAITING_SINCE = DEADLINE.plus(Duration.ofMinutes(1));

        @Test
        @DisplayName("AC-311 未払いの支払を与信の反映を待つ状態にすると、待ち始めた時刻を持ち、状態は未払いのまま")
        void awaitsUnpaid() {
            // 準備：未払いの支払
            var payment = unpaid();

            // 操作：与信の反映を待つ
            var changed = payment.awaitAuthorization(AWAITING_SINCE);

            // 確認：未払いのまま待ち始めた時刻を持ち、イベントはない
            assertThat(changed).isTrue();
            assertThat(payment.status()).isEqualTo(PaymentStatus.UNPAID);
            assertThat(payment.awaitingAuthorizationSince()).contains(AWAITING_SINCE);
            assertThat(payment.pullEvents()).isEmpty();
        }

        @Test
        @DisplayName("AC-311 待ち始めた時刻は、重ねて待っても最初の時刻のまま")
        void keepsFirstAwaitingSince() {
            // 準備：与信の反映を待つ支払
            var payment = unpaid();
            payment.awaitAuthorization(AWAITING_SINCE);

            // 操作：1 分後に重ねて待つ
            var changed = payment.awaitAuthorization(AWAITING_SINCE.plus(Duration.ofMinutes(1)));

            // 確認：最初の時刻のまま
            assertThat(changed).isFalse();
            assertThat(payment.awaitingAuthorizationSince()).contains(AWAITING_SINCE);
        }

        @Test
        @DisplayName("AC-311 未払いでない支払（通知が先に届いた）は、待つ状態にしない")
        void doesNotAwaitAuthorized() {
            // 準備：与信済みの支払
            var payment = authorized();

            // 操作：与信の反映を待つ
            var changed = payment.awaitAuthorization(AWAITING_SINCE);

            // 確認：待っていない
            assertThat(changed).isFalse();
            assertThat(payment.awaitingAuthorizationSince()).isEmpty();
        }

        @Test
        @DisplayName("AC-311 与信の反映を待つ支払に与信の通知が届いたら、与信済みにする")
        void authorizesAwaiting() {
            // 準備：与信の反映を待つ支払
            var payment = unpaid();
            payment.awaitAuthorization(AWAITING_SINCE);

            // 操作：与信の成功を反映する
            payment.authorize(AUTHORIZATION_REF, AWAITING_SINCE.plus(Duration.ofMinutes(1)));

            // 確認：与信済みで、与信の成功のイベントが 1 件
            assertAuthorized(payment);
            assertThat(payment.pullEvents()).singleElement().isInstanceOf(PaymentAuthorized.class);
        }

        @Test
        @DisplayName("AC-311 待ち始めた時刻は、スナップショットから復元できる")
        void restoresAwaitingSince() {
            // 準備：与信の反映を待つ支払
            var payment = unpaid();
            payment.awaitAuthorization(AWAITING_SINCE);

            // 操作：スナップショットから復元する
            var restored = Payment.restore(payment.toSnapshot());

            // 確認：待ち始めた時刻を持つ
            assertThat(restored.awaitingAuthorizationSince()).contains(AWAITING_SINCE);
        }

        @Test
        @DisplayName("AC-311 作ったばかりの支払は、与信の反映を待っていない")
        void notAwaitingWhenCreated() {
            // 操作と確認：待ち始めた時刻がない
            assertThat(unpaid().awaitingAuthorizationSince()).isEmpty();
        }
    }

    @Nested
    @DisplayName("与信期限切れにする")
    class ExpireAuthorization {

        @Test
        @DisplayName("BR-21 与信済み → 与信期限切れ")
        void expiresAuthorized() {
            // 準備：与信済みの支払
            var payment = authorized();

            // 操作：与信期限切れにする
            var changed = payment.expireAuthorization();

            // 確認：状態を変えたので true。与信期限切れで、イベントはない
            assertThat(changed).isTrue();
            assertThat(payment.status()).isEqualTo(PaymentStatus.AUTHORIZATION_EXPIRED);
            assertThat(payment.pullEvents()).isEmpty();
        }

        @Test
        @DisplayName("BR-21 重ねて与信期限切れにしても、何も変わらない")
        void ignoresRepeated() {
            // 準備：与信期限切れの支払
            var payment = authorizationExpired();

            // 操作：重ねて与信期限切れにする
            var changed = payment.expireAuthorization();

            // 確認：状態を変えなかったので false。与信期限切れのまま
            assertThat(changed).isFalse();
            assertThat(payment.status()).isEqualTo(PaymentStatus.AUTHORIZATION_EXPIRED);
        }

        @Test
        @DisplayName("BR-21 売上確定済みの支払は、与信期限切れにしない")
        void doesNotExpireCaptured() {
            // 準備：売上確定済みの支払
            var payment = captured();

            // 操作：与信期限切れにする
            payment.expireAuthorization();

            // 確認：売上確定済みのまま
            assertThat(payment.status()).isEqualTo(PaymentStatus.CAPTURED);
        }
    }

    @Nested
    @DisplayName("与信期限")
    class AuthorizationDeadline {

        /**
         * 与信の時刻
         *
         * <p>日本時間の 2026-10-08 09:00。
         */
        private static final Instant AUTHORIZED_AT = Instant.parse("2026-10-08T00:00:00Z");

        /**
         * 与信期限（与信の時刻 ＋ 7 日）
         */
        private static final Instant AUTHORIZATION_DEADLINE = AUTHORIZED_AT.plus(Duration.ofDays(7));

        /**
         * 期限が近いとし始める時刻（与信期限の 2 日前）
         */
        private static final Instant WARNING_START = AUTHORIZATION_DEADLINE.minus(Duration.ofDays(2));

        /**
         * 与信の有効期間 7 日、期限が近いとする長さ 2 日
         */
        private final AuthorizationTerm term = new AuthorizationTerm(Duration.ofDays(7), Duration.ofDays(2));

        @Test
        @DisplayName("BR-20 与信の成功を受けたときの時刻を、与信の時刻として覚える")
        void recordsAuthorizedAt() {
            // 準備：未払いの支払
            var payment = unpaid();

            // 操作：与信の成功を反映する
            payment.authorize(AUTHORIZATION_REF, AUTHORIZED_AT);

            // 確認：与信の時刻
            assertThat(payment.authorizedAt()).contains(AUTHORIZED_AT);
        }

        @Test
        @DisplayName("BR-20 与信期限は、与信の時刻の 7 日後")
        void deadlineIsSevenDaysAfterAuthorization() {
            // 準備：与信済みの支払
            var payment = authorizedAt(AUTHORIZED_AT);

            // 操作と確認：与信の時刻の 7 日後
            assertThat(payment.authorizationDeadline(term)).contains(AUTHORIZATION_DEADLINE);
        }

        @Test
        @DisplayName("BR-20 与信がなければ、与信の時刻も与信期限もない")
        void noDeadlineWithoutAuthorization() {
            // 準備：未払いの支払
            var payment = unpaid();

            // 操作と確認：与信の時刻と与信期限がなく、期限が近いとしない
            assertThat(payment.authorizedAt()).isEmpty();
            assertThat(payment.authorizationDeadline(term)).isEmpty();
            assertThat(payment.isAuthorizationExpiring(term, AUTHORIZATION_DEADLINE)).isFalse();
        }

        @Test
        @DisplayName("BR-20 重ねて届いた与信の成功の通知で、与信の時刻は変わらない")
        void keepsAuthorizedAtOnDuplicate() {
            // 準備：与信済みの支払
            var payment = authorizedAt(AUTHORIZED_AT);

            // 操作：1 分後に重ねて反映する
            payment.authorize(AUTHORIZATION_REF, AUTHORIZED_AT.plusSeconds(60));

            // 確認：最初の時刻のまま
            assertThat(payment.authorizedAt()).contains(AUTHORIZED_AT);
        }

        @Test
        @DisplayName("BR-20 与信期限の 2 日前より前は、期限が近くない")
        void notExpiringBeforeWarningStart() {
            // 操作と確認：2 日前の 1 秒前は近くない
            assertThat(authorizedAt(AUTHORIZED_AT).isAuthorizationExpiring(term, WARNING_START.minusSeconds(1))).isFalse();
        }

        @Test
        @DisplayName("BR-20 与信期限の 2 日前の時刻から、期限が近い")
        void expiringFromWarningStart() {
            // 操作と確認：2 日前の時刻ちょうどは近い
            assertThat(authorizedAt(AUTHORIZED_AT).isAuthorizationExpiring(term, WARNING_START)).isTrue();
        }

        @Test
        @DisplayName("BR-20 与信期限を過ぎたものも、期限が近いに含む")
        void expiringIncludesPastDeadline() {
            // 準備：与信済みの支払
            var payment = authorizedAt(AUTHORIZED_AT);

            // 操作と確認：与信期限の時刻と、その 3 日後も近い
            assertThat(payment.isAuthorizationExpiring(term, AUTHORIZATION_DEADLINE)).isTrue();
            assertThat(payment.isAuthorizationExpiring(term, AUTHORIZATION_DEADLINE.plus(Duration.ofDays(3)))).isTrue();
        }

        @Test
        @DisplayName("BR-20 与信期限切れの支払も、期限が近いに含む")
        void expiringIncludesAuthorizationExpired() {
            // 準備：与信期限切れの支払
            var payment = authorizedAt(AUTHORIZED_AT);
            payment.expireAuthorization();

            // 操作と確認：与信期限の後も近い
            assertThat(payment.isAuthorizationExpiring(term, AUTHORIZATION_DEADLINE.plusSeconds(1))).isTrue();
        }

        @Test
        @DisplayName("BR-20 売上確定済みの支払は、期限が近くない")
        void capturedIsNotExpiring() {
            // 準備：売上確定済みの支払
            var payment = authorizedAt(AUTHORIZED_AT);
            payment.capture(ORDERED_AT);

            // 操作と確認：与信期限の後も近くない
            assertThat(payment.isAuthorizationExpiring(term, AUTHORIZATION_DEADLINE.plusSeconds(1))).isFalse();
        }

        @Test
        @DisplayName("BR-20 期限が近い与信の、与信の時刻の上限は、現在時刻から（有効期間 − 近いとする長さ）を引いた時刻")
        void latestExpiringAuthorizedAt() {
            // 準備：現在時刻
            var now = Instant.parse("2026-10-20T00:00:00Z");

            // 操作と確認：現在時刻の 5 日前
            assertThat(term.latestExpiringAuthorizedAt(now)).isEqualTo(now.minus(Duration.ofDays(5)));
        }
    }

    // ============================== 確認の補助 ==============================

    /**
     * 最初の与信（{@link TestPayments#AUTHORIZATION_REF}）で与信済みであることを確認する。
     *
     * <p>確認すること：
     * <ul>
     *   <li>状態が「与信済み」</li>
     *   <li>与信の参照が {@link TestPayments#AUTHORIZATION_REF}</li>
     * </ul>
     *
     * @param payment 確認する支払
     */
    private static void assertAuthorized(Payment payment) {
        assertThat(payment.status()).isEqualTo(PaymentStatus.AUTHORIZED);
        assertThat(payment.authorizationRef()).isEqualTo(AUTHORIZATION_REF);
    }
}
