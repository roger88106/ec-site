package com.ecsite.architecture.sample.configprops;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 設定の型の検査の例：項目の record が、さらに自前の class を項目に持つ（規則に合わない）
 *
 * <p>構成の検査が違反を見つけられることを確認するための例であり、本番のコードではない。
 *
 * @param child 例の入れ子の record
 */
@ConfigurationProperties("example-nested-record-class")
public record NestedRecordClassProperties(Child child) {

    /**
     * 例の入れ子の record
     *
     * @param item 例の項目
     */
    public record Child(Item item) {
    }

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
