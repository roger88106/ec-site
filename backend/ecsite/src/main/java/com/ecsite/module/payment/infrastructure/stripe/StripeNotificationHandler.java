package com.ecsite.module.payment.infrastructure.stripe;

import com.ecsite.common.error.exception.SystemException;
import com.ecsite.module.payment.application.port.PaymentNotificationReceiver;
import com.stripe.exception.EventDataObjectDeserializationException;
import com.stripe.exception.SignatureVerificationException;
import com.stripe.model.Event;
import com.stripe.model.StripeObject;
import com.stripe.model.checkout.Session;
import com.stripe.net.Webhook;
import lombok.AccessLevel;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;

import java.time.Clock;

/**
 * Stripe の通知の受け取り
 *
 * <p>署名を確認してから、通知を決済サービスの型から直して、port へ渡す。
 */
@Slf4j
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
class StripeNotificationHandler {

    /**
     * 署名を受け付ける時間（秒）
     *
     * <p>これより前に署名した通知は、盗んだ通知の再送とみなして拒否する（Stripe の既定）。
     */
    private static final long TOLERANCE_SECONDS = Webhook.DEFAULT_TOLERANCE;

    /**
     * 与信の成功の通知の種類
     */
    private static final String SESSION_COMPLETED = "checkout.session.completed";

    /**
     * 支払画面の期限切れの通知の種類
     */
    private static final String SESSION_EXPIRED = "checkout.session.expired";

    /**
     * 通知の port
     */
    @NonNull
    private final PaymentNotificationReceiver receiver;

    /**
     * 通知の署名の鍵
     */
    @NonNull
    private final String webhookSecret;

    /**
     * 時計
     *
     * <p>署名の古さを判定する。
     */
    @NonNull
    private final Clock clock;

    /**
     * 通知を受け取る。
     *
     * <p>扱う種類は、与信の成功（Checkout Session の完了）と、支払画面の期限切れ（Checkout Session の期限切れ）だけで、
     * 扱わない種類は、何もせずに受け付ける。
     *
     * @param payload         通知の本文（受け取ったまま。署名は本文のバイト列に対して付いている）
     * @param signatureHeader ヘッダー {@code Stripe-Signature}
     * @throws InvalidStripeNotificationException 署名がないとき
     * @throws InvalidStripeNotificationException 署名のヘッダーの形式が不正なとき
     * @throws InvalidStripeNotificationException 署名が合わないとき
     * @throws InvalidStripeNotificationException 署名が古いとき
     */
    void handle(String payload, @Nullable String signatureHeader) {
        verify(payload, signatureHeader);
        // 署名は確認済みなので、確認しないメソッドで読む
        // 読み取りの失敗が署名の不正として扱われないように、署名を確認する try ブロックの外で読む
        var event = Webhook.constructEventWithoutVerification(payload);
        switch (event.getType()) {
            case SESSION_COMPLETED -> {
                var session = session(event);
                // payment モードの完了の通知には必ずあるので、ないのは異常。再送でも直らないが、例外で返して Stripe の通知の記録に残す
                if (session.getPaymentIntent() == null) {
                    throw SystemException.of(
                            "PaymentIntent のない Stripe の与信の成功の通知: id=" + event.getId() + ", pageId=" + session.getId(), null);
                }
                receiver.authorized(session.getId(), session.getPaymentIntent());
            }
            case SESSION_EXPIRED -> receiver.pageExpired(session(event).getId());
            default -> log.debug("扱わない Stripe の通知を無視する: id={}, type={}", event.getId(), event.getType());
        }
    }

// ============================== プライベート ==============================

    /**
     * 署名を確認する。
     */
    private void verify(String payload, @Nullable String signatureHeader) {
        if (signatureHeader == null || signatureHeader.isBlank()) {
            throw new InvalidStripeNotificationException("署名のない Stripe の通知", null);
        }
        try {
            Webhook.Signature.verifyHeader(payload, signatureHeader, webhookSecret, TOLERANCE_SECONDS, clock);
        } catch (SignatureVerificationException e) {
            throw new InvalidStripeNotificationException("署名を確認できない Stripe の通知: " + e.getMessage(), e);
        } catch (NumberFormatException | ArrayIndexOutOfBoundsException e) {
            // ライブラリは、時刻が数字でないヘッダーと「=」のないヘッダーで、非検査例外を投げる
            // 原因の例外のメッセージは受け取った文字列を含み、この例外のメッセージはログに出るので、原因のメッセージは入れない
            throw new InvalidStripeNotificationException("署名のヘッダーの形式が不正な Stripe の通知", e);
        }
    }

    /**
     * 通知の Checkout Session を読む。
     */
    private static Session session(Event event) {
        var deserializer = event.getDataObjectDeserializer();
        try {
            // 通知の API のバージョンがライブラリと違うと安全な読み方では読めないので、そのときは項目の名前で読む
            // （使う項目は ID と PaymentIntent の ID だけで、バージョンで変わらない）
            var safe = deserializer.getObject();
            StripeObject object = safe.isPresent() ? safe.get() : deserializer.deserializeUnsafe();
            return (Session) object;
        } catch (EventDataObjectDeserializationException | ClassCastException e) {
            // 再送でも直らないが、例外で返して Stripe の通知の記録に残す
            throw SystemException.of("Stripe の通知の Checkout Session を読めない: id=" + event.getId(), e);
        }
    }
}
