package com.ecsite.support.persistence;

import com.ecsite.support.config.IntegrationTest;
import org.jooq.ExecuteContext;
import org.jooq.ExecuteListener;
import org.jooq.ExecuteListenerProvider;
import org.jspecify.annotations.NonNull;
import org.junit.jupiter.api.function.Executable;

/**
 * SQL の回数の計測
 *
 * <p>jOOQ が実行する SQL を、スレッドごとに数える。統合テストの土台（{@link IntegrationTest}）が登録する。
 */
public class SqlCounter implements ExecuteListener, ExecuteListenerProvider {

    /**
     * このスレッドで実行した SQL の回数
     */
    private final ThreadLocal<Integer> executed = ThreadLocal.withInitial(() -> 0);

    /**
     * {@inheritDoc}
     */
    @Override
    public void executeStart(ExecuteContext ctx) {
        executed.set(executed.get() + 1);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public @NonNull ExecuteListener provide() {
        return this;
    }

    /**
     * action を実行し、呼んだスレッドで実行された SQL の回数を返す。
     *
     * @param action 数える処理
     * @return SQL の回数
     */
    public int count(Executable action) throws Throwable {
        var before = executed.get();
        action.execute();
        return executed.get() - before;
    }
}
