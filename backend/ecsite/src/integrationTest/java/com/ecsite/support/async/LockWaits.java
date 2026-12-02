package com.ecsite.support.async;

import com.ecsite.common.persistence.AdvisoryLockSpace;
import com.ecsite.common.persistence.AdvisoryLocks;
import org.jooq.DSLContext;

import java.util.UUID;

import static org.awaitility.Awaitility.await;

/**
 * ロックの待ちの確認
 *
 * <p>別のセッションがロックを待ち始めるのを待つ。同時の処理のテストで、待ちが現れたことを確認してから次に進むために使う。
 * 決まった時間だけ待つ代わりに、PostgreSQL のロックの状態（pg_locks）を見る。
 */
public final class LockWaits {

    /**
     * インスタンスを作らない。
     */
    private LockWaits() {
    }

    /**
     * このトランザクションのロックを、別のセッションが待ち始めるまで待つ
     *
     * @param dsl このトランザクションの接続で動く DSLContext
     */
    public static void awaitBlockedByThisTransaction(DSLContext dsl) {
        var pid = dsl.fetchValue("select pg_backend_pid()");
        await().atMost(AsyncEvents.TIMEOUT).until(() -> dsl.fetchExists(dsl.selectOne().from("pg_locks")
                .where("not granted and ? = any(pg_blocking_pids(pid))", pid)));
    }

    /**
     * このトランザクションのロックを、別のセッションが、直接または他の待ちを通して、指定の数だけ待ち始めるまで待つ
     *
     * <p>別のテストのセッションの待ちは数えない。同じ会員のロックを取る処理が、先に在庫の行を待つ処理の後ろに並ぶ場合も数えられる。
     *
     * @param dsl      このトランザクションの接続で動く DSLContext
     * @param sessions 待つセッションの数
     */
    public static void awaitBlockedByThisTransaction(DSLContext dsl, int sessions) {
        var pid = dsl.fetchValue("select pg_backend_pid()");
        await().atMost(AsyncEvents.TIMEOUT).until(() -> dsl.fetchValue("""
                select count(distinct l.pid) from pg_locks l
                where not l.granted and (? = any(pg_blocking_pids(l.pid))
                    or exists (select 1 from pg_locks m
                               where not m.granted and ? = any(pg_blocking_pids(m.pid)) and m.pid = any(pg_blocking_pids(l.pid))))""",
                pid, pid) instanceof Number waiting && waiting.intValue() >= sessions);
    }

    /**
     * 会員のアドバイザリロック（JooqOrderRepository.lockForMember と同じキー）を、未取得のまま待つセッションが現れるまで待つ
     *
     * @param dsl      DSLContext
     * @param memberId 会員 ID
     */
    public static void awaitMemberLockWaiter(DSLContext dsl, UUID memberId) {
        awaitAdvisoryLockWaiter(dsl, AdvisoryLockSpace.ORDER, memberId);
    }

    /**
     * 別のトランザクションの行ロックを待つ、指定のテーブルを操作する SQL が現れるまで待つ
     *
     * <p>pg_stat_activity で、トランザクションの終わりを待つセッション（wait_event が transactionid）のうち、
     * 実行中の SQL にテーブル名を含むものを探す。
     *
     * @param dsl   DSLContext
     * @param table 待つ SQL が操作するテーブル名
     */
    public static void awaitRowLockWaiter(DSLContext dsl, String table) {
        await().atMost(AsyncEvents.TIMEOUT).until(() -> dsl.fetchExists(dsl.selectOne().from("pg_stat_activity")
                .where("wait_event_type = 'Lock' and wait_event = 'transactionid' and query ilike ?", "%" + table + "%")));
    }

    /**
     * 用途と ID のアドバイザリロック（{@link AdvisoryLocks#lock} と同じキー）を、未取得のまま待つセッションが現れるまで待つ
     *
     * <p>用途か ID が違うロックを待つセッションは数えない。
     *
     * @param dsl   DSLContext
     * @param space 用途
     * @param id    ID
     */
    public static void awaitAdvisoryLockWaiter(DSLContext dsl, AdvisoryLockSpace space, UUID id) {
        // 2 つの int のキーは、classid と objid に符号なしで入る（objsubid は 2）
        var classId = Integer.toUnsignedLong(space.key());
        var objectId = Integer.toUnsignedLong(AdvisoryLocks.hash(id));
        await().atMost(AsyncEvents.TIMEOUT).until(() -> dsl.fetchExists(dsl.selectOne().from("pg_locks")
                .where("locktype = 'advisory' and not granted and objsubid = 2 and classid::bigint = ? and objid::bigint = ?",
                        classId, objectId)));
    }
}
