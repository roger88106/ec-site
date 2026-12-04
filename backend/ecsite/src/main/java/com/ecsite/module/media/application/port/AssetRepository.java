package com.ecsite.module.media.application.port;

import com.ecsite.common.model.id.AssetId;
import com.ecsite.module.media.domain.Asset;

import java.util.Collection;
import java.util.List;

/**
 * アセットのリポジトリ
 */
public interface AssetRepository {

    /**
     * アセットを記録する。
     *
     * @param asset アセット
     */
    void insert(Asset asset);

    /**
     * アセットがあるか。
     *
     * @param id アセット ID
     * @return あれば true
     */
    boolean existsById(AssetId id);

    /**
     * アセット ID のロックを、トランザクションの終わりまで取る。
     *
     * <p>同じアセット ID のロックを別のトランザクションが持っていれば、そのトランザクションの終わりまで待つ。
     * 取った後は、同じアセット ID のロックを取る他のトランザクションが、このトランザクションの終わりまで待たされる。
     *
     * @param id アセット ID
     */
    void lockById(AssetId id);

    /**
     * アセットをまとめて取得する。
     *
     * @param ids アセット ID
     * @return アセット。ないものは含まない
     */
    List<Asset> findAllById(Collection<AssetId> ids);

    /**
     * アセットの記録をまとめて消す。
     *
     * <p>ないものは無視する。同時に同じアセットを削除したときは、実際に削除した呼び出しの戻り値にだけ、そのアセットが含まれる。
     *
     * @param ids アセット ID
     * @return 実際に削除したアセット。ないものは含まない
     */
    List<Asset> deleteAllById(Collection<AssetId> ids);
}
