package com.ecsite.architecture.sample.constraintviolation;

import org.springframework.dao.DuplicateKeyException;

/**
 * 制約違反の例外の検査の例：service が、throws に制約違反の例外を書く
 *
 * <p>構成の検査が違反を見つけられることを確認するための例であり、本番のコードではない。
 */
public class UsesInThrows {

    /**
     * 何もしない。
     *
     * @throws DuplicateKeyException 宣言だけ
     */
    void run() throws DuplicateKeyException {
    }
}
