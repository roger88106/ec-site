package com.ecsite.module.payment.infrastructure.stripe;

import com.ecsite.module.payment.infrastructure.ConditionalOnPaymentStripe;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;

/**
 * Stripe の通知のエンドポイント
 *
 * <p>EC の API ではないので、OpenAPI に書かず、presentation に置かない。認証は付けず、署名で確認する。
 */
@Slf4j
@Controller
@ConditionalOnPaymentStripe
@RequiredArgsConstructor
class StripeWebhookController {

    /**
     * 通知を受け取る処理
     */
    private final StripeNotificationHandler handler;

    /**
     * 通知を受け取る。
     *
     * <p>処理に失敗したら 5xx を返し、Stripe の再送で処理し直す。
     *
     * @param payload   本文（署名を確認するため、文字列のまま受け取る。なければ null）
     * @param signature ヘッダー {@code Stripe-Signature}
     * @return 受け付けたら 200、本文がないか署名を確認できなければ 400
     */
    @PostMapping("/api/webhooks/stripe")
    ResponseEntity<Void> receive(@RequestBody(required = false) @Nullable String payload,
                                 @RequestHeader(name = "Stripe-Signature", required = false) @Nullable String signature) {
        // 本文がないと署名を確認できないので、通知を受け取る処理に渡さない
        if (payload == null) {
            log.warn("本文のない Stripe の通知を拒否した");
            return ResponseEntity.badRequest().build();
        }
        try {
            handler.handle(payload, signature);
            return ResponseEntity.ok().build();
        } catch (InvalidStripeNotificationException e) {
            log.warn("Stripe の通知を拒否した: {}", e.getMessage());
            return ResponseEntity.badRequest().build();
        }
    }
}
