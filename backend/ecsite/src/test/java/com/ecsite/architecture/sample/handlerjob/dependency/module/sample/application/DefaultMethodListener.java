package com.ecsite.architecture.sample.handlerjob.dependency.module.sample.application;

import org.springframework.context.event.EventListener;

/**
 * ハンドラーとジョブの依存の検査の例：リスナーのメソッドを default メソッドとして持つインターフェース
 *
 * <p>構成の検査が違反を見つけられることを確認するための例であり、本番のコードではない。
 */
public interface DefaultMethodListener {

    /**
     * イベントを受ける。
     */
    @EventListener
    default void handle() {
    }
}
