package com.ecsite.architecture.sample.idgeneration;

import com.ecsite.common.model.base.DomainEvent;
import com.ecsite.common.model.base.EntityId;

import java.time.Instant;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * 識別子と乱数の生成の検査の例：許可のない場所で UUID.randomUUID() を呼ぶ例をまとめるクラス（規則に合わない）
 *
 * <p>例は static の入れ子のクラスで、1 つのクラスに 1 つの形だけを書く。検査には入れ子のクラスだけを渡すので、例をまとめるクラスは検査の対象にならない。
 *
 * <p>構成の検査が違反を見つけられることを確認するための例であり、本番のコードではない。
 */
public final class UuidViolationExamples {

    /**
     * インスタンスを作らない。
     */
    private UuidViolationExamples() {
    }

    /**
     * 識別子と乱数の生成の検査の例：ラムダの中で UUID.randomUUID() を呼ぶ（規則に合わない）
     */
    public static final class CallsInLambda {

        /**
         * 例の関数。
         *
         * @return 識別子を作る関数
         */
        Supplier<UUID> lazy() {
            return () -> UUID.randomUUID();
        }
    }

    /**
     * 識別子と乱数の生成の検査の例：項目の初期化の式で UUID.randomUUID() を呼ぶ（規則に合わない）
     */
    public static final class InitializesField {

        /**
         * 例の項目
         */
        final UUID id = UUID.randomUUID();
    }

    /**
     * 識別子と乱数の生成の検査の例：static の初期化で UUID.randomUUID() を呼ぶ（規則に合わない）
     */
    public static final class InitializesStatically {

        /**
         * 例の定数
         */
        static final UUID ID = UUID.randomUUID();
    }

    /**
     * 識別子と乱数の生成の検査の例：識別子の型でない型の newId() が UUID.randomUUID() を呼ぶ（規則に合わない）
     *
     * @param value 値
     */
    public record NewIdOfNonIdType(UUID value) {

        /**
         * 例の関数。
         *
         * @return 値
         */
        static NewIdOfNonIdType newId() {
            return new NewIdOfNonIdType(UUID.randomUUID());
        }
    }

    /**
     * 識別子と乱数の生成の検査の例：識別子の型の newId() でないメソッドが UUID.randomUUID() を呼ぶ（規則に合わない）
     *
     * @param value 識別子の値
     */
    public record OtherMethodOfIdType(UUID value) implements EntityId {

        /**
         * 例の関数。
         *
         * @return 識別子
         */
        static OtherMethodOfIdType create() {
            return new OtherMethodOfIdType(UUID.randomUUID());
        }
    }

    /**
     * 識別子と乱数の生成の検査の例：識別子の型のコンストラクターが UUID.randomUUID() を呼ぶ（規則に合わない）
     *
     * @param value 識別子の値
     */
    public record ConstructorOfIdType(UUID value) implements EntityId {

        /**
         * 例のコンストラクター。
         */
        ConstructorOfIdType() {
            this(UUID.randomUUID());
        }
    }

    /**
     * 識別子と乱数の生成の検査の例：識別子の型の static でない newId() が UUID.randomUUID() を呼ぶ（規則に合わない）
     *
     * @param value 識別子の値
     */
    public record InstanceNewIdOfIdType(UUID value) implements EntityId {

        /**
         * 例の関数。
         *
         * @return 識別子
         */
        InstanceNewIdOfIdType newId() {
            return new InstanceNewIdOfIdType(UUID.randomUUID());
        }
    }

    /**
     * 識別子と乱数の生成の検査の例：識別子の型の引数のある newId が UUID.randomUUID() を呼ぶ（規則に合わない）
     *
     * @param value 識別子の値
     */
    public record NewIdWithParameterOfIdType(UUID value) implements EntityId {

        /**
         * 例の関数。
         *
         * @param count 使わない値
         * @return 識別子
         */
        static NewIdWithParameterOfIdType newId(int count) {
            return new NewIdWithParameterOfIdType(UUID.randomUUID());
        }
    }

    /**
     * 識別子と乱数の生成の検査の例：イベントの record の独自の newEventId() が UUID.randomUUID() を呼ぶ（規則に合わない）
     *
     * @param eventId    イベント ID
     * @param occurredAt 発生時刻
     */
    public record ExampleOwnEventIdEvent(UUID eventId, Instant occurredAt) implements DomainEvent {

        /**
         * 例の関数。
         *
         * @return イベント ID
         */
        public static UUID newEventId() {
            return UUID.randomUUID();
        }
    }
}
