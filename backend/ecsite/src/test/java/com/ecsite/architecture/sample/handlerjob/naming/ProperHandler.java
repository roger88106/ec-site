package com.ecsite.architecture.sample.handlerjob.naming;

import org.springframework.context.event.EventListener;

/**
 * ハンドラーとジョブの名前の検査の例：リスナーのメソッドを持ち、名前が Handler で終わる（違反にならない）
 *
 * <p>構成の検査が違反を見つけられることを確認するための例であり、本番のコードではない。
 */
public class ProperHandler {

    /**
     * イベントを受ける。
     */
    @EventListener
    void handle() {
    }
}
