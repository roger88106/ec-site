package com.ecsite.module.media.application;

import com.ecsite.common.error.exception.BusinessException;
import com.ecsite.common.id.IdGenerator;
import com.ecsite.common.model.id.AssetId;
import com.ecsite.common.model.id.UploadId;
import com.ecsite.module.media.application.model.ImageUploadView;
import com.ecsite.module.media.application.port.AssetRepository;
import com.ecsite.module.media.application.port.ImageConverter;
import com.ecsite.module.media.application.port.ObjectStorage;
import com.ecsite.module.media.application.port.PendingAssetRepository;
import com.ecsite.module.media.domain.Asset;
import com.ecsite.module.media.domain.AssetKeys;
import com.ecsite.module.media.domain.ImageFormat;
import com.ecsite.module.media.domain.MediaErrorCode;
import com.ecsite.module.media.domain.PendingAsset;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * メディアのサービス
 *
 * <p>アセットとして配信するのは、中身を確認して WebP に変換したファイルだけ。アップロードされたファイルはそのまま配信しない。
 *
 * <p>用意した画像は、登録か破棄までの間、仮のアセットとして記録する。登録も破棄もされずに残った仮のアセットは、
 * 保存期間を過ぎたら、片付けのジョブが配信のファイルと共に削除する。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MediaService {

    /**
     * アセットのリポジトリ
     */
    private final AssetRepository assetRepository;

    /**
     * 仮のアセットのリポジトリ
     */
    private final PendingAssetRepository pendingAssetRepository;

    /**
     * ファイルの置き場所
     */
    private final ObjectStorage storage;

    /**
     * 画像の変換
     */
    private final ImageConverter imageConverter;

    /**
     * イベントの発行
     */
    private final ApplicationEventPublisher eventPublisher;

    /**
     * 短いトランザクション
     *
     * <p>トランザクションの外で呼ぶ用意と破棄で、仮のアセットの記録と削除だけを確定させる。
     */
    private final TransactionTemplate transactionTemplate;

    /**
     * 時計
     */
    private final Clock clock;

    /**
     * 識別子の生成
     */
    private final IdGenerator idGenerator;

    /**
     * 画像のアップロードの受付を始める。
     *
     * <p>形式と大きさを確認し、アップロードのバケットへの署名付き URL を発行する。
     *
     * @param scope         受付の範囲（英数字とハイフン）
     * @param contentType   ファイルの形式
     * @param contentLength ファイルの大きさ（バイト）
     * @return 受付の情報
     * @throws BusinessException 形式が対象外（{@code UNSUPPORTED_IMAGE_FORMAT}）
     * @throws BusinessException 大きさが範囲の外（{@code IMAGE_TOO_LARGE}）
     */
    public ImageUploadView requestImageUpload(@NonNull String scope, @NonNull String contentType, long contentLength) {
        // 受付のキー作成
        var uploadId = new UploadId(idGenerator.generate());
        var uploadKey = AssetKeys.upload(scope, uploadId);

        // 形式と大きさの確認（申告の値）
        if (ImageFormat.ofContentType(contentType).isEmpty()) {
            throw BusinessException.of(MediaErrorCode.UNSUPPORTED_IMAGE_FORMAT, List.of(ImageFormat.displayNames()));
        }
        verifySize(contentLength);

        // 署名付き URL の発行
        // ※申告された形式のまま署名する（image/heic と image/heif のどちらでも、ブラウザーが付ける Content-Type と合う）
        var presigned = storage.presignUpload(uploadKey, contentType.toLowerCase(Locale.ROOT), contentLength);
        return new ImageUploadView(uploadId, presigned.url(), presigned.headers(), presigned.expiresAt());
    }

    /**
     * 受け付けた画像を用意する。
     *
     * <p>アセット ID は受付 ID と同じ値になるので、同じ受付 ID で何度用意しても、同じアセット ID を返す。
     * 大きさと、先頭のバイトで判定した形式を確認し、WebP に変換して配信のバケットへ置く。
     * 配信のバケットに書く前に、仮のアセットを短いトランザクションで記録する（変換と保存の間は DB の接続を持たない）。
     * 仮のアセットを記録できなければ、配信のバケットに書かない。
     *
     * <p>登録済みのアセットは書き換えない（仮のアセットの記録も、配信のバケットへの書き込みもせず、アセット ID を返す）。
     * 同じアセットの用意・登録・破棄は、アセット ID のロックで直列になる。
     *
     * <p>トランザクションの外で呼ぶ（トランザクションの中から呼ぶと例外）。
     *
     * @param scope    受付の範囲
     * @param uploadId 受付 ID
     * @return 画像のアセット ID（受付 ID と同じ値。登録済みでなければ、配信のバケットに置き、仮のアセットとして記録した）
     * @throws BusinessException 受付がない（{@code IMAGE_UPLOAD_NOT_FOUND}）
     * @throws BusinessException 大きさが範囲の外（{@code IMAGE_TOO_LARGE}）
     * @throws BusinessException 中身が対象の画像でない（{@code INVALID_IMAGE_FILE}）
     * @throws BusinessException 変換できない（{@code IMAGE_CONVERSION_FAILED}）
     */
    @Transactional(propagation = Propagation.NEVER)
    public AssetId prepareImage(@NonNull String scope, @NonNull UploadId uploadId) {
        // 受付の大きさの確認
        var uploadKey = AssetKeys.upload(scope, uploadId);
        var size = storage.findUploadSize(uploadKey)
                .orElseThrow(() -> BusinessException.of(MediaErrorCode.IMAGE_UPLOAD_NOT_FOUND));
        verifySize(size);

        // 形式の確認 ※判定できないものは変換に回さない
        if (ImageFormat.detect(storage.readUploadHead(uploadKey, ImageFormat.SIGNATURE_LENGTH)).isEmpty()) {
            throw BusinessException.of(MediaErrorCode.INVALID_IMAGE_FILE, List.of(ImageFormat.displayNames()));
        }

        // 登録済みなら、変換せずに返す ※ロックなしで読むので、確実な確認は下のロックの中で行う
        var assetId = new AssetId(uploadId.value());
        if (assetRepository.existsById(assetId)) {
            return assetId;
        }

        // WebP への変換 ※外部の呼び出しなので、ロックもトランザクションも持たない
        var webp = imageConverter.convertToWebp(uploadKey);

        // 仮のアセットの記録 ※書いた後にプロセスが停止しても、片付けのジョブがファイルを削除できるように、書く前に確定させる
        var storageKey = storageKey(assetId);
        var pending = new PendingAsset(assetId, storageKey, clock.instant());
        var alreadyRegistered = Boolean.TRUE.equals(transactionTemplate.execute(status -> {
            assetRepository.lockById(assetId);
            // 変換の間に登録されたときは、何も書かない
            if (assetRepository.existsById(assetId)) {
                return true;
            }
            // 同じ受付 ID の仮のアセットが既にあっても、重複を無視して成功にする
            pendingAssetRepository.insert(pending);
            return false;
        }));
        if (alreadyRegistered) {
            return assetId;
        }

        // 配信のバケットへの保存 ※同じキーへの上書きなので、2 回目以降も同じ結果になる
        storage.putPublished(storageKey, webp, ImageFormat.WEBP.contentType());
        return assetId;
    }

    /**
     * 用意した画像をアセットとして記録する。
     *
     * <p>仮のアセットを削除してから、アセットを記録する。呼んだ側の保存が取り消されると、仮のアセットは残る。
     * 登録済みのアセットを再び登録したときは、何も変えずに成功とする。
     *
     * <p>最初にアセット ID のロックを取り、同じアセットの用意と直列にする。ロックは、呼んだ側のトランザクションの終わりまで持つ。
     *
     * <p>呼んだ側のトランザクションに加わる（トランザクションの外から呼ぶと例外）。
     *
     * @param assetId 用意した画像のアセット ID
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void registerImage(@NonNull AssetId assetId) {
        // アセット ID のロック ※同じアセットの用意が、登録の後に仮のアセットを書き直さないようにする
        assetRepository.lockById(assetId);

        // 仮のアセットの削除 ※片付けのジョブがファイルを削除した後の画像を、アセットとして記録しない
        if (pendingAssetRepository.deleteById(assetId)) {
            // アセットの記録
            assetRepository.insert(new Asset(assetId, ImageFormat.WEBP, storageKey(assetId), clock.instant()));
            return;
        }

        // 仮のアセットがなく、アセットもないときだけ失敗にする（アセットがあれば、登録済みなので何も変えない）
        if (!assetRepository.existsById(assetId)) {
            throw new IllegalStateException("用意した画像の仮のアセットがない：assetId=" + assetId.value());
        }
    }

    /**
     * 用意した画像を破棄する。
     *
     * <p>最初に短いトランザクションで、アセット ID のロックを取り、登録済みでなければ仮のアセットを削除する。
     * 登録済みのとき、仮のアセットがないとき、他の破棄が先に削除したときは、配信のファイルを削除せずに終わる。
     * 仮のアセットを削除できたときだけ、トランザクションの外で配信のファイルを削除する。ロックはファイルの削除の間は持たない。
     *
     * <p>ファイルを削除できなければ、削除した仮のアセットを同じ内容（用意した時刻も元のまま）で記録し直す
     * （保存期間を過ぎたら、片付けのジョブがファイルと共に削除する）。
     *
     * <p>どこで失敗しても例外を投げず、警告のログに配信のバケットのキーを出す。
     * トランザクションの外で呼ぶ（トランザクションの中から呼ぶと例外）。
     *
     * @param assetId 用意した画像のアセット ID
     */
    @Transactional(propagation = Propagation.NEVER)
    public void discardImage(@NonNull AssetId assetId) {
        var storageKey = storageKey(assetId);

        // 仮のアセットの削除 ※呼んだ側の元の失敗を隠さないため、失敗しても例外を投げない
        Optional<PendingAsset> deleted;
        try {
            deleted = transactionTemplate.execute(status -> deletePendingAssetUnlessRegistered(assetId));
        } catch (RuntimeException e) {
            log.warn("用意した画像の仮のアセットを削除できない：storageKey={}", storageKey, e);
            return;
        }
        // 削除できなかったときは、ファイルを削除しない ※他の呼び出しが登録した、または他の破棄が削除したファイルを残すため
        if (deleted == null || deleted.isEmpty()) {
            return;
        }

        // 配信のファイルの削除 ※外部の呼び出しなので、ロックもトランザクションも持たない
        try {
            storage.deletePublished(storageKey);
        } catch (RuntimeException e) {
            log.warn("用意した画像の配信のファイルを消せない：storageKey={}", storageKey, e);
            restorePendingAsset(deleted.get());
        }
    }

    /**
     * アセットを手放す。
     *
     * <p>記録を消し、配信のファイルはコミットの後に消す。すでにないアセットは無視する。
     *
     * <p>実際に削除したアセットの分だけ、アセット解放のイベントを発行する。
     * 記録の削除と同じトランザクションで、イベントを記録する。配信のファイルはコミットの後に削除され、
     * トランザクションが取り消されたときは残る。
     *
     * @param assetIds アセット ID
     */
    @Transactional
    public void release(@NonNull Collection<AssetId> assetIds) {
        if (assetIds.isEmpty()) {
            return;
        }
        // アセットの記録の削除 ※先に読まず、実際に削除した行の分だけ発行する（同時に解放しても、イベントは重複しない）
        var assets = assetRepository.deleteAllById(assetIds);

        // アセット解放の発行 ※配信のファイルはコミットの後に消す
        var now = clock.instant();
        assets.forEach(asset -> eventPublisher.publishEvent(AssetReleased.of(now, asset)));
    }

    /**
     * 用意した時刻が指定した時刻より前の仮のアセットを、件数の上限まで削除する。
     *
     * <p>削除した仮のアセットごとに、記録の削除と同じトランザクションでアセット解放のイベントを記録する。
     * 配信のファイルはコミットの後に削除され、トランザクションが取り消されたときは残る。
     *
     * @param preparedBefore この時刻より前に用意したものを削除する
     * @param limit          削除する件数の上限
     * @return 削除した件数
     */
    @Transactional
    public int deleteExpiredPendingAssets(@NonNull Instant preparedBefore, int limit) {
        // 仮のアセットの記録の削除
        var deleted = pendingAssetRepository.deleteExpiredBefore(preparedBefore, limit);

        // アセット解放の発行 ※配信のファイルはコミットの後に削除する
        var now = clock.instant();
        deleted.forEach(pending -> eventPublisher.publishEvent(AssetReleased.of(now, pending)));
        return deleted.size();
    }

    /**
     * アセットの配信の URL をまとめて返す。
     *
     * <p>URL は配信の基準 URL とキーから組み立てる（ストレージへの問い合わせはしない）。
     *
     * @param assetIds アセット ID
     * @return アセット ID → 配信の URL。ないアセットは含まない
     */
    @Transactional(readOnly = true)
    public Map<AssetId, URI> urls(@NonNull Collection<AssetId> assetIds) {
        if (assetIds.isEmpty()) {
            return Map.of();
        }
        return assetRepository.findAllById(assetIds).stream()
                .collect(Collectors.toUnmodifiableMap(Asset::id, asset -> storage.publicUrl(asset.storageKey())));
    }

    /**
     * 手放したアセットの配信のファイルを消す。
     *
     * <p>ファイルがなくても成功とする（何度行っても同じ結果）。
     *
     * <p>イベントは重ねて届くことがある（失敗したイベントを再発行するため）。
     *
     * @param event アセット解放
     */
    void deleteReleasedFile(AssetReleased event) {
        storage.deletePublished(event.storageKey());
    }

// ============================== プライベートメソッド ==============================

    /**
     * アセット ID のロックを取り、登録済みでなければ仮のアセットを削除して返す。
     *
     * <p>登録済みのとき、仮のアセットがないとき、他が先に削除したときは空を返す。
     */
    private Optional<PendingAsset> deletePendingAssetUnlessRegistered(AssetId assetId) {
        // アセット ID のロック ※同じ受付 ID の用意・登録と直列にする
        assetRepository.lockById(assetId);

        // 登録済みなら削除しない ※アセット ID を同じ受付 ID の呼び出しと共有するので、登録済みの画像のファイルを削除しないため
        if (assetRepository.existsById(assetId)) {
            return Optional.empty();
        }

        // 削除する仮のアセットの取得 ※ファイルの削除に失敗したときに、同じ内容で記録し直すため
        var pending = pendingAssetRepository.findById(assetId);
        if (pending.isEmpty()) {
            return Optional.empty();
        }
        return pendingAssetRepository.deleteById(assetId) ? pending : Optional.empty();
    }

    /**
     * 削除した仮のアセットを、同じ内容で記録し直す。失敗しても例外を投げない。
     */
    private void restorePendingAsset(PendingAsset pending) {
        // 重複を無視して記録する ※他の呼び出しが同じ受付 ID で記録し直していても、成功にする
        try {
            transactionTemplate.executeWithoutResult(status -> pendingAssetRepository.insert(pending));
        } catch (RuntimeException e) {
            log.warn("用意した画像の仮のアセットを記録し直せない：storageKey={}", pending.storageKey(), e);
        }
    }

    /**
     * 用意した画像の、配信のバケットでのキーを返す。
     *
     * <p>アセット ID と WebP で決まる。
     */
    private static String storageKey(AssetId assetId) {
        return AssetKeys.published(assetId, ImageFormat.WEBP);
    }

    /**
     * 大きさが 1 バイト以上、上限（{@value ImageFormat#MAX_BYTES} バイト）以下であることを確認する。
     */
    private static void verifySize(long size) {
        if (size <= 0 || size > ImageFormat.MAX_BYTES) {
            throw BusinessException.of(MediaErrorCode.IMAGE_TOO_LARGE, List.of(ImageFormat.MAX_BYTES / (1024 * 1024)));
        }
    }
}
