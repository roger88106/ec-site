package com.ecsite.architecture.sample.handlerjob.dependency.module.sample.application;

import org.springframework.context.event.EventListener;

/**
 * ハンドラーとジョブの依存の検査の例：リスナーのメソッドを持つ親のクラス
 *
 * <p>構成の検査が違反を見つけられることを確認するための例であり、本番のコードではない。
 */
public abstract class BaseHandler {

    /**
     * イベントを受ける。
     */
    @EventListener
    void handle() {
    }
}
