package com.ecsite.architecture.sample.constraintviolation;

import org.springframework.dao.DataIntegrityViolationException;

/**
 * 制約違反の例外の検査の例：Repository が、変数を使って DataIntegrityViolationException を catch で受ける
 *
 * <p>構成の検査が違反を見つけられることを確認するための例であり、本番のコードではない。
 */
public class CatchesWithVariable {

    /**
     * 例外の型を catch で受けて、包み直す。
     *
     * @param action 実行する処理
     */
    void run(Runnable action) {
        try {
            action.run();
        } catch (DataIntegrityViolationException e) {
            throw new IllegalStateException(e);
        }
    }
}
