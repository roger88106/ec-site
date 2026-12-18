package com.ecsite.architecture.sample.configprops;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;

import java.util.List;
import java.util.Map;

/**
 * 設定の型の検査の例：設定の型と項目の型が record か enum で、JDK とライブラリーの型を使う（規則に合う）
 *
 * <p>構成の検査が規則に合う例を違反にしないことを確認するための例であり、本番のコードではない。
 *
 * @param name    例の名前
 * @param entries 例の項目の一覧
 * @param byName  例の項目の Map
 * @param array   例の項目の配列
 * @param mode    例の種類
 * @param size    例のライブラリーの型の項目
 */
@ConfigurationProperties("example-record-and-enum")
public record RecordAndEnumProperties(String name, List<Entry> entries, Map<String, Entry> byName, Entry[] array,
                                       Mode mode, DataSize size) {

    /**
     * 例の項目
     *
     * @param value 例の値
     */
    public record Entry(String value) {
    }

    /**
     * 例の種類
     */
    public enum Mode {
        FIRST
    }
}
