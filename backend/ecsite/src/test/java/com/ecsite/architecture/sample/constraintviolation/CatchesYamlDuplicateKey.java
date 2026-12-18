package com.ecsite.architecture.sample.constraintviolation;

import org.yaml.snakeyaml.constructor.DuplicateKeyException;

/**
 * 制約違反の例外の検査の例：YAML の読み込みのライブラリーにある、同じ単純名の DuplicateKeyException を catch で受ける（規則に合う）
 *
 * <p>構成の検査が違反を見つけられることを確認するための例であり、本番のコードではない。
 */
public class CatchesYamlDuplicateKey {

    /**
     * 例外を catch で受けて、包み直す。
     *
     * @param action 実行する処理
     */
    void run(Runnable action) {
        try {
            action.run();
        } catch (DuplicateKeyException e) {
            throw new IllegalStateException(e);
        }
    }
}
