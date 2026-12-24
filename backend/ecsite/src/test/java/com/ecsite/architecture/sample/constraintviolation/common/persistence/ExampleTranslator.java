package com.ecsite.architecture.sample.constraintviolation.common.persistence;

import org.postgresql.util.PSQLException;

/**
 * 制約違反の例外の検査の例：common.persistence の変換のクラス（制約違反の例外を使ってよい）
 *
 * <p>構成の検査が違反を見つけられることを確認するための例であり、本番のコードではない。
 */
public class ExampleTranslator {

    /**
     * 原因が PSQLException かを返す。
     *
     * @param cause 受けた例外
     * @return PSQLException なら true
     */
    public boolean isConstraintViolation(Throwable cause) {
        return cause instanceof PSQLException;
    }
}
