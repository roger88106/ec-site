package com.ecsite.module.media.infrastructure.persistence;

import com.ecsite.common.model.id.AssetId;
import com.ecsite.common.persistence.AdvisoryLockSpace;
import com.ecsite.module.media.application.port.AssetRepository;
import com.ecsite.module.media.domain.Asset;
import com.ecsite.module.media.domain.ImageFormat;
import com.ecsite.support.async.AsyncEvents;
import com.ecsite.support.async.LockWaits;
import com.ecsite.support.config.IntegrationTest;
import org.jooq.DSLContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * jOOQ のアセットのリポジトリの統合テスト
 *
 * <p>ロックを確認するテスト以外は、テストごとにロールバックする。
 */
@IntegrationTest
@Transactional
class JooqAssetRepositoryTest {

    // ============================== 定数 ==============================

    /**
     * アセットの作成日時
     *
     * <p>日本時間の 2026-10-08 00:30。
     */
    private static final Instant CREATED_AT = Instant.parse("2026-10-07T15:30:00Z");

    // ============================== Bean ==============================

    @Autowired
    AssetRepository repository;

    @Autowired
    DSLContext dsl;

    @Autowired
    TransactionTemplate transactionTemplate;

    // ============================== テスト ==============================

    @Nested
    @DisplayName("記録")
    class Insert {

        @Test
        @DisplayName("アセットを記録すると、形式・保存先のキー・作成日時を含めて ID から取得できる")
        void insertsAndFindsAsset() {
            // 準備：PNG のアセット
            var asset = asset(ImageFormat.PNG);

            // 操作：記録する
            repository.insert(asset);

            // 確認：全ての項目が同じアセットを取得できる
            assertThat(repository.findAllById(List.of(asset.id()))).usingRecursiveFieldByFieldElementComparator().containsExactly(asset);
        }

        @Test
        @DisplayName("同じ保存先のキーのアセットは記録できない")
        void rejectsDuplicateStorageKey() {
            // 準備：記録したアセット
            var first = asset(ImageFormat.PNG);
            repository.insert(first);

            // 操作と確認：ID が違っても、保存先のキーが同じなら一意の制約で拒否される
            assertThatThrownBy(() -> repository.insert(new Asset(new AssetId(UUID.randomUUID()), ImageFormat.PNG, first.storageKey(), CREATED_AT)))
                    .isInstanceOf(DuplicateKeyException.class);
        }
    }

    @Nested
    @DisplayName("有無の確認")
    class Exists {

        @Test
        @DisplayName("記録したアセットは true、記録のないアセット ID は false を返す")
        void checksExistence() {
            // 準備：記録したアセット
            var asset = asset(ImageFormat.PNG);
            repository.insert(asset);

            // 操作と確認：記録した ID は true、記録のない ID は false
            assertThat(repository.existsById(asset.id())).isTrue();
            assertThat(repository.existsById(new AssetId(UUID.randomUUID()))).isFalse();
        }
    }

    @Nested
    @DisplayName("アセット ID のロック")
    class Lock {

