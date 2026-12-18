package com.ecsite.architecture.sample.handlerjob.dependency.module.sample.application;

import com.ecsite.architecture.sample.handlerjob.dependency.module.sample.domain.SampleBaseAggregate;
import org.springframework.context.event.EventListener;

/**
 * ハンドラーとジョブの依存の検査の例：ハンドラーが、基底クラスを継承した集約を使う
 *
 * <p>構成の検査が違反を見つけられることを確認するための例であり、本番のコードではない。
 */
public class BaseClassAggregateHandler {

    /**
     * ハンドラーが使う集約
     */
    SampleBaseAggregate aggregate;

    /**
     * イベントを受ける。
     */
    @EventListener
    void handle() {
    }
}
