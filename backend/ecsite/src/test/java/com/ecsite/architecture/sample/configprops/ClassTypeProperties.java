package com.ecsite.architecture.sample.configprops;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 設定の型の検査の例：設定の型が class である（規則に合わない）
 *
 * <p>構成の検査が違反を見つけられることを確認するための例であり、本番のコードではない。
 */
@ConfigurationProperties("example-class-type")
public class ClassTypeProperties {

    /**
     * 例の値
     */
    private String value;

    /**
     * 値を返す。
     *
     * @return 例の値
     */
    public String getValue() {
        return value;
    }

    /**
     * 値を設定する。
     *
     * @param value 例の値
     */
    public void setValue(String value) {
        this.value = value;
    }
}
