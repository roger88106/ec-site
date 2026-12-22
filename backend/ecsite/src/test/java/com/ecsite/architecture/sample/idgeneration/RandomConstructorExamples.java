package com.ecsite.architecture.sample.idgeneration;

import java.security.SecureRandom;
import java.util.Random;
import java.util.SplittableRandom;
import java.util.function.Supplier;
import java.util.random.RandomGenerator;

/**
 * 識別子と乱数の生成の検査の例：乱数の型のコンストラクターを呼ぶ例をまとめるクラス（規則に合わない）
 *
 * <p>例は static の入れ子のクラスで、1 つのクラスに 1 つの形だけを書く。検査には入れ子のクラスだけを渡すので、例をまとめるクラスは検査の対象にならない。
 *
 * <p>構成の検査が違反を見つけられることを確認するための例であり、本番のコードではない。
 */
public final class RandomConstructorExamples {

    /**
     * インスタンスを作らない。
     */
    private RandomConstructorExamples() {
    }

    /**
     * 識別子と乱数の生成の検査の例：new SplittableRandom() を書く（規則に合わない）
     */
    public static final class CreatesSplittableRandom {

        /**
         * 例の関数。
         *
         * @return 乱数
         */
        SplittableRandom create() {
            return new SplittableRandom();
        }
    }

    /**
     * 識別子と乱数の生成の検査の例：new SplittableRandom(long) を書く（規則に合わない）
     */
    public static final class CreatesSplittableRandomWithSeed {

        /**
         * 例の関数。
         *
         * @return 乱数
         */
        SplittableRandom create() {
            return new SplittableRandom(1L);
        }
    }

    /**
     * 識別子と乱数の生成の検査の例：SplittableRandom::new をコンストラクター参照で使う（規則に合わない）
     */
    public static final class CreatesSplittableRandomReference {

        /**
         * 例の関数。
         *
         * @return 乱数を作る関数
         */
        Supplier<SplittableRandom> factory() {
            return SplittableRandom::new;
        }
    }

    /**
     * 識別子と乱数の生成の検査の例：アプリで定義した、Random を継承する乱数の型（コンストラクターの super() は規則に合わない）
     *
     * <p>このクラスだけを検査に渡すと、コンストラクターの中の {@code super()}（Random のコンストラクターの呼び出し）を確認することになる。
     */
    public static final class MyRandom extends Random {

        /**
         * シリアライズのバージョン
         */
        private static final long serialVersionUID = 1L;

        /**
         * 乱数を作る。
         */
        public MyRandom() {
            super();
        }
    }

    /**
     * 識別子と乱数の生成の検査の例：アプリで定義した、RandomGenerator を実装する乱数の型
     *
     * <p>作る例（{@link CreatesMyGen}）が参照する型で、このクラスは検査に渡さない。
     */
    public static final class MyGen implements RandomGenerator {

        /**
         * {@inheritDoc}
         */
        @Override
        public long nextLong() {
            return 0L;
        }
    }

    /**
     * 識別子と乱数の生成の検査の例：アプリで定義した、Random を継承する型の new MyRandom() を書く（規則に合わない）
     *
     * <p>このクラスだけを検査に渡すと、作る側の {@code new} を確認することになる（{@link MyRandom} の中の {@code super()} は確認しない）。
     */
    public static final class CreatesMyRandom {

        /**
         * 例の関数。
         *
         * @return 乱数
         */
        Random create() {
            return new MyRandom();
        }
    }

    /**
     * 識別子と乱数の生成の検査の例：アプリで定義した、RandomGenerator を実装する型の new MyGen() を書く（規則に合わない）
     *
     * <p>このクラスだけを検査に渡すと、作る側の {@code new} を確認することになる。
     */
    public static final class CreatesMyGen {

        /**
         * 例の関数。
         *
         * @return 乱数
         */
        RandomGenerator create() {
            return new MyGen();
        }
    }

    /**
     * 識別子と乱数の生成の検査の例：匿名のサブクラス new Random() { ... } を書く（規則に合わない）
     *
     * <p>このクラスだけを検査に渡すと、匿名のサブクラスを作る {@code new} を確認することになる（匿名のクラスの中の {@code super()} は確認しない）。
     */
    public static final class CreatesAnonymousRandom {

        /**
         * 例の関数。
         *
         * @return 乱数
         */
        Random create() {
            return new Random() {
            };
        }
    }

    /**
     * 識別子と乱数の生成の検査の例：ラムダの中で new SecureRandom() を書く（規則に合わない）
     *
     * <p>ラムダの本体は同じクラスのメソッドになるので、このクラスだけを検査に渡すと、ラムダの中の {@code new} を確認することになる。
     */
    public static final class CreatesSecureRandomInLambda {

        /**
         * 例の関数。
         *
         * @return 乱数を作る関数
         */
        Supplier<SecureRandom> lazy() {
            return () -> new SecureRandom();
        }
    }
}
