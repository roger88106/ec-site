package com.ecsite.architecture.sample.handlerjob.dependency.module.sample.application;

import com.ecsite.architecture.sample.handlerjob.dependency.module.sample.domain.SampleCreatedEvent;
import com.ecsite.architecture.sample.handlerjob.dependency.module.sample.domain.SampleId;
import org.springframework.context.event.EventListener;

/**
 * ハンドラーとジョブの依存の検査の例：イベントの型と識別子の型だけを使うハンドラー（違反にならない）
 *
 * <p>構成の検査が違反を見つけられることを確認するための例であり、本番のコードではない。
 */
public class AllowedHandler {

    /**
     * 識別子
     */
    SampleId id;

    /**
     * イベントを受ける。
     *
     * @param event イベント
     */
    @EventListener
    void handle(SampleCreatedEvent event) {
    }
}
