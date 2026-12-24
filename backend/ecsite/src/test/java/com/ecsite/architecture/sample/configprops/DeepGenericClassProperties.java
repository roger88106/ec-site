package com.ecsite.architecture.sample.configprops;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;
import java.util.Map;

/**
 * 設定の型の検査の例：record の設定の型の項目が、総称型の引数の 2 階層目に自前の class を持つ（規則に合わない）
 *
 * <p>構成の検査が違反を見つけられることを確認するための例であり、本番のコードではない。
 *
 * @param items 例の項目
 */
@ConfigurationProperties("example-deep-generic")
public record DeepGenericClassProperties(Map<String, List<Item>> items) {

    /**
     * 例の項目（record でも enum でもない）
     */
    public static class Item {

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
}
