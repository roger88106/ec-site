package com.ecsite.architecture.sample.configprops;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 設定の型の検査の例：enum が、コンストラクターで自前の class を受け取る（規則に合う）
 *
 * <p>構成の検査が規則に合う例を違反にしないことを確認するための例であり、本番のコードではない。
 *
 * @param mode 例の種類
 */
@ConfigurationProperties("example-enum-class-field")
public record EnumWithClassFieldProperties(Mode mode) {

    /**
     * 例の種類。項目に自前の class を持つが、enum の項目は設定の値でない。
     */
    public enum Mode {
        FIRST(new Item());

        /**
         * 例の項目
         */
        private final Item item;

        /**
         * 種類を作る。
         *
         * @param item 例の項目
         */
        Mode(Item item) {
            this.item = item;
        }

        /**
         * 項目を返す。
         *
         * @return 例の項目
         */
        Item item() {
            return item;
        }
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
