package com.ecsite.config.event;

import lombok.RequiredArgsConstructor;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Table;
import org.jooq.impl.DSL;
import org.springframework.beans.factory.BeanClassLoaderAware;
import org.springframework.stereotype.Component;
import org.springframework.util.ClassUtils;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Spring Modulith のイベントの記録と、止めたイベントの直接の読み書き
 *
 * <p>止めたイベントは、イベント発行記録の表から止めたイベントの表へ移すことで表す。
 */
@Component
@RequiredArgsConstructor
class EventPublicationRecords implements BeanClassLoaderAware {

    /**
     * イベント発行記録のテーブル
     *
     * <p>Spring Modulith の表。モジュールの外なので、jOOQ の生成クラスでなく名前で指す。
     */
    private static final Table<?> EVENT_PUBLICATION = DSL.table(DSL.name("common", "event_publication"));

    /**
     * 止めたイベントのテーブル
     *
     * <p>列は、イベント発行記録の表の列のうち復旧に必要なものと同じ名前に、止めた日時を加えたもの。
     * イベント発行記録の表と同じく、名前で指す。
     */
    private static final Table<?> EVENT_PUBLICATION_STOPPED = DSL.table(DSL.name("common", "event_publication_stopped"));

    /**
     * イベントの記録を移す共通テーブル式の名前
     */
    private static final String MOVED = "moved";

    /**
     * 移す行の ID を選ぶ共通テーブル式の名前
     */
    private static final String TARGETS = "targets";

    /**
     * イベントの記録の ID
     */
    private static final Field<UUID> ID = DSL.field(DSL.name("id"), UUID.class);

    /**
     * イベントの種類
     */
    private static final Field<String> EVENT_TYPE = DSL.field(DSL.name("event_type"), String.class);

    /**
     * リスナーの ID
     */
    private static final Field<String> LISTENER_ID = DSL.field(DSL.name("listener_id"), String.class);

    /**
     * イベントを JSON にした中身
     */
    private static final Field<String> SERIALIZED_EVENT = DSL.field(DSL.name("serialized_event"), String.class);

    /**
     * 発行した時刻
     */
    private static final Field<Instant> PUBLICATION_DATE = DSL.field(DSL.name("publication_date"), Instant.class);

    /**
     * 処理の状態
     */
    private static final Field<String> STATUS = DSL.field(DSL.name("status"), String.class);

    /**
     * 処理の回数（発行の時の 1 回と再発行の回数）
     */
    private static final Field<Integer> COMPLETION_ATTEMPTS = DSL.field(DSL.name("completion_attempts"), Integer.class);

    /**
     * 最後に再発行した時刻
     */
    private static final Field<Instant> LAST_RESUBMISSION_DATE = DSL.field(DSL.name("last_resubmission_date"), Instant.class);

    /**
     * 処理を終えた時刻
     */
    private static final Field<Instant> COMPLETION_DATE = DSL.field(DSL.name("completion_date"), Instant.class);

    /**
     * 止めた日時
     */
    private static final Field<Instant> STOPPED_DATE = DSL.field(DSL.name("stopped_date"), Instant.class);

    /**
     * 処理を終えた状態
     */
    private static final String COMPLETED = "COMPLETED";

    /**
     * 最後の処理に失敗した状態
     */
    private static final String FAILED = "FAILED";

    /**
     * 再発行中の状態
     */
    private static final String RESUBMITTED = "RESUBMITTED";

    /**
     * jOOQ DSL Context
     */
    private final DSLContext dsl;

    /**
     * 止めた日時を取る時計
     */
    private final Clock clock;

    /**
     * イベントの種類のクラスを読むクラスローダー
     *
     * <p>Spring Modulith が行を読むときに使うものと同じ、Bean のクラスローダー。
     */
    // Spring が Bean を作るときに setBeanClassLoader で入れる
    @SuppressWarnings("NullAway.Init")
    private ClassLoader classLoader;

    /**
     * {@inheritDoc}
     */
    @Override
    public void setBeanClassLoader(ClassLoader classLoader) {
        this.classLoader = classLoader;
    }

