package com.ecsite.architecture.sample.constraintviolation;

import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;

/**
 * 制約違反の例外の検査の例：上位の例外を受けて、instanceof で制約違反の例外を見分ける
 *
 * <p>構成の検査が違反を見つけられることを確認するための例であり、本番のコードではない。
 */
public class ChecksInstanceof {

    /**
     * 重複のキーの例外かを返す。
     *
     * @param cause 受けた例外
     * @return 重複のキーの例外なら true
     */
    boolean isDuplicate(DataAccessException cause) {
        return cause instanceof DuplicateKeyException;
    }
}
