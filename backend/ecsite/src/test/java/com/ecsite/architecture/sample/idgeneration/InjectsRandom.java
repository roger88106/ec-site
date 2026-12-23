package com.ecsite.architecture.sample.idgeneration;

import java.util.random.RandomGenerator;

/**
 * 識別子と乱数の生成の検査の例：注入した乱数を使う（規則に合う）
 *
 * <p>構成の検査が規則に合う例を違反にしないことを確認するための例であり、本番のコードではない。
 */
public final class InjectsRandom {

    /**
     * 注入した乱数
     */
    private final RandomGenerator random;

    /**
     * 例を作る。
     *
     * @param random 乱数
     */
    public InjectsRandom(RandomGenerator random) {
        this.random = random;
    }

    /**
     * 例の関数。
     *
     * @return 乱数の値
     */
    int create() {
        return random.nextInt(10);
    }
}