    /**
     * 処理の回数が上限以上で、最後の処理に失敗した未完了のイベントを、止めたイベントの表に移す。
     *
     * @param maxAttempts 処理の回数の上限
     * @return 移したイベント
     */
    List<StoppedPublication> moveStopped(int maxAttempts) {
        // 上限を下げたときも止めるので、回数は上限以上を選ぶ。
        // 処理中（RESUBMITTED など）のものは、最後の処理の結果が出ていないので除く
        return moveToStopped(STATUS.eq(FAILED)
                .and(COMPLETION_ATTEMPTS.ge(maxAttempts))
                // Spring Modulith は処理を終えた行を失敗にしないが、未完了の行だけを移すことを、条件でも示す
                .and(COMPLETION_DATE.isNull()));
    }

    /**
     * 未完了で、最後の試行が基準の時刻以前であるイベントの種類のうち、型のクラスを読めないものを返す。
     *
     * <p>状態は問わない。最後の試行は、最後の再発行の時刻で、再発行したことがなければ発行の時刻。
     *
     * @param lastTriedBy 最後の試行の時刻の上限（最後の試行がこの時刻以前のものだけを調べる）
     * @return 型のクラスを読めないイベントの種類
     */
    List<String> unreadableTypes(Instant lastTriedBy) {
        // クラスを読めるかは SQL で判定できないので、条件に合う行の種類を先に取得し、クラスを読めない種類を選ぶ
        return dsl.selectDistinct(EVENT_TYPE)
                .from(EVENT_PUBLICATION)
                .where(untriedSince(lastTriedBy))
                .fetch(EVENT_TYPE)
                .stream()
                .filter(eventType -> !isReadable(eventType))
                .toList();
    }

    /**
     * 指定の種類の未完了のイベントのうち、最後の試行が基準の時刻以前のものを、件数の上限まで、止めたイベントの表に移す。
     *
     * <p>状態は問わない。最後の試行は、最後の再発行の時刻で、再発行したことがなければ発行の時刻。
     *
     * @param eventTypes  移すイベントの種類
     * @param lastTriedBy 最後の試行の時刻の上限（最後の試行がこの時刻以前のものだけを移す）
     * @param limit       移す件数の上限
     * @return 移したイベント
     */
    List<StoppedPublication> moveUnreadable(List<String> eventTypes, Instant lastTriedBy, int limit) {
        // ジョブのロックの時間の上限を超えて 2 台が同時に動いても、待ちとデッドロックを起こさないように、ロックされた行は飛ばす
        // ※選ぶ行は MATERIALIZED の CTE で 1 回だけ確定させる。IN の副問い合わせに直接書くと、実行計画によっては
        //   複数回評価され、ロックされた行を飛ばす指定と組み合わさって、件数の上限より多く移しうる
        var targets = DSL.name(TARGETS).fields(ID.getName()).asMaterialized(DSL.select(ID)
                .from(EVENT_PUBLICATION)
                // 種類を読んだ後に変わった行を移さないように、移す文にも同じ条件を入れる
                .where(EVENT_TYPE.in(eventTypes).and(untriedSince(lastTriedBy)))
                .orderBy(ID)
                .limit(limit)
                .forUpdate()
                .skipLocked());
        return moveToStopped(ID.in(DSL.with(targets).select(targets.field(ID)).from(targets)));
    }

    /**
     * 未完了で、最後の試行が基準の時刻以前の行の条件を返す。
     *
     * @param lastTriedBy 最後の試行の時刻の上限
     * @return 条件
     */
    private static Condition untriedSince(Instant lastTriedBy) {
        return COMPLETION_DATE.isNull()
                .and(DSL.coalesce(LAST_RESUBMISSION_DATE, PUBLICATION_DATE).le(lastTriedBy));
    }

