package com.ecsite.architecture.sample.systemproperty;

import org.springframework.core.env.Environment;
import org.springframework.core.env.PropertySource;

import java.util.Properties;

/**
 * system property の検査の例：system property でない値を読む（規則に合う）
 *
 * <p>構成の検査が規則に合う例を違反にしないことを確認するための例であり、本番のコードではない。
 */
public final class ReadsOtherProperties {

    /**
     * インスタンスを作らない。
     */
    private ReadsOtherProperties() {
    }

    /**
     * 真偽値だけを読む。設定の値を読むのでなく、切り替えに使う。
     *
     * @return 真偽値
     */
    static boolean flag() {
        return Boolean.getBoolean("example.flag");
    }

    /**
     * {@link Properties} の値を読む。
     *
     * @param properties 例の値の集まり
     * @return 値
     */
    static String fromProperties(Properties properties) {
        return properties.getProperty("example.key");
    }

    /**
     * Spring の {@link Environment} の値を読む。
     *
     * @param environment 環境
     * @return 値
     */
    static String fromEnvironment(Environment environment) {
        return environment.getProperty("example.key");
    }

    /**
     * Spring の {@link PropertySource} の値を読む。
     *
     * @param source 値の供給元
     * @return 値
     */
    static Object fromSource(PropertySource<?> source) {
        return source.getProperty("example.key");
    }
}
