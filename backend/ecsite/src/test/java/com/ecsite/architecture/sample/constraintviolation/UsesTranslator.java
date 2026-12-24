package com.ecsite.architecture.sample.constraintviolation;

import com.ecsite.architecture.sample.constraintviolation.common.persistence.ExampleTranslator;

/**
 * 制約違反の例外の検査の例：Repository が、変換のクラスを使う（規則に合う）
 *
 * <p>構成の検査が違反を見つけられることを確認するための例であり、本番のコードではない。
 */
public class UsesTranslator {

    /**
     * 使う変換のクラス
     */
    ExampleTranslator translator;
}
