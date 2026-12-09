package com.ecsite.module.notification.infrastructure.persistence;

import com.ecsite.common.model.id.OrderId;
import com.ecsite.module.notification.application.port.SentMailRepository;
import com.ecsite.support.async.Concurrently;
import com.ecsite.support.config.IntegrationTest;
import org.jooq.DSLContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 送ったメールの記録のリポジトリの、同時に呼んだときの統合テスト
 *
 * <p>2 つのトランザクションが別のスレッドで動くので、コミットが必要で、テストのトランザクションは使わない。
 * テストが作った行は削除しない。注文 ID がテストごとに違うので、他のテストのデータと重ならない。
 */
@IntegrationTest
class JooqSentMailRepositoryConcurrencyTest {

    // ============================== 定数 ==============================

    /**
     * 送った日時
     */
    private static final Instant SENT_AT = Instant.parse("2026-10-07T15:30:00Z");

    // ============================== Bean ==============================

    @Autowired
    SentMailRepository repository;

    @Autowired
    DSLContext dsl;

    @Autowired
    TransactionTemplate transactionTemplate;

    // ============================== テスト ==============================

    @Test
    @DisplayName("同じ注文と種類を 2 つのトランザクションで同時に記録しても、記録できるのは片方だけで、行は 1 件になる")
    void recordsOnceWhenCalledConcurrently() throws Exception {
        // 準備：同じ注文
        var orderId = UUID.randomUUID();

        // 操作：2 つのトランザクションで、同時に記録する
        var results = Concurrently.run(2, i -> transactionTemplate.execute(status ->
                repository.recordIfAbsent(new OrderId(orderId), SentMailRepository.Kind.SHIPMENT, "user" + i + "@example.com", SENT_AT)));

        // 確認：記録できたのは 1 つだけ、行は 1 件
        assertThat(results).containsExactlyInAnyOrder(true, false);
        assertThat(dsl.fetchValue("select count(*) from notification.sent_mail where order_id = ?", orderId))
                .isEqualTo(1L);
    }
}
