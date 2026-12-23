package com.ecsite.common.error.handler;

import com.ecsite.common.error.ErrorDetail;
import com.ecsite.common.error.ErrorType;
import com.ecsite.common.error.exception.BusinessException;
import com.ecsite.common.error.exception.SystemException;
import com.ecsite.common.persistence.DbConflict;
import jakarta.validation.ConstraintViolationException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import java.util.List;

/**
 * グローバルエラーハンドラー
 *
 * <p>例外ごとの入口。トレース ID を決めてログを出し、応答は {@link ErrorResponseFactory} で作る。
 * アプリの例外に加え、Spring MVC の標準の例外（{@link ResponseEntityExceptionHandler} が扱うもの）も同じ形にする。
 */
@Slf4j
@RestControllerAdvice
@RequiredArgsConstructor
class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    /**
     * 外部のサービスが呼ぶ通知のエンドポイントのパスの先頭
     */
    private static final String WEBHOOK_PATH_PREFIX = "/api/webhooks/";

    /**
     * エラーレスポンスのファクトリー
     */
    private final ErrorResponseFactory responses;

    /**
     * 入力検証のエラーメッセージ
     */
    private final ValidationErrorTranslator validationErrors;

    /**
     * トレース ID の解決
     */
    private final TraceIdResolver traceIdResolver;

    // ============================== アプリの例外 ==============================

    /**
     * ビジネス例外を応答にする。
     *
     * @param ex      ビジネス例外
     * @param request リクエスト
     * @return 4xx + エラー詳細
     */
    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<Object> handleBusinessException(BusinessException ex, WebRequest request) {
        var traceId = traceIdResolver.resolve();
        log.debug("業務エラー。errorCode={}, traceId={}", ex.getErrorDetail().errorCode().code(), traceId);
        return responses.of(ex.getErrorDetail(), traceId, request);
    }

    /**
     * システム例外と、個別のハンドラーがない例外を応答にする。
     *
     * @param ex      例外
     * @param request リクエスト
     * @return 502、503、409 または 500 + エラー詳細
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<Object> handleSystemFailure(Exception ex, WebRequest request) {
        // 再試行できるエラー（502、503）：再試行できることを示すため、エラーコードとメッセージを返す
        if (ex instanceof SystemException systemException && isRetryable(systemException)) {
            return handleRetryable(systemException, request);
        }
        // DB の競合（409、503）：通知のエンドポイントは除き、送信元に再送させるために 500 にする
        if (!isWebhook(request)) {
            var conflict = DbConflict.of(ex);
            if (conflict.isPresent()) {
                return handleDbConflict(conflict.get(), request);
            }
        }
        // それ以外：想定外のエラー（500）
        return handleUnexpected(ex, request);
    }

    // ============================== 入力検証 ==============================

    /**
     * リクエスト本文の検証例外を応答にする。
     *
     * <p>{@code @Valid} で拒否された項目ごとのメッセージを {@code errors} に列挙する。
     *
     * @param ex      検証例外
     * @param headers 応答のヘッダー
     * @param status  応答の HTTP ステータス
     * @param request リクエスト
     * @return 400 + エラー詳細
     */
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            @NonNull MethodArgumentNotValidException ex, @NonNull HttpHeaders headers,
            @NonNull HttpStatusCode status, @NonNull WebRequest request) {
        return handleInvalidRequest(status, headers, validationErrors.fieldErrors(ex.getBindingResult().getAllErrors()), request);
    }

    /**
     * メソッド引数の検証例外を応答にする。
     *
     * <p>{@code @RequestParam} などに付いた制約（生成インターフェースの {@code @Max} など）で拒否された場合に発生する。
     *
     * @param ex      検証例外
     * @param headers 応答のヘッダー
     * @param status  応答の HTTP ステータス
     * @param request リクエスト
     * @return 400 + エラー詳細
     */
    @Override
    protected ResponseEntity<Object> handleHandlerMethodValidationException(
            @NonNull HandlerMethodValidationException ex, @NonNull HttpHeaders headers,
            @NonNull HttpStatusCode status, @NonNull WebRequest request) {
        return handleInvalidRequest(status, headers, validationErrors.fieldErrors(ex), request);
    }

    /**
     * メソッド引数の制約違反を応答にする。
     *
     * <p>{@code @Validated} の Controller で発生する。生成インターフェースは {@code @Validated} 付きなので、{@code @RequestParam} の制約は Spring MVC ではなく
     * メソッド検証の AOP で検査され、{@link HandlerMethodValidationException} ではなくこの例外になる。
     *
     * @param ex      制約違反
     * @param request リクエスト
     * @return 400 + エラー詳細
     */
    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<Object> handleConstraintViolationException(ConstraintViolationException ex, WebRequest request) {
        return handleInvalidRequest(HttpStatus.BAD_REQUEST, HttpHeaders.EMPTY, validationErrors.fieldErrors(ex), request);
    }

    // ============================== Spring MVC の標準の例外 ==============================

    /**
     * Spring MVC の標準の例外を、アプリのエラーレスポンスの形にする。
     *
     * <p>{@link ResponseEntityExceptionHandler} が扱う例外（型の不一致、必須パラメータの欠落、存在しないパス、
     * 許可されていないメソッドなど）は、全てここを通る。HTTP ステータスとヘッダーは Spring MVC の決めたものを使う。
     *
     * @param ex         例外
     * @param body       応答の本文（使わない）
     * @param headers    応答のヘッダー
     * @param statusCode 応答の HTTP ステータス
     * @param request    リクエスト
     * @return 4xx または 500 + エラー詳細
     */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(
            @NonNull Exception ex, @Nullable Object body, @NonNull HttpHeaders headers,
            @NonNull HttpStatusCode statusCode, @NonNull WebRequest request) {
        if (statusCode.is5xxServerError()) {
            return handleUnexpected(ex, request);
        }
        var traceId = traceIdResolver.resolve();
        log.debug("リクエストの誤り。status={}, exception={}, traceId={}", statusCode.value(), ex.toString(), traceId);
        return responses.standard(statusCode, headers, traceId, request);
    }

