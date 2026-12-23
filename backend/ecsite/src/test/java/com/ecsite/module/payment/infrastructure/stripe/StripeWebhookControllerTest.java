package com.ecsite.module.payment.infrastructure.stripe;

import com.ecsite.common.error.exception.SystemException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Stripe の通知のエンドポイントの単体テスト
 *
 * <p>署名の確認は通知を受け取る処理（{@link StripeNotificationHandler}）のテストで確認し、
 * ここでは通知を受け取る処理に本文と署名を渡すことと、本文がないか署名を確認できないときに 400 を返すことを確認する。
 */
class StripeWebhookControllerTest {

    // ============================== 定数 ==============================

    /**
     * 通知の本文
     */
    private static final String PAYLOAD = """
            {"id": "evt_test", "type": "checkout.session.completed"}""";

    /**
     * 署名のヘッダーの値
     */
    private static final String SIGNATURE = "t=1,v1=signature";

    // ============================== 対象 ==============================

    /**
     * 通知を受け取る処理
     */
    private final StripeNotificationHandler handler = mock(StripeNotificationHandler.class);

    /**
     * エンドポイントを呼ぶ MockMvc
     */
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new StripeWebhookController(handler)).build();
    }

    // ============================== テスト ==============================

    @Test
    @DisplayName("通知を受け取る処理に本文と署名を文字列のまま渡し、200 を返す")
    void passesPayloadAndSignature() throws Exception {
        // 操作：署名付きの通知を受ける
        var result = receive(SIGNATURE);

        // 確認：200 で、本文と署名をそのまま渡した
        result.andExpect(status().isOk());
        verify(handler).handle(PAYLOAD, SIGNATURE);
    }

    @Test
    @DisplayName("署名を確認できなければ、400 を返す")
    void rejectsInvalidSignature() throws Exception {
        // 準備：通知を受け取る処理が署名を確認できない
        doThrow(new InvalidStripeNotificationException("署名が合わない", null)).when(handler).handle(anyString(), anyString());

        // 操作：通知を受ける
        var result = receive(SIGNATURE);

        // 確認：400
        result.andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("BR-17 通知を受け取る処理が失敗したら、200 も 400 も返さず、例外のまま返す（5xx になり、Stripe が再送する）")
    void propagatesProcessingFailure() {
        // 準備：通知を受け取る処理が失敗する
        doThrow(SystemException.of("処理の失敗", null)).when(handler).handle(anyString(), anyString());

        // 操作と確認：例外がエンドポイントの外に出る
        assertThatThrownBy(() -> receive(SIGNATURE)).hasCauseInstanceOf(SystemException.class);
    }

    @Test
    @DisplayName("署名のヘッダーがなくても通知を受け取る処理に渡し、その処理が確認する")
    void passesMissingSignature() throws Exception {
        // 操作：署名のヘッダーのない通知を受ける
        var result = mockMvc.perform(post("/api/webhooks/stripe").contentType(MediaType.APPLICATION_JSON).content(PAYLOAD));

        // 確認：200 で、署名なしとして渡した
        result.andExpect(status().isOk());
        verify(handler).handle(PAYLOAD, null);
    }

    @Test
    @DisplayName("本文のない通知は、通知を受け取る処理に渡さず 400 を返す")
    void rejectsMissingPayload() throws Exception {
        // 操作：署名のヘッダーだけを付けた、本文のない通知を受ける
        var result = mockMvc.perform(post("/api/webhooks/stripe")
                .contentType(MediaType.APPLICATION_JSON)
                .header("Stripe-Signature", SIGNATURE));

        // 確認：400 で、通知を受け取る処理に渡していない
        result.andExpect(status().isBadRequest());
        verify(handler, never()).handle(any(), any());
    }

    // ============================== 準備の補助 ==============================

    /**
     * 署名付きの通知を受ける。
     *
     * @param signature 署名のヘッダーの値
     * @return 応答
     * @throws Exception 呼び出しに失敗したとき
     */
    private ResultActions receive(String signature) throws Exception {
        return mockMvc.perform(post("/api/webhooks/stripe")
                .contentType(MediaType.APPLICATION_JSON)
                .header("Stripe-Signature", signature)
                .content(PAYLOAD));
    }
}
