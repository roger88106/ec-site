package com.ecsite.architecture.sample.constraintviolation;

import org.postgresql.util.PSQLException;

import java.util.concurrent.Callable;

/**
 * 制約違反の例外の検査の例：Repository が、変数を使わずに PSQLException を catch で受ける
 *
 * <p>構成の検査が違反を見つけられることを確認するための例であり、本番のコードではない。
 */
public class CatchesWithoutVariable {

    /**
     * 例外の型を catch で受けて、何もしない。
     *
     * @param action 実行する処理
     * @throws Exception 受けた例外以外の失敗
     */
    void run(Callable<Void> action) throws Exception {
        try {
            action.call();
        } catch (PSQLException ignored) {
            // 受けるだけ
        }
    }
}
