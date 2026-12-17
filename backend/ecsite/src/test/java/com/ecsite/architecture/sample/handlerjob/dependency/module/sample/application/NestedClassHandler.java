package com.ecsite.architecture.sample.handlerjob.dependency.module.sample.application;

import com.ecsite.architecture.sample.handlerjob.dependency.module.sample.application.port.SampleRepository;
import com.ecsite.architecture.sample.handlerjob.dependency.module.sample.domain.SampleAggregate;
import org.springframework.context.event.EventListener;

/**
 * ハンドラーとジョブの依存の検査の例：対象のクラスの入れ子のクラスが port か集約を使う
 *
 * <p>構成の検査が違反を見つけられることを確認するための例であり、本番のコードではない。
 */
public class NestedClassHandler {

    /**
     * イベントを受ける。
     */
    @EventListener
    void handle() {
    }

    /**
     * 入れ子のクラス
     */
    public static class Inner {

        /**
         * 入れ子のクラスが使う port
         */
        SampleRepository repository;
    }

    /**
     * 集約を使う入れ子のクラス
     */
    public static class AggregateInner {

        /**
         * 入れ子のクラスが使う集約
         */
        SampleAggregate aggregate;
    }
}
