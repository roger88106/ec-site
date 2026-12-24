package com.ecsite.architecture.sample.idgeneration;

import com.ecsite.common.model.base.EntityId;

import java.util.UUID;

/**
 * 識別子と乱数の生成の検査の例：新しい識別子を作るメソッドを持つ識別子の型をまとめるクラス（規則に合う）
 *
 * <p>構成の検査が規則に合う例を違反にしないことを確認するための例であり、本番のコードではない。
 */
public final class ExampleIdTypes {

    /**
     * インスタンスを作らない。
     */
    private ExampleIdTypes() {
    }

    /**
     * 識別子と乱数の生成の検査の例：カートの識別子に見立てた型の newId() が UUID.randomUUID() を呼ぶ（規則に合う）
     *
     * @param value 識別子の値
     */
    public record ExampleCartId(UUID value) implements EntityId {

        /**
         * 例の関数。
         *
         * @return 新しい識別子
         */
        public static ExampleCartId newId() {
            return new ExampleCartId(UUID.randomUUID());
        }

        /**
         * 例の関数。引数のある newId で、UUID は作らない。
         *
         * @param value UUID の文字列
         * @return 識別子
         */
        public static ExampleCartId newId(String value) {
            return new ExampleCartId(UUID.fromString(value));
        }
    }

    /**
     * 識別子と乱数の生成の検査の例：在庫の品目の識別子に見立てた型の newId() が UUID.randomUUID() を呼ぶ（規則に合う）
     *
     * @param value 識別子の値
     */
    public record ExampleStockItemId(UUID value) implements EntityId {

        /**
         * 例の関数。
         *
         * @return 新しい識別子
         */
        public static ExampleStockItemId newId() {
            return new ExampleStockItemId(UUID.randomUUID());
        }
    }
}
