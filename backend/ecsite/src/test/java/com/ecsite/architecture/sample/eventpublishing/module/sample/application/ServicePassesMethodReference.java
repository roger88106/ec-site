package com.ecsite.architecture.sample.eventpublishing.module.sample.application;

import org.springframework.context.ApplicationEventPublisher;

import java.util.List;

/**
 * イベントの送り出しの検査の例：レベル B の application の service が、publishEvent をメソッド参照で渡す（規則に合う）
 *
 * <p>構成の検査が違反を見つけられることを確認するための例であり、本番のコードではない。
 */
public class ServicePassesMethodReference {

    /**
     * イベントを発行する部品
     */
    ApplicationEventPublisher publisher;

    /**
     * イベントの一覧を、メソッド参照で発行する。
     *
     * @param events イベントの一覧
     */
    void publishAll(List<Object> events) {
        events.forEach(publisher::publishEvent);
    }
}
