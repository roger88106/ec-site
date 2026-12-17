package com.ecsite.architecture.sample.configprops;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 設定の型の検査の例：static の定数に、自前の class の型が出る（規則に合う）
 *
 * <p>構成の検査が規則に合う例を違反にしないことを確認するための例であり、本番のコードではない。
 *
 * @param value 例の値
 */
@ConfigurationProperties("example-static-class-constant")
public record StaticClassConstantProperties(String value) {

    /**
     * static の定数に持つ、自前の class の型の値
     */
    static final Item DEFAULT_ITEM = new Item();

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
