package com.ecsite.module.media.api;

import com.ecsite.common.error.exception.BusinessException;
import com.ecsite.common.model.id.AssetId;
import com.ecsite.common.model.id.UploadId;
import com.ecsite.module.media.api.model.ImageUpload;
import com.ecsite.module.media.api.model.PreparedImage;
import com.ecsite.module.media.application.MediaService;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.util.Collection;
import java.util.Map;

/**
 * メディアの API
 *
 * <p>アセットはアセット ID だけで示す。配信のキーや URL の形は、このモジュールの外に出さない。
 */
@Component
@RequiredArgsConstructor
public class MediaApi {

    /**
     * メディアのサービス
     */
    private final MediaService mediaService;

    /**
     * 画像のアップロードを受け付ける。
     *
     * <p>形式と大きさを確認し、アップロードのバケットへの署名付き URL を返す。
     *
     * <p>受付は DB に記録しない。枚数の上限は確認しない。
     *
     * @param scope         範囲（持ち主。例：商品 ID）。英数字とハイフンだけ
     * @param contentType   ファイルの形式（申告）
     * @param contentLength ファイルの大きさ（申告。バイト）
     * @return 受付
     * @throws BusinessException 形式が対象外（{@code UNSUPPORTED_IMAGE_FORMAT}）
     * @throws BusinessException 大きさが範囲の外（{@code IMAGE_TOO_LARGE}）
     */
    public ImageUpload requestImageUpload(@NonNull String scope, @NonNull String contentType, long contentLength) {
        var view = mediaService.requestImageUpload(scope, contentType, contentLength);
        return new ImageUpload(view.uploadId(), view.uploadUrl(), view.headers(), view.expiresAt());
    }

    /**
     * 受け付けた画像を用意する。
     *
     * <p>アップロードしたファイルの大きさと、先頭のバイトで判定した形式を確認（申告は信用しない）、WebP に変換して配信のバケットへ置く。
     * 配信のバケットに書く前に、仮のアセットを記録する（アセットは記録しない）。トランザクションの外で呼ぶ（トランザクションの中から呼ぶと例外）。
     *
     * <p>同じ受付 ID で何度用意しても、同じアセット ID を返す（用意を繰り返しても、仮のアセットは増えない）。
     * 登録済みのアセットは書き換えず、仮のアセットも記録しない。
     * ただし、同じ受付 ID の用意が同時に 2 つ行われると、片方の呼び出し元が登録した後に、もう片方が同じ元の画像から作ったファイルで、
     * 登録済みの配信のファイルを上書きすることがある（配信されるファイルの中身は変わらない）。
     * 仮のアセットを読んだ後に片付けのジョブが削除し、時刻を更新できないときは、新しい配信のキーで記録する。
     *
     * <p>仮のアセットは、{@link #registerImage} で登録するか、{@link #discardImage} で削除するまで残る。
     * どちらもされずに保存期間を過ぎたら、片付けのジョブが配信のファイルと共に削除する。
     *
     * @param scope    受付のときの範囲。範囲の違う受付は見つからない
     * @param uploadId 受付 ID
     * @return 用意した画像
     * @throws BusinessException 受付がない（範囲の違うものを含む。{@code IMAGE_UPLOAD_NOT_FOUND}）
     * @throws BusinessException 大きさが範囲の外（{@code IMAGE_TOO_LARGE}）
     * @throws BusinessException 中身が対象の画像でない（{@code INVALID_IMAGE_FILE}）
     * @throws BusinessException 変換できない（{@code IMAGE_CONVERSION_FAILED}）
     */
    public PreparedImage prepareImage(@NonNull String scope, @NonNull UploadId uploadId) {
        return new PreparedImage(mediaService.prepareImage(scope, uploadId));
    }

    /**
     * 用意した画像をアセットとして記録する。
     *
     * <p>仮のアセットを削除して、アセットを記録する。呼んだ側の保存が失敗すると、アセットの記録も仮のアセットの削除も取り消される
     * （配信のファイルと仮のアセットが残る）。仮のアセットもアセットもない（片付けのジョブが削除した後など）ときは例外になり、呼んだ側の保存も取り消される。
     * 登録済みのアセットを再び登録したときは、状態を変えずに成功を返す。
     *
     * <p>呼んだ側のトランザクションに加わる（トランザクションの外から呼ぶと例外）。
     *
     * @param prepared 用意した画像
     */
    public void registerImage(@NonNull PreparedImage prepared) {
        mediaService.registerImage(prepared.assetId());
    }

    /**
     * 用意した画像を破棄する。
     *
     * <p>登録済みでなければ、仮のアセットを削除し、削除できたときだけ配信のファイルを削除する。
     * 登録済みのアセットは、配信のファイルもアセットも削除しない。
     * ファイルを削除できなければ、仮のアセットを再び記録する（保存期間を過ぎたら、片付けのジョブが削除する）。
     *
     * <p>失敗しても例外を投げない（警告のログに配信のキーを出力する）。
     * トランザクションの外で呼ぶ（トランザクションの中から呼ぶと例外）。
     *
     * @param prepared 用意した画像
     */
    public void discardImage(@NonNull PreparedImage prepared) {
        mediaService.discardImage(prepared.assetId());
    }

    /**
     * アセットを手放す。
     *
     * <p>記録を消し、配信のファイルはコミットの後に消す。
     *
     * <p>すでにないアセットは無視する（何度行っても同じ結果）。
     *
     * @param assetIds アセット ID
     */
    public void release(@NonNull Collection<AssetId> assetIds) {
        mediaService.release(assetIds);
    }

    /**
     * アセットの配信の URL をまとめて返す。
     *
     * @param assetIds アセット ID
     * @return アセット ID → 配信の URL。ないアセットは含まない
     */
    public Map<AssetId, URI> urls(@NonNull Collection<AssetId> assetIds) {
        return mediaService.urls(assetIds);
    }
}