// ============================== プライベートメソッド ==============================

    /**
     * 入力検証エラーのログを出し、応答を作る。
     */
    private ResponseEntity<Object> handleInvalidRequest(
            HttpStatusCode status, HttpHeaders headers, List<FieldValidationError> errors, WebRequest request) {
        var traceId = traceIdResolver.resolve();
        log.debug("入力検証エラー。errors={}, traceId={}", errors, traceId);
        return responses.invalidRequest(status, headers, errors, traceId, request);
    }

    /**
     * 再試行できるシステムエラーかを返す。
     */
    private static boolean isRetryable(SystemException ex) {
        var type = ex.getErrorDetail().errorCode().type();
        return type == ErrorType.EXTERNAL_SERVICE_ERROR || type == ErrorType.SERVICE_UNAVAILABLE_ERROR;
    }

    /**
     * 再試行できるシステムエラーのログを出し、応答を作る。
     */
    private ResponseEntity<Object> handleRetryable(SystemException ex, WebRequest request) {
        var traceId = traceIdResolver.resolve();
        log.warn("やり直せるシステムエラー。errorCode={}, traceId={}", ex.getErrorDetail().errorCode().code(), traceId, ex);
        return responses.of(ex.getErrorDetail(), traceId, request);
    }

    /**
     * DB の競合のログを出し、応答を作る。
     *
     * <p>ログは警告で、エラーコード・トレース ID・SQLState を出す。原因の例外のメッセージ（行の値を含みうる）とスタックトレースは出さない。
     */
    private ResponseEntity<Object> handleDbConflict(DbConflict conflict, WebRequest request) {
        var traceId = traceIdResolver.resolve();
        var errorCode = conflict.errorCode();
        log.warn("DB の競合。errorCode={}, traceId={}, sqlState={}", errorCode.name(), traceId, conflict.sqlState());
        return responses.of(ErrorDetail.of(errorCode.getCode()), traceId, request);
    }

    /**
     * リクエストが、外部のサービスが呼ぶ通知のエンドポイントへのものかを返す。
     *
     * <p>通知のエンドポイントは、物流と Stripe の 2 つで、どちらも {@code /api/webhooks/} の下にある（認証なしで許すのは、この 2 つのパスだけ）。
     */
    private static boolean isWebhook(WebRequest request) {
        if (request instanceof ServletWebRequest servletRequest) {
            var httpRequest = servletRequest.getRequest();
            var path = httpRequest.getRequestURI().substring(httpRequest.getContextPath().length());
            return path.startsWith(WEBHOOK_PATH_PREFIX);
        }
        return false;
    }

    /**
     * 想定外のエラーのログを出し、応答（500）を作る。
     *
     * <p>原因はログにだけ出す。ログと応答に同じトレース ID を出す。
     */
    private ResponseEntity<Object> handleUnexpected(Exception ex, WebRequest request) {
        var traceId = traceIdResolver.resolve();
        log.error("システムエラーが発生しました。traceId={}", traceId, ex);
        return responses.unexpected(traceId, request);
    }
}
