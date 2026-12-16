package com.ecsite.architecture.sample.handlerjob.dependency.module.sample.application;

import com.ecsite.architecture.sample.handlerjob.dependency.module.sample.application.port.SampleRepository;
import org.springframework.context.event.EventListener;

/**
 * ハンドラーとジョブの依存の検査の例：対象のクラスの入れ子のクラスが port を使う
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
}
