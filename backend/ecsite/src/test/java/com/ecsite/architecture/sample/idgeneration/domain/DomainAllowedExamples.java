package com.ecsite.architecture.sample.idgeneration.domain;

import com.ecsite.architecture.sample.idgeneration.ExampleIdTypes;
import com.ecsite.common.model.base.DomainEvent;
import com.ecsite.common.model.base.EntityId;

import java.time.Instant;
import java.util.UUID;

/**
 * 識別子と乱数の生成の検査の例：domain で識別子を作らない例と、domain に置く識別子の型をまとめるクラス（規則に合う）
 *
 * <p>例は static の入れ子のクラスで、1 つのクラスに 1 つの場合を書く。検査には入れ子のクラスだけを渡すので、例をまとめるクラスは検査の対象にならない。
 *
 * <p>構成の検査が規則に合う例を違反にしないことを確認するための例であり、本番のコードではない。
 */
public final class DomainAllowedExamples {

    /**
     * インスタンスを作らない。
     */
    private DomainAllowedExamples() {
    }

    /**
     * 識別子と乱数の生成の検査の例：domain に置く識別子の型の newId() が UUID.randomUUID() を呼ぶ（規則に合う）
     *
     * @param value 識別子の値
     */
    public record ExampleOrderLineId(UUID value) implements EntityId {

        /**
         * 例の関数。
         *
         * @return 新しい識別子
         */
        static ExampleOrderLineId newId() {
            return new ExampleOrderLineId(UUID.randomUUID());
        }
    }

    /**
     * 識別子と乱数の生成の検査の例：domain のイベントが DomainEvent.newEventId() を呼ぶ（規則に合う）
     *
     * @param eventId    イベント ID
     * @param occurredAt 発生時刻
     */
    public record ExampleCartCreated(UUID eventId, Instant occurredAt) implements DomainEvent {

        /**
         * 例の関数。
         *
         * @param occurredAt 発生時刻
         * @return イベント
         */
        static ExampleCartCreated of(Instant occurredAt) {
            return new ExampleCartCreated(DomainEvent.newEventId(), occurredAt);
        }
    }

    /**
     * 識別子と乱数の生成の検査の例：record の項目 newId を持つ値に見立てた型
     *
     * <p>読む例（{@link ReadsNewIdComponent}）が参照する型で、このクラスは検査に渡さない。
     *
     * @param newId 識別子
     */
    public record Draft(ExampleIdTypes.ExampleCartId newId) {
    }

    /**
     * 識別子と乱数の生成の検査の例：項目 newId を持つ識別子の型
     *
     * <p>読む例（{@link ReadsNewIdComponentOfIdType}）が参照する型で、このクラスは検査に渡さない。
     *
     * @param value 識別子の値
     * @param newId 置き換え先の識別子
     */
    public record ReplacedId(UUID value, UUID newId) implements EntityId {
    }

    /**
     * 識別子と乱数の生成の検査の例：識別子の型でない型
     *
     * <p>呼ぶ例（{@link CallsNewIdOfNonIdType}）が参照する型で、このクラスは検査に渡さない。
     */
    public static final class Sequence {

        /**
         * 例の関数。
         *
         * @return 値
         */
        static int newId() {
            return 1;
        }
    }

    /**
     * 識別子と乱数の生成の検査の例：record の項目 newId を読む（規則に合う）
     */
    public static final class ReadsNewIdComponent {

        /**
         * 例の関数。
         *
         * @param draft 値
         * @return 識別子
         */
        ExampleIdTypes.ExampleCartId read(Draft draft) {
            return draft.newId();
        }
    }

    /**
     * 識別子と乱数の生成の検査の例：識別子の型の項目 newId を読む（規則に合う）
     */
    public static final class ReadsNewIdComponentOfIdType {

        /**
         * 例の関数。
         *
         * @param id 識別子
         * @return 置き換え先の識別子
         */
        UUID read(ReplacedId id) {
            return id.newId();
        }
    }

    /**
     * 識別子と乱数の生成の検査の例：識別子の型でない型の static の newId() を呼ぶ（規則に合う）
     */
    public static final class CallsNewIdOfNonIdType {

        /**
         * 例の関数。
         *
         * @return 値
         */
        int create() {
            return Sequence.newId();
        }
    }

    /**
     * 識別子と乱数の生成の検査の例：識別子の型の引数のある newId を呼ぶ（規則に合う）
     */
    public static final class CallsNewIdWithParameter {

        /**
         * 例の関数。
         *
         * @param value UUID の文字列
         * @return 識別子
         */
        ExampleIdTypes.ExampleCartId create(String value) {
            return ExampleIdTypes.ExampleCartId.newId(value);
        }
    }
}
