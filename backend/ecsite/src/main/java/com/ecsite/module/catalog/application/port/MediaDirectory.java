package com.ecsite.module.catalog.application.port;

import com.ecsite.common.error.exception.BusinessException;
import com.ecsite.common.model.id.AssetId;
import com.ecsite.common.model.id.ProductId;
import com.ecsite.common.model.id.UploadId;
import com.ecsite.module.catalog.application.model.PreparedImage;
import com.ecsite.module.catalog.application.model.view.ImageUploadView;

import java.net.URI;
import java.util.Collection;
import java.util.Map;

/**
 * メディアの腐敗防止層の port
 *
 * <p>メディアモジュールの API を、商品カタログが必要とする形で包む。受付の範囲は商品 ID にする（別の商品の受付を用意できない）。
 */
public interface MediaDirectory {

    /**
     * 商品の画像のアップロードを受け付ける。
     *
     * @param productId     商品 ID
     * @param contentType   ファイルの形式（申告）
     * @param contentLength ファイルの大きさ（申告）
     * @return 受付
     * @throws BusinessException 形式が対象外（{@code UNSUPPORTED_IMAGE_FORMAT}）
     * @throws BusinessException 大きさが範囲の外（{@code IMAGE_TOO_LARGE}）
     */
    ImageUploadView requestImageUpload(ProductId productId, String contentType, long contentLength);

    /**
     * 受け付けた画像を用意する。
     *
     * <p>中身を確認し、変換して配信の置き場所へ置く。アセットは記録しない。
     * 登録も破棄もしないまま残った画像は、保存期間を過ぎたらメディアが削除する。
     *
     * @param productId 商品 ID
     * @param uploadId  受付 ID
     * @return 用意した画像
     * @throws BusinessException 受付がない（別の商品の受付を含む。{@code IMAGE_UPLOAD_NOT_FOUND}）
     * @throws BusinessException 大きさが範囲の外（{@code IMAGE_TOO_LARGE}）
     * @throws BusinessException 中身が対象の画像でない（{@code INVALID_IMAGE_FILE}）
     * @throws BusinessException 変換できない（{@code IMAGE_CONVERSION_FAILED}）
     */
    PreparedImage prepareImage(ProductId productId, UploadId uploadId);

    /**
     * 用意した画像をアセットとして記録する。
     *
     * <p>同じ受付 ID の用意は同じアセットを返すので、同じ画像の登録を繰り返してもよい。
     * 呼んだ側のトランザクションに加わる。用意から時間がたち、メディアが削除した後の画像は登録できず、例外になる
     * （呼んだ側の保存も取り消される）。
     *
     * @param prepared 用意した画像
     */
    void registerImage(PreparedImage prepared);

    /**
     * 用意した画像を破棄する。
     *
     * <p>登録済みなら、何も削除しない。仮のアセットを削除できたときだけ、配信のファイルを削除する。
     * 失敗しても例外を投げない（残ったファイルは、保存期間を過ぎたらメディアが削除する）。
     *
     * @param prepared 用意した画像
     */
    void discardImage(PreparedImage prepared);

    /**
     * アセットを手放す。
     *
     * <p>配信のファイルは、コミットの後に消える。
     *
     * @param assetIds アセット ID
     */
    void release(Collection<AssetId> assetIds);

    /**
     * アセットの配信の URL をまとめて返す。
     *
     * @param assetIds アセット ID
     * @return アセット ID → 配信の URL
     */
    Map<AssetId, URI> urls(Collection<AssetId> assetIds);
}
