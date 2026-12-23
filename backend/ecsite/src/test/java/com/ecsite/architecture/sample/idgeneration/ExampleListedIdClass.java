package com.ecsite.architecture.sample.idgeneration;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * 識別子と乱数の生成の検査の例：識別子の型を持たない値を作るクラスに見立てたクラス（許可の一覧に入れると規則に合う）
 *
 * <p>このクラスの中と、中のラムダの中の UUID.randomUUID() は、許可の一覧に入れると規則に合う。入れ子のクラス（{@link Inner}）と匿名クラス（{@link #ANONYMOUS}）の中の呼び出しは、このクラスを許可の一覧に入れても規則に合わない。
 *
 * <p>構成の検査が、違反にしない場所と違反にする場所を確認するための例であり、本番のコードではない。
 */
public final class ExampleListedIdClass {

    /**
     * 匿名クラスの中で UUID.randomUUID() を呼ぶ例
     *
     * <p>検査に渡すクラスは {@code ANONYMOUS.getClass()} で得る。
     */
    public static final Supplier<UUID> ANONYMOUS = new Supplier<>() {

        @Override
        public UUID get() {
            return UUID.randomUUID();
        }
    };

    /**
     * 例の関数。
     *
     * @return 値
     */
    UUID create() {
        return UUID.randomUUID();
    }

    /**
     * 例の関数。ラムダの中で UUID.randomUUID() を呼ぶ。
     *
     * @return 値を作る関数
     */
    Supplier<UUID> lazy() {
        return () -> UUID.randomUUID();
    }

    /**
     * 識別子と乱数の生成の検査の例：見立てたクラスの入れ子のクラスが UUID.randomUUID() を呼ぶ（規則に合わない）
     */
    public static final class Inner {

        /**
         * 例の関数。
         *
         * @return 値
         */
        UUID create() {
            return UUID.randomUUID();
        }
    }
}
