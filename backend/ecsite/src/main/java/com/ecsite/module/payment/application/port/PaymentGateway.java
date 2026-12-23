package com.ecsite.module.payment.application.port;

import com.ecsite.common.error.exception.SystemException;
import com.ecsite.common.model.id.OrderId;
import com.ecsite.common.model.value.Money;
import com.ecsite.module.payment.application.model.Authorization;
import com.ecsite.module.payment.domain.payment.PaymentId;
import com.ecsite.module.payment.domain.payment.PaymentPage;

/**
 * 決済サービスの port
 *
 * <p>決済サービスの型とエラーは、この port の実装（infrastructure）の外に出さない。
 * 決済サービスに接続できない（時間内に応えない、決済サービス側の障害、呼び出し回数の制限）ことは、
 * 外部サービスのエラー（{@code PAYMENT_GATEWAY_UNAVAILABLE}）で示す。
 */
public interface PaymentGateway {

    /**
     * 与信だけを取る支払画面を作る。
     *
     * <p>呼ぶたびに新しい画面を作る。
     *
     * @param request 支払画面のリクエスト
     * @return 作った支払画面
     * @throws SystemException 決済サービスに接続できない（{@code PAYMENT_GATEWAY_UNAVAILABLE}）
     */
    PaymentPage openPage(PageRequest request);

    /**
     * 支払画面を閉じ、それ以降は支払えないようにする。
     *
     * <p>すでに閉じていれば成功とする。
     *
     * @param pageId 支払画面 ID
     * @return 閉じた結果
     * @throws SystemException 決済サービスに接続できない（{@code PAYMENT_GATEWAY_UNAVAILABLE}）
     */
    CloseResult closePage(String pageId);

    /**
     * 支払の済んだ支払画面の与信を取得する。
     *
     * @param pageId 支払画面 ID（支払の済んだ画面）
     * @return 取得した与信
     * @throws SystemException 決済サービスに接続できない（{@code PAYMENT_GATEWAY_UNAVAILABLE}）
     */
    Authorization fetchAuthorization(String pageId);

    /**
     * 与信を取り消す。
     *
     * <p>すでに取り消していれば成功とする。売上を確定した与信は取り消せないので、例外にせず結果で返す。
     *
     * @param authorizationRef 与信の参照
     * @return 与信の取消の結果
     * @throws SystemException 決済サービスに接続できない（{@code PAYMENT_GATEWAY_UNAVAILABLE}）
     */
    VoidResult voidAuthorization(String authorizationRef);

    /**
     * 与信の総額の売上を確定する。
     *
     * <p>同じ注文で重ねて呼ばれても、決済サービスで売上は 1 回だけ確定するようにする。
     * 与信の期限切れと、決済サービスに接続できないことは、例外にせず結果で返す。
     * ただし、確定を拒否された後に状態を再取得するときに接続できなければ、例外にする。
     *
     * @param request 売上確定のリクエスト
     * @return 売上確定の結果
     * @throws SystemException 確定を拒否された後に状態を再取得するときに、決済サービスに接続できない（{@code PAYMENT_GATEWAY_UNAVAILABLE}）
     */
    CaptureResult capture(CaptureRequest request);

    /**
     * 与信の売上確定の状態を取得する。
     *
     * <p>決済サービスの状態を読むだけで、売上を確定しない（読む操作は何度呼んでも状態を変えない）。
     * 売上確定の結果が分からない支払を、決済サービスの状態と照合するために使う。
     *
     * @param authorizationRef 与信の参照
     * @return 売上確定の状態
     * @throws SystemException 決済サービスに接続できない（{@code PAYMENT_GATEWAY_UNAVAILABLE}）
     * @throws SystemException 与信を取った後には現れない状態など、売上確定の状態として扱えない状態（予期しないエラー）
     */
    CaptureState fetchCaptureState(String authorizationRef);

    /**
     * 確定した売上を返金する。
     *
     * <p>同じ注文で重ねて呼ばれても、決済サービスで返金は 1 回だけ行うようにする。
     * すでに返金済みなら成功とする。
     *
     * @param request 返金のリクエスト
     * @throws SystemException 決済サービスに接続できない（{@code PAYMENT_GATEWAY_UNAVAILABLE}）
     */
    void refund(RefundRequest request);

    /**
     * 支払画面のリクエスト
     *
     * @param paymentId 支払 ID（決済サービスの記録と照合するために付ける）
     * @param orderId   注文 ID
     * @param amount    金額（与信を取る額）
     * @param returnUrl 支払を終える・やめるときに戻る URL
     */
    record PageRequest(PaymentId paymentId, OrderId orderId, Money amount, String returnUrl) {
    }

    /**
     * 売上確定のリクエスト
     *
     * @param orderId          注文 ID（ログの照合に使う）
     * @param authorizationRef 与信の参照
     * @param amount           金額（確定する額）
     */
    record CaptureRequest(OrderId orderId, String authorizationRef, Money amount) {
    }

    /**
     * 返金のリクエスト
     *
     * @param orderId          注文 ID（ログの照合に使う）
     * @param authorizationRef 与信の参照
     * @param amount           金額（返金する額。売上確定の総額）
     */
    record RefundRequest(OrderId orderId, String authorizationRef, Money amount) {
    }

    /**
     * 売上確定の結果
     */
    enum CaptureResult {

        /**
         * 売上を確定した（すでに確定していた場合を含む）
         */
        CAPTURED,

        /**
         * 与信の期限が切れていて、売上を確定できない
         */
        AUTHORIZATION_EXPIRED,

        /**
         * 決済サービスに接続できない
         *
         * <p>売上を確定したかは分からない。
         */
        UNREACHABLE,
    }

    /**
     * 与信の売上確定の状態
     */
    enum CaptureState {

        /**
         * 売上確定済み
         */
        CAPTURED,

        /**
         * 売上を確定していない（与信のまま）
         */
        NOT_CAPTURED,

        /**
         * 与信が切れた
         */
        AUTHORIZATION_EXPIRED,
    }

    /**
     * 与信の取消の結果
     */
    enum VoidResult {

        /**
         * 取り消した（すでに取り消していた場合を含む）
         */
        VOIDED,

        /**
         * 売上を確定していて、取り消せない
         */
        ALREADY_CAPTURED,
    }

    /**
     * 支払画面を閉じた結果
     */
    enum CloseResult {

        /**
         * 閉じた（支払は済んでいない）
         */
        CLOSED,

        /**
         * 閉じる前に支払が済んでいた
         */
        ALREADY_PAID,
    }
}
