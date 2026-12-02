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
import org.jspecify.annotations.Nullable;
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
import java.util.concurrent.atomic.AtomicReference;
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
     * 配信のキーは、仮のアセットを新しく記録するときに乱数で作る（アセット ID からは作らない）。
     * 仮のアセットが既にあれば、そのキーに上書きし、用意した時刻を今の時刻に更新する。
     * 仮のアセットを読んだ後に片付けのジョブが削除し、時刻を更新できないときは、新しい配信のキーで記録する。
     * 配信のバケットに書く前に、仮のアセットを短いトランザクションで記録する（変換と保存の間は DB の接続を持たない）。
     * 仮のアセットを記録できなければ、配信のバケットに書かない。
     *
     * <p>登録済みのアセットは書き換えない（仮のアセットの記録も、配信のバケットへの書き込みもせず、アセット ID を返す）。
     * ただし、同じ受付 ID の用意が同時に 2 つ行われると、片方の呼び出し元が登録した後に、もう片方が同じ元の画像から作ったファイルで、
     * 登録済みの配信のファイルを上書きすることがある（配信されるファイルの中身は変わらない）。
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

        // WebP への変換 ※外部サービスの呼び出しなので、ロックもトランザクションも持たない
        var webp = imageConverter.convertToWebp(uploadKey);

        // 仮のアセットの記録 ※書いた後にプロセスが停止しても、片付けのジョブがファイルを削除できるように、書く前に確定させる
        var storageKey = transactionTemplate.execute(status -> recordPendingAsset(assetId));
        // 変換の間に登録されたときは、記録しない
        if (storageKey == null) {
            return assetId;
        }

        // 配信のバケットへ保存する ※仮のアセットが持つ配信のキーに上書きするので、2 回目以降も同じ結果になる
        storage.putPublished(storageKey, webp, ImageFormat.WEBP.contentType());
        return assetId;
    }

    /**
     * 用意した画像をアセットとして記録する。
     *
     * <p>仮のアセットを削除してから、仮のアセットの配信のキーでアセットを記録する。呼んだ側の保存が取り消されると、仮のアセットは残る。
     * 登録済みのアセットを再び登録したときは（仮のアセットが残っていても）、状態を変えずに成功を返す。
     *
     * <p>同じアセットの用意・破棄と直列になる。アセット ID のロックは、呼んだ側のトランザクションの終わりまで持つ。
     *
     * <p>呼んだ側のトランザクションに加わる（トランザクションの外から呼ぶと例外）。
     *
     * @param assetId 用意した画像のアセット ID
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void registerImage(@NonNull AssetId assetId) {
        // アセット ID のロック ※同じアセットの用意が、登録の後に仮のアセットを書き直さないようにする
        assetRepository.lockById(assetId);

        // 登録済みなら、状態を変えずに戻る ※仮のアセットが残っていても、アセットの配信のキーを変えない
        if (assetRepository.existsById(assetId)) {
            return;
        }

        // 仮のアセットの削除 ※片付けのジョブがファイルを削除した後の画像を、アセットとして記録しない
        var pending = removePendingAsset(assetId, new AtomicReference<>())
                .orElseThrow(() -> new IllegalStateException("用意した画像の仮のアセットがない：assetId=" + assetId.value()));

        // アセットの記録 ※仮のアセットの配信のキーを引き継ぐ
        assetRepository.insert(new Asset(assetId, ImageFormat.WEBP, pending.storageKey(), clock.instant()));
    }

    /**
     * 用意した画像を破棄する。
     *
     * <p>登録済みでなければ、仮のアセットを削除する（同じアセットの用意・登録と直列になる短いトランザクションで行う）。
     * 登録済みのとき、仮のアセットがないとき、他の破棄が先に削除したときは、配信のファイルを削除せずに終わる。
     * 仮のアセットを削除できたときだけ、トランザクションの外で配信のファイルを削除する。ロックはファイルの削除の間は持たない。
     *
     * <p>ファイルを削除できなければ、削除した仮のアセットを同じ内容（配信のキーも用意した時刻も元のまま）で再び記録する
     * （保存期間を過ぎたら、片付けのジョブがファイルと共に削除する）。
     * 同じアセット ID の新しい仮のアセットが既にあって再び記録できないときは、警告のログに元の配信のキーを出力する。
     *
     * <p>どこで失敗しても例外を投げず、警告のログに配信のキーを出力する。
     * トランザクションの外で呼ぶ（トランザクションの中から呼ぶと例外）。
     *
     * @param assetId 用意した画像のアセット ID
     */
    @Transactional(propagation = Propagation.NEVER)
    public void discardImage(@NonNull AssetId assetId) {
        // 仮のアセットの削除 ※呼んだ側の元の失敗を隠さないため、失敗しても例外を投げない
        // ※削除に失敗したときのログに配信のキーを出力するため、読んだ仮のアセットを変数に保持する
        var found = new AtomicReference<PendingAsset>();
        Optional<PendingAsset> deleted;
        try {
            deleted = transactionTemplate.execute(status -> deletePendingAssetUnlessRegistered(assetId, found));
        } catch (RuntimeException e) {
            // 仮のアセットを読む前に失敗したときは配信のキーがないので、アセット ID だけを出力する
            var pending = found.get();
            if (pending == null) {
                log.warn("用意した画像の仮のアセットを削除できない：assetId={}", assetId.value(), e);
            } else {
                log.warn("用意した画像の仮のアセットを削除できない：assetId={}, storageKey={}",
                        assetId.value(), pending.storageKey(), e);
            }
            return;
        }
        // 削除できなかったときは、ファイルを削除しない ※他の呼び出しが登録した、または他の破棄が削除したファイルを残すため
        if (deleted == null || deleted.isEmpty()) {
            return;
        }

        // 配信のファイルの削除 ※外部サービスの呼び出しなので、ロックもトランザクションも持たない
        var pending = deleted.get();
        try {
            storage.deletePublished(pending.storageKey());
        } catch (RuntimeException e) {
            log.warn("用意した画像の配信のファイルを削除できない：storageKey={}", pending.storageKey(), e);
            restorePendingAsset(pending);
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
    private Optional<PendingAsset> deletePendingAssetUnlessRegistered(AssetId assetId, AtomicReference<PendingAsset> found) {
        // アセット ID のロック ※同じ受付 ID の用意・登録と直列にする
        assetRepository.lockById(assetId);

        // 登録済みなら削除しない ※同じ受付 ID の呼び出しどうしが同じアセット ID を使うので、登録済みの画像のファイルを削除しないため
        if (assetRepository.existsById(assetId)) {
            return Optional.empty();
        }
        return removePendingAsset(assetId, found);
    }

    /**
     * 仮のアセットを削除して返す。
     *
     * <p>ロックを持った状態で呼ぶ。読んだ仮のアセットを、削除の前に {@code found} に入れる
     * （削除に失敗したとき、呼んだ側が配信のキーをログに出力するため）。
     */
    private Optional<PendingAsset> removePendingAsset(AssetId assetId, AtomicReference<PendingAsset> found) {
        // 削除する仮のアセットの取得 ※配信のキーを得るのと、ファイルの削除に失敗したときに同じ内容で再び記録するため
        var pending = pendingAssetRepository.findById(assetId);
        if (pending.isEmpty()) {
            return Optional.empty();
        }
        found.set(pending.get());
        return pendingAssetRepository.deleteById(assetId) ? pending : Optional.empty();
    }

    /**
     * アセット ID のロックの中で、仮のアセットを記録または更新し、配信のバケットに書くキーを返す。
     *
     * <p>登録済みなら、記録せずに null を返す。
     */
    private @Nullable String recordPendingAsset(AssetId assetId) {
        // アセット ID のロック
        assetRepository.lockById(assetId);

        // 変換の間に登録されたときは、記録しない
        if (assetRepository.existsById(assetId)) {
            return null;
        }

        // 仮のアセットが既にあれば、配信のキーはそのまま使い、用意した時刻を更新する
        // ※更新できなかったとき（読んだ後に、片付けのジョブの削除がコミットされた）は、削除済みのキーを使わず、新しく記録する
        var existing = pendingAssetRepository.findById(assetId);
        if (existing.isPresent() && pendingAssetRepository.updatePreparedAt(assetId, clock.instant())) {
            return existing.get().storageKey();
        }

        // 仮のアセットの新しい記録 ※配信のキーは、アセット ID から作らず乱数で作る
        // ※アセット ID のロックの中で、同じアセット ID の記録は他の処理が増やさないので、記録できずに false になることはない
        var storageKey = AssetKeys.published(idGenerator.generate().toString(), ImageFormat.WEBP);
        pendingAssetRepository.insert(new PendingAsset(assetId, storageKey, clock.instant()));
        return storageKey;
    }

    /**
     * 削除した仮のアセットを、同じ内容で再び記録する。
     *
     * <p>失敗しても例外を投げない。
     */
    private void restorePendingAsset(PendingAsset pending) {
        try {
            // 同じアセット ID の仮のアセットが既にあれば、再び記録しない（書き換えない）
            var restored = Boolean.TRUE.equals(transactionTemplate.execute(status -> {
                assetRepository.lockById(pending.id());
                return pendingAssetRepository.insert(pending);
            }));
            if (!restored) {
                log.warn("用意した画像の仮のアセットを再び記録できない（同じアセット ID の新しい仮のアセットがある）：storageKey={}",
                        pending.storageKey());
            }
        } catch (RuntimeException e) {
            log.warn("用意した画像の仮のアセットを再び記録できない：storageKey={}", pending.storageKey(), e);
        }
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
