package com.ecsite.architecture.sample.systemproperty;

/**
 * system property の検査の例：許可の一覧に入れる側のクラス（規則に合う）
 *
 * <p>構成の検査が、許可の一覧のクラスと、その入れ子のクラスを違反にしないことを確認するための例であり、本番のコードではない。
 * 検査には、このクラスを許可の一覧に入れて当てる。
 */
public final class ReadsAsAllowedClass {

    /**
     * インスタンスを作らない。
     */
    private ReadsAsAllowedClass() {
    }

    /**
     * system property を読む。
     *
     * @return 値
     */
    static String get() {
        return System.getProperty("example.allowed");
    }

    /**
     * 入れ子のクラス：許可の一覧のクラスに入れ子になったクラスが読む。
     */
    public static final class Inner {

        /**
         * インスタンスを作らない。
         */
        private Inner() {
        }

        /**
         * system property を読む。
         *
         * @return 値
         */
        static String get() {
            return System.getProperty("example.allowed.nested");
        }
    }
}
