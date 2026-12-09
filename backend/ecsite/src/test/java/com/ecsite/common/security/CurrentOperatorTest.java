package com.ecsite.common.security;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 運営者の取り出しの単体テスト（氏名の組み立て）
 */
class CurrentOperatorTest {

    /**
     * ログインの状態を削除する
     */
    @AfterEach
    void clearAuthentication() {
        SecurityContextHolder.clearContext();
    }

    // ============================== テスト ==============================

    @Test
    @DisplayName("姓だけのときは、姓だけが氏名になる")
    void nameIsFamilyNameOnly() {
        // 準備：姓だけの token
        authenticate("山田", null);

        // 操作と確認：氏名は姓だけ（区切りの空白がつかない）
        assertThat(new CurrentOperator().require().name()).isEqualTo("山田");
    }

    @Test
    @DisplayName("名が空白だけのときは、名を飛ばして姓だけが氏名になる")
    void blankGivenNameIsSkipped() {
        // 準備：名が空白だけの token
        authenticate("山田", "  ");

        // 操作と確認：氏名は姓だけ
        assertThat(new CurrentOperator().require().name()).isEqualTo("山田");
    }

    @Test
    @DisplayName("姓も名も空のときは、氏名は空文字になる")
    void nameIsEmptyWhenBothMissing() {
        // 準備：姓も名もない token
        authenticate(null, "");

        // 操作と確認：氏名は空文字
        assertThat(new CurrentOperator().require().name()).isEmpty();
    }

    // ============================== 準備の補助 ==============================

    /**
     * 姓と名を持つ token で認証した状態にする。
     *
     * @param familyName 姓（なければ null）
     * @param givenName  名（なければ null）
     */
    private static void authenticate(String familyName, String givenName) {
        var builder = Jwt.withTokenValue("token").header("alg", "none").subject(UUID.randomUUID().toString())
                .issuedAt(Instant.EPOCH).expiresAt(Instant.EPOCH.plusSeconds(60));
        if (familyName != null) {
            builder.claim("family_name", familyName);
        }
        if (givenName != null) {
            builder.claim("given_name", givenName);
        }
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(builder.build()));
    }
}
