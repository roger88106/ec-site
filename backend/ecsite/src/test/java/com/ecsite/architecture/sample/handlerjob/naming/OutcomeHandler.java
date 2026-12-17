package com.ecsite.architecture.sample.handlerjob.naming;

import org.springframework.context.event.EventListener;

/**
 * ハンドラーとジョブの名前の検査の例：名前が Handler で終わるが、入れ子のクラス Listener がリスナーのメソッドを持つ
 *
 * <p>構成の検査が違反を見つけられることを確認するための例であり、本番のコードではない。
 */
public class OutcomeHandler {

    /**
     * リスナーのメソッドを持つ入れ子のクラス（名前が Handler で終わらない）
     */
    public static class Listener {

        /**
         * イベントを受ける。
         */
        @EventListener
        void handle() {
        }
    }
}
