package com.ecsite.common.error;

import com.ecsite.common.message.I18nMessage;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * エラー詳細情報の単体テスト
 */
class ErrorDetailTest {

    // ============================== テスト ==============================

    @Test
    @DisplayName("値の数が名前の数と合わないときは、IllegalArgumentException になる")
    void rejectsMismatchedParamCount() {
        // 準備：差し込む値の名前が 2 つあるエラーコード
        var errorCode = ErrorCode.of("TEST", ErrorType.BUSINESS_RULE_ERROR, I18nMessage.of("test.code", List.of("a", "b")));

        // 操作と確認：値が 1 つだと IllegalArgumentException（多いときも同じ）
        assertThatThrownBy(() -> ErrorDetail.of(errorCode, List.of(1)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ErrorDetail.of(errorCode, List.of(1, 2, 3)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
