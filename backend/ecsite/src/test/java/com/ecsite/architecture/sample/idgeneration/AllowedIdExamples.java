package com.ecsite.architecture.sample.idgeneration;

import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * 識別子と乱数の生成の検査の例：domain の外で識別子を作る・読む例をまとめるクラス（規則に合う）
 *
 * <p>例は static の入れ子のクラスで、1 つのクラスに 1 つの場合を書く。検査には入れ子のクラスだけを渡すので、例をまとめるクラスは検査の対象にならない。
 *
 * <p>構成の検査が規則に合う例を違反にしないことを確認するための例であり、本番のコードではない。
 */
public final class AllowedIdExamples {

    /**
     * インスタンスを作らない。
     */
    private AllowedIdExamples() {
    }

    /**
     * 識別子と乱数の生成の検査の例：application の service に見立てたクラスが newId() を呼ぶ（規則に合う）
     */
    public static final class ServiceCallsNewId {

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
     * 識別子と乱数の生成の検査の例：application の service に見立てたクラスが、ラムダの中で newId() を呼ぶ（規則に合う）
     */
    public static final class ServiceCallsNewIdInLambda {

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
     * 識別子と乱数の生成の検査の例：application の service に見立てたクラスが newId をメソッド参照で使う（規則に合う）
     */
    public static final class ServiceReferencesNewId {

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
     * 識別子と乱数の生成の検査の例：infrastructure に見立てたクラスが newId() を呼ぶ（規則に合う）
     */
    public static final class RepositoryCallsNewId {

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
     * 識別子と乱数の生成の検査の例：UUID.fromString を呼ぶ（規則に合う）
     */
    public static final class ParsesUuid {

        /**
         * 例の関数。
         *
         * @param value UUID の文字列
         * @return UUID
         */
        UUID parse(String value) {
            return UUID.fromString(value);
        }
    }

    /**
     * 識別子と乱数の生成の検査の例：既にある UUID から識別子の型を作る（規則に合う）
     */
    public static final class CreatesFromUuid {

        /**
         * 例の関数。
         *
         * @param value UUID
         * @return 識別子
         */
        ExampleIdTypes.ExampleCartId create(UUID value) {
            return new ExampleIdTypes.ExampleCartId(value);
        }
    }

    /**
     * 識別子と乱数の生成の検査の例：識別子の型のコンストラクターを参照する（規則に合う）
     */
    public static final class ReferencesConstructor {

        /**
         * 例の関数。
         *
         * @return UUID から識別子を作る関数
         */
        Function<UUID, ExampleIdTypes.ExampleCartId> factory() {
            return ExampleIdTypes.ExampleCartId::new;
        }
    }
}
