package com.ecsite.architecture.sample.idgeneration;

import com.ecsite.common.model.base.DomainEvent;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * 識別子と乱数の生成の検査の例：イベントでないクラスが DomainEvent.newEventId() を呼ぶ例をまとめるクラス（規則に合わない）
 *
 * <p>例は static の入れ子のクラスで、1 つのクラスに 1 つの形だけを書く。検査には入れ子のクラスだけを渡すので、例をまとめるクラスは検査の対象にならない。
 *
 * <p>構成の検査が違反を見つけられることを確認するための例であり、本番のコードではない。
 */
public final class EventIdViolationExamples {

    /**
     * インスタンスを作らない。
     */
    private EventIdViolationExamples() {
    }

    /**
     * 識別子と乱数の生成の検査の例：イベント ID を作るメソッドで識別子の型の値を作る（規則に合わない）
     */
    public static final class CreatesIdWithNewEventId {

        /**
         * 例の関数。
         *
         * @return 識別子
         */
        ExampleIdTypes.ExampleCartId create() {
            return new ExampleIdTypes.ExampleCartId(DomainEvent.newEventId());
        }
    }

    /**
     * 識別子と乱数の生成の検査の例：newEventId をメソッド参照で使う（規則に合わない）
     */
    public static final class ReferencesNewEventId {

        /**
         * 例の関数。
         *
         * @return イベント ID を作る関数
         */
        Supplier<UUID> factory() {
            return DomainEvent::newEventId;
        }
    }

    /**
     * 識別子と乱数の生成の検査の例：ラムダの中で newEventId() を呼ぶ（規則に合わない）
     */
    public static final class CallsNewEventIdInLambda {

        /**
         * 例の関数。
         *
         * @return イベント ID を作る関数
         */
        Supplier<UUID> lazy() {
            return () -> DomainEvent.newEventId();
        }
    }
}
