package com.ecsite.common.error;

import com.ecsite.common.error.exception.SystemException;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.jspecify.annotations.Nullable;

import java.io.Serial;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.function.Supplier;

/**
 * DB の値を復元する処理の例外の変換
 *
 * <p>DB の値から集約や列挙などを作れないとき、例外を {@link CommonErrorCode#RESTORE_ERROR} の {@link SystemException} にする。
 * 元の例外のメッセージには DB の値（個人情報を含みうる）が入るので、ログに出ないように、例外の種類とスタックトレースだけを残す。
 *
 * <pre>{@code
 * var status = RestoreGuard.restore("order", () -> OrderStatus.valueOf(record.getStatus()));
 * }</pre>
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class RestoreGuard {

    /**
     * DB の値を復元する処理を実行し、例外を復元のエラーに変換する。
     *
     * <p>既に復元のエラーになった例外は、そのまま投げる。
     *
     * @param name     集約か読み取りのモデルの名前（デバッグ用のメッセージに書く。例：{@code category}）
     * @param restorer 集約か DB の値を復元する処理
     * @param <T>      復元する値の型
     * @return 復元した値
     */
    public static <T> T restore(String name, Supplier<T> restorer) {
        try {
            return restorer.get();
        } catch (SystemException e) {
            if (e.getErrorDetail().errorCode().code().equals(CommonErrorCode.RESTORE_ERROR.getCode().code())) {
                // 入れ子の復元で既に復元のエラーになった例外は、包み直すと内側のメッセージと原因が消えるので、そのまま投げる
                throw e;
            }
            throw toRestoreError(name, e);
        } catch (Exception e) {
            throw toRestoreError(name, e);
        }
    }

    /**
     * 復元の失敗のシステムの例外にする。
     *
     * @param name 集約か読み取りのモデルの名前
     * @param e    復元で出た例外
     * @return 復元の失敗のシステムの例外
     */
    private static SystemException toRestoreError(String name, Exception e) {
        // 保存した状態と原因の例外のメッセージには、個人情報を含みうる値が入る。例外は連鎖ごとログに出るので、値を残さない。
        // 集約の ID も、後に加わる集約で利用者を指す値になりうるので書かない（リクエストとの対応は、ログのトレース ID で追う）
        String debugMessage = "%s restore error: %s".formatted(name, e.getClass().getName());
        return SystemException.of(debugMessage, redact(e, Collections.newSetFromMap(new IdentityHashMap<>())),
                CommonErrorCode.RESTORE_ERROR);
    }

    /**
     * 例外を、元の例外の種類とスタックトレースだけを持つ例外に置き換える。
     *
     * <p>原因と抑制した例外も、再帰的に置き換える。
     *
     * @param throwable 置き換える例外
     * @param visited   置き換えた例外（輪になった連鎖で止まるため）
     * @return 置き換えた例外。例外がないか、既に置き換えた例外なら null
     */
    private static @Nullable RedactedException redact(@Nullable Throwable throwable, Set<Throwable> visited) {
        if (throwable == null || !visited.add(throwable)) {
            return null;
        }
        var redacted = new RedactedException(throwable.getClass().getName(), redact(throwable.getCause(), visited));
        redacted.setStackTrace(throwable.getStackTrace());
        for (var suppressed : throwable.getSuppressed()) {
            var redactedSuppressed = redact(suppressed, visited);
            if (redactedSuppressed != null) {
                redacted.addSuppressed(redactedSuppressed);
            }
        }
        return redacted;
    }

    /**
     * 伏せた例外
     *
     * <p>元の例外の種類をメッセージに持ち、元の例外のメッセージを持たない。スタックトレースは元の例外のものを入れる。
     */
    private static final class RedactedException extends RuntimeException {

        /**
         * シリアライズのバージョン
         */
        @Serial
        private static final long serialVersionUID = 1L;

        /**
         * コンストラクタ。
         *
         * @param typeName 元の例外の種類（クラスの完全修飾名）
         * @param cause    置き換えた原因。なければ null
         */
        private RedactedException(String typeName, @Nullable RedactedException cause) {
            super(typeName, cause, true, true);
        }
    }
}
