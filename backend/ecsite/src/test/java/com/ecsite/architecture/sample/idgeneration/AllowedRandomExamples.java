package com.ecsite.architecture.sample.idgeneration;

import java.math.BigInteger;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.random.RandomGenerator;
import java.util.random.RandomGeneratorFactory;
import java.util.stream.IntStream;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;

/**
 * 識別子と乱数の生成の検査の例：乱数の生成器を直接作る・得る呼び出しがない例をまとめるクラス（規則に合う）
 *
 * <p>例は static の入れ子のクラスで、1 つのクラスに 1 つの場合を書く（同じ場合に当たる複数の呼び出しは、1 つのクラスにまとめる）。検査には入れ子のクラスだけを渡すので、例をまとめるクラスは検査の対象にならない。
 *
 * <p>構成の検査が規則に合う例を違反にしないことを確認するための例であり、本番のコードではない。
 */
public final class AllowedRandomExamples {

    /**
     * インスタンスを作らない。
     */
    private AllowedRandomExamples() {
    }

    /**
     * 識別子と乱数の生成の検査の例：注入した乱数の生成器の nextInt(bound)・nextLong()・ints()・nextBytes(byte[]) で値を得る（規則に合う）
     */
    public static final class GetsValuesFromInjectedGenerator {

        /**
         * 注入した乱数
         */
        private final RandomGenerator random;

        /**
         * 例を作る。
         *
         * @param random 乱数
         */
        public GetsValuesFromInjectedGenerator(RandomGenerator random) {
            this.random = random;
        }

        /**
         * 例の関数。nextInt(bound) で値を得る。
         *
         * @return 乱数の値
         */
        int nextInt() {
            return random.nextInt(10);
        }

        /**
         * 例の関数。nextLong() で値を得る。
         *
         * @return 乱数の値
         */
        long nextLong() {
            return random.nextLong();
        }

        /**
         * 例の関数。ints() で値の並びを得る。
         *
         * @return 乱数の値の並び
         */
        IntStream ints() {
            return random.ints();
        }

        /**
         * 例の関数。nextBytes(byte[]) で値を得る。
         *
         * @return 乱数の値
         */
        byte[] nextBytes() {
            byte[] bytes = new byte[16];
            random.nextBytes(bytes);
            return bytes;
        }
    }

    /**
     * 識別子と乱数の生成の検査の例：注入した SecureRandom の generateSeed(int)・setSeed(long)・reseed() を呼ぶ（規則に合う）
     */
    public static final class UsesInjectedSecureRandom {

        /**
         * 注入した乱数
         */
        private final SecureRandom random;

        /**
         * 例を作る。
         *
         * @param random 乱数
         */
        public UsesInjectedSecureRandom(SecureRandom random) {
            this.random = random;
        }

        /**
         * 例の関数。generateSeed(int) でシード値を得る。
         *
         * @return シード値
         */
        byte[] generateSeed() {
            return random.generateSeed(16);
        }

        /**
         * 例の関数。setSeed(long) で状態を変える。
         */
        void setSeed() {
            random.setSeed(1L);
        }

        /**
         * 例の関数。reseed() で状態を変える。
         */
        void reseed() {
            random.reseed();
        }
    }

    /**
     * 識別子と乱数の生成の検査の例：乱数の型を引数・項目の型として受け取るだけ（規則に合う）
     */
    public static final class ReceivesGenerator {

        /**
         * 受け取った乱数
         */
        private final RandomGenerator random;

        /**
         * 例を作る。
         *
         * @param random 乱数
         */
        public ReceivesGenerator(RandomGenerator random) {
            this.random = random;
        }

        /**
         * 例の関数。
         *
         * @return 乱数の説明
         */
        String describe() {
            return String.valueOf(random);
        }
    }

    /**
     * 識別子と乱数の生成の検査の例：乱数の型を参照するだけ（RandomGenerator.class、instanceof、キャスト、new Random[3]。規則に合う）
     */
    public static final class RefersToRandomType {

        /**
         * 例の関数。RandomGenerator.class を参照する。
         *
         * @return 乱数の型
         */
        Class<RandomGenerator> type() {
            return RandomGenerator.class;
        }

        /**
         * 例の関数。instanceof で型を調べる。
         *
         * @param value 調べる値
         * @return 乱数なら true
         */
        boolean isGenerator(Object value) {
            return value instanceof RandomGenerator;
        }

