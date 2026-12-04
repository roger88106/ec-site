package com.ecsite.config.security;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 認証の設定の単体テスト
 *
 * <p>店舗 API と管理 API の token の検証のうち、subject（IdP のアカウントの ID）の判定を確認する。
 * 空の文字列と空白だけの場合は、店舗 API と管理 API の統合テストでも確認する。ここでは判定式の境界値（null・空の文字列・空白だけ・値あり）を確認する。
 */
class SecurityConfigTest {

    // ============================== テスト ==============================

    /**
     * 会員や運営者を特定できない subject を返す。
     *
     * @return テストの入力（ケース名と、subject）
     */
    static Stream<Arguments> missingSubjects() {
        return Stream.of(
                Arguments.of("subject がない", null),
                Arguments.of("空の文字列", ""),
                Arguments.of("空白だけ", "  "));
    }

    @ParameterizedTest(name = "「{0}」")
    @MethodSource("missingSubjects")
    @DisplayName("AC-649-1、AC-649-2 会員や運営者を特定できない subject は、店舗 API と管理 API の token の検証を通らない")
    void rejectsMissingSubject(String name, @Nullable String subject) {
        // 操作と確認：subject があると判定しない
        assertThat(SecurityConfig.hasSubject(subject)).isFalse();
    }

    @Test
    @DisplayName("AC-649-1、AC-649-2 値のある subject は、店舗 API と管理 API の token の検証を通る")
    void acceptsSubject() {
        // 操作と確認：IdP のアカウントの ID の形の subject は、subject があると判定する
        assertThat(SecurityConfig.hasSubject("00000000-0000-0000-0000-0000000c0001")).isTrue();
    }
}
