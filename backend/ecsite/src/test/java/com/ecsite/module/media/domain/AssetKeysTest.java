package com.ecsite.module.media.domain;

import com.ecsite.common.model.id.UploadId;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * ファイルのキーの決まり（AssetKeys）の単体テスト
 *
 * <p>アップロードのキーに使える範囲の、文字と長さの境界を確認する。
 */
class AssetKeysTest {

    // ============================== 定数 ==============================

    /**
     * 範囲の長さの上限
     *
     * <p>本番の上限は正規表現 {@code AssetKeys.SCOPE} に直接書いてあり、定数がないので、ここに置く。
     */
    private static final int MAX_SCOPE_LENGTH = 64;

    /**
     * 受付 ID
     */
    private static final UploadId UPLOAD_ID = new UploadId(UUID.fromString("00000000-0000-0000-0000-000000000001"));

    // ============================== テスト ==============================

    @Test
    @DisplayName("範囲が上限ちょうどの 64 文字なら、{範囲}/{受付 ID} のキーを作れる")
    void acceptsScopeOfMaxLength() {
        // 準備：64 文字の範囲
        var scope = "a".repeat(MAX_SCOPE_LENGTH);

        // 操作と確認：範囲と受付 ID を / でつないだキーになる
        assertThat(AssetKeys.upload(scope, UPLOAD_ID)).isEqualTo(scope + "/" + UPLOAD_ID.value());
    }

    @Test
    @DisplayName("範囲が上限を 1 文字超える 65 文字なら、拒否する")
    void rejectsScopeOverMaxLength() {
        // 操作と確認：65 文字の範囲は拒否する
        assertThatThrownBy(() -> AssetKeys.upload("a".repeat(MAX_SCOPE_LENGTH + 1), UPLOAD_ID))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest(name = "「{0}」")
    @ValueSource(strings = {"ａｂｃ", "１２３", "scope／x", "scope/x", ""})
    @DisplayName("範囲が全角の英数字か区切りを含むとき、または空のとき、拒否する")
    void rejectsInvalidScope(String scope) {
        // 操作と確認：使えない文字や空の範囲は拒否する
        assertThatThrownBy(() -> AssetKeys.upload(scope, UPLOAD_ID))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