        /**
         * 例の関数。乱数の型にキャストする。
         *
         * @param value キャストする値
         * @return 乱数
         */
        RandomGenerator cast(Object value) {
            return (RandomGenerator) value;
        }

        /**
         * 例の関数。乱数の型の配列を作る。
         *
         * @return 要素が null の配列
         */
        Random[] array() {
            return new Random[3];
        }
    }

    /**
     * 識別子と乱数の生成の検査の例：ファクトリーを得る・調べるだけ（規則に合う）
     *
     * <p>RandomGeneratorFactory.of(...)・getDefault()・all() と、ファクトリーの name() を呼ぶ。
     */
    public static final class InspectsFactory {

        /**
         * 例の関数。RandomGeneratorFactory.of(...) でファクトリーを得る。
         *
         * @return ファクトリー
         */
        RandomGeneratorFactory<RandomGenerator> of() {
            return RandomGeneratorFactory.of("L64X128MixRandom");
        }

        /**
         * 例の関数。RandomGeneratorFactory.getDefault() でファクトリーを得る。
         *
         * @return ファクトリー
         */
        RandomGeneratorFactory<RandomGenerator> getDefault() {
            return RandomGeneratorFactory.getDefault();
        }

        /**
         * 例の関数。RandomGeneratorFactory.all() とファクトリーの name() で、ファクトリーの名前を調べる。
         *
         * @return ファクトリーの名前
         */
        List<String> names() {
            return RandomGeneratorFactory.all().map(RandomGeneratorFactory::name).toList();
        }
    }

    /**
     * 識別子と乱数の生成の検査の例：注入した生成器を、Collections.shuffle(list, random)・new BigInteger(bits, random) に渡す（規則に合う）
     */
    public static final class PassesInjectedGenerator {

        /**
         * 注入した乱数
         */
        private final Random random;

        /**
         * 例を作る。
         *
         * @param random 乱数
         */
        public PassesInjectedGenerator(Random random) {
            this.random = random;
        }

        /**
         * 例の関数。Collections.shuffle(list, random) に渡す。
         *
         * @param list 並べ替える一覧
         */
        void shuffle(List<String> list) {
            Collections.shuffle(list, random);
        }

        /**
         * 例の関数。new BigInteger(bits, random) に渡す。
         *
         * @return 乱数の値
         */
        BigInteger bigInteger() {
            return new BigInteger(64, random);
        }
    }

    /**
     * 識別子と乱数の生成の検査の例：Collections.shuffle(List) を呼ぶ（規則に合う）
     */
    public static final class ShufflesWithSharedRandom {

        /**
         * 例の関数。
         *
         * @param list 並べ替える一覧
         */
        void shuffle(List<String> list) {
            Collections.shuffle(list);
        }
    }

    /**
     * 識別子と乱数の生成の検査の例：KeyGenerator.getInstance("AES").generateKey() を呼ぶ（規則に合う）
     */
    public static final class GeneratesKey {

        /**
         * 例の関数。
         *
         * @return 鍵
         * @throws NoSuchAlgorithmException アルゴリズムがない
         */
        SecretKey generate() throws NoSuchAlgorithmException {
            return KeyGenerator.getInstance("AES").generateKey();
        }
    }

    /**
     * 識別子と乱数の生成の検査の例：注入した生成器を返すアプリのクラス（getter を持つ）
     *
     * <p>呼ぶ例（{@link CallsAppGetter}）が参照する型で、このクラスは検査に渡さない。
     */
    public static final class GeneratorHolder {

        /**
         * 注入した乱数
         */
        private final RandomGenerator random;

        /**
         * 例を作る。
         *
         * @param random 乱数
         */
        public GeneratorHolder(RandomGenerator random) {
            this.random = random;
        }

        /**
         * 注入した乱数を返す。
         *
         * @return 乱数
         */
        public RandomGenerator random() {
            return random;
        }
    }

    /**
     * 識別子と乱数の生成の検査の例：アプリのクラスの、注入した生成器を返すメソッド（getter）を呼ぶ（規則に合う）
     */
    public static final class CallsAppGetter {

        /**
         * 注入した、生成器を持つクラス
         */
        private final GeneratorHolder holder;

        /**
         * 例を作る。
         *
         * @param holder 生成器を持つクラス
         */
        public CallsAppGetter(GeneratorHolder holder) {
            this.holder = holder;
        }

        /**
         * 例の関数。
         *
         * @return 乱数
         */
        RandomGenerator create() {
            return holder.random();
        }
    }
}
