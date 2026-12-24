package com.ecsite.config.event;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.modulith.events.IncompleteEventPublications;
import org.springframework.modulith.events.ResubmissionOptions;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * 処理に失敗したイベントを再発行するジョブ
 *
 * <p>失敗したイベントを、リスナーにもう一度渡す。1 回の実行で、次の順に処理する。
 * <ol>
 *     <li>処理の回数が上限に達したイベントを止める</li>
 *     <li>型のクラスを読めないイベントを、止めたイベントの表に移す</li>
 *     <li>残りの失敗したイベントを、件数の上限まで再発行する</li>
 *     <li>未完了のイベントと止めたイベントの件数を、メトリクスに記録する</li>
 * </ol>
 */
@Slf4j
@Component
@RequiredArgsConstructor
class EventResubmissionJob {

    /**
     * 再発行中（RESUBMITTED）の件数と、1 回に再発行する件数を合わせた上限
     *
     * <p>リスナーのスレッドプールのキューの上限（{@code spring.task.execution.pool.queue-capacity}、
     * {@code ecsite.async.external-service.queue-capacity}）より小さくする。環境で変えない値なので、設定にしない。
     */
    private static final int BATCH_SIZE = 500;

    /**
     * 型のクラスを読めない行を、1 つの SQL 文で移す件数の上限
     *
     * <p>文の実行のタイムアウトに収まる件数にする。環境で変えない値なので、設定にしない（値は、イベントの片付けで 1 回に扱う件数と同じ）。
     */
    static final int UNREADABLE_BATCH_SIZE = 1000;

    /**
     * 未完了のイベント
     */
    private final IncompleteEventPublications incompletePublications;

    /**
     * 再発行の設定
     */
    private final Properties properties;

    /**
     * 時計
     */
    private final Clock clock;

    /**
     * イベントの記録
     */
    private final EventPublicationRecords publicationRecords;

    /**
     * 未完了と止めたイベントの件数のメトリクス
     */
    private final EventPublicationMetrics publicationMetrics;

    /**
     * 失敗したイベントを再発行する。
     */
    // 再発行の設定の Bean の名前は「接頭辞-完全修飾名」（設定の型の登録の決まり）
    @Scheduled(fixedDelayString = "#{@'ecsite.scheduling.event-resubmission-"
            + "com.ecsite.config.event.EventResubmissionJob$Properties'.interval()}")
    // ロックを持つ時間の上限が長いと、止まったインスタンスのロックが残り、その間は再発行されないので、短くする
    @SchedulerLock(name = "event-resubmission", lockAtMostFor = "PT5M")
    void resubmit() {
        stopExhausted();
        // 読めない行が再発行の枠を使わないように、再発行中の件数を数える前に移す
        moveUnreadable();
        resubmitFailed();
        recordCounts();
    }

    /**
     * 処理の回数が上限に達したイベントを、止めたイベントの表に移してエラーのログに出す。
     */
    private void stopExhausted() {
        for (var stopped : publicationRecords.moveStopped(properties.maxAttempts())) {
            log.error("処理の回数が上限に達したイベントの再発行を止めた：種類 {}、イベント ID {}、リスナー {}、処理の回数 {}",
                    stopped.eventType(), stopped.id(), stopped.listenerId(), stopped.completionAttempts());
        }
    }

    /**
     * 型のクラスを読めないイベントを、止めたイベントの表に移してエラーのログに出す。
     */
    private void moveUnreadable() {
        // すぐに移すと、新旧のバージョンが同時に動くデプロイで、旧バージョンが、型を読めないという理由で、
        // 新バージョンの正常なイベントを止めるので、間隔に回数の上限を掛けた時間を待つ
        var now = clock.instant();
        // 間隔と回数の積が大きすぎると、基準の時刻が DB で扱える範囲を外れ、例外で再発行も止まるので、EPOCH にする
        var longerThanSinceEpoch = properties.interval()
                .compareTo(Duration.between(Instant.EPOCH, now).dividedBy(properties.maxAttempts())) > 0;
        var lastTriedBy = longerThanSinceEpoch
                ? Instant.EPOCH
                : now.minus(properties.interval().multipliedBy(properties.maxAttempts()));
        var eventTypes = publicationRecords.unreadableTypes(lastTriedBy);
        if (eventTypes.isEmpty()) {
            return;
        }
        // 1 文で全て移すと、対象が多いときに文の実行のタイムアウトで取り消され、再発行も止まるので、件数の上限ずつ移す
        int moved;
        do {
            var stoppedRows = publicationRecords.moveUnreadable(eventTypes, lastTriedBy, UNREADABLE_BATCH_SIZE);
            for (var stopped : stoppedRows) {
                log.error("型のクラスを読めないイベントを、止めたイベントの表に移した：種類 {}、イベント ID {}、リスナー {}、処理の回数 {}",
                        stopped.eventType(), stopped.id(), stopped.listenerId(), stopped.completionAttempts());
            }
            moved = stoppedRows.size();
        } while (moved >= UNREADABLE_BATCH_SIZE);
    }

