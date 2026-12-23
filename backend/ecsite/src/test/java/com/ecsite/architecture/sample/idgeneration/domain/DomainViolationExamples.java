package com.ecsite.architecture.sample.idgeneration.domain;

import com.ecsite.architecture.sample.idgeneration.ExampleIdTypes;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * 識別子と乱数の生成の検査の例：domain で識別子を作る例をまとめるクラス（規則に合わない）
 *
 * <p>例は static の入れ子のクラスで、1 つのクラスに 1 つの形だけを書く。検査には入れ子のクラスだけを渡すので、例をまとめるクラスは検査の対象にならない。
 *
 * <p>構成の検査が違反を見つけられることを確認するための例であり、本番のコードではない。
 */
public final class DomainViolationExamples {

    /**
     * インスタンスを作らない。
     */
    private DomainViolationExamples() {
    }

    /**
     * 識別子と乱数の生成の検査の例：集約に見立てたクラスが newId() を呼ぶ（規則に合わない）
     */
    public static final class CartCallsNewId {

        /**
         * 例の関数。
         *
         * @return 識別子
         */
        ExampleIdTypes.ExampleCartId create() {
            return ExampleIdTypes.ExampleCartId.newId();
        }
    }

    /**
     * 識別子と乱数の生成の検査の例：集約に見立てたクラスが newId をメソッド参照で使う（規則に合わない）
     */
    public static final class CartReferencesNewId {

        /**
         * 例の関数。
         *
         * @return 識別子を作る関数
         */
        Supplier<ExampleIdTypes.ExampleCartId> factory() {
            return ExampleIdTypes.ExampleCartId::newId;
        }
    }

    /**
     * 識別子と乱数の生成の検査の例：domain のラムダの中で newId() を呼ぶ（規則に合わない）
     */
    public static final class CallsNewIdInLambda {

        /**
         * 例の関数。
         *
         * @return 識別子を作る関数
         */
        Supplier<ExampleIdTypes.ExampleCartId> lazy() {
            return () -> ExampleIdTypes.ExampleCartId.newId();
        }
    }

    /**
     * 識別子と乱数の生成の検査の例：ファクトリーに見立てたクラスが newId() を呼ぶ（規則に合わない）
     */
    public static final class FactoryCallsNewId {

        /**
         * 例の関数。
         *
         * @return 識別子
         */
        ExampleIdTypes.ExampleStockItemId create() {
            return ExampleIdTypes.ExampleStockItemId.newId();
        }
    }

    /**
     * 識別子と乱数の生成の検査の例：domain で UUID.randomUUID() から識別子の型を作る（規則に合わない）
     */
    public static final class CreatesIdWithRandomUuid {

        /**
         * 例の関数。
         *
         * @return 識別子
         */
        ExampleIdTypes.ExampleCartId create() {
            return new ExampleIdTypes.ExampleCartId(UUID.randomUUID());
        }
    }
}
