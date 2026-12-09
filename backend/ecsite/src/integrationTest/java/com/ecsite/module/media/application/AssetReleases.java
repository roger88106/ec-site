package com.ecsite.module.media.application;

import com.ecsite.common.model.id.AssetId;

/**
 * アセットを手放したイベントを見分ける、統合テストの補助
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
     * 指定したアセットを手放した、イベントか。
     *
     * @param event   受け取ったイベント
     * @param assetId アセット ID
     * @return アセットを手放したイベントで、アセット ID が一致すれば true
     */
    public static boolean isFor(Object event, AssetId assetId) {
        return event instanceof AssetReleased released && released.assetId().equals(assetId);
    }
}
