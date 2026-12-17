package com.ecsite.architecture.sample.handlerjob.dependency.module.sample.domain;

/**
 * ハンドラーとジョブの依存の検査の例：イベントの型（使ってよい）。メソッドの引数に集約を持つ
 *
 * <p>構成の検査が違反を見つけられることを確認するための例であり、本番のコードではない。
 */
public record SampleCreatedEvent(SampleId id) {

    /**
     * 集約からイベントを作る。
     *
     * @param aggregate 集約
     * @return イベント
     */
    public static SampleCreatedEvent from(SampleAggregate aggregate) {
        return new SampleCreatedEvent(new SampleId("sample"));
    }
}
