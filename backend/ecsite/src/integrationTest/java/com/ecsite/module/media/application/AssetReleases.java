package com.ecsite.module.media.application;

import com.ecsite.common.model.id.AssetId;

/**
 * アセット解放のイベントを見分ける、統合テストの補助
 *
 * <p>イベントは {@link AssetReleased}。
 * イベントのクラスは package-private なので、同じパッケージのこのクラスを通して調べる。
 */
public final class AssetReleases {

    /**
     * インスタンスを作らない。
     */
    private AssetReleases() {
    }

    /**
     * 指定したアセットの、アセット解放のイベントか。
     *
     * @param event   受け取ったイベント
     * @param assetId アセット ID
     * @return アセット解放のイベントで、アセット ID が一致すれば true
     */
    public static boolean isFor(Object event, AssetId assetId) {
        return event instanceof AssetReleased released && released.assetId().equals(assetId);
    }
}
