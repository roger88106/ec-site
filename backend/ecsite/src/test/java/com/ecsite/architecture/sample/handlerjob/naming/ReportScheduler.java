package com.ecsite.architecture.sample.handlerjob.naming;

import org.springframework.scheduling.annotation.Scheduled;

/**
 * ハンドラーとジョブの名前の検査の例：{@code @Scheduled} のメソッドを持つのに、名前が Scheduler で終わる
 *
 * <p>構成の検査が違反を見つけられることを確認するための例であり、本番のコードではない。
 */
public class ReportScheduler {

    /**
     * 定期的に動く。
     */
    @Scheduled(fixedDelay = 1000)
    void run() {
    }
}
