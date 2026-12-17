package com.ecsite.architecture.sample.handlerjob.dependency.module.sample.application;

import com.ecsite.architecture.sample.handlerjob.dependency.module.sample.application.model.SampleView;
import com.ecsite.architecture.sample.handlerjob.dependency.module.sample.domain.SampleId;
import com.ecsite.common.error.CommonErrorCode;
import org.springframework.scheduling.annotation.Scheduled;

import java.time.Clock;
import java.time.Duration;

/**
 * ハンドラーとジョブの依存の検査の例：service と時計、エラーの定義、識別子、application/model の型、設定の型だけを使うジョブ（違反にならない）
 *
 * <p>構成の検査が違反を見つけられることを確認するための例であり、本番のコードではない。
 */
public class AllowedJob {

    /**
     * 入れ子の設定の型（{@code @ConfigurationProperties} は付けない）
     *
     * @param interval 間隔
     */
    public record Properties(Duration interval) {
    }

    /**
     * 設定の型
     */
    Properties properties;

    /**
     * ジョブが使う service
     */
    SampleService service;

    /**
     * 時計
     */
    Clock clock;

    /**
     * エラーの定義
     */
    CommonErrorCode errorCode;

    /**
     * 識別子
     */
    SampleId id;

    /**
     * application/model の型
     */
    SampleView view;

    /**
     * 定期的に動く。
     */
    @Scheduled(fixedDelay = 1000)
    void run() {
    }
}
