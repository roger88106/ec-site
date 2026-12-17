package com.ecsite.architecture.sample.handlerjob.naming;

import org.springframework.scheduling.annotation.Scheduled;

/**
 * ハンドラーとジョブの名前の検査の例：{@code @Scheduled} のメソッドを持ち、名前が Job で終わる。入れ子の設定の型を持つ（違反にならない）
 *
 * <p>構成の検査が違反を見つけられることを確認するための例であり、本番のコードではない。
 */
public class ProperJob {

    /**
     * 入れ子の設定の型（アノテーションのメソッドを持たないので、名前の規則の対象でない）
     *
     * @param interval 間隔
     */
    public record Properties(long interval) {
    }

    /**
     * 定期的に動く。
     */
    @Scheduled(fixedDelay = 1000)
    void run() {
    }
}
