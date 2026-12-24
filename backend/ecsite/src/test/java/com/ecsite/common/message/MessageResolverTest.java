package com.ecsite.common.message;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.context.support.StaticMessageSource;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * メッセージの組み立ての単体テスト
 */
class MessageResolverTest {

    // ============================== テスト ==============================

    @Test
    @DisplayName("差し込む値のない位置は、そのまま残る")
    void keepsPlaceholderWithoutValue() {
        // 準備：{a} と {b} がある雛形に、a の値だけを渡す
        var resolver = resolver("code.x", "A={a}, B={b}");

        // 操作と確認：b の位置は {b} のまま
        assertThat(resolver.getMessage("code.x", Map.of("a", "1"))).isEqualTo("A=1, B={b}");
    }

    @Test
    @DisplayName("差し込む値が null の位置は、空文字になる")
    void nullValueBecomesEmpty() {
        // 準備：a の値が null
        var resolver = resolver("code.x", "A=[{a}]");
        Map<String, Object> params = new HashMap<>();
        params.put("a", null);

        // 操作と確認：空文字が入る
        assertThat(resolver.getMessage("code.x", params)).isEqualTo("A=[]");
    }

    @Test
    @DisplayName("Short の値は、3 桁ごとにカンマで区切る")
    void shortIsGroupedByThousands() {
        // 準備：Short の値
        var resolver = resolver("code.x", "N={n}");

        // 操作と確認：1,234
        assertThat(resolver.getMessage("code.x", Map.of("n", (short) 1234))).isEqualTo("N=1,234");
    }

    @Test
    @DisplayName("未設定のコードは、コードをそのまま返す")
    void unknownCodeReturnsCode() {
        // 準備：メッセージが何もないメッセージソース
        var resolver = new MessageResolver(new StaticMessageSource());

        // 操作と確認：値があってもなくても、コードがそのまま返る
        assertThat(resolver.getMessage("no.such.code", Map.of("a", "1"))).isEqualTo("no.such.code");
        assertThat(resolver.getMessage("no.such.code", Map.of())).isEqualTo("no.such.code");
    }

    // ============================== 準備の補助 ==============================

    /**
     * 1 件のメッセージを持つ {@link MessageResolver} を作る。
     *
     * @param code     コード
     * @param template 雛形
     * @return メッセージの解決
     */
    private static MessageResolver resolver(String code, String template) {
        var messageSource = new StaticMessageSource();
        messageSource.addMessage(code, LocaleContextHolder.getLocale(), template);
        return new MessageResolver(messageSource);
    }
}
