package com.ecsite.architecture.sample.idgeneration;

import java.security.DrbgParameters;
import java.security.NoSuchAlgorithmException;
import java.security.NoSuchProviderException;
import java.security.SecureRandom;
import java.util.Random;
import java.util.SplittableRandom;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.random.RandomGenerator;
import java.util.random.RandomGenerator.JumpableGenerator;
import java.util.random.RandomGenerator.LeapableGenerator;
import java.util.random.RandomGenerator.SplittableGenerator;
import java.util.random.RandomGeneratorFactory;

/**
 * 識別子と乱数の生成の検査の例：乱数の生成器を返す標準のメソッドを呼ぶ例をまとめるクラス（規則に合わない）
 *
 * <p>例は static の入れ子のクラスで、1 つのクラスに 1 つの形だけを書く。検査には入れ子のクラスだけを渡すので、例をまとめるクラスは検査の対象にならない。
 *
 * <p>構成の検査が違反を見つけられることを確認するための例であり、本番のコードではない。
 */
public final class RandomMethodExamples {

    /**
     * 例で使う乱数のアルゴリズムの名前
     */
    private static final String ALGORITHM = "L64X128MixRandom";

    /**
     * インスタンスを作らない。
     */
    private RandomMethodExamples() {
    }

    /**
     * 識別子と乱数の生成の検査の例：ThreadLocalRandom.current() を呼ぶ（規則に合わない）
     */
    public static final class CallsThreadLocalRandomCurrent {

        /**
         * 例の関数。
         *
         * @return 乱数
         */
        RandomGenerator create() {
            return ThreadLocalRandom.current();
        }
    }

    /**
     * 識別子と乱数の生成の検査の例：ThreadLocalRandom::current をメソッド参照で使う（規則に合わない）
     */
    public static final class CallsThreadLocalRandomCurrentReference {

        /**
         * 例の関数。
         *
         * @return 乱数を得る関数
         */
        Supplier<ThreadLocalRandom> factory() {
            return ThreadLocalRandom::current;
        }
    }

    /**
     * 識別子と乱数の生成の検査の例：SecureRandom.getInstance("SHA1PRNG") を呼ぶ（規則に合わない）
     */
    public static final class CallsSecureRandomGetInstance {

        /**
         * 例の関数。
         *
         * @return 乱数
         * @throws NoSuchAlgorithmException アルゴリズムがない
         */
        SecureRandom create() throws NoSuchAlgorithmException {
            return SecureRandom.getInstance("SHA1PRNG");
        }
    }

    /**
     * 識別子と乱数の生成の検査の例：SecureRandom.getInstanceStrong() を呼ぶ（規則に合わない）
     */
    public static final class CallsSecureRandomGetInstanceStrong {

        /**
         * 例の関数。
         *
         * @return 乱数
         * @throws NoSuchAlgorithmException アルゴリズムがない
         */
        SecureRandom create() throws NoSuchAlgorithmException {
            return SecureRandom.getInstanceStrong();
        }
    }

    /**
     * 識別子と乱数の生成の検査の例：プロバイダーを指定する SecureRandom.getInstance("DRBG", "SUN") を呼ぶ（規則に合わない）
     */
    public static final class CallsSecureRandomGetInstanceWithProvider {

        /**
         * 例の関数。
         *
         * @return 乱数
         * @throws NoSuchAlgorithmException アルゴリズムがない
         * @throws NoSuchProviderException プロバイダーがない
         */
        SecureRandom create() throws NoSuchAlgorithmException, NoSuchProviderException {
            return SecureRandom.getInstance("DRBG", "SUN");
        }
    }

    /**
     * 識別子と乱数の生成の検査の例：パラメーターを渡す形の SecureRandom.getInstance を呼ぶ（規則に合わない）
     *
     * <p>呼ぶ形は SecureRandom.getInstance("DRBG", DrbgParameters.instantiation(...)) である。
     */
    public static final class CallsSecureRandomGetInstanceWithParameters {

        /**
         * 例の関数。
         *
         * @return 乱数
         * @throws NoSuchAlgorithmException アルゴリズムがない
         */
        SecureRandom create() throws NoSuchAlgorithmException {
            return SecureRandom.getInstance("DRBG", DrbgParameters.instantiation(128, DrbgParameters.Capability.NONE, new byte[] {1}));
        }
    }

    /**
     * 識別子と乱数の生成の検査の例：RandomGenerator.getDefault() を呼ぶ（規則に合わない）
     */
    public static final class CallsRandomGeneratorGetDefault {

        /**
         * 例の関数。
         *
         * @return 乱数
         */
        RandomGenerator create() {
            return RandomGenerator.getDefault();
        }
    }

    /**
     * 識別子と乱数の生成の検査の例：RandomGenerator.of("L64X128MixRandom") を呼ぶ（規則に合わない）
     */
    public static final class CallsRandomGeneratorOf {

        /**
         * 例の関数。
         *
         * @return 乱数
         */
        RandomGenerator create() {
            return RandomGenerator.of(ALGORITHM);
        }
    }

    /**
     * 識別子と乱数の生成の検査の例：RandomGenerator を継承した interface の SplittableGenerator.of(...) を呼ぶ（規則に合わない）
     */
    public static final class CallsSplittableGeneratorOf {

        /**
         * 例の関数。
         *
         * @return 乱数
         */
        SplittableGenerator create() {
            return SplittableGenerator.of(ALGORITHM);
        }
    }

