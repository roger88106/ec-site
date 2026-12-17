package com.ecsite.architecture.sample.eventpublishing.module.sample.infrastructure.mock;

import org.springframework.context.ApplicationEventPublisher;

/**
 * イベントの送り出しの検査の例：persistence でない infrastructure のパッケージのクラスが、publishEvent を呼ぶ
 *
 * <p>構成の検査が違反を見つけられることを確認するための例であり、本番のコードではない。
 */
public class CallsPublishEventOutsidePersistence {

    /**
     * イベントを発行する部品
     */
    ApplicationEventPublisher publisher;

    /**
     * イベントを直接発行する。
     *
     * @param event イベント
     */
    void publish(Object event) {
        publisher.publishEvent(event);
    }
}
