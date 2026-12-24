package com.ecsite.module.media.infrastructure.persistence;

import com.ecsite.common.model.id.AssetId;
import com.ecsite.jooq.media.tables.records.PendingAssetRecord;
import com.ecsite.module.media.application.port.PendingAssetRepository;
import com.ecsite.module.media.domain.PendingAsset;
import lombok.RequiredArgsConstructor;
import org.jooq.DSLContext;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static com.ecsite.jooq.media.Tables.PENDING_ASSET;
import static org.jooq.impl.DSL.name;
import static org.jooq.impl.DSL.select;

/**
 * jOOQ の仮のアセットのリポジトリ
 */
@Repository
@RequiredArgsConstructor
class JooqPendingAssetRepository implements PendingAssetRepository {

    /**
     * jOOQ DSL Context
     */
    private final DSLContext dsl;

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean insert(PendingAsset pendingAsset) {
        return dsl.insertInto(PENDING_ASSET)
                .set(PENDING_ASSET.ID, pendingAsset.id().value())
                .set(PENDING_ASSET.STORAGE_KEY, pendingAsset.storageKey())
                .set(PENDING_ASSET.PREPARED_AT, pendingAsset.preparedAt())
                // ID の重複だけを無視する ※配信のキーの重複は、別のアセットとの衝突なので無視せず、一意の制約の違反にする
                .onConflict(PENDING_ASSET.ID)
                .doNothing()
                .execute() > 0;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Optional<PendingAsset> findById(AssetId id) {
        return dsl.selectFrom(PENDING_ASSET)
                .where(PENDING_ASSET.ID.eq(id.value()))
                .fetchOptional(JooqPendingAssetRepository::toPendingAsset);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean updatePreparedAt(AssetId id, Instant preparedAt) {
        return dsl.update(PENDING_ASSET)
                .set(PENDING_ASSET.PREPARED_AT, preparedAt)
                .where(PENDING_ASSET.ID.eq(id.value()))
                .execute() > 0;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean deleteById(AssetId id) {
        return dsl.deleteFrom(PENDING_ASSET).where(PENDING_ASSET.ID.eq(id.value())).execute() > 0;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<PendingAsset> deleteExpiredBefore(Instant preparedBefore, int limit) {
        // 選ぶのと削除するのを 1 文にし、他のトランザクションがロックしている行はスキップする（次の回で削除する）
        // ※選ぶ行は MATERIALIZED の CTE で 1 回だけ確定させる。IN の副問い合わせに直接書くと、実行計画によっては
        //   外側の行ごとに再評価され、前の評価で削除した行をスキップして次の行を選ぶので、件数の上限より多く削除しうる
        var targets = name("targets").fields("id").asMaterialized(select(PENDING_ASSET.ID)
                .from(PENDING_ASSET)
                .where(PENDING_ASSET.PREPARED_AT.lt(preparedBefore))
                .orderBy(PENDING_ASSET.PREPARED_AT, PENDING_ASSET.ID)
                .limit(limit)
                .forUpdate()
                .skipLocked());
        return dsl.with(targets)
                .delete(PENDING_ASSET)
                .where(PENDING_ASSET.ID.in(select(targets.field("id", UUID.class)).from(targets)))
                .returning()
                .fetch(JooqPendingAssetRepository::toPendingAsset);
    }

// ============================== プライベートメソッド ==============================

    /**
     * 仮のアセットのレコードを、仮のアセットに変換する。
     */
    private static PendingAsset toPendingAsset(PendingAssetRecord record) {
        return new PendingAsset(new AssetId(record.getId()), record.getStorageKey(), record.getPreparedAt());
    }
}
