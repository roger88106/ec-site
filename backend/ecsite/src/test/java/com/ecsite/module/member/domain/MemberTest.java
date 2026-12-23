package com.ecsite.module.member.domain;

import com.ecsite.common.model.id.MemberId;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 会員の単体テスト
 */
class MemberTest {

    // ============================== 定数 ==============================

    /**
     * 会員 ID
     */
    private static final MemberId ID = new MemberId(UUID.fromString("00000000-0000-0000-0000-000000000001"));

    /**
     * 登録日時
     */
    private static final Instant CREATED_AT = Instant.parse("2026-01-01T00:00:00Z");

    /**
     * 上限を 1 つ超える IdP のアカウントの ID
     */
    private static final String TOO_LONG_SUBJECT = "a".repeat(Member.IDP_SUBJECT_MAX_LENGTH + 1);

    // ============================== テスト ==============================

    @Test
    @DisplayName("DC-698-25 空の IdP のアカウントの ID は拒否される")
    void rejectsEmptySubject() {
        // 操作と確認：空の値で作ると拒否される
        assertThatThrownBy(() -> new Member(ID, "", CREATED_AT))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest(name = "「{0}」")
    @ValueSource(strings = {" ", "\t\n", "　"})
    @DisplayName("DC-698-25 空白だけの IdP のアカウントの ID は拒否される")
    void rejectsBlankSubject(String subject) {
        // 操作と確認：空白だけの値で作ると拒否される
        assertThatThrownBy(() -> new Member(ID, subject, CREATED_AT))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("DC-698-25 上限ちょうどの IdP のアカウントの ID は受け付ける")
    void acceptsSubjectOfMaxLength() {
        // 準備：上限ちょうどの値
        var subject = "a".repeat(Member.IDP_SUBJECT_MAX_LENGTH);

        // 操作：会員を作る
        var member = new Member(ID, subject, CREATED_AT);

        // 確認：渡した値を持つ
        assertThat(member.idpSubject()).isEqualTo(subject);
    }

    @Test
    @DisplayName("DC-698-25 IdP のアカウントの ID が上限を 1 つ超えると拒否される")
    void rejectsTooLongSubject() {
        // 操作と確認：上限を 1 つ超える値で作ると拒否される
        assertThatThrownBy(() -> new Member(ID, TOO_LONG_SUBJECT, CREATED_AT))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("DC-698-25 IdP のアカウントの ID の文字数は code point で数える")
    void countsSubjectLengthByCodePoint() {
        // 準備：サロゲートペアの文字だけの、上限ちょうどの値
        var subject = "𠮷".repeat(Member.IDP_SUBJECT_MAX_LENGTH);

        // 操作：会員を作る
        var member = new Member(ID, subject, CREATED_AT);

        // 確認：渡した値を持つ
        assertThat(member.idpSubject()).isEqualTo(subject);
    }

    @Test
    @DisplayName("DC-698-25 拒否の例外のメッセージに、IdP のアカウントの ID がない")
    void hidesSubjectInRejectionMessage() {
        // 操作と確認：拒否の例外のメッセージに、渡した値がない
        assertThatThrownBy(() -> new Member(ID, TOO_LONG_SUBJECT, CREATED_AT))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageNotContaining(TOO_LONG_SUBJECT);
    }
}
