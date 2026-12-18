package com.ecsite.architecture;

import com.tngtech.archunit.core.domain.JavaClass;

import java.util.Optional;
import java.util.function.Predicate;

/**
 * 構成の検査の、外側のクラスをたどる補助
 *
 * <p>入れ子のクラスは、外側のクラスの扱いに合わせる検査で使う。
 */
final class EnclosingClasses {

    /**
     * インスタンスを作らない。
     */
    private EnclosingClasses() {
    }

    /**
     * 自分か外側のクラスのどれかが、条件に合うかを返す。
     *
     * @param javaClass 調べるクラス
     * @param condition クラスの条件
     * @return 自分か外側のクラスのどれかが条件に合えば true
     */
    static boolean anySelfOrEnclosing(JavaClass javaClass, Predicate<JavaClass> condition) {
        for (Optional<JavaClass> current = Optional.of(javaClass); current.isPresent(); current = current.get().getEnclosingClass()) {
            if (condition.test(current.get())) {
                return true;
            }
        }
        return false;
    }
}
