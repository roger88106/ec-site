package com.ecsite.architecture.sample.handlerjob.naming;

import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * ハンドラーとジョブの名前の検査の例：リスナーと {@code @Scheduled} のメソッドを両方持つのに、名前が Handler で終わる
 *
 * <p>構成の検査が違反を見つけられることを確認するための例であり、本番のコードではない。
 */
public class BothHandler {

    /**
     * イベントを受ける。
     */
    @EventListener
    void handle() {
    }

    /**
     * 定期的に動く。
     */
    @Scheduled(fixedDelay = 1000)
    void run() {
    }
}
