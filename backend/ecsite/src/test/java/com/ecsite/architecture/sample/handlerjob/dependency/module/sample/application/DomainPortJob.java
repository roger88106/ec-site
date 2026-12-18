package com.ecsite.architecture.sample.handlerjob.dependency.module.sample.application;

import com.ecsite.architecture.sample.handlerjob.dependency.module.sample.domain.tax.port.TaxDirectory;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * ハンドラーとジョブの依存の検査の例：ジョブが domain の port（名前が Repository でない）を使う
 *
 * <p>構成の検査が違反を見つけられることを確認するための例であり、本番のコードではない。
 */
public class DomainPortJob {

    /**
     * ジョブが使う domain の port
     */
    TaxDirectory directory;

    /**
     * 定期的に動く。
     */
    @Scheduled(fixedDelay = 1000)
    void run() {
    }
}
