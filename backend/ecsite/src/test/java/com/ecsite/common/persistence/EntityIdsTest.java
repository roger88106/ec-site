package com.ecsite.common.persistence;

import com.ecsite.common.model.id.ProductId;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class EntityIdsTest {

    @Test
    @DisplayName("識別子の一覧は、順序と重複を残して UUID の一覧になる")
    void keepsOrderAndDuplicates() {
        var first = UUID.fromString("00000000-0000-0000-0000-000000000002");
        var second = UUID.fromString("00000000-0000-0000-0000-000000000001");

        var uuids = EntityIds.toUuids(List.of(new ProductId(first), new ProductId(second), new ProductId(first)));

        assertThat(uuids).containsExactly(first, second, first);
    }

    @Test
    @DisplayName("空の一覧は、空の一覧になる")
    void returnsEmptyForEmpty() {
        assertThat(EntityIds.toUuids(List.<ProductId>of())).isEmpty();
    }
}
