package com.ecsite.architecture.sample.eventpublishing.module.sample.application;

import org.springframework.context.ApplicationEventPublisher;

/**
 * イベントの送り出しの検査の例：レベル B の application の service が、publishEvent を呼ぶ（規則に合う）
 *
 * <p>構成の検査が違反を見つけられることを確認するための例であり、本番のコードではない。
 */
public class ServiceCallsPublishEvent {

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
