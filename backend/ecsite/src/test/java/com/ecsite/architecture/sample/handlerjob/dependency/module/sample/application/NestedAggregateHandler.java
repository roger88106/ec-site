package com.ecsite.architecture.sample.handlerjob.dependency.module.sample.application;

import com.ecsite.architecture.sample.handlerjob.dependency.module.sample.domain.SampleAggregate;
import org.springframework.context.event.EventListener;

/**
 * ハンドラーとジョブの依存の検査の例：ハンドラーが集約の入れ子の型を使う
 *
 * <p>構成の検査が違反を見つけられることを確認するための例であり、本番のコードではない。
 */
public class NestedAggregateHandler {

    /**
     * ハンドラーが使う集約の入れ子の型
     */
    SampleAggregate.Snapshot snapshot;

    /**
     * イベントを受ける。
     */
    @EventListener
    void handle() {
    }
}
