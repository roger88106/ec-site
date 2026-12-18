package com.ecsite.architecture.sample.handlerjob.dependency.module.sample.application;

import com.ecsite.architecture.sample.handlerjob.dependency.module.sample.application.port.SampleRepository;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * ハンドラーとジョブの依存の検査の例：{@code @Scheduled} を 2 つ付けたメソッド（クラスファイルでは {@code @Schedules}）を持つクラスが port を使う
 *
 * <p>構成の検査が違反を見つけられることを確認するための例であり、本番のコードではない。
 */
public class RepeatedScheduleJob {

    /**
     * ジョブが使う port
     */
    SampleRepository repository;

    /**
     * 2 つの間隔で動く。
     */
    @Scheduled(fixedDelay = 1000)
    @Scheduled(fixedDelay = 2000)
    void run() {
    }
}
