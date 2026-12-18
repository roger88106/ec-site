package com.ecsite.architecture.sample.handlerjob.dependency.module.sample.application;

import com.ecsite.architecture.sample.handlerjob.dependency.module.sample.application.port.SampleRepository;
import org.springframework.context.event.EventListener;

/**
 * ハンドラーとジョブの依存の検査の例：リスナーのクラスが port を項目に持つ
 *
 * <p>構成の検査が違反を見つけられることを確認するための例であり、本番のコードではない。
 */
public class ListenerWithPortHandler {

    /**
     * ハンドラーが使う port
     */
    SampleRepository repository;

    /**
     * イベントを受ける。
     */
    @EventListener
    void handle() {
    }
}