    /**
     * 識別子と乱数の生成の検査の例：RandomGenerator を継承した interface の JumpableGenerator.of(...) を呼ぶ（規則に合わない）
     */
    public static final class CallsJumpableGeneratorOf {

        /**
         * 例の関数。
         *
         * @return 乱数
         */
        JumpableGenerator create() {
            return JumpableGenerator.of("Xoroshiro128PlusPlus");
        }
    }

    /**
     * 識別子と乱数の生成の検査の例：ファクトリーの RandomGeneratorFactory.of("L64X128MixRandom").create() を呼ぶ（規則に合わない）
     */
    public static final class CallsFactoryOfCreate {

        /**
         * 例の関数。
         *
         * @return 乱数
         */
        RandomGenerator create() {
            return RandomGeneratorFactory.of(ALGORITHM).create();
        }
    }

    /**
     * 識別子と乱数の生成の検査の例：RandomGeneratorFactory.getDefault().create() を呼ぶ（規則に合わない）
     */
    public static final class CallsFactoryGetDefaultCreate {

        /**
         * 例の関数。
         *
         * @return 乱数
         */
        RandomGenerator create() {
            return RandomGeneratorFactory.getDefault().create();
        }
    }

    /**
     * 識別子と乱数の生成の検査の例：注入したファクトリーの factory.create(long) を呼ぶ（規則に合わない）
     */
    public static final class CallsFactoryCreateWithSeed {

        /**
         * 注入したファクトリー
         */
        private final RandomGeneratorFactory<RandomGenerator> factory;

        /**
         * 例を作る。
         *
         * @param factory ファクトリー
         */
        public CallsFactoryCreateWithSeed(RandomGeneratorFactory<RandomGenerator> factory) {
            this.factory = factory;
        }

        /**
         * 例の関数。
         *
         * @return 乱数
         */
        RandomGenerator create() {
            return factory.create(1L);
        }
    }

    /**
     * 識別子と乱数の生成の検査の例：RandomGeneratorFactory::create をメソッド参照で使う（規則に合わない）
     */
    public static final class CallsFactoryCreateReference {

        /**
         * 例の関数。
         *
         * @return ファクトリーから乱数を作る関数
         */
        Function<RandomGeneratorFactory<RandomGenerator>, RandomGenerator> factory() {
            return RandomGeneratorFactory::create;
        }
    }

    /**
     * 識別子と乱数の生成の検査の例：Random.from(generator) を呼ぶ（規則に合わない）
     */
    public static final class CallsRandomFrom {

        /**
         * 注入した乱数
         */
        private final RandomGenerator generator;

        /**
         * 例を作る。
         *
         * @param generator 乱数
         */
        public CallsRandomFrom(RandomGenerator generator) {
            this.generator = generator;
        }

        /**
         * 例の関数。
         *
         * @return 乱数
         */
        Random create() {
            return Random.from(generator);
        }
    }

    /**
     * 識別子と乱数の生成の検査の例：注入した SplittableRandom の split() で新しい生成器を得る（規則に合わない）
     */
    public static final class CallsSplit {

        /**
         * 注入した乱数
         */
        private final SplittableRandom random;

        /**
         * 例を作る。
         *
         * @param random 乱数
         */
        public CallsSplit(SplittableRandom random) {
            this.random = random;
        }

        /**
         * 例の関数。
         *
         * @return 新しい乱数
         */
        SplittableRandom create() {
            return random.split();
        }
    }

    /**
     * 識別子と乱数の生成の検査の例：注入した JumpableGenerator の copy() を呼ぶ（規則に合わない）
     */
    public static final class CallsJumpableCopy {

        /**
         * 注入した乱数
         */
        private final JumpableGenerator generator;

        /**
         * 例を作る。
         *
         * @param generator 乱数
         */
        public CallsJumpableCopy(JumpableGenerator generator) {
            this.generator = generator;
        }

        /**
         * 例の関数。
         *
         * @return 新しい乱数
         */
        JumpableGenerator create() {
            return generator.copy();
        }
    }

    /**
     * 識別子と乱数の生成の検査の例：注入した JumpableGenerator の copyAndJump() を呼ぶ（規則に合わない）
     */
    public static final class CallsJumpableCopyAndJump {

        /**
         * 注入した乱数
         */
        private final JumpableGenerator generator;

        /**
         * 例を作る。
         *
         * @param generator 乱数
         */
        public CallsJumpableCopyAndJump(JumpableGenerator generator) {
            this.generator = generator;
        }

        /**
         * 例の関数。
         *
         * @return 新しい乱数
         */
        RandomGenerator create() {
            return generator.copyAndJump();
        }
    }

    /**
     * 識別子と乱数の生成の検査の例：注入した LeapableGenerator の copyAndLeap() を呼ぶ（規則に合わない）
     */
    public static final class CallsLeapableCopyAndLeap {

        /**
         * 注入した乱数
         */
        private final LeapableGenerator generator;

        /**
         * 例を作る。
         *
         * @param generator 乱数
         */
        public CallsLeapableCopyAndLeap(LeapableGenerator generator) {
            this.generator = generator;
        }

        /**
         * 例の関数。
         *
         * @return 新しい乱数
         */
        JumpableGenerator create() {
            return generator.copyAndLeap();
        }
    }
}
