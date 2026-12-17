package com.ecsite.architecture.sample.eventpublishing.module.sample.infrastructure.persistence;

import com.ecsite.common.model.base.AggregateRoot;
import com.ecsite.common.model.base.DomainEvents;
import org.springframework.context.ApplicationEventPublisher;

/**
 * イベントの送り出しの検査の例：infrastructure のクラスが、項目の ApplicationEventPublisher を DomainEvents に渡す（規則に合う）
 *
 * <p>構成の検査が違反を見つけられることを確認するための例であり、本番のコードではない。
 */
public class PassesPublisherToDomainEvents {

    /**
     * イベントを発行する部品
     */
    ApplicationEventPublisher publisher;

    /**
     * 集約のイベントを DomainEvents で発行する。
     *
     * @param aggregate 保存した集約
     */
    void publish(AggregateRoot aggregate) {
        DomainEvents.publish(publisher, aggregate);
    }
}
