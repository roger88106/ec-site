package com.ecsite.architecture.sample.systemproperty;

import java.util.Properties;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * system property の検査の例：system property を読む（規則に合わない）
 *
 * <p>構成の検査が違反を見つけられることを確認するための例であり、本番のコードではない。
 * 読む方法ごとに、読む場所（呼び出し、メソッド参照、ラムダ、static の初期化、入れ子のクラス）を変えてある。
 */
public final class ReadsSystemProperties {

    /**
     * static の項目の初期化で読む値
     */
    private static final String FROM_STATIC = System.getProperty("example.static");

    /**
     * インスタンスを作らない。
     */
    private ReadsSystemProperties() {
    }

    /**
     * 名前だけで読む。
     *
     * @return 値
     */
    static String get() {
        return System.getProperty("example.name");
    }

    /**
     * 既定値を付けて読む。
     *
     * @return 値
     */
    static String getWithDefault() {
        return System.getProperty("example.default", "fallback");
    }

    /**
     * 全ての system property を読む。
     *
     * @return 全ての system property
     */
    static Properties getAll() {
        return System.getProperties();
    }

    /**
     * 整数として読む。
     *
     * @return 整数の値
     */
    static Integer[] integers() {
        return new Integer[] {
                Integer.getInteger("example.int"),
                Integer.getInteger("example.int", 1),
                Integer.getInteger("example.int", Integer.valueOf(1))
        };
    }

    /**
     * 長整数として読む。
     *
     * @return 長整数の値
     */
    static Long[] longs() {
        return new Long[] {
                Long.getLong("example.long"),
                Long.getLong("example.long", 1L),
                Long.getLong("example.long", Long.valueOf(1L))
        };
    }

    /**
     * メソッド参照で読む。
     *
     * @return 読む関数
     */
    static Function<String, String> reference() {
        return System::getProperty;
    }

    /**
     * ラムダの中で読む。
     *
     * @return 読む関数
     */
    static Supplier<String> lambda() {
        return () -> System.getProperty("example.lambda");
    }

    /**
     * static の項目の初期化で読んだ値を返す。
     *
     * @return 値
     */
    static String fromStatic() {
        return FROM_STATIC;
    }

    /**
     * 入れ子のクラス：入れ子のクラスの中で読む。
     */
    public static final class Inner {

        /**
         * 入れ子のクラスの static の項目の初期化で読む値
         */
        private static final String NESTED_STATIC = System.getProperty("example.nested.static");

        /**
         * インスタンスを作らない。
         */
        private Inner() {
        }

        /**
         * 入れ子のクラスの中で読む。
         *
         * @return 値
         */
        static String get() {
            return System.getProperty("example.nested") + NESTED_STATIC;
        }
    }
}
