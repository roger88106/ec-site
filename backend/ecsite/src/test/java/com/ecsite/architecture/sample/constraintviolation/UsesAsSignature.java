package com.ecsite.architecture.sample.constraintviolation;

import org.jooq.exception.IntegrityConstraintViolationException;
import org.springframework.dao.DuplicateKeyException;

/**
 * 制約違反の例外の検査の例：service が、引数と戻り値の型に制約違反の例外を使う
 *
 * <p>構成の検査が違反を見つけられることを確認するための例であり、本番のコードではない。
 */
public class UsesAsSignature {

    /**
     * 引数の型と戻り値の型に、制約違反の例外を使う。
     *
     * @param cause 受け取る例外
     * @return 変換した例外
     */
    DuplicateKeyException convert(IntegrityConstraintViolationException cause) {
        return new DuplicateKeyException(cause.getMessage());
    }
}
