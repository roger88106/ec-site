package com.ecsite.architecture.sample.configprops;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 設定の型の検査の例：class の中に、record の設定の型を宣言する（規則に合う）
 *
 * <p>構成の検査が規則に合う例を違反にしないことを確認するための例であり、本番のコードではない。
 * 設定の型を囲むクラスは、record でなくても検査の対象にしない。
 */
public final class EnclosingClassOfProperties {

    /**
     * インスタンスを作らない。
     */
    private EnclosingClassOfProperties() {
    }

    /**
     * 囲まれた設定の型
     *
     * @param value 例の値
     */
    @ConfigurationProperties("example-enclosed")
    public record Properties(String value) {
    }
}
