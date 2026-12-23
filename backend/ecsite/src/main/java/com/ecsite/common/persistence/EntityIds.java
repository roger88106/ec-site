package com.ecsite.common.persistence;

import com.ecsite.common.model.base.EntityId;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * 識別子の型の変換
 *
 * <p>識別子の型を、DB の列の型（UUID）にする。
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class EntityIds {

    /**
     * 識別子の一覧を UUID の一覧にする。
     *
     * <p>順序と重複は残る。
     *
     * @param ids 識別子の一覧
     * @return UUID の一覧
     */
    public static List<UUID> toUuids(Collection<? extends EntityId> ids) {
        return ids.stream().map(EntityId::value).toList();
    }
}
