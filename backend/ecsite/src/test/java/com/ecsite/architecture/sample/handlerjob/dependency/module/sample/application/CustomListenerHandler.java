package com.ecsite.architecture.sample.handlerjob.dependency.module.sample.application;

import com.ecsite.architecture.sample.handlerjob.dependency.module.sample.application.port.SampleRepository;

/**
 * ハンドラーとジョブの依存の検査の例：独自のリスナーのアノテーションを付けたクラスが port を使う
 *
 * <p>構成の検査が違反を見つけられることを確認するための例であり、本番のコードではない。
 */
public class CustomListenerHandler {

    /**
     * ハンドラーが使う port
     */
    SampleRepository repository;

    /**
     * イベントを受ける。
     */
    @CustomListener
    void handle() {
    }
}
