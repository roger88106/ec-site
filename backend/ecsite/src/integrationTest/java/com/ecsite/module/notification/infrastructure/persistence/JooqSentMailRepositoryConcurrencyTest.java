package com.ecsite.module.notification.infrastructure.persistence;

import com.ecsite.common.model.id.OrderId;
import com.ecsite.module.notification.application.port.SentMailRepository;
import com.ecsite.support.config.IntegrationTest;
import org.jooq.DSLContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.ArrayList;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 送ったメールの記録のリポジトリの、同時に呼んだときの統合テスト
 *
 * <p>2 つのトランザクションが別のスレッドで動くので、コミットが必要で、テストのトランザクションは使わない。
 * テストが作った行は、テストの最後に削除する。
 */
@IntegrationTest
class JooqSentMailRepositoryConcurrencyTest {

    // ============================== 定数 ==============================

    /**
     * 送った日時
     */
    private static final Instant SENT_AT = Instant.parse("2026-10-07T15:30:00Z");

    /**
     * 待つ秒数の上限
     */
    private static final long TIMEOUT_SECONDS = 30;

    // ============================== Bean ==============================

    @Autowired
    SentMailRepository repository;

    @Autowired
    DSLContext dsl;

    @Autowired
    TransactionTemplate transactionTemplate;

    // ============================== テスト ==============================

    @Test
    @DisplayName("同じ注文と種類を 2 つのトランザクションで同時に記録しても、記録は 1 件だけで、記録できるのは 1 つだけ")
    void recordsOnceWhenCalledConcurrently() throws Exception {
        // 準備：同じ注文。2 つのトランザクションが両方とも記録の直前まで進むのを待ち合わせる
        var orderId = UUID.randomUUID();
        var bothReady = new CyclicBarrier(2);

        try (var executor = Executors.newFixedThreadPool(2)) {
            // 操作：2 つのトランザクションで、同時に記録する
            var futures = new ArrayList<Future<Boolean>>();
            for (var i = 0; i < 2; i++) {
                var recipient = "user" + i + "@example.com";
                futures.add(executor.submit(() -> transactionTemplate.execute(status -> {
                    awaitBoth(bothReady);
                    return repository.recordIfAbsent(new OrderId(orderId), SentMailRepository.Kind.SHIPMENT, recipient, SENT_AT);
                })));
            }

            // 確認：記録できたのは 1 つだけ、行は 1 件
            var results = new ArrayList<Boolean>();
            for (var future : futures) {
                results.add(future.get(TIMEOUT_SECONDS, TimeUnit.SECONDS));
            }
            assertThat(results).containsExactlyInAnyOrder(true, false);
            assertThat(dsl.fetchValue("select count(*) from notification.sent_mail where order_id = ?", orderId))
                    .isEqualTo(1L);
        } finally {
            dsl.execute("delete from notification.sent_mail where order_id = ?", orderId);
        }
    }

    // ============================== 補助 ==============================

    /**
     * もう 1 つのトランザクションも同じ時点に着くまで待つ。着かなければ失敗する。
     *
     * @param bothReady 2 つ分の待ち合わせ
     */
    private static void awaitBoth(CyclicBarrier bothReady) {
        try {
            bothReady.await(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new IllegalStateException("2 つのトランザクションが同じ時点に着かなかった", e);
        }
    }
}
