package com.ecsite.architecture.sample.handlerjob.dependency.module.sample.application;

import com.ecsite.architecture.sample.handlerjob.dependency.module.sample.domain.SampleEntity;
import org.springframework.context.event.EventListener;

/**
 * ハンドラーとジョブの依存の検査の例：ハンドラーが集約でない entity を使う
 *
 * <p>構成の検査が違反を見つけられることを確認するための例であり、本番のコードではない。
 */
public class EntityHandler {

    /**
     * ハンドラーが使う entity
     */
    SampleEntity entity;

    /**
     * イベントを受ける。
     */
    @EventListener
    void handle() {
    }
}
