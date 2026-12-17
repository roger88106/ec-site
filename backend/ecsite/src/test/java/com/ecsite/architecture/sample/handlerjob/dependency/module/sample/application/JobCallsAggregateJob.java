package com.ecsite.architecture.sample.handlerjob.dependency.module.sample.application;

import com.ecsite.architecture.sample.handlerjob.dependency.module.sample.domain.SampleAggregate;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * ハンドラーとジョブの依存の検査の例：{@code @Scheduled} のクラスが集約のメソッドを呼ぶ
 *
 * <p>構成の検査が違反を見つけられることを確認するための例であり、本番のコードではない。
 */
public class JobCallsAggregateJob {

    /**
     * 定期的に動く。
     */
    @Scheduled(fixedDelay = 1000)
    void run() {
        touch(null);
    }

    /**
     * 集約のメソッドを呼ぶ。
     *
     * @param aggregate 集約
     */
    void touch(SampleAggregate aggregate) {
        aggregate.touch();
    }
}