        @Test
        @Transactional(propagation = Propagation.NOT_SUPPORTED)
        @DisplayName("同じアセット ID のロックを別のトランザクションが持っていると、そのトランザクションの終わりまで待つ")
        void waitsForTransactionHoldingSameId() throws Exception {
            // 準備：テストごとに別のアセット ID
            var id = new AssetId(UUID.randomUUID());
            var executor = Executors.newSingleThreadExecutor();
            try {
                var other = transactionTemplate.execute(status -> {
                    // 操作：ロックを持ったまま、別のトランザクションで同じアセット ID のロックを取る
                    repository.lockById(id);
                    var future = executor.submit(() -> transactionTemplate.executeWithoutResult(inner -> repository.lockById(id)));

                    // 確認（前提）：別のトランザクションが、ロックを待っている
                    LockWaits.awaitAdvisoryLockWaiter(dsl, AdvisoryLockSpace.MEDIA_ASSET, id.value());
                    assertThat(future).isNotDone();
                    return future;
                });

                // 確認：コミットの後に、待っていたロックが取れて終わる
                assertThat(other).isNotNull();
                other.get(AsyncEvents.TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
            } finally {
                executor.shutdownNow();
            }
        }

        @Test
        @Transactional(propagation = Propagation.NOT_SUPPORTED)
        @DisplayName("別のアセット ID のロックは、待たずに取れる")
        void doesNotWaitForOtherId() throws Exception {
            // 準備：テストごとに別のアセット ID
            var held = new AssetId(UUID.randomUUID());
            var other = new AssetId(UUID.randomUUID());
            var executor = Executors.newSingleThreadExecutor();
            try {
                transactionTemplate.executeWithoutResult(status -> {
                    // 操作：ロックを持ったまま、別のトランザクションで別のアセット ID のロックを取る
                    repository.lockById(held);
                    var future = executor.submit(() -> transactionTemplate.executeWithoutResult(inner -> repository.lockById(other)));

                    // 確認：待たずに終わる
                    try {
                        future.get(AsyncEvents.TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
                    } catch (Exception e) {
                        throw new IllegalStateException(e);
                    }
                });
            } finally {
                executor.shutdownNow();
            }
        }
    }

    @Nested
    @DisplayName("まとめての取得")
    class FindAll {

        @Test
        @DisplayName("指定した ID のアセットだけを取得し、ないアセットは含めない")
        void findsAssetsByIds() {
            // 準備：3 つのアセットを記録する
            var first = asset(ImageFormat.JPEG);
            var second = asset(ImageFormat.WEBP);
            var other = asset(ImageFormat.PNG);
            repository.insert(first);
            repository.insert(second);
            repository.insert(other);

            // 操作：2 つと、ない ID を指定して取得する
            var found = repository.findAllById(List.of(first.id(), second.id(), new AssetId(UUID.randomUUID())));

            // 確認：指定した 2 つだけ
            assertThat(found).usingRecursiveFieldByFieldElementComparator().containsExactlyInAnyOrder(first, second);
        }

        @Test
        @DisplayName("ID がなければ、空を返す")
        void returnsEmptyForNoIds() {
            // 操作と確認：空
            assertThat(repository.findAllById(List.of())).isEmpty();
        }
    }

    @Nested
    @DisplayName("まとめての削除")
    class DeleteAll {

        @Test
        @DisplayName("指定した ID のアセットの記録だけが消える")
        void deletesOnlySpecifiedAssets() {
            // 準備：3 つのアセットを記録する
            var first = asset(ImageFormat.JPEG);
            var second = asset(ImageFormat.PNG);
            var kept = asset(ImageFormat.WEBP);
            repository.insert(first);
            repository.insert(second);
            repository.insert(kept);

            // 操作：2 つを消す
            repository.deleteAllById(Set.of(first.id(), second.id()));

            // 確認：指定しなかった 1 つだけが残る
            assertThat(repository.findAllById(List.of(first.id(), second.id(), kept.id()))).usingRecursiveFieldByFieldElementComparator().containsExactly(kept);
        }

        @Test
        @DisplayName("ないアセットの ID を含めても、ある分だけを消す")
        void ignoresMissingIds() {
            // 準備：1 つのアセットを記録する
            var asset = asset(ImageFormat.PNG);
            repository.insert(asset);

            // 操作：記録した ID と、記録のない ID を指定して削除する
            repository.deleteAllById(Set.of(asset.id(), new AssetId(UUID.randomUUID())));

            // 確認：記録した分が消えている
            assertThat(repository.findAllById(List.of(asset.id()))).isEmpty();
        }

        @Test
        @DisplayName("DC-489-7 渡した ID のうち記録があったものだけを返し、2 回目は空を返す")
        void returnsOnlyDeletedAssets() {
            // 準備：1 つのアセットを記録する
            var asset = asset(ImageFormat.PNG);
            repository.insert(asset);
            var ids = Set.of(asset.id(), new AssetId(UUID.randomUUID()));

            // 操作：記録した ID と、記録のない ID を指定して 2 回削除する
            var first = repository.deleteAllById(ids);
            var second = repository.deleteAllById(ids);

            // 確認：1 回目は消した 1 つだけを返し、2 回目は空を返す
            assertThat(first).usingRecursiveFieldByFieldElementComparator().containsExactly(asset);
            assertThat(second).isEmpty();
        }

        @Test
        @DisplayName("ID がなければ、何も消さない")
        void deletesNothingForNoIds() {
            // 準備：1 つのアセットを記録する
            var kept = asset(ImageFormat.WEBP);
            repository.insert(kept);

            // 操作：空の ID で消す
            var deleted = repository.deleteAllById(List.of());

            // 確認：何も返さず、記録が残る
            assertThat(deleted).isEmpty();
            assertThat(repository.findAllById(List.of(kept.id()))).usingRecursiveFieldByFieldElementComparator().containsExactly(kept);
        }
    }

    // ============================== 準備の補助 ==============================

    /**
     * 指定した形式の画像のアセットを作る。
     *
     * <p>保存先のキーは、ID ごとに別にする。
     *
     * @param format 形式
     * @return アセット
     */
    private static Asset asset(ImageFormat format) {
        var id = new AssetId(UUID.randomUUID());
        return new Asset(id, format, "images/" + id.value() + ".img", CREATED_AT);
    }
}
