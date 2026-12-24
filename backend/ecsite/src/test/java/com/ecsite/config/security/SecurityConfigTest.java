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
 * <p>token の検証のうち、subject（IdP のアカウントの ID）の 2 つの判定を確認する。
 * <ul>
 *   <li>subject の有無（店舗 API と管理 API）：null・空の文字列・空白だけ・値ありの場合</li>
 *   <li>小文字の正規形式の UUID（管理 API だけ）：上の 4 つに加え、UUID でない値・桁の足りない形・大文字を含む UUID・前後に空白のある UUID・小文字の正規形式の場合</li>
 * </ul>
 * 空の文字列と空白だけの場合は、店舗 API と管理 API の統合テストでも確認する。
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
    @DisplayName("AC-649-1、AC-649-2 値のある subject は、subject があると判定する")
    void acceptsSubject() {
        // 操作と確認：IdP のアカウントの ID の形の subject は、subject があると判定する
        assertThat(SecurityConfig.hasSubject("00000000-0000-0000-0000-0000000c0001")).isTrue();
    }

    /**
     * 小文字の正規形式の UUID でない subject を返す。
     *
     * @return テストの入力（ケース名と、subject）
     */
    static Stream<Arguments> nonCanonicalUuids() {
        return Stream.of(
                Arguments.of("null", null),
                Arguments.of("空の文字列", ""),
                Arguments.of("空白だけ", "  "),
                Arguments.of("UUID でない値", "operator-1"),
                Arguments.of("桁の足りない形", "1-1-1-1-1"),
                Arguments.of("大文字を含む UUID", "0000000A-0000-0000-0000-000000000001"),
                Arguments.of("前後に空白のある UUID", " 00000000-0000-0000-0000-0000000c0001 "));
    }

    @ParameterizedTest(name = "「{0}」")
    @MethodSource("nonCanonicalUuids")
    @DisplayName("AC-667-1 小文字の正規形式の UUID でない subject は、UUID の形式の判定を通らない")
    void rejectsNonCanonicalUuid(String name, @Nullable String subject) {
        // 操作と確認：小文字の正規形式の UUID と判定しない
        assertThat(SecurityConfig.isCanonicalUuid(subject)).isFalse();
    }

    @Test
    @DisplayName("AC-667-1 小文字の正規形式の UUID は、UUID の形式の判定を通る")
    void acceptsCanonicalUuid() {
        // 操作と確認：小文字の正規形式の UUID と判定する
        assertThat(SecurityConfig.isCanonicalUuid("00000000-0000-0000-0000-0000000c0001")).isTrue();
    }
}
