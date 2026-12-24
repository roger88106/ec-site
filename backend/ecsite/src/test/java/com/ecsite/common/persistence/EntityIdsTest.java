package com.ecsite.common.persistence;

import com.ecsite.common.model.id.ProductId;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 識別子の型の変換の単体テスト
 */
class EntityIdsTest {

    // ============================== テスト ==============================

    @Test
    @DisplayName("識別子の一覧は、順序と重複を残して UUID の一覧になる")
    void keepsOrderAndDuplicates() {
        // 準備：順に並んでいない、重複のある識別子
        var first = UUID.fromString("00000000-0000-0000-0000-000000000002");
        var second = UUID.fromString("00000000-0000-0000-0000-000000000001");

        // 操作：UUID の一覧にする
        var uuids = EntityIds.toUuids(List.of(new ProductId(first), new ProductId(second), new ProductId(first)));

        // 確認：順序と重複が残る
        assertThat(uuids).containsExactly(first, second, first);
    }

    @Test
    @DisplayName("空の一覧は、空の一覧になる")
    void returnsEmptyForEmpty() {
        // 操作と確認：空の一覧になる
        assertThat(EntityIds.toUuids(List.<ProductId>of())).isEmpty();
    }
}