    /**
     * 条件に合うイベントを、止めたイベントの表に移す。
     *
     * @param condition イベント発行記録の表の行の条件
     * @return 移したイベント
     */
    private List<StoppedPublication> moveToStopped(Condition condition) {
        // 1 文で消して入れ、移した行だけを返す。2 台が同時に動いても、同じイベントを 2 回移さず、2 回ログに出さない。
        // 削除した文が行をロックし、同時に同じ行を消そうとした別の文は、ロックが解けた後に行が消えているので、
        // その行を返さないため（PostgreSQL の READ COMMITTED の振る舞い）
        var moved = DSL.name(MOVED).as(dsl.deleteFrom(EVENT_PUBLICATION)
                .where(condition)
                .returning(ID, LISTENER_ID, EVENT_TYPE, SERIALIZED_EVENT, PUBLICATION_DATE,
                        COMPLETION_ATTEMPTS, LAST_RESUBMISSION_DATE));
        return dsl.with(moved)
                .insertInto(EVENT_PUBLICATION_STOPPED, ID, LISTENER_ID, EVENT_TYPE, SERIALIZED_EVENT, PUBLICATION_DATE,
                        COMPLETION_ATTEMPTS, LAST_RESUBMISSION_DATE, STOPPED_DATE)
                .select(DSL.select(ID, LISTENER_ID, EVENT_TYPE, SERIALIZED_EVENT, PUBLICATION_DATE,
                                COMPLETION_ATTEMPTS, LAST_RESUBMISSION_DATE, DSL.val(clock.instant()))
                        .from(moved))
                // 止めたイベントの表に同じ ID の行が残っていると（復旧の手順の SQL を使わずに戻して消し忘れたときなど）、
                // 文全体が主キーの重複で失敗し、ジョブが再発行の前に例外で止まるので、移した行の値と止めた日時で上書きする。
                // 重複した行を捨てる（DO NOTHING）と、イベント発行記録の表から消した行の内容が失われる。上書きした行も返し、ログに出す
                .onConflict(ID)
                .doUpdate()
                .set(LISTENER_ID, DSL.excluded(LISTENER_ID))
                .set(EVENT_TYPE, DSL.excluded(EVENT_TYPE))
                .set(SERIALIZED_EVENT, DSL.excluded(SERIALIZED_EVENT))
                .set(PUBLICATION_DATE, DSL.excluded(PUBLICATION_DATE))
                .set(COMPLETION_ATTEMPTS, DSL.excluded(COMPLETION_ATTEMPTS))
                .set(LAST_RESUBMISSION_DATE, DSL.excluded(LAST_RESUBMISSION_DATE))
                .set(STOPPED_DATE, DSL.excluded(STOPPED_DATE))
                .returning(stopped(ID), stopped(EVENT_TYPE), stopped(LISTENER_ID), stopped(COMPLETION_ATTEMPTS))
                // 回数の列は NULL を許し、NULL のまま int に変換すると、移した後に例外が出てログも再発行も
                // 行われないので、NULL は 0 として読む
                .fetch(row -> new StoppedPublication(row.get(stopped(ID)), row.get(stopped(EVENT_TYPE)),
                        row.get(stopped(LISTENER_ID)),
                        Objects.requireNonNullElse(row.get(stopped(COMPLETION_ATTEMPTS)), 0)));
    }

    /**
     * イベント発行記録の表の未完了のイベント（止めたイベントを含まない）と、止めたイベントを数える。
     *
     * <p>2 つの件数を 1 つの文で数えるので、同じ時点の値になる。
     *
     * @return 2 つの件数
     */
    PublicationCounts countIncompleteAndStopped() {
        var incompleteNotStopped = DSL.field(DSL.selectCount().from(EVENT_PUBLICATION).where(COMPLETION_DATE.isNull()));
        var stopped = DSL.field(DSL.selectCount().from(EVENT_PUBLICATION_STOPPED));
        return dsl.select(incompleteNotStopped, stopped)
                .fetchSingle(row -> new PublicationCounts(row.value1(), row.value2()));
    }

    /**
     * 処理を終えた時刻が基準の時刻より前のイベントを消す。
     *
     * <p>未完了のイベントと止めたイベントは消さない。
     *
     * <p>1 回に消す件数に上限を置く。文の実行のタイムアウトで 1 文が取り消され続けないようにするため。
     *
     * @param threshold 基準の時刻（これより前に処理を終えたものを消す）
     * @param limit     消す件数の上限
     * @return 消した件数
     */
    int deleteCompletedBefore(Instant threshold, int limit) {
        // Spring Modulith の「処理を終えた時刻で消す」操作と同じ条件。消した件数をログに出すため、自分で消す。
        // 選ぶのと消すのを 1 文にする
        return dsl.deleteFrom(EVENT_PUBLICATION)
                .where(ID.in(dsl.select(ID)
                        .from(EVENT_PUBLICATION)
                        .where(COMPLETION_DATE.lt(threshold))
                        .and(STATUS.eq(COMPLETED).or(STATUS.isNull()))
                        .limit(limit)))
                .execute();
    }

