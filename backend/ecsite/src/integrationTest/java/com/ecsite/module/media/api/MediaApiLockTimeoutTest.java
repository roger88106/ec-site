package com.ecsite.module.media.api;

import com.ecsite.common.error.CommonErrorCode;
import com.ecsite.common.model.id.AssetId;
import com.ecsite.common.persistence.AdvisoryLockSpace;
import com.ecsite.common.persistence.AdvisoryLocks;
import com.ecsite.common.persistence.DbConflict;
import com.ecsite.module.media.api.model.ImageUpload;
import com.ecsite.module.media.application.port.ObjectStorage;
import com.ecsite.support.config.IntegrationTest;
import com.ecsite.support.data.TestImages;
import org.jooq.DSLContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static com.ecsite.jooq.media.Tables.ASSET;
import static com.ecsite.jooq.media.Tables.PENDING_ASSET;
import static com.ecsite.support.async.AsyncEvents.TIMEOUT;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * メディアの API のロック待ちの上限の統合テスト
 *
 * <p>別のトランザクションがアセット ID のロックを持つ間の、用意と登録のロック取得の失敗を確認する。
 * ロック待ちの上限まで実際に待つので、テストを速くし、結果を待つ上限（{@code TIMEOUT}）に十分な余裕を持たせるため、
 * ロック待ちを短くしたコンテキストで動かす（{@code DbConflictResponseTest} と同じ）。
 * データはテストごとの範囲（UUID）で分け、確認するのは自分のデータだけにする。
 */
@IntegrationTest
@TestPropertySource(properties = "ecsite.db.lock-timeout=500ms")
class MediaApiLockTimeoutTest {

    // ============================== 定数 ==============================

    /**
     * PNG の MIME タイプ
     */
    private static final String PNG_TYPE = "image/png";

    /**
     * 署名付き URL を呼ぶ HttpClient
     */
    private final HttpClient http = HttpClient.newHttpClient();

    // ============================== Bean ==============================

    @Autowired
    MediaApi media;

    @Autowired
    TransactionTemplate transactionTemplate;

    @Autowired
    DSLContext dsl;

    /**
     * ファイルの置き場所
     *
     * <p>配信のバケットに書いていないことを確認するため、本物のオブジェクトを spy にする。
     */
    @MockitoSpyBean
    ObjectStorage storage;

    // ============================== テスト ==============================

    @Test
    @DisplayName("NFR-650-2 同じアセット ID のロックを別のトランザクションが持っていると、用意はロック待ちの上限の後に、ロック取得の失敗（503 になる競合）で失敗し、何も記録しない")
    void prepareFailsWhenLockIsHeld() throws Exception {
        // 準備：PNG をアップロードする
        var scope = scope();
        var upload = uploaded(scope, TestImages.png());
        var assetId = new AssetId(upload.uploadId().value());

        // 操作：別のトランザクションがロックを持つ間に、用意する
        var failure = failureWhileLockHeld(assetId, () -> media.prepareImage(scope, upload.uploadId()));

        // 確認：ロック取得の失敗（RESOURCE_BUSY）で、仮のアセットを記録せず、配信のバケットに書かない
        assertResourceBusy(failure);
        assertThat(pendingExists(assetId)).isFalse();
        verify(storage, never()).putPublished(anyString(), any(), anyString());
    }

    @Test
    @DisplayName("NFR-650-2 同じアセット ID のロックを別のトランザクションが持っていると、登録はロック待ちの上限の後に、ロック取得の失敗（503 になる競合）で失敗し、何も変えない")
    void registerFailsWhenLockIsHeld() throws Exception {
        // 準備：PNG を用意する
        var scope = scope();
        var prepared = media.prepareImage(scope, uploaded(scope, TestImages.png()).uploadId());

        // 操作：別のトランザクションがロックを持つ間に、登録する
        var failure = failureWhileLockHeld(prepared.assetId(),
                () -> transactionTemplate.executeWithoutResult(status -> media.registerImage(prepared)));

        // 確認：ロック取得の失敗（RESOURCE_BUSY）で、アセットは記録されず、仮のアセットは残る
        assertResourceBusy(failure);
        assertThat(dsl.fetchExists(ASSET, ASSET.ID.eq(prepared.assetId().value()))).isFalse();
        assertThat(pendingExists(prepared.assetId())).isTrue();

        // 後片付け：配信のファイルを削除する
        media.discardImage(prepared);
    }

    @Test
    @DisplayName("NFR-650-2 同じアセット ID のロックを別のトランザクションが持っていると、破棄はロック待ちの上限を超えた後に、例外を投げず、仮のアセットと配信のファイルを残す")
    void discardDoesNotThrowWhenLockIsHeld() throws Exception {
        // 準備：PNG を用意する
        var scope = scope();
        var prepared = media.prepareImage(scope, uploaded(scope, TestImages.png()).uploadId());

        // 操作：別のトランザクションがロックを持つ間に、破棄する
        var failure = failureWhileLockHeld(prepared.assetId(), () -> media.discardImage(prepared));

        // 確認：例外を投げず、仮のアセットが残り、配信のファイルを削除していない
        assertThat(failure).isNull();
        assertThat(pendingExists(prepared.assetId())).isTrue();
        verify(storage, never()).deletePublished(anyString());

        // 後片付け：配信のファイルを削除する
        media.discardImage(prepared);
    }

    // ============================== 確認の補助 ==============================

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
     * ロック取得の失敗（待ちの上限の超過）で、503 の RESOURCE_BUSY になる競合であることを確認する。
     *
     * @param failure 失敗の例外
     */
    private static void assertResourceBusy(Throwable failure) {
        assertThat(failure).isNotNull();
        assertThat(DbConflict.of(failure)).hasValueSatisfying(conflict -> assertThat(conflict.errorCode()).isEqualTo(CommonErrorCode.RESOURCE_BUSY));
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
     * @param scope 範囲
     * @param body  ファイルの中身
     * @return 受付
     * @throws Exception PUT できない
     */
    private ImageUpload uploaded(String scope, byte[] body) throws Exception {
        var upload = media.requestImageUpload(scope, PNG_TYPE, body.length);
        assertThat(put(upload, body)).isEqualTo(200);
        return upload;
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
     * 別のトランザクションが、アセット ID のロックを持っている間に、処理を別のスレッドで行い、その失敗を返す。
     *
     * <p>ロック待ちの上限を超えて失敗するまで、ロックを持ち続ける。
     *
     * @param assetId   ロックを持つアセット ID
     * @param operation ロックを待つ処理
     * @return 処理の失敗（処理が投げた例外を包んだ例外）。失敗しなければ null
     */
    private Throwable failureWhileLockHeld(AssetId assetId, Runnable operation) {
        var executor = Executors.newSingleThreadExecutor();
        try {
            return transactionTemplate.execute(status -> {
                AdvisoryLocks.lock(dsl, AdvisoryLockSpace.MEDIA_ASSET, assetId.value());
                var future = executor.submit(operation);
                return catchThrowable(() -> future.get(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS));
            });
        } finally {
            executor.shutdownNow();
        }
    }
}
