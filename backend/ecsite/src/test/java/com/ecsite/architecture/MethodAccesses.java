package com.ecsite.architecture;

import com.tngtech.archunit.core.domain.JavaAccess;
import com.tngtech.archunit.core.domain.JavaClass;

import java.util.stream.Stream;

/**
 * 構成の検査の、メソッドの呼び出しとメソッド参照をまとめて読む補助
 *
 * <p>メソッド参照（{@code Foo::bar}）は呼び出しとは別に記録されるので、両方を同じ扱いで調べるときに使う。
 */
final class MethodAccesses {

    /**
     * インスタンスを作らない。
     */
    private MethodAccesses() {
    }

    /**
     * クラスの中のメソッドの呼び出しとメソッド参照を、1 つの Stream で返す。
     *
     * @param javaClass 調べるクラス
     * @return メソッドの呼び出しとメソッド参照
     */
    static Stream<JavaAccess<?>> fromSelf(JavaClass javaClass) {
        return Stream.<JavaAccess<?>>concat(
                javaClass.getMethodCallsFromSelf().stream(), javaClass.getMethodReferencesFromSelf().stream());
    }
}