    /**
     * 再発行するイベントの記録の ID を選ぶ。
     *
     * <p>条件は、次を全て満たす行。
     * <ul>
     *   <li>状態が失敗で、完了日時が空（未完了）</li>
     *   <li>発行の時刻が publishedBefore より前</li>
     *   <li>最後の試行（最後の再発行の時刻。なければ発行の時刻）が lastTriedBy 以前</li>
     *   <li>処理の回数が maxAttempts より少ない</li>
     * </ul>
     * 並びは、最後の試行の古い順。同じなら ID の順。limit 件まで返す。
     *
     * @param publishedBefore 発行の時刻の上限（この時刻より前に発行したものだけを選ぶ）
     * @param lastTriedBy     最後の試行の時刻の上限（この時刻以前に最後に試行したものだけを選ぶ）
     * @param maxAttempts     処理の回数の上限（これより少ないものだけを選ぶ）
     * @param limit           選ぶ件数の上限
     * @return 再発行するイベントの記録の ID（最後の試行の古い順）
     */
    List<UUID> findResubmissionTargets(Instant publishedBefore, Instant lastTriedBy, int maxAttempts, int limit) {
        // 最後の試行は、再発行したことがなければ発行の時刻
        var lastTried = DSL.coalesce(LAST_RESUBMISSION_DATE, PUBLICATION_DATE);
        // 状態が空の行は選ばない。Spring Modulith の操作は状態が空で未完了の行も読むが、
        // Spring Modulith 2.1.2 は発行のときに必ず状態を入れるので、状態が空の行は作られない
        return dsl.select(ID)
                .from(EVENT_PUBLICATION)
                .where(STATUS.eq(FAILED))
                .and(COMPLETION_DATE.isNull())
                .and(PUBLICATION_DATE.lt(publishedBefore))
                .and(lastTried.le(lastTriedBy))
                .and(COMPLETION_ATTEMPTS.lt(maxAttempts))
                .orderBy(lastTried.asc(), ID.asc())
                .limit(limit)
                .fetch(ID);
    }

    /**
     * 再発行中（状態が RESUBMITTED）の記録の件数を数える。
     *
     * @return 再発行中の記録の件数
     */
    int countResubmitted() {
        // 再発行中の行は必ず未完了なので、件数は変わらない。完了日時の条件を加え、完了日時の索引を使える形にする
        return dsl.fetchCount(EVENT_PUBLICATION, STATUS.eq(RESUBMITTED).and(COMPLETION_DATE.isNull()));
    }

    /**
     * イベントの種類のクラスを読めるかを返す。
     *
     * @param eventType イベントの種類（クラスの完全修飾名）
     * @return 読めれば true
     */
    private boolean isReadable(String eventType) {
        // Spring Modulith が行を読むときと同じ方法で判定する（クラスが見つからない行は、警告を出して読み飛ばす）
        try {
            ClassUtils.forName(eventType, classLoader);
            return true;
        } catch (ClassNotFoundException e) {
            return false;
        }
    }

    /**
     * 止めたイベントのテーブルで修飾した列を返す。
     *
     * @param field 列
     * @param <T>   列の型
     * @return 修飾した列
     */
    private static <T> Field<T> stopped(Field<T> field) {
        return DSL.field(EVENT_PUBLICATION_STOPPED.getQualifiedName().append(field.getUnqualifiedName()), field.getType());
    }

    /**
     * 止めたイベント
     *
     * <p>イベントの中身は持たない。
     *
     * @param id                 イベントの記録の ID
     * @param eventType          イベントの種類（クラスの完全修飾名）
     * @param listenerId         リスナーの ID
     * @param completionAttempts 処理の回数（記録がなければ 0）
     */
    record StoppedPublication(UUID id, String eventType, String listenerId, int completionAttempts) {
    }

    /**
     * 未完了のイベントと止めたイベントの件数
     *
     * @param incompleteNotStopped イベント発行記録の表の未完了のイベント（止めたイベントを含まない）の件数
     * @param stopped              止めたイベントの件数
     */
    record PublicationCounts(int incompleteNotStopped, int stopped) {
    }
}
