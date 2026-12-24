package com.ecsite.architecture.sample.eventpublishing.module.sample.infrastructure.persistence;

import org.springframework.context.ApplicationEvent;
import org.springframework.context.ApplicationEventPublisher;

/**
 * イベントの送り出しの検査の例：infrastructure のクラスが、ApplicationEvent を引数に取る publishEvent を呼ぶ
 *
 * <p>構成の検査が違反を見つけられることを確認するための例であり、本番のコードではない。
 */
public class CallsPublishApplicationEvent {

    /**
     * イベントを発行する部品
     */
    ApplicationEventPublisher publisher;

    /**
     * ApplicationEvent の引数を取る publishEvent で発行する。
     *
     * @param event イベント
     */
    void publish(ApplicationEvent event) {
        publisher.publishEvent(event);
    }
}
