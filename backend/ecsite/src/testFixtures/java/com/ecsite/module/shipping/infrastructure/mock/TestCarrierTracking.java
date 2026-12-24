package com.ecsite.module.shipping.infrastructure.mock;

import com.ecsite.module.shipping.application.port.CarrierTracking;
import com.ecsite.module.shipping.domain.Carrier;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * テストで使う物流サービスの追跡
 *
 * <p>本番の mock（{@link MockCarrierTracking}）を包み、追跡を始めた送り状番号を記録する。記録はメモリで、テストは 1 インスタンスで動かす前提のため。本番の jar に入れないため、テストで共有するソースに置く。
 *
 * <p>送り状番号を指定して、追跡の開始を 1 回だけ失敗させられる（{@link #failNextStart}）。設定は、共有の拡張 SharedStateReset が毎回 {@link #clearFailures()} で戻す。
 */
public class TestCarrierTracking implements CarrierTracking {

    /**
     * 包む mock
     */
    private final MockCarrierTracking mock;

    /**
     * 追跡を始めた送り状番号
     *
     * <p>始めた順。
     */
    private final List<Started> started = new CopyOnWriteArrayList<>();

    /**
     * 次の追跡の開始で失敗させる、送り状番号と例外
     *
     * <p>失敗させたら取り除く。送り状番号で絞るので、他のテストの追跡の開始には影響しない。
     */
    private final Map<String, RuntimeException> failures = new ConcurrentHashMap<>();

    /**
     * mock を包む。
     *
     * @param mock 本番の mock
     */
    public TestCarrierTracking(MockCarrierTracking mock) {
        this.mock = mock;
    }

    @Override
    public void startTracking(Carrier carrier, String trackingNumber) {
        var failure = failures.remove(trackingNumber);
        if (failure != null) {
            throw failure;
        }
        mock.startTracking(carrier, trackingNumber);
        started.add(new Started(carrier, trackingNumber));
    }

    /**
     * 指定の送り状番号の、次の追跡の開始を失敗させる。
     *
     * <p>1 回失敗させた後は、通常どおり始める。失敗した開始は、始めた送り状番号に記録しない。
     *
     * @param trackingNumber 送り状番号（ハイフンを除いた数字）
     * @param failure        投げる例外
     */
    public void failNextStart(String trackingNumber, RuntimeException failure) {
        failures.put(trackingNumber, failure);
    }

    /**
     * 失敗させる設定を全て取り除く。
     *
     * <p>使われなかった設定が次のテストに残らないように、共有の拡張 SharedStateReset が毎回呼ぶ。
     */
    public void clearFailures() {
        failures.clear();
    }

    /**
     * 追跡を始めた送り状番号を返す。
     *
     * @return 追跡を始めた送り状番号（始めた順）
     */
    public List<Started> started() {
        return List.copyOf(started);
    }

    /**
     * 追跡を始めた送り状番号
     *
     * @param carrier        配送業者
     * @param trackingNumber 送り状番号（ハイフンを除いた数字）
     */
    public record Started(Carrier carrier, String trackingNumber) {
    }
}
