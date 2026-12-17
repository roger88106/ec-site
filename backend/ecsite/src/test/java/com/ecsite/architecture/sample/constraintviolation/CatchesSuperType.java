package com.ecsite.architecture.sample.constraintviolation;

import org.springframework.dao.DataAccessException;

/**
 * 制約違反の例外の検査の例：上位の DataAccessException を catch で受ける（規則に合う）
 *
 * <p>構成の検査が違反を見つけられることを確認するための例であり、本番のコードではない。
 */
public class CatchesSuperType {

    /**
     * 上位の例外を catch で受けて、包み直す。
     *
     * @param action 実行する処理
     */
    void run(Runnable action) {
        try {
            action.run();
        } catch (DataAccessException e) {
            throw new IllegalStateException(e);
        }
    }
}
