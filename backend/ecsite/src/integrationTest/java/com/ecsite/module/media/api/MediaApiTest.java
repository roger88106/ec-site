package com.ecsite.module.media.api;

import com.ecsite.common.model.id.AssetId;
import com.ecsite.common.model.id.UploadId;
import com.ecsite.common.persistence.AdvisoryLockSpace;
import com.ecsite.common.persistence.AdvisoryLocks;
import com.ecsite.module.media.api.model.ImageUpload;
import com.ecsite.module.media.api.model.PreparedImage;
import com.ecsite.module.media.application.AssetReleases;
import com.ecsite.module.media.application.MediaService;
import com.ecsite.module.media.application.port.ImageConverter;
import com.ecsite.module.media.application.port.ObjectStorage;
import com.ecsite.module.media.application.port.PendingAssetRepository;
import com.ecsite.module.media.domain.ImageFormat;
import com.ecsite.module.media.domain.MediaErrorCode;
import com.ecsite.support.LogCapture;
import com.ecsite.support.MutableClock;
import com.ecsite.support.async.AsyncEvents;
import com.ecsite.support.async.Concurrently;
import com.ecsite.support.async.LockWaits;
import com.ecsite.support.config.IntegrationTest;
import com.ecsite.support.config.TestcontainersConfig;
import com.ecsite.support.data.TestImages;
import org.jooq.DSLContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.event.Level;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.S3Exception;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Predicate;

import static com.ecsite.jooq.common.Tables.EVENT_PUBLICATION;
import static com.ecsite.jooq.media.Tables.ASSET;
import static com.ecsite.jooq.media.Tables.PENDING_ASSET;
import static com.ecsite.support.BusinessErrorAssertions.assertBusinessError;
import static com.ecsite.support.async.AsyncEvents.TIMEOUT;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * メディアの API の統合テスト
 *
 * <p>用意では imgproxy で WebP に変換するので、本物の画像（{@link TestImages}）を使う。
 * ファイルは、受付の署名付き URL へ実際に PUT する（Testcontainers の SeaweedFS）。
 * 解放したファイルの削除はコミット後のイベントで行うので、このテストはロールバックしない。
 * データはテストごとの範囲（UUID）で分け、確認するのは自分のデータだけにする。
 */
@IntegrationTest
class MediaApiTest {

    // ============================== 定数 ==============================

    /**
     * 画像の大きさの上限（10MB）
     */
    private static final int MAX_BYTES = Math.toIntExact(ImageFormat.MAX_BYTES);

    /**
     * 対象外の形式のファイルの先頭
     *
     * <p>GIF。
     */
    private static final byte[] GIF = {'G', 'I', 'F', '8', '9', 'a', 1, 0, 1, 0, 0, 0};

    /**
     * PNG の MIME タイプ
     */
    private static final String PNG_TYPE = "image/png";

    /**
     * WebP の MIME タイプ
     */
    private static final String WEBP_TYPE = "image/webp";

    /**
     * テストの現在時刻
     *
     * <p>日本時間の 2026-10-08 00:30。
     */
    private static final Instant NOW = Instant.parse("2026-10-07T15:30:00Z");

    /**
     * 署名付き URL や配信の URL を呼ぶ HttpClient
     */
    private final HttpClient http = HttpClient.newHttpClient();

    /**
     * メディアのサービスが出したログ
     */
    @RegisterExtension
    final LogCapture logs = LogCapture.of(MediaService.class);

    // ============================== Bean ==============================

    @Autowired
    MediaApi media;

    @Autowired
    TransactionTemplate transactionTemplate;

    @Autowired
    DSLContext dsl;

    @Autowired
    S3Client s3;

    /**
     * ファイルの置き場所
     *
     * <p>配信のバケットへの書き込み・削除の失敗を起こし、呼び出しを記録するため、本物のオブジェクトを spy にする。
     */
    @MockitoSpyBean
    ObjectStorage storage;

    /**
     * 仮のアセットのリポジトリ
     *
     * <p>仮のアセットの記録・削除の失敗を起こすため、本物をラップする。
     */
    @MockitoSpyBean
    PendingAssetRepository pendingAssets;

    /**
     * 画像の変換
     *
     * <p>変換を呼んだかと、変換の間の状態を確認するため、本物のオブジェクトを spy にする。
     */
    @MockitoSpyBean
    ImageConverter converter;

    @Autowired
    MutableClock clock;

    @Autowired
    AsyncEvents asyncEvents;

    @BeforeEach
    void setUp() {
        clock.setInstant(NOW);
    }

    // ============================== テスト ==============================

    @Nested
    @DisplayName("受付")
    class RequestUpload {

        @ParameterizedTest(name = "「{0}」")
        @ValueSource(strings = {"image/jpeg", "image/png", "image/webp", "image/bmp", "image/heic", "image/heif", "image/avif"})
        @DisplayName("AC-39、67 受け付ける形式なら、申告の形式を付けて PUT する署名付き URL を返す")
        void acceptsSupportedFormats(String contentType) {
            // 操作：受付をする
            var upload = media.requestImageUpload(scope(), contentType, 100);

            // 確認：受付 ID、申告の形式のヘッダー、まだ切れていない期限がある
            assertThat(upload.uploadId()).isNotNull();
            assertThat(upload.headers()).containsEntry("Content-Type", contentType);
            assertThat(upload.expiresAt()).isAfter(Instant.now());
        }

        @Test
        @DisplayName("AC-39 返した署名付き URL へ、ファイルを PUT できる")
        void acceptsPutToSignedUrl() throws Exception {
            // 準備：PNG の受付
            var png = TestImages.png();
            var upload = media.requestImageUpload(scope(), PNG_TYPE, png.length);

            // 操作と確認：返したヘッダーを付けて PUT すると 200
            assertThat(put(upload, png)).isEqualTo(200);
        }

        @Test
        @DisplayName("AC-39 対象外の形式は拒否する")
        void rejectsUnsupportedFormat() {
            // 操作と確認：業務のエラー UNSUPPORTED_IMAGE_FORMAT で拒否される
            assertBusinessError(() -> media.requestImageUpload(scope(), "image/gif", 100), MediaErrorCode.UNSUPPORTED_IMAGE_FORMAT);
        }

        @Test
        @DisplayName("AC-39 0 バイトは拒否する")
        void rejectsEmptySize() {
            // 操作と確認：業務のエラー IMAGE_TOO_LARGE で拒否される
            assertBusinessError(() -> media.requestImageUpload(scope(), PNG_TYPE, 0), MediaErrorCode.IMAGE_TOO_LARGE);
        }

        @Test
        @DisplayName("AC-39 10MB を超える大きさは拒否する")
        void rejectsOverMaxSize() {
            // 操作と確認：上限より 1 バイト大きいと、業務のエラー IMAGE_TOO_LARGE で拒否される
            assertBusinessError(() -> media.requestImageUpload(scope(), PNG_TYPE, MAX_BYTES + 1), MediaErrorCode.IMAGE_TOO_LARGE);
        }