    /**
     * 最後の処理に失敗したイベントを、件数の上限から再発行中の件数を引いた残りの枠まで再発行する。
     */
    private void resubmitFailed() {
        // 上限なしで渡すと、リスナーのキューが拒否したイベントは、処理されないまま処理の回数だけが増える。
        // そのため、再発行中の件数と合わせて上限を置き、残りの枠がなければ次の回に回す
        var resubmitted = publicationRecords.countResubmitted();
        var remaining = BATCH_SIZE - resubmitted;
        if (remaining <= 0) {
            log.info("再発行中の件数が上限に達しているので、再発行しない：上限 {}、再発行中 {}", BATCH_SIZE, resubmitted);
            return;
        }
        var targets = findTargets(remaining);
        if (targets.isEmpty()) {
            log.debug("再発行するイベントがない");
            return;
        }
        log.debug("未完了のイベントを {} 件再発行する", targets.size());
        resubmitOnly(targets);
    }

    /**
     * 再発行するイベントの記録の ID を、件数の上限まで選ぶ。
     *
     * @param remaining 選ぶ件数の上限
     * @return 再発行するイベントの記録の ID
     */
    private Set<UUID> findTargets(int remaining) {
        var now = clock.instant();
        return new HashSet<>(publicationRecords.findResubmissionTargets(
                now.minus(properties.minAge()), now.minus(properties.interval()), properties.maxAttempts(), remaining));
    }

    /**
     * 選んだイベントだけを、Spring Modulith に再発行させる。
     *
     * @param targets 再発行するイベントの記録の ID
     */
    private void resubmitOnly(Set<UUID> targets) {
        // 上限を渡すと、Spring Modulith は発行の古い順に上限まで読んでから絞るので、選んだイベントが読まれないことがある。
        // そのため上限なしで渡し、選んだ ID だけを filter で通す（イベントの本文を復元するのは、通したイベントだけ）
        incompletePublications.resubmitIncompletePublications(ResubmissionOptions.defaults()
                .withMinAge(properties.minAge())
                .withBatchSize(Integer.MAX_VALUE)
                .withMaxInFlight(Integer.MAX_VALUE)
                .withFilter(publication -> targets.contains(publication.getIdentifier())));
    }

    /**
     * 未完了のイベントと止めたイベントの件数を、メトリクスに記録する。
     */
    private void recordCounts() {
        // 2 つの件数を別の文で数えると、間に復旧で戻った行が両方に入り、未完了の件数が多くなるので、1 つの文で数える
        var counts = publicationRecords.countIncompleteAndStopped();
        publicationMetrics.record(counts.incompleteNotStopped() + counts.stopped(), counts.stopped());
    }

    /**
     * 再発行の設定
     *
     * <p>環境変数で上書きする（例：ECSITE_SCHEDULING_EVENT_RESUBMISSION_MIN_AGE）。
     * {@code interval} と {@code maxAttempts} の積は、型のクラスを読めないイベントを、最後の試行から移すまでの時間にもなる。
     *
     * @param interval    再発行のジョブの間隔。同じイベントの試行の間も、この間隔を空ける
     * @param minAge      再発行するイベントの、発行からの時間の下限
     * @param maxAttempts 処理の回数（発行の時の 1 回と再発行の回数）の上限
     */
    @Validated
    @ConfigurationProperties("ecsite.scheduling.event-resubmission")
    record Properties(
            @DefaultValue("1m") @NotNull @DurationMin(millis = 1) Duration interval,
            @DefaultValue("5m") @NotNull @DurationMin(millis = 1) Duration minAge,
            @DefaultValue("60") @Positive int maxAttempts) {
    }
}
