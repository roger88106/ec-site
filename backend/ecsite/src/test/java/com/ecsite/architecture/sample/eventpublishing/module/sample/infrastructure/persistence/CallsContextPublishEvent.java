package com.ecsite.architecture.sample.eventpublishing.module.sample.infrastructure.persistence;

import org.springframework.context.ApplicationContext;

/**
 * イベントの送り出しの検査の例：infrastructure のクラスが、ApplicationEventPublisher を継承した ApplicationContext の publishEvent を呼ぶ
 *
 * <p>構成の検査が違反を見つけられることを確認するための例であり、本番のコードではない。
 */
public class CallsContextPublishEvent {

    /**
     * アプリケーションの文脈
     */
    ApplicationContext context;

    /**
     * イベントを文脈から発行する。
     *
     * @param event イベント
     */
    void publish(Object event) {
        context.publishEvent(event);
    }
}