        @Test
        @DisplayName("AC-39 下限の 1 バイトは受け付ける")
        void acceptsMinSize() {
            // 操作と確認：1 バイトは受け付ける
            assertThatCode(() -> media.requestImageUpload(scope(), PNG_TYPE, 1)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("AC-39 ちょうど 10MB は受け付ける")
        void acceptsMaxSize() {
            // 操作と確認：上限と同じ大きさは受け付ける
            assertThatCode(() -> media.requestImageUpload(scope(), PNG_TYPE, MAX_BYTES)).doesNotThrowAnyException();
        }

        @ParameterizedTest(name = "「{0}」")
        @ValueSource(strings = {"../other", ""})
        @DisplayName("範囲は英数字とハイフンだけ（キーの区切りを含められない）")
        void rejectsInvalidScope(String scope) {
            // 操作と確認：プログラムの誤りとして拒否される
            assertThatThrownBy(() -> media.requestImageUpload(scope, PNG_TYPE, 100))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Nested
    @DisplayName("用意")
    class Prepare {

        @Test
        @DisplayName("AC-304 用意は、アセットを記録しない")
        void preparesWithoutRecord() throws Exception {
            // 準備：PNG をアップロードする
            var scope = scope();
            var upload = uploaded(scope, PNG_TYPE, TestImages.png());

            // 操作：用意する
            var prepared = media.prepareImage(scope, upload.uploadId());

            // 確認：アセットの記録がない
            assertThat(dsl.fetchExists(ASSET, ASSET.ID.eq(prepared.assetId().value()))).isFalse();

            // 後片付け：配信のファイルを消す
            media.discardImage(prepared);
        }

        @Test
        @DisplayName("DC-489-1 用意すると、アセット ID・配信のキー・用意した時刻の仮のアセットが記録される")
        void recordsPendingAsset() throws Exception {
            // 準備：PNG をアップロードする
            var scope = scope();
            var upload = uploaded(scope, PNG_TYPE, TestImages.png());

            // 操作：用意する
            var prepared = media.prepareImage(scope, upload.uploadId());

            // 確認：配信のキーと用意した時刻を持つ仮のアセットがある
            var pending = dsl.fetchOne(PENDING_ASSET, PENDING_ASSET.ID.eq(prepared.assetId().value()));
            assertThat(pending).isNotNull();
            assertGeneratedKey(pending.getStorageKey(), prepared.assetId());
            assertThat(pending.getPreparedAt()).isEqualTo(NOW);

            // 後片付け：配信のファイルを削除する
            media.discardImage(prepared);
        }

        @Test
        @DisplayName("DC-489-1 配信のバケットに書く時には、仮のアセットの記録がコミットされている")
        void commitsPendingAssetBeforePublishing() throws Exception {
            // 準備：PNG をアップロードし、配信のバケットに書くときに、仮のアセットの記録が別の接続から見えるかを記録する
            // ※別のスレッドで読む（同じスレッドで読むと、開いたままのトランザクションの接続に加わり、コミット前の行も見えるため）
            var scope = scope();
            var upload = uploaded(scope, PNG_TYPE, TestImages.png());
            var committed = new CopyOnWriteArrayList<Boolean>();
            doAnswer(invocation -> {
                String storageKey = invocation.getArgument(0);
                committed.add(CompletableFuture.supplyAsync(() -> dsl.fetchExists(PENDING_ASSET, PENDING_ASSET.STORAGE_KEY.eq(storageKey)))
                        .get(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS));
                return invocation.callRealMethod();
            }).when(storage).putPublished(anyString(), any(), anyString());

            // 操作：用意する
            var prepared = media.prepareImage(scope, upload.uploadId());

            // 確認：書き込みは 1 回で、その時に記録が見える
            assertThat(committed).containsExactly(true);

            // 後片付け：配信のファイルを削除する
            media.discardImage(prepared);
        }

        @Test
        @DisplayName("DC-489-1 仮のアセットを記録できなければ、用意は失敗し、配信のバケットに書かない")
        void doesNotPublishWhenPendingAssetFails() throws Exception {
            // 準備：PNG をアップロードし、仮のアセットの記録を失敗させる
            var scope = scope();
            var upload = uploaded(scope, PNG_TYPE, TestImages.png());
            doThrow(new DataAccessResourceFailureException("connection refused")).when(pendingAssets).insert(any());

            // 操作と確認：記録の例外がそのまま投げられる
            assertThatThrownBy(() -> media.prepareImage(scope, upload.uploadId())).isInstanceOf(DataAccessResourceFailureException.class);

            // 確認：配信のバケットに書いていない
            verify(storage, never()).putPublished(anyString(), any(), anyString());
        }

        @Test
        @DisplayName("AC-304 用意は、ファイル保存のサービスをデータベースのトランザクションの外で呼ぶ")
        void publishesOutsideTransaction() throws Exception {
            // 準備：PNG をアップロードし、配信のバケットに書くときにトランザクションがあるかを記録する
            var scope = scope();
            var upload = uploaded(scope, PNG_TYPE, TestImages.png());
            var transactionActive = new CopyOnWriteArrayList<Boolean>();
            doAnswer(invocation -> {
                transactionActive.add(TransactionSynchronizationManager.isActualTransactionActive());
                return invocation.callRealMethod();
            }).when(storage).putPublished(anyString(), any(), anyString());

            // 操作：トランザクションの外から用意する
            var prepared = media.prepareImage(scope, upload.uploadId());

            // 確認：配信のバケットへの書き込みは 1 回で、トランザクションの外
            assertThat(transactionActive).containsExactly(false);

            // 後片付け：配信のファイルを消す
            media.discardImage(prepared);
        }

        @Test
        @DisplayName("AC-68 用意は、WebP に変換して配信のバケットに置く")
        void publishesWebp() throws Exception {
            // 準備：PNG をアップロードする
            var scope = scope();
            var upload = uploaded(scope, PNG_TYPE, TestImages.png());

            // 操作：用意する
            var prepared = media.prepareImage(scope, upload.uploadId());

            // 確認：配信のバケットに、WebP として置かれている
            var response = getPublished(storageKeyOf(prepared.assetId()));
            assertThat(response.statusCode()).isEqualTo(200);
            assertThat(new String(response.body(), 8, 4, StandardCharsets.US_ASCII)).isEqualTo("WEBP");
            assertThat(response.headers().firstValue("Content-Type")).contains(WEBP_TYPE);

            // 後片付け：配信のファイルを消す
            media.discardImage(prepared);
        }

        @ParameterizedTest(name = "{0}（{1}）")
        @CsvSource({
                "source.jpg, image/jpeg",
                "source.webp, image/webp",
                "source.bmp, image/bmp",
                "source.heic, image/heic",
                "source.heic, image/heif",
                "source.avif, image/avif",
        })
        @DisplayName("AC-67、68 スマートフォンの形式を含め、どの形式も WebP にして配信する")
        void convertsEveryFormat(String file, String contentType) throws Exception {
            // 準備：その形式の画像をアップロードする
            var scope = scope();
            var upload = uploaded(scope, contentType, TestImages.of(file));

            // 操作：用意して登録する
            var assetId = confirm(scope, upload.uploadId());

            // 確認：配信の URL が WebP を指し、WebP として配信される
            var url = media.urls(List.of(assetId)).get(assetId);
            assertThat(url.toString()).endsWith(".webp");
            assertThat(get(url).headers().firstValue("Content-Type")).contains(WEBP_TYPE);
        }

        @Test
        @DisplayName("AC-39 形式は申告ではなく先頭のバイトで判定する（PNG と申告した JPEG も変換できる）")
        void detectsFormatFromContent() throws Exception {
            // 準備：JPEG を PNG と申告してアップロードする
            var scope = scope();
            var upload = uploaded(scope, PNG_TYPE, TestImages.jpeg());

            // 操作：用意して登録する
            var assetId = confirm(scope, upload.uploadId());

            // 確認：WebP に変換されている
            assertThat(media.urls(List.of(assetId)).get(assetId).toString()).endsWith(".webp");
        }

        @Test
        @DisplayName("AC-70 変換できない（壊れた）ファイルは拒否する")
        void rejectsUnconvertibleFile() throws Exception {
            // 準備：壊れた HEIC をアップロードする
            var scope = scope();
            var upload = uploaded(scope, "image/heic", TestImages.of("broken.heic"));

            // 操作と確認：業務のエラー IMAGE_CONVERSION_FAILED で拒否される
            assertBusinessError(() -> media.prepareImage(scope, upload.uploadId()), MediaErrorCode.IMAGE_CONVERSION_FAILED);
        }

        @Test
        @DisplayName("DC-489-1 配信のバケットに書けなければ、用意は失敗し、仮のアセットが残る")
        void failsWhenPublishingFails() throws Exception {
            // 準備：PNG をアップロードし、書こうとした配信のキーを記録してから、配信のバケットへの書き込みを失敗させる
            var scope = scope();
            var upload = uploaded(scope, PNG_TYPE, TestImages.png());
            var storageKeys = new CopyOnWriteArrayList<String>();
            doAnswer(invocation -> {
                storageKeys.add(invocation.getArgument(0));
                throw S3Exception.builder().statusCode(404).message("The specified bucket does not exist").build();
            }).when(storage).putPublished(anyString(), any(), anyString());

            // 操作と確認：書き込みの例外がそのまま投げられる
            assertThatThrownBy(() -> media.prepareImage(scope, upload.uploadId())).isInstanceOf(S3Exception.class);

            // 確認：書こうとしたキーの仮のアセットが残る（失敗でもファイルが置かれていることがあり、片付けのジョブが削除する）
            assertThat(storageKeys).hasSize(1);
            assertThat(dsl.fetchExists(PENDING_ASSET, PENDING_ASSET.STORAGE_KEY.eq(storageKeys.getFirst()))).isTrue();
        }

        @Test
        @DisplayName("AC-39 中身が対象の画像でないファイルは拒否する")
        void rejectsInvalidFile() throws Exception {
            // 準備：GIF を PNG と申告してアップロードする
            var scope = scope();
            var upload = uploaded(scope, PNG_TYPE, GIF);

            // 操作と確認：業務のエラー INVALID_IMAGE_FILE で拒否される
            assertBusinessError(() -> media.prepareImage(scope, upload.uploadId()), MediaErrorCode.INVALID_IMAGE_FILE);
        }

        @Test
        @DisplayName("AC-39 アップロードしたファイルが 10MB を超えていれば拒否する（署名付き URL を通さずに置かれたもの）")
        void rejectsOversizedFile() {
            // 準備：PNG で始まる、上限より 1 バイト大きいファイルを、アップロードのバケットに直接置く
            var scope = scope();
            var uploadId = new UploadId(UUID.randomUUID());
            var body = new byte[MAX_BYTES + 1];
            var png = TestImages.png();
            System.arraycopy(png, 0, body, 0, png.length);
            s3.putObject(request -> request.bucket(TestcontainersConfig.INCOMING_BUCKET).key(scope + "/" + uploadId.value()),
                    RequestBody.fromBytes(body));

            // 操作と確認：業務のエラー IMAGE_TOO_LARGE で拒否される
            assertBusinessError(() -> media.prepareImage(scope, uploadId), MediaErrorCode.IMAGE_TOO_LARGE);
        }

        @Test
        @DisplayName("アップロードのない uploadId は拒否する")
        void rejectsUnknownUploadId() {
            // 操作と確認：業務のエラー IMAGE_UPLOAD_NOT_FOUND で拒否される
            assertBusinessError(() -> media.prepareImage(scope(), new UploadId(UUID.randomUUID())), MediaErrorCode.IMAGE_UPLOAD_NOT_FOUND);
        }

        @Test
        @DisplayName("別の範囲のアップロードは拒否する")
        void rejectsUploadOfOtherScope() throws Exception {
            // 準備：ある範囲でアップロードする
            var upload = uploaded(scope(), PNG_TYPE, TestImages.png());

            // 操作と確認：別の範囲から用意すると、業務のエラー IMAGE_UPLOAD_NOT_FOUND で拒否される
            assertBusinessError(() -> media.prepareImage(scope(), upload.uploadId()), MediaErrorCode.IMAGE_UPLOAD_NOT_FOUND);
        }

        @Test
        @DisplayName("AC-39 ちょうど 10MB のファイルは、大きさで拒否せず、用意できる")
        void preparesFileOfMaxSize() throws Exception {
            // 準備：PNG の後ろを埋めた、上限と同じ大きさのファイルを、アップロードのバケットに直接置く
            var scope = scope();
            var uploadId = putIncoming(scope, pngPaddedTo(MAX_BYTES));

            // 操作：用意する
            var prepared = media.prepareImage(scope, uploadId);

            // 確認：配信のバケットにファイルがある
            var storageKey = storageKeyOf(prepared.assetId());
            assertThat(storageKey).startsWith("assets/");
            assertThat(getPublished(storageKey).statusCode()).isEqualTo(200);

            // 後片付け：配信のファイルを削除する
            media.discardImage(prepared);
        }

        @Test
        @DisplayName("変換できないファイルを拒否したとき、配信のバケットに書かない")
        void doesNotPublishUnconvertibleFile() throws Exception {
            // 準備：壊れた HEIC をアップロードする
            var scope = scope();
            var upload = uploaded(scope, "image/heic", TestImages.of("broken.heic"));

            // 操作：用意する
            assertBusinessError(() -> media.prepareImage(scope, upload.uploadId()), MediaErrorCode.IMAGE_CONVERSION_FAILED);

            // 確認：配信のバケットに書いていない
            verify(storage, never()).putPublished(anyString(), any(), anyString());
        }

        @Test
        @DisplayName("中身が対象の画像でないファイルを拒否したとき、配信のバケットに書かない")
        void doesNotPublishInvalidFile() throws Exception {
            // 準備：GIF を PNG と申告してアップロードする
            var scope = scope();
            var upload = uploaded(scope, PNG_TYPE, GIF);

            // 操作：用意する
            assertBusinessError(() -> media.prepareImage(scope, upload.uploadId()), MediaErrorCode.INVALID_IMAGE_FILE);

            // 確認：配信のバケットに書いていない
            verify(storage, never()).putPublished(anyString(), any(), anyString());
        }

        @Test
        @DisplayName("10MB を超えるファイルを拒否したとき、配信のバケットに書かない")
        void doesNotPublishOversizedFile() {
            // 準備：PNG で始まる、上限より 1 バイト大きいファイルを、アップロードのバケットに直接置く
            var scope = scope();
            var uploadId = putIncoming(scope, pngPaddedTo(MAX_BYTES + 1));

            // 操作：用意する
            assertBusinessError(() -> media.prepareImage(scope, uploadId), MediaErrorCode.IMAGE_TOO_LARGE);

            // 確認：配信のバケットに書いていない
            verify(storage, never()).putPublished(anyString(), any(), anyString());
        }

        @Test
        @DisplayName("受け付けていない uploadId を拒否したとき、配信のバケットに書かない")
        void doesNotPublishUnknownUploadId() {
            // 操作：用意する
            assertBusinessError(() -> media.prepareImage(scope(), new UploadId(UUID.randomUUID())), MediaErrorCode.IMAGE_UPLOAD_NOT_FOUND);

            // 確認：配信のバケットに書いていない
            verify(storage, never()).putPublished(anyString(), any(), anyString());
        }

        @Test
        @DisplayName("別の範囲のアップロードを拒否したとき、配信のバケットに書かない")
        void doesNotPublishUploadOfOtherScope() throws Exception {
            // 準備：ある範囲でアップロードする
            var upload = uploaded(scope(), PNG_TYPE, TestImages.png());

            // 操作：別の範囲から用意する
            assertBusinessError(() -> media.prepareImage(scope(), upload.uploadId()), MediaErrorCode.IMAGE_UPLOAD_NOT_FOUND);

            // 確認：配信のバケットに書いていない
            verify(storage, never()).putPublished(anyString(), any(), anyString());
        }
    }

    @Nested
    @DisplayName("登録")
    class Register {

        @Test
        @DisplayName("AC-37、68 用意した画像を登録すると、WebP のアセットが記録される")
        void recordsAsset() throws Exception {
            // 準備：PNG をアップロードする
            var scope = scope();
            var upload = uploaded(scope, PNG_TYPE, TestImages.png());

            // 操作：用意して登録する
            var assetId = confirm(scope, upload.uploadId());

            // 確認：形式が WebP のアセットが記録されている
            assertThat(dsl.fetchExists(ASSET, ASSET.ID.eq(assetId.value()))).isTrue();
            assertThat(dsl.fetchValue(ASSET.FORMAT, ASSET.ID.eq(assetId.value()))).isEqualTo("WEBP");
        }

        @Test
        @DisplayName("AC-37、68 登録した画像は、記録した配信のキーの配信の URL で取得できる")
        void servesRegisteredAsset() throws Exception {
            // 準備：PNG をアップロードする
            var scope = scope();
            var upload = uploaded(scope, PNG_TYPE, TestImages.png());

            // 操作：用意して登録する
            var assetId = confirm(scope, upload.uploadId());

            // 確認：配信の URL がアセットに記録した配信のキーを指し、取得できる
            var storageKey = dsl.fetchValue(ASSET.STORAGE_KEY, ASSET.ID.eq(assetId.value()));
            assertGeneratedKey(storageKey, assetId);
            var url = media.urls(List.of(assetId)).get(assetId);
            assertThat(url.toString()).endsWith("/" + storageKey);
            assertThat(get(url).statusCode()).isEqualTo(200);
        }

        @Test
        @DisplayName("AC-304 登録は呼んだ側のトランザクションの中で行い、トランザクションがなければ失敗する")
        void requiresTransaction() throws Exception {
            // 準備：PNG を用意する
            var scope = scope();
            var prepared = media.prepareImage(scope, uploaded(scope, PNG_TYPE, TestImages.png()).uploadId());

            // 操作と確認：トランザクションの外で登録すると失敗する
            assertThatThrownBy(() -> media.registerImage(prepared)).isInstanceOf(IllegalTransactionStateException.class);

            // 確認：アセットは記録されない
            assertThat(dsl.fetchExists(ASSET, ASSET.ID.eq(prepared.assetId().value()))).isFalse();

            // 後片付け：配信のファイルを消す
            media.discardImage(prepared);
        }

        @Test
        @DisplayName("呼んだ側のトランザクションが取り消されると、アセットの記録も残らない")
        void rollsBackWithCaller() throws Exception {
            // 準備：PNG を用意する
            var scope = scope();
            var prepared = media.prepareImage(scope, uploaded(scope, PNG_TYPE, TestImages.png()).uploadId());

            // 操作：登録したトランザクションを取り消す
            transactionTemplate.executeWithoutResult(status -> {
                media.registerImage(prepared);
                status.setRollbackOnly();
            });

            // 確認：アセットの記録も、配信の URL も残らない
            assertThat(dsl.fetchExists(ASSET, ASSET.ID.eq(prepared.assetId().value()))).isFalse();
            assertThat(media.urls(List.of(prepared.assetId()))).isEmpty();

            // 後片付け：配信のファイルを消す
            media.discardImage(prepared);
        }

        @Test
        @DisplayName("DC-489-2 登録すると、仮のアセットの記録が削除される")
        void deletesPendingAsset() throws Exception {
            // 準備：PNG をアップロードする
            var scope = scope();
            var upload = uploaded(scope, PNG_TYPE, TestImages.png());

            // 操作：用意して登録する
            var assetId = confirm(scope, upload.uploadId());

            // 確認：仮のアセットの記録がない
            assertThat(pendingExists(assetId)).isFalse();
        }

        @Test
        @DisplayName("DC-489-2 呼んだ側のトランザクションが取り消されると、仮のアセットの記録が残る")
        void keepsPendingAssetOnRollback() throws Exception {
            // 準備：PNG を用意する
            var scope = scope();
            var prepared = media.prepareImage(scope, uploaded(scope, PNG_TYPE, TestImages.png()).uploadId());

            // 操作：登録したトランザクションを取り消す
            transactionTemplate.executeWithoutResult(status -> {
                media.registerImage(prepared);
                status.setRollbackOnly();
            });

            // 確認：仮のアセットの記録が残る
            assertThat(pendingExists(prepared.assetId())).isTrue();

            // 後片付け：配信のファイルを削除する
            media.discardImage(prepared);
        }

        @Test
        @DisplayName("DC-489-5 仮のアセットの記録がない画像は登録できず、呼んだ側のトランザクションも取り消される")
        void rejectsWithoutPendingAsset() throws Exception {
            // 準備：PNG を用意し、仮のアセットの記録を削除する（片付けのジョブが削除した後）
            var scope = scope();
            var prepared = media.prepareImage(scope, uploaded(scope, PNG_TYPE, TestImages.png()).uploadId());
            var storageKey = storageKeyOf(prepared.assetId());
            dsl.deleteFrom(PENDING_ASSET).where(PENDING_ASSET.ID.eq(prepared.assetId().value())).execute();
            var callerAssetId = UUID.randomUUID();

            // 操作と確認：呼んだ側が別のアセットを記録してから登録すると、例外になる
            assertThatThrownBy(() -> transactionTemplate.executeWithoutResult(status -> {
                dsl.insertInto(ASSET)
                        .set(ASSET.ID, callerAssetId)
                        .set(ASSET.FORMAT, "WEBP")
                        .set(ASSET.STORAGE_KEY, "assets/" + callerAssetId + ".webp")
                        .set(ASSET.CREATED_AT, NOW)
                        .execute();
                media.registerImage(prepared);
            })).isInstanceOf(IllegalStateException.class);

            // 確認：用意した画像のアセットも、呼んだ側が記録したアセットも残らない
            assertThat(dsl.fetchExists(ASSET, ASSET.ID.eq(prepared.assetId().value()))).isFalse();
            assertThat(dsl.fetchExists(ASSET, ASSET.ID.eq(callerAssetId))).isFalse();

            // 後片付け：配信のファイルを削除する
            storage.deletePublished(storageKey);
        }
    }

    @Nested
    @DisplayName("同じ受付 ID での用意と登録の冪等と排他")
    class Idempotency {

        @Test
        @DisplayName("AC-650-1 同じ受付 ID で 2 回用意すると、同じアセット ID が返り、仮のアセットは 1 件、配信のファイルは 1 つになる")
        void preparesTwiceWithSameUploadId() throws Exception {
            // 準備：PNG をアップロードし、配信のバケットに書いたキーを記録する
            var scope = scope();
            var upload = uploaded(scope, PNG_TYPE, TestImages.png());
            var storageKeys = recordPublishedKeys();

            // 操作：同じ受付 ID で 2 回用意する
            var first = media.prepareImage(scope, upload.uploadId());
            var keyAfterFirst = storageKeyOf(first.assetId());
            var second = media.prepareImage(scope, upload.uploadId());

            // 確認：同じアセット ID で、配信のファイルが 1 つ、仮のアセットが 1 件、仮のアセットの配信のキーは変わらない
            assertThat(second.assetId()).isEqualTo(first.assetId());
            assertThat(Set.copyOf(storageKeys)).hasSize(1);
            assertThat(getPublished(keyAfterFirst).statusCode()).isEqualTo(200);
            assertThat(pendingCount(first.assetId())).isEqualTo(1);
            assertThat(storageKeyOf(second.assetId())).isEqualTo(keyAfterFirst);

            // 後片付け：配信のファイルを削除する
            media.discardImage(first);
        }

        @Test
        @DisplayName("2 回目の用意は、仮のアセットの用意した時刻を今の時刻に更新する")
        void updatesPreparedAtOnSecondPrepare() throws Exception {
            // 準備：PNG をアップロードして用意し、時刻を進める
            var scope = scope();
            var upload = uploaded(scope, PNG_TYPE, TestImages.png());
            var first = media.prepareImage(scope, upload.uploadId());
            var later = NOW.plusSeconds(60);
            clock.setInstant(later);

            // 操作：同じ受付 ID で用意する
            media.prepareImage(scope, upload.uploadId());

            // 確認：仮のアセットの用意した時刻が、今の時刻になっている
            var pending = dsl.fetchOne(PENDING_ASSET, PENDING_ASSET.ID.eq(first.assetId().value()));
            assertThat(pending).isNotNull();
            assertThat(pending.getPreparedAt()).isEqualTo(later);

            // 後片付け：配信のファイルを削除する
            media.discardImage(first);
        }

        @Test
        @DisplayName("AC-650-10 画像を解放した後に、同じ受付 ID で再び用意・登録しても、遅れて届く解放の削除で、登録した画像の配信のファイルは削除されない")
        void keepsFileAgainstDelayedReleaseOfSameUploadId() throws Exception {
            // 準備：用意して登録し、そのアセットの配信のキーを読んでから、解放する
            var scope = scope();
            var upload = uploaded(scope, PNG_TYPE, TestImages.png());
            var released = confirm(scope, upload.uploadId());
            var releasedKey = storageKeyOf(released);
            transactionTemplate.executeWithoutResult(status -> media.release(List.of(released)));

            // 準備：同じ受付 ID で再び用意・登録する
            var registered = confirm(scope, upload.uploadId());
            var registeredKey = storageKeyOf(registered);

            // 操作：解放のイベントの処理（コミットの後に、解放したアセットの配信のキーのファイルを削除する）が終わるのを待つ
            await().atMost(TIMEOUT).untilAsserted(() -> assertThat(getPublished(releasedKey).statusCode()).isEqualTo(404));

            // 確認：再び登録した画像の配信のファイルを取得でき、配信のキーは解放したものと違う
            assertThat(getPublished(registeredKey).statusCode()).isEqualTo(200);
            assertThat(registeredKey).isNotEqualTo(releasedKey);
        }

        @Test
        @DisplayName("AC-650-2 同じ受付 ID の用意を同時に 2 回行っても、どちらも成功して同じアセット ID を返し、仮のアセットは 1 件になる")
        void preparesConcurrentlyWithSameUploadId() throws Exception {
            // 準備：PNG をアップロードし、配信のバケットに書いたキーを記録する
            var scope = scope();
            var upload = uploaded(scope, PNG_TYPE, TestImages.png());
            var storageKeys = recordPublishedKeys();

            // 操作：同じ受付 ID で、同時に 2 回用意する
            var results = Concurrently.run(2, i -> media.prepareImage(scope, upload.uploadId()));

            // 確認：同じアセット ID で、配信のファイルが 1 つ、仮のアセットが 1 件
            var assetId = results.getFirst().assetId();
            assertThat(results.getLast().assetId()).isEqualTo(assetId);
            assertThat(Set.copyOf(storageKeys)).hasSize(1);
            assertThat(pendingCount(assetId)).isEqualTo(1);
            assertThat(getPublished(storageKeyOf(assetId)).statusCode()).isEqualTo(200);

            // 後片付け：配信のファイルを削除する
            media.discardImage(results.getFirst());
        }

        @Test
        @DisplayName("1 回目の配信のバケットへの保存が失敗した後に、同じ受付 ID で再び用意すると、配信のファイルを取得でき、仮のアセットは 1 件になる")
        void preparesAgainAfterPublishingFailed() throws Exception {
            // 準備：PNG をアップロードし、1 回目の配信のバケットへの保存だけを失敗させ、1 回目の用意を失敗させる
            var scope = scope();
            var upload = uploaded(scope, PNG_TYPE, TestImages.png());
            doThrow(S3Exception.builder().statusCode(404).message("The specified bucket does not exist").build())
                    .doCallRealMethod().when(storage).putPublished(anyString(), any(), anyString());
            assertThatThrownBy(() -> media.prepareImage(scope, upload.uploadId())).isInstanceOf(S3Exception.class);

            // 操作：同じ受付 ID で再び用意する
            var prepared = media.prepareImage(scope, upload.uploadId());

            // 確認：配信のファイルを取得でき、仮のアセットは 1 件
            assertThat(getPublished(storageKeyOf(prepared.assetId())).statusCode()).isEqualTo(200);
            assertThat(pendingCount(prepared.assetId())).isEqualTo(1);

            // 後片付け：配信のファイルを削除する
            media.discardImage(prepared);
        }

        @Test
        @DisplayName("BR-650-1 同じ PNG を別の受付 ID で 2 回用意すると、別のアセット ID になる")
        void preparesSameImageWithDifferentUploadIds() throws Exception {
            // 準備：同じ PNG を、別々に受け付ける
            var scope = scope();
            var first = uploaded(scope, PNG_TYPE, TestImages.png());
            var second = uploaded(scope, PNG_TYPE, TestImages.png());

            // 操作：それぞれ用意する
            var firstPrepared = media.prepareImage(scope, first.uploadId());
            var secondPrepared = media.prepareImage(scope, second.uploadId());

            // 確認：アセット ID が別で、仮のアセットはそれぞれ 1 件
            assertThat(secondPrepared.assetId()).isNotEqualTo(firstPrepared.assetId());
            assertThat(pendingCount(firstPrepared.assetId())).isEqualTo(1);
            assertThat(pendingCount(secondPrepared.assetId())).isEqualTo(1);

            // 後片付け：配信のファイルを削除する
            media.discardImage(firstPrepared);
            media.discardImage(secondPrepared);
        }

        @Test
        @DisplayName("NFR-650-1 変換と配信のバケットへの保存の間は、そのアセット ID のアドバイザリロックを持たない")
        void holdsNoLockWhileConvertingAndPublishing() throws Exception {
            // 準備：PNG をアップロードし、変換と保存の呼び出しの中で、別の接続から同じアセット ID のロックを取れるかを記録する
            var scope = scope();
            var upload = uploaded(scope, PNG_TYPE, TestImages.png());
            var assetId = new AssetId(upload.uploadId().value());
            var lockAcquirable = new CopyOnWriteArrayList<Boolean>();
            doAnswer(invocation -> {
                lockAcquirable.add(lockAcquirableFromAnotherConnection(assetId));
                return invocation.callRealMethod();
            }).when(converter).convertToWebp(anyString());
            doAnswer(invocation -> {
                lockAcquirable.add(lockAcquirableFromAnotherConnection(assetId));
                return invocation.callRealMethod();
            }).when(storage).putPublished(anyString(), any(), anyString());

            // 操作：用意する
            var prepared = media.prepareImage(scope, upload.uploadId());

            // 確認：変換と保存の両方で、ロックを取れた
            assertThat(lockAcquirable).containsExactly(true, true);

            // 後片付け：配信のファイルを削除する
            media.discardImage(prepared);
        }

        @Test
        @DisplayName("AC-650-3 登録済みのアセットの受付 ID で用意すると、同じアセット ID を返し、配信のファイルを書き換えず、仮のアセットを記録しない")
        void preparesRegisteredAssetWithoutRewriting() throws Exception {
            // 準備：用意して登録し、配信のファイルの中身を目印のバイト列に置き換える
            var scope = scope();
            var upload = uploaded(scope, PNG_TYPE, TestImages.png());
            var registered = media.prepareImage(scope, upload.uploadId());
            transactionTemplate.executeWithoutResult(status -> media.registerImage(registered));
            var marker = "marker-650".getBytes(StandardCharsets.US_ASCII);
            var registeredKey = storageKeyOf(registered.assetId());
            s3.putObject(request -> request.bucket(TestcontainersConfig.PUBLIC_BUCKET).key(registeredKey),
                    RequestBody.fromBytes(marker));
            clearInvocations(converter, storage);

            // 操作：同じ受付 ID で用意する
            var prepared = media.prepareImage(scope, upload.uploadId());

            // 確認：同じアセット ID で、変換を呼ばず、配信のファイルは目印のまま、仮のアセットはない
            assertThat(prepared.assetId()).isEqualTo(registered.assetId());
            verify(converter, never()).convertToWebp(anyString());
            verify(storage, never()).putPublished(anyString(), any(), anyString());
            assertThat(getPublished(registeredKey).body()).isEqualTo(marker);
            assertThat(pendingExists(prepared.assetId())).isFalse();
        }

        @Test
        @DisplayName("AC-650-4 登録済みのアセットを別のトランザクションで再び登録すると成功し、アセットも仮のアセットも変わらない")
        void registersTwice() throws Exception {
            // 準備：用意して登録し、その時点のアセットの記録を読む
            var scope = scope();
            var prepared = media.prepareImage(scope, uploaded(scope, PNG_TYPE, TestImages.png()).uploadId());
            transactionTemplate.executeWithoutResult(status -> media.registerImage(prepared));
            var before = dsl.fetchOne(ASSET, ASSET.ID.eq(prepared.assetId().value()));
            clock.setInstant(NOW.plusSeconds(60));

            // 操作と確認：別のトランザクションで再び登録しても成功する
            assertThatCode(() -> transactionTemplate.executeWithoutResult(status -> media.registerImage(prepared)))
                    .doesNotThrowAnyException();

            // 確認：アセットの形式・配信のキー・作成日時が変わらず、仮のアセットは記録されない
            var after = dsl.fetchOne(ASSET, ASSET.ID.eq(prepared.assetId().value()));
            assertThat(before).isNotNull();
            assertThat(after).isNotNull();
            assertThat(after.getFormat()).isEqualTo(before.getFormat());
            assertThat(after.getStorageKey()).isEqualTo(before.getStorageKey());
            assertThat(after.getCreatedAt()).isEqualTo(before.getCreatedAt());
            assertThat(pendingExists(prepared.assetId())).isFalse();
        }

        @Test
        @DisplayName("登録は、アセットと仮のアセットが両方あっても、例外にならず成功し、アセットも仮のアセットも変えない")
        void registersWhenAssetAndPendingAssetExist() {
            // 準備：同じアセット ID で、アセットと、別の配信のキーの仮のアセットを記録する
            var assetId = new AssetId(UUID.randomUUID());
            var assetKey = "assets/" + UUID.randomUUID() + ".webp";
            var pendingKey = "assets/" + UUID.randomUUID() + ".webp";
            recordAssetAndPendingAsset(assetId, assetKey, pendingKey);
            clock.setInstant(NOW.plusSeconds(60));

            // 操作と確認：登録しても例外にならない
            assertThatCode(() -> transactionTemplate.executeWithoutResult(status -> media.registerImage(new PreparedImage(assetId))))
                    .doesNotThrowAnyException();

            // 確認：アセットの配信のキーと作成日時が変わらない
            var after = dsl.fetchOne(ASSET, ASSET.ID.eq(assetId.value()));
            assertThat(after).isNotNull();
            assertThat(after.getStorageKey()).isEqualTo(assetKey);
            assertThat(after.getCreatedAt()).isEqualTo(NOW);

            // 確認：仮のアセットは 1 件のままで、配信のキーと用意した時刻が変わらない
            assertThat(pendingCount(assetId)).isEqualTo(1);
            var pending = dsl.fetchOne(PENDING_ASSET, PENDING_ASSET.ID.eq(assetId.value()));
            assertThat(pending).isNotNull();
            assertThat(pending.getStorageKey()).isEqualTo(pendingKey);
            assertThat(pending.getPreparedAt()).isEqualTo(NOW);
        }

        @Test
        @DisplayName("用意は、アセットと仮のアセットが両方あっても、同じアセット ID を返し、変換も配信のバケットへの保存もせず、仮のアセットを変えない")
        void preparesWhenAssetAndPendingAssetExist() throws Exception {
            // 準備：PNG をアップロードし、その受付 ID のアセットと、別の配信のキーの仮のアセットを記録する
            var scope = scope();
            var upload = uploaded(scope, PNG_TYPE, TestImages.png());
            var assetId = new AssetId(upload.uploadId().value());
            var pendingKey = "assets/" + UUID.randomUUID() + ".webp";
            recordAssetAndPendingAsset(assetId, "assets/" + UUID.randomUUID() + ".webp", pendingKey);
            clock.setInstant(NOW.plusSeconds(60));

            // 操作：同じ受付 ID で用意する
            var prepared = media.prepareImage(scope, upload.uploadId());

            // 確認：同じアセット ID で、変換も保存もせず、仮のアセットは 1 件のままで、配信のキーと用意した時刻が変わらない
            assertThat(prepared.assetId()).isEqualTo(assetId);
            verify(converter, never()).convertToWebp(anyString());
            verify(storage, never()).putPublished(anyString(), any(), anyString());
            var pending = dsl.fetchOne(PENDING_ASSET, PENDING_ASSET.ID.eq(assetId.value()));
            assertThat(pending).isNotNull();
            assertThat(pendingCount(assetId)).isEqualTo(1);
            assertThat(pending.getStorageKey()).isEqualTo(pendingKey);
            assertThat(pending.getPreparedAt()).isEqualTo(NOW);
        }

        @Test
        @DisplayName("破棄は、アセットと仮のアセットが両方あると、アセットの配信のファイルも仮のアセットも削除しない")
        void discardsNothingWhenAssetAndPendingAssetExist() throws Exception {
            // 準備：アセットと、別の配信のキーの仮のアセットを記録し、アセットの配信のファイルを置く
            var assetId = new AssetId(UUID.randomUUID());
            var assetKey = "assets/" + UUID.randomUUID() + ".webp";
            var pendingKey = "assets/" + UUID.randomUUID() + ".webp";
            recordAssetAndPendingAsset(assetId, assetKey, pendingKey);
            s3.putObject(request -> request.bucket(TestcontainersConfig.PUBLIC_BUCKET).key(assetKey),
                    RequestBody.fromBytes(TestImages.png()));

            // 操作：破棄する
            media.discardImage(new PreparedImage(assetId));

            // 確認：アセットの配信のファイルと、仮のアセットが残り、配信のファイルを削除していない
            assertThat(getPublished(assetKey).statusCode()).isEqualTo(200);
            assertThat(dsl.fetchExists(ASSET, ASSET.ID.eq(assetId.value()))).isTrue();
            assertThat(pendingCount(assetId)).isEqualTo(1);
            verify(storage, never()).deletePublished(anyString());

            // 後片付け：配信のファイルを削除する
            storage.deletePublished(assetKey);
        }

        @Test
        @DisplayName("アセットを解放した後に、残った仮のアセットのまま同じ受付 ID で再び用意・登録すると、仮のアセットの配信のキーで登録され、そのファイルを取得できる")
        void registersWithPendingKeyAfterReleasingAssetWithPendingAsset() throws Exception {
            // 準備：PNG をアップロードし、その受付 ID のアセットと、別の配信のキーの仮のアセットを記録して、アセットを解放する
            var scope = scope();
            var upload = uploaded(scope, PNG_TYPE, TestImages.png());
            var assetId = new AssetId(upload.uploadId().value());
            var assetKey = "assets/" + UUID.randomUUID() + ".webp";
            var pendingKey = "assets/" + UUID.randomUUID() + ".webp";
            recordAssetAndPendingAsset(assetId, assetKey, pendingKey);
            transactionTemplate.executeWithoutResult(status -> media.release(List.of(assetId)));

            // 操作：同じ受付 ID で再び用意・登録する
            var registered = confirm(scope, upload.uploadId());

            // 確認：仮のアセットの配信のキーでアセットが登録され、そのファイルを取得できる
            assertThat(registered).isEqualTo(assetId);
            assertThat(storageKeyOf(registered)).isEqualTo(pendingKey).isNotEqualTo(assetKey);
            assertThat(getPublished(pendingKey).statusCode()).isEqualTo(200);
            assertThat(pendingExists(assetId)).isFalse();

            // 後片付け：配信のファイルを削除する
            storage.deletePublished(pendingKey);
        }

        @Test
        @DisplayName("AC-650-5 登録と、同じアセットの用意を同時に行っても、登録したアセットに仮のアセットが残らない")
        void registersWhilePreparing() throws Exception {
            // 準備：PNG を用意する
            var scope = scope();
            var upload = uploaded(scope, PNG_TYPE, TestImages.png());
            var prepared = media.prepareImage(scope, upload.uploadId());
            var executor = Executors.newSingleThreadExecutor();
            try {
                // 操作：登録のトランザクションの中で、別のスレッドで同じ受付 ID の用意を始め、
                // アドバイザリロックの待機が始まるのを待ってから、コミットする
                Future<PreparedImage> preparing = transactionTemplate.execute(status -> {
                    media.registerImage(prepared);
                    var future = executor.submit(() -> media.prepareImage(scope, upload.uploadId()));
                    LockWaits.awaitAdvisoryLockWaiter(dsl, AdvisoryLockSpace.MEDIA_ASSET, prepared.assetId().value());
                    return future;
                });

                // 確認：用意は同じアセット ID を返し、アセットが登録され、仮のアセットはない
                assertThat(preparing).isNotNull();
                assertThat(preparing.get(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS).assetId()).isEqualTo(prepared.assetId());
                assertThat(dsl.fetchExists(ASSET, ASSET.ID.eq(prepared.assetId().value()))).isTrue();
                assertThat(pendingExists(prepared.assetId())).isFalse();
            } finally {
                executor.shutdownNow();
            }
        }

        @Test
        @DisplayName("2 回目の用意が、片付けのジョブの未コミットの削除を待つ間に、仮のアセットが削除されても、新しい配信のキーで用意でき、続く登録でファイルを取得できる")
        void preparesAgainWhenPendingAssetIsDeletedWhileUpdating() throws Exception {
            // 準備：用意して仮のアセットを作り、その配信のキーを読む
            var scope = scope();
            var upload = uploaded(scope, PNG_TYPE, TestImages.png());
            var first = media.prepareImage(scope, upload.uploadId());
            var deletedKey = storageKeyOf(first.assetId());
            var deleted = new CountDownLatch(1);
            var updateResults = new CopyOnWriteArrayList<Object>();
            doAnswer(invocation -> {
                var updated = invocation.callRealMethod();
                updateResults.add(updated);
                return updated;
            }).when(pendingAssets).updatePreparedAt(any(), any());
            var executor = Executors.newFixedThreadPool(2);
            try {
                // 準備：別のトランザクションで仮のアセットを削除し、2 回目の用意の更新が、そのトランザクションのロックを待ち始めてから、コミットする
                // （片付けのジョブの削除を再現する）
                var deleting = executor.submit(() -> transactionTemplate.executeWithoutResult(status -> {
                    dsl.deleteFrom(PENDING_ASSET).where(PENDING_ASSET.ID.eq(first.assetId().value())).execute();
                    deleted.countDown();
                    LockWaits.awaitBlockedByThisTransaction(dsl);
                }));
                assertThat(deleted.await(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)).isTrue();

                // 操作：2 回目の用意を別のスレッドで始め、削除のコミットまで待つ
                var preparing = executor.submit(() -> media.prepareImage(scope, upload.uploadId()));
                deleting.get(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);

                // 確認：2 回目の用意が成功し、時刻の更新は 1 回呼ばれて、更新できなかった（削除のコミットを待った後の 0 行）
                var second = preparing.get(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
                assertThat(second.assetId()).isEqualTo(first.assetId());
                assertThat(updateResults).containsExactly(false);

                // 確認：続く登録が成功し、登録したアセットの配信のファイルを取得でき、配信のキーは削除された仮のアセットと違う
                assertThatCode(() -> transactionTemplate.executeWithoutResult(status -> media.registerImage(second)))
                        .doesNotThrowAnyException();
                var registeredKey = storageKeyOf(second.assetId());
                assertThat(registeredKey).isNotEqualTo(deletedKey);
                assertThat(getPublished(registeredKey).statusCode()).isEqualTo(200);

                // 後片付け：1 回目に置いたファイルと、登録したファイルを削除する
                storage.deletePublished(deletedKey);
                storage.deletePublished(registeredKey);
            } finally {
                executor.shutdownNow();
            }
        }
    }

    @Nested
    @DisplayName("破棄")
    class Discard {

        @Test
        @DisplayName("AC-305 破棄すると、用意で置いた配信のファイルが消える")
        void discards() throws Exception {
            // 準備：PNG を用意する
            var scope = scope();
            var prepared = media.prepareImage(scope, uploaded(scope, PNG_TYPE, TestImages.png()).uploadId());

            var storageKey = storageKeyOf(prepared.assetId());

            // 操作：破棄する
            media.discardImage(prepared);

            // 確認：配信のファイルがない
            assertThat(getPublished(storageKey).statusCode()).isEqualTo(404);
        }

        @Test
        @DisplayName("DC-489-3 破棄すると、配信のファイルと仮のアセットの記録が削除される")
        void deletesPendingAsset() throws Exception {
            // 準備：PNG を用意する
            var scope = scope();
            var prepared = media.prepareImage(scope, uploaded(scope, PNG_TYPE, TestImages.png()).uploadId());

            var storageKey = storageKeyOf(prepared.assetId());

            // 操作：破棄する
            media.discardImage(prepared);

            // 確認：配信のファイルも、仮のアセットの記録もない
            assertThat(getPublished(storageKey).statusCode()).isEqualTo(404);
            assertThat(pendingExists(prepared.assetId())).isFalse();
        }

        @Test
        @DisplayName("AC-305、AC-650-7、DC-489-3 配信のファイルを削除できなければ、仮のアセットが用意した時刻のまま残り、例外を投げず、警告のログに配信のキーを出す")
        void keepsPendingAssetWhenDeleteFails() throws Exception {
            // 準備：PNG を用意し、時刻を進め、配信のファイルの削除を失敗させる
            var scope = scope();
            var prepared = media.prepareImage(scope, uploaded(scope, PNG_TYPE, TestImages.png()).uploadId());
            var storageKey = storageKeyOf(prepared.assetId());
            clock.setInstant(NOW.plusSeconds(60));
            doThrow(SdkClientException.create("connection refused")).when(storage).deletePublished(anyString());

            // 操作と確認：破棄は例外を投げない
            logs.clear();
            assertThatCode(() -> media.discardImage(prepared)).doesNotThrowAnyException();

            // 確認：仮のアセットの記録が用意した時刻のまま残り、配信のキーを含む警告のログが出ている
            var pending = dsl.fetchOne(PENDING_ASSET, PENDING_ASSET.ID.eq(prepared.assetId().value()));
            assertThat(pending).isNotNull();
            assertThat(pending.getPreparedAt()).isEqualTo(NOW);
            assertThat(logs.messages(Level.WARN)).anyMatch(message -> message.contains(storageKey));
        }

        @Test
        @DisplayName("仮のアセットの記録を削除できなければ、配信のファイルを削除せず、例外を投げず、警告のログに配信のキーを出す")
        void keepsFileWhenPendingAssetDeleteFails() throws Exception {
            // 準備：PNG を用意し、仮のアセットの記録の削除を失敗させる
            var scope = scope();
            var prepared = media.prepareImage(scope, uploaded(scope, PNG_TYPE, TestImages.png()).uploadId());
            var storageKey = storageKeyOf(prepared.assetId());
            doThrow(new DataAccessResourceFailureException("connection refused")).when(pendingAssets).deleteById(any());

            // 操作と確認：破棄は例外を投げない
            logs.clear();
            assertThatCode(() -> media.discardImage(prepared)).doesNotThrowAnyException();

            // 確認：配信のファイルを削除せず、配信のキーを含む警告のログが出ている
            verify(storage, never()).deletePublished(anyString());
            assertThat(getPublished(storageKey).statusCode()).isEqualTo(200);
            assertThat(logs.messages(Level.WARN)).anyMatch(message -> message.contains(storageKey));
        }

        @Test
        @DisplayName("用意した画像を 2 回破棄すると、2 回目は配信のファイルを削除せず、例外も投げない")
        void discardsTwice() throws Exception {
            // 準備：PNG を用意して、1 回破棄する
            var scope = scope();
            var prepared = media.prepareImage(scope, uploaded(scope, PNG_TYPE, TestImages.png()).uploadId());
            media.discardImage(prepared);

            // 操作と確認：2 回目の破棄は例外を投げない
            assertThatCode(() -> media.discardImage(prepared)).doesNotThrowAnyException();

            // 確認：配信のファイルの削除は 1 回だけ
            verify(storage, times(1)).deletePublished(anyString());
        }

        @Test
        @DisplayName("仮のアセットもアセットもない画像を破棄しても、例外を投げず、配信のファイルを削除しない")
        void discardsUnknownImage() {
            // 操作と確認：用意していないアセット ID の破棄は例外を投げない
            assertThatCode(() -> media.discardImage(new PreparedImage(new AssetId(UUID.randomUUID())))).doesNotThrowAnyException();

            // 確認：配信のファイルを削除しない
            verify(storage, never()).deletePublished(anyString());
        }

        @Test
        @DisplayName("配信のファイルを削除できず、仮のアセットも再び記録できなくても、例外を投げず、警告のログに配信のキーを出力する")
        void doesNotThrowWhenDeleteAndRestoreFail() throws Exception {
            // 準備：PNG を用意し、配信のファイルの削除と、仮のアセットの再記録を失敗させる
            var scope = scope();
            var prepared = media.prepareImage(scope, uploaded(scope, PNG_TYPE, TestImages.png()).uploadId());
            var storageKey = storageKeyOf(prepared.assetId());
            doThrow(SdkClientException.create("connection refused")).when(storage).deletePublished(anyString());
            doThrow(new DataAccessResourceFailureException("connection refused")).when(pendingAssets).insert(any());

            // 操作と確認：破棄は例外を投げない
            logs.clear();
            assertThatCode(() -> media.discardImage(prepared)).doesNotThrowAnyException();

            // 確認：警告のログが 2 件（削除の失敗、再記録の失敗）あり、どちらにも配信のキーが出力されている
            assertThat(logs.messages(Level.WARN).stream().filter(message -> message.contains(storageKey))).hasSize(2);
            assertThat(pendingExists(prepared.assetId())).isFalse();
        }

        @Test
        @DisplayName("配信のファイルの削除に失敗し、同じアセット ID の新しい仮のアセットがあって再記録できなくても、例外を投げず、警告のログに古い配信のキーを出力する")
        void doesNotThrowWhenRestoreConflictsWithNewPendingAsset() throws Exception {
            // 準備：PNG を用意し、ファイルの削除の中で、同じ受付 ID の新しい用意（新しい仮のアセット）が行われ、削除が失敗するようにする
            var scope = scope();
            var upload = uploaded(scope, PNG_TYPE, TestImages.png());
            var prepared = media.prepareImage(scope, upload.uploadId());
            var oldKey = storageKeyOf(prepared.assetId());
            doAnswer(invocation -> {
                media.prepareImage(scope, upload.uploadId());
                throw SdkClientException.create("connection refused");
            }).when(storage).deletePublished(anyString());

            // 操作と確認：破棄は例外を投げない
            logs.clear();
            assertThatCode(() -> media.discardImage(prepared)).doesNotThrowAnyException();

            // 確認：古い配信のキーを含む警告のログが出力され、仮のアセットは新しい配信のキーのまま
            assertThat(logs.messages(Level.WARN)).anyMatch(message -> message.contains(oldKey));
            assertThat(storageKeyOf(prepared.assetId())).isNotEqualTo(oldKey);
            assertThat(pendingCount(prepared.assetId())).isEqualTo(1);

            // 後片付け：新しい配信のファイルを削除する
            doCallRealMethod().when(storage).deletePublished(anyString());
            media.discardImage(prepared);
        }

        @Test
        @DisplayName("AC-650-6 登録済みのアセットを破棄しても、配信のファイルもアセットも削除されない")
        void keepsRegisteredAsset() throws Exception {
            // 準備：PNG を用意して登録する
            var scope = scope();
            var prepared = media.prepareImage(scope, uploaded(scope, PNG_TYPE, TestImages.png()).uploadId());
            transactionTemplate.executeWithoutResult(status -> media.registerImage(prepared));
            var storageKey = storageKeyOf(prepared.assetId());

            // 操作：破棄する
            media.discardImage(prepared);

            // 確認：配信のファイルもアセットの記録も残っている
            assertThat(getPublished(storageKey).statusCode()).isEqualTo(200);
            assertThat(dsl.fetchExists(ASSET, ASSET.ID.eq(prepared.assetId().value()))).isTrue();
        }
    }

    @Nested
    @DisplayName("トランザクションの前提")
    class TransactionPrecondition {

        @Test
        @DisplayName("画像の用意は、トランザクションの中から呼ぶと失敗する")
        void prepareFailsInsideTransaction() throws Exception {
            // 準備：PNG をアップロードする
            var scope = scope();
            var upload = uploaded(scope, PNG_TYPE, TestImages.png());

            // 操作と確認：トランザクションの中で用意すると失敗する
            assertThatThrownBy(() -> transactionTemplate.executeWithoutResult(status -> media.prepareImage(scope, upload.uploadId())))
                    .isInstanceOf(IllegalTransactionStateException.class);

            // 確認：配信のバケットにファイルを置いていない
            verify(storage, never()).putPublished(anyString(), any(), anyString());
        }

        @Test
        @DisplayName("画像の破棄は、トランザクションの中から呼ぶと失敗する")
        void discardFailsInsideTransaction() throws Exception {
            // 準備：PNG を用意する
            var scope = scope();
            var prepared = media.prepareImage(scope, uploaded(scope, PNG_TYPE, TestImages.png()).uploadId());

            // 操作と確認：トランザクションの中で破棄すると失敗する
            assertThatThrownBy(() -> transactionTemplate.executeWithoutResult(status -> media.discardImage(prepared)))
                    .isInstanceOf(IllegalTransactionStateException.class);

            // 確認：配信のファイルが残っている
            assertThat(getPublished(storageKeyOf(prepared.assetId())).statusCode()).isEqualTo(200);

            // 後片付け：配信のファイルを削除する
            media.discardImage(prepared);
        }
    }

    @Nested
    @DisplayName("解放")
    class Release {

        @Test
        @DisplayName("手放すと、アセットの記録が消え、配信の URL を引けなくなる")
        void removesRecord() throws Exception {
            // 準備：登録したアセット
            var assetId = confirmed();

            // 操作：トランザクションの中で手放す
            transactionTemplate.executeWithoutResult(status -> media.release(List.of(assetId)));

            // 確認：記録も、配信の URL も残らない
            assertThat(dsl.fetchExists(ASSET, ASSET.ID.eq(assetId.value()))).isFalse();
            assertThat(media.urls(List.of(assetId))).isEmpty();
        }

        @Test
        @DisplayName("手放すと、コミットの後に配信のファイルが消える")
        void deletesFileAfterCommit() throws Exception {
            // 準備：登録したアセットと、その配信の URL
            var assetId = confirmed();
            var url = media.urls(List.of(assetId)).get(assetId);

            // 操作：トランザクションの中で手放す
            transactionTemplate.executeWithoutResult(status -> media.release(List.of(assetId)));

            // 確認：ファイルを消すイベントが、手放したトランザクションで登録されている
            assertThat(releaseRegistered(assetId)).isTrue();

            // 確認：コミットの後に、配信のファイルが消える
            await().atMost(TIMEOUT).untilAsserted(() -> assertThat(get(url).statusCode()).isEqualTo(404));
        }

        @Test
        @DisplayName("AC-306 ファイルを消すリスナーは、データベースのトランザクションの外でファイル保存を呼ぶ")
        void deletesOutsideTransaction() throws Exception {
            // 準備：登録したアセットと、配信のファイルを消すときにトランザクションがあるかの記録
            var assetId = confirmed();
            var transactionActive = new CopyOnWriteArrayList<Boolean>();
            doAnswer(invocation -> {
                transactionActive.add(TransactionSynchronizationManager.isActualTransactionActive());
                return invocation.callRealMethod();
            }).when(storage).deletePublished(anyString());

            // 操作：トランザクションの中で手放す
            transactionTemplate.executeWithoutResult(status -> media.release(List.of(assetId)));

            // 確認：リスナーの削除は 1 回で、トランザクションの外
            await().atMost(TIMEOUT).until(() -> !transactionActive.isEmpty());
            assertThat(transactionActive).containsExactly(false);
        }

        @Test
        @DisplayName("呼んだ側のトランザクションが取り消されると、記録もファイルも残る")
        void keepsAssetOnRollback() throws Exception {
            // 準備：登録したアセットと、その配信の URL
            var assetId = confirmed();
            var url = media.urls(List.of(assetId)).get(assetId);

            // 操作：手放したトランザクションを取り消す
            transactionTemplate.executeWithoutResult(status -> {
                media.release(List.of(assetId));
                status.setRollbackOnly();
            });

            // 確認：記録が残る
            assertThat(dsl.fetchExists(ASSET, ASSET.ID.eq(assetId.value()))).isTrue();

            // 確認：ファイルを消すイベントが登録されず、配信のファイルが残る（登録がないので、待たずに確認できる）
            assertThat(releaseRegistered(assetId)).isFalse();
            assertThat(get(url).statusCode()).isEqualTo(200);
        }

        @Test
        @DisplayName("手放した後に配信のファイルの削除が失敗しても、イベントを再発行すると、ファイルが消える")
        void deletesFileByResubmissionWhenDeleteFails() throws Exception {
            // 準備：登録したアセットと、その配信の URL。最初の削除だけ失敗させる
            var assetId = confirmed();
            var url = media.urls(List.of(assetId)).get(assetId);
            doThrow(SdkClientException.create("connection refused")).doCallRealMethod().when(storage).deletePublished(storageKeyOf(assetId));
            Predicate<Object> released = event -> AssetReleases.isFor(event, assetId);

            // 操作：トランザクションの中で手放し、削除の失敗を待つ
            transactionTemplate.executeWithoutResult(status -> media.release(List.of(assetId)));
            asyncEvents.awaitFailed(released);

            // 確認：配信のファイルが残っている
            assertThat(get(url).statusCode()).isEqualTo(200);

            // 操作：再発行のジョブと同じく、発行から 5 分より前のこのテストのイベントを再発行する
            clock.advance(Duration.ofMinutes(6));
            asyncEvents.resubmit(released);

            // 確認：配信のファイルが消え、イベントが完了する
            await().atMost(TIMEOUT).untilAsserted(() -> assertThat(get(url).statusCode()).isEqualTo(404));
            asyncEvents.awaitHandled(released);
        }

        @Test
        @DisplayName("すでにないアセットを手放しても成功する")
        void ignoresReleasedAsset() throws Exception {
            // 準備：登録して、手放したアセット
            var assetId = confirmed();
            transactionTemplate.executeWithoutResult(status -> media.release(List.of(assetId)));

            // 操作と確認：手放したアセットと、ないアセットを手放しても例外にならない
            assertThatCode(() -> transactionTemplate.executeWithoutResult(status ->
                    media.release(List.of(assetId, new AssetId(UUID.randomUUID()))))).doesNotThrowAnyException();
        }
    }

    @Nested
    @DisplayName("配信の URL")
    class Urls {

        @Test
        @DisplayName("複数のアセットの URL をまとめて返し、ないアセットは含めない")
        void returnsUrlsInBatch() throws Exception {
            // 準備：登録した 2 つのアセットと、ないアセット ID
            var first = confirmed();
            var second = confirmed();
            var unknown = new AssetId(UUID.randomUUID());

            // 操作：まとめて URL を引く
            var urls = media.urls(List.of(first, second, unknown));

            // 確認：登録した 2 つだけ
            assertThat(urls.keySet()).isEqualTo(Set.of(first, second));
        }

        @Test
        @DisplayName("アセット ID がなければ、空を返す")
        void returnsEmptyForNoIds() {
            // 操作と確認：空
            assertThat(media.urls(List.of())).isEmpty();
        }
    }

    // ============================== 確認の補助 ==============================

    /**
     * アセット解放のイベントが、イベント発行記録に登録されたかを返す。
     *
     * @param assetId アセット ID
     * @return 登録されていれば true
     */
    private boolean releaseRegistered(AssetId assetId) {
        return dsl.fetchExists(EVENT_PUBLICATION, EVENT_PUBLICATION.EVENT_TYPE.endsWith(".AssetReleased")
                .and(EVENT_PUBLICATION.SERIALIZED_EVENT.contains(assetId.value().toString())));
    }

    /**
     * 仮のアセットの記録があるかを返す。
     *
     * @param assetId アセット ID
     * @return あれば true
     */
    private boolean pendingExists(AssetId assetId) {
        return dsl.fetchExists(PENDING_ASSET, PENDING_ASSET.ID.eq(assetId.value()));
    }

    /**
     * 仮のアセットの記録の件数を返す。
     *
     * @param assetId アセット ID
     * @return 件数
     */
    private int pendingCount(AssetId assetId) {
        return dsl.fetchCount(PENDING_ASSET, PENDING_ASSET.ID.eq(assetId.value()));
    }

    /**
     * アセットと、別の配信のキーの仮のアセットを、同じアセット ID で記録する。
     *
     * <p>仮のアセットの用意した時刻は {@link #NOW} にする。
     *
     * @param assetId    アセット ID
     * @param assetKey   アセットの配信のキー
     * @param pendingKey 仮のアセットの配信のキー
     */
    private void recordAssetAndPendingAsset(AssetId assetId, String assetKey, String pendingKey) {
        dsl.insertInto(ASSET)
                .set(ASSET.ID, assetId.value())
                .set(ASSET.FORMAT, "WEBP")
                .set(ASSET.STORAGE_KEY, assetKey)
                .set(ASSET.CREATED_AT, NOW)
                .execute();
        dsl.insertInto(PENDING_ASSET)
                .set(PENDING_ASSET.ID, assetId.value())
                .set(PENDING_ASSET.STORAGE_KEY, pendingKey)
                .set(PENDING_ASSET.PREPARED_AT, NOW)
                .execute();
    }

    // ============================== 準備の補助 ==============================

    /**
     * テストごとに別の範囲（アップロードの持ち主）を作る。
     *
     * @return 範囲
     */
    private static String scope() {
        return UUID.randomUUID().toString();
    }

    /**
     * 受付をして、ファイルを署名付き URL へ PUT する。
     *
     * @param scope       範囲
     * @param contentType 申告する形式
     * @param body        ファイルの中身
     * @return 受付
     * @throws Exception PUT できない
     */
    private ImageUpload uploaded(String scope, String contentType, byte[] body) throws Exception {
        var upload = media.requestImageUpload(scope, contentType, body.length);
        assertThat(put(upload, body)).isEqualTo(200);
        return upload;
    }

    /**
     * 受け付けた画像を用意し、トランザクションの中で登録する。
     *
     * @param scope    範囲
     * @param uploadId 受付 ID
     * @return アセット ID
     */
    private AssetId confirm(String scope, UploadId uploadId) {
        var prepared = media.prepareImage(scope, uploadId);
        transactionTemplate.executeWithoutResult(status -> media.registerImage(prepared));
        return prepared.assetId();
    }

    /**
     * 別の接続から、アセット ID のロックを取れるかを返す。
     *
     * <p>ロックを持つトランザクションがあれば、待たずに false を返す。取れたロックは、すぐに解放される。
     *
     * @param assetId アセット ID
     * @return 取れれば true
     */
    private boolean lockAcquirableFromAnotherConnection(AssetId assetId) {
        try {
            return CompletableFuture.supplyAsync(() -> dsl.fetchValue("select pg_try_advisory_xact_lock(?, ?)",
                            AdvisoryLockSpace.MEDIA_ASSET.key(), AdvisoryLocks.hash(assetId.value())))
                    .get(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS) instanceof Boolean acquired && acquired;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        } catch (ExecutionException | TimeoutException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * 配信のバケットへ書くキーを、書くたびに記録するようにする。
     *
     * @return 書いたキー（書くたびに加わる）
     */
    private List<String> recordPublishedKeys() {
        var storageKeys = new CopyOnWriteArrayList<String>();
        doAnswer(invocation -> {
            storageKeys.add(invocation.getArgument(0));
            return invocation.callRealMethod();
        }).when(storage).putPublished(anyString(), any(), anyString());
        return storageKeys;
    }

    /**
     * PNG の後ろを 0 で埋めて、指定の大きさにする。
     *
     * @param size 大きさ（バイト）
     * @return ファイルの中身
     */
    private static byte[] pngPaddedTo(int size) {
        var body = new byte[size];
        var png = TestImages.png();
        System.arraycopy(png, 0, body, 0, png.length);
        return body;
    }

    /**
     * 受付を通さずに、アップロードのバケットへファイルを直接置く。
     *
     * @param scope 範囲
     * @param body  ファイルの中身
     * @return 受付 ID
     */
    private UploadId putIncoming(String scope, byte[] body) {
        var uploadId = new UploadId(UUID.randomUUID());
        s3.putObject(request -> request.bucket(TestcontainersConfig.INCOMING_BUCKET).key(scope + "/" + uploadId.value()),
                RequestBody.fromBytes(body));
        return uploadId;
    }

    /**
     * PNG を受け付けて用意・登録する。
     *
     * @return アセット ID
     * @throws Exception PUT できない
     */
    private AssetId confirmed() throws Exception {
        var scope = scope();
        return confirm(scope, uploaded(scope, PNG_TYPE, TestImages.png()).uploadId());
    }

    /**
     * 署名付き URL へ、受付のヘッダーを付けてファイルを PUT する。
     *
     * @param upload 受付
     * @param body   ファイルの中身
     * @return HTTP ステータス
     * @throws IOException          送れない
     * @throws InterruptedException 待つ間に割り込まれた
     */
    private int put(ImageUpload upload, byte[] body) throws IOException, InterruptedException {
        var request = HttpRequest.newBuilder(upload.uploadUrl()).PUT(HttpRequest.BodyPublishers.ofByteArray(body));
        upload.headers().forEach(request::header);
        return http.send(request.build(), HttpResponse.BodyHandlers.discarding()).statusCode();
    }

    /**
     * 配信の URL を、認証なしで取得する。
     *
     * @param url 配信の URL
     * @return 応答
     * @throws IOException          送れない
     * @throws InterruptedException 待つ間に割り込まれた
     */
    private HttpResponse<byte[]> get(URI url) throws IOException, InterruptedException {
        return http.send(HttpRequest.newBuilder(url).GET().build(), HttpResponse.BodyHandlers.ofByteArray());
    }

    /**
     * 配信のキーの配信のファイルを、記録を通さずに取得する。
     *
     * <p>登録の前は、配信の URL を引けないため。
     *
     * @param storageKey 配信のキー
     * @return 応答
     * @throws IOException          送れない
     * @throws InterruptedException 待つ間に割り込まれた
     */
    private HttpResponse<byte[]> getPublished(String storageKey) throws IOException, InterruptedException {
        return get(storage.publicUrl(storageKey));
    }

    /**
     * 記録した配信のキーを、仮のアセット、なければアセットの記録から読む。
     *
     * <p>配信のキーはアセット ID から作らないので、記録から読む。破棄や解放の前に読む。
     *
     * @param assetId アセット ID
     * @return 配信のキー
     */
    private String storageKeyOf(AssetId assetId) {
        var pendingKey = dsl.fetchValue(PENDING_ASSET.STORAGE_KEY, PENDING_ASSET.ID.eq(assetId.value()));
        var key = pendingKey != null ? pendingKey : dsl.fetchValue(ASSET.STORAGE_KEY, ASSET.ID.eq(assetId.value()));
        assertThat(key).as("仮のアセットかアセットに記録した配信のキー").isNotNull();
        return key;
    }

    /**
     * 配信のキーが、乱数で作った形（{@code assets/{乱数}.webp}）で、アセット ID を含まないことを確認する。
     *
     * @param storageKey 配信のキー
     * @param assetId    アセット ID
     */
    private static void assertGeneratedKey(String storageKey, AssetId assetId) {
        assertThat(storageKey)
                .startsWith("assets/")
                .endsWith(".webp")
                .doesNotContain(assetId.value().toString());
    }
}
