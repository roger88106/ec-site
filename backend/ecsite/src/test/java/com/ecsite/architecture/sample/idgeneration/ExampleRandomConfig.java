package com.ecsite.architecture.sample.idgeneration;

import java.security.SecureRandom;
import java.util.function.Supplier;

/**
 * 識別子と乱数の生成の検査の例：乱数の Bean の設定に見立てたクラスが new SecureRandom() を書く（例外の一覧に入れると規則に合う）
 *
 * <p>このクラスの中と、中のラムダの中の new SecureRandom() は、例外の一覧に入れると規則に合う。内部クラス（{@link Inner}）と匿名クラス（{@link #ANONYMOUS}）の中の new SecureRandom() は、このクラスを例外の一覧に入れても規則に合わない。
 *
 * <p>構成の検査が、違反にしない場所（例外の一覧に入れたクラスと、その中のラムダ）と、違反にする場所（内部クラスと匿名クラス）を確認するための例であり、本番のコードではない。
 */
public final class ExampleRandomConfig {

    /**
     * 匿名クラスの中で new SecureRandom() を書く例
     *
     * <p>検査に渡すクラスは {@code ANONYMOUS.getClass()} で得る。
     */
    public static final Supplier<SecureRandom> ANONYMOUS = new Supplier<>() {

        @Override
        public SecureRandom get() {
            return new SecureRandom();
        }
    };

    /**
     * 例の関数。
     *
     * @return 乱数
     */
    SecureRandom create() {
        return new SecureRandom();
    }

    /**
     * 例の関数。ラムダの中で new SecureRandom() を書く。
     *
     * @return 乱数を作る関数
     */
    Supplier<SecureRandom> lazy() {
        return () -> new SecureRandom();
    }

    /**
     * 識別子と乱数の生成の検査の例：設定に見立てたクラスの内部クラスが new SecureRandom() を書く（規則に合わない）
     */
    public static final class Inner {

        /**
         * 例の関数。
         *
         * @return 乱数
         */
        SecureRandom create() {
            return new SecureRandom();
        }
    }
}
