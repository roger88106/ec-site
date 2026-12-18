package com.ecsite.architecture.sample.handlerjob.naming;

import org.springframework.modulith.events.ApplicationModuleListener;

/**
 * ハンドラーとジョブの名前の検査の例：{@code @ApplicationModuleListener} のメソッドを持つのに、名前が Listener で終わる
 *
 * <p>構成の検査が違反を見つけられることを確認するための例であり、本番のコードではない。
 */
public class OrderListener {

    /**
     * イベントを受ける。
     */
    @ApplicationModuleListener
    void handle() {
    }
}
