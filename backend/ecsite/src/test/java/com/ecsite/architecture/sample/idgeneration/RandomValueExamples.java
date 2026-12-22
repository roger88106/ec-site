package com.ecsite.architecture.sample.idgeneration;

import java.security.SecureRandom;
import java.util.function.DoubleSupplier;

/**
 * 識別子と乱数の生成の検査の例：乱数の値を得るだけの標準の static メソッドを呼ぶ例をまとめるクラス（規則に合わない）
 *
 * <p>例は static の入れ子のクラスで、1 つのクラスに 1 つの形だけを書く。検査には入れ子のクラスだけを渡すので、例をまとめるクラスは検査の対象にならない。
 *
 * <p>構成の検査が違反を見つけられることを確認するための例であり、本番のコードではない。
 */
public final class RandomValueExamples {

    /**
     * インスタンスを作らない。
     */
    private RandomValueExamples() {
    }

    /**
     * 識別子と乱数の生成の検査の例：Math.random() を呼ぶ（規則に合わない）
     */
    public static final class CallsMathRandom {

        /**
         * 例の関数。
         *
         * @return 乱数の値
         */
        double value() {
            return Math.random();
        }
    }

    /**
     * 識別子と乱数の生成の検査の例：StrictMath.random() を呼ぶ（規則に合わない）
     */
    public static final class CallsStrictMathRandom {

        /**
         * 例の関数。
         *
         * @return 乱数の値
         */
        double value() {
            return StrictMath.random();
        }
    }

    /**
     * 識別子と乱数の生成の検査の例：Math::random をメソッド参照で使う（規則に合わない）
     */
    public static final class CallsMathRandomReference {

        /**
         * 例の関数。
         *
         * @return 乱数の値を得る関数
         */
        DoubleSupplier factory() {
            return Math::random;
        }
    }

    /**
     * 識別子と乱数の生成の検査の例：StrictMath::random をメソッド参照で使う（規則に合わない）
     */
    public static final class CallsStrictMathRandomReference {

        /**
         * 例の関数。
         *
         * @return 乱数の値を得る関数
         */
        DoubleSupplier factory() {
            return StrictMath::random;
        }
    }

    /**
     * 識別子と乱数の生成の検査の例：SecureRandom.getSeed(int) を呼ぶ（規則に合わない）
     */
    public static final class CallsSecureRandomGetSeed {

        /**
         * 例の関数。
         *
         * @return シード値
         */
        byte[] value() {
            return SecureRandom.getSeed(16);
        }
    }
}
