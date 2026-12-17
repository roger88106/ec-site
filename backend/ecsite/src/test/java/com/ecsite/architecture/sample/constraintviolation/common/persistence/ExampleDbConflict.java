package com.ecsite.architecture.sample.constraintviolation.common.persistence;

/**
 * 制約違反の例外の検査の例：common.persistence の、競合の判定のクラス（例外の型を直接使わない側が使う）
 *
 * <p>構成の検査が違反を見つけられることを確認するための例であり、本番のコードではない。
 */
public final class ExampleDbConflict {

    /**
     * インスタンスを作らない。
     */
    private ExampleDbConflict() {
    }

    /**
     * 競合かを返す。
     *
     * @param cause 受けた例外
     * @return 競合なら true
     */
    public static boolean isConflict(Throwable cause) {
        return new ExampleTranslator().isConstraintViolation(cause);
    }
}
