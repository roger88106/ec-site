package com.ecsite.module.tax.support;

import com.ecsite.module.tax.domain.taxcategory.TaxRate;
import com.ecsite.module.tax.domain.taxcategory.vo.EffectivePeriod;
import com.ecsite.module.tax.domain.taxcategory.vo.RatePercent;
import com.ecsite.module.tax.domain.taxcategory.vo.TaxRateDraft;
import com.ecsite.module.tax.domain.taxcategory.vo.TaxRateId;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * 税率のテストで使う、税率と置き換えの要素の作り方
 *
 * <p>単体テストと統合テストが共有する。
 */
public final class TestTaxRates {

    /**
     * インスタンスを作らない。
     */
    private TestTaxRates() {
    }

    /**
     * 税率を作る（ID は新しく振る）。
     *
     * <p>期間の端の null は無限。
     *
     * @param percent 税率（%）
     * @param from    適用の開始
     * @param to      適用の終了
     * @return 税率
     */
    public static TaxRate rate(String percent, Instant from, Instant to) {
        return new TaxRate(new TaxRateId(UUID.randomUUID()), RatePercent.of(new BigDecimal(percent)), EffectivePeriod.of(from, to));
    }

    /**
     * 新しい税率（ID なし）の置き換えの要素を作る。
     *
     * @param percent 税率（%）
     * @param from    適用の開始
     * @param to      適用の終了
     * @return 置き換えの要素
     */
    public static TaxRateDraft newDraft(String percent, Instant from, Instant to) {
        return draft(null, percent, from, to);
    }

    /**
     * 新しい税率（ID なし）の置き換えの要素を、使う ID を決めて作る。
     *
     * @param newId   新しい税率に使う ID
     * @param percent 税率（%）
     * @param from    適用の開始
     * @param to      適用の終了
     * @return 置き換えの要素
     */
    public static TaxRateDraft newDraft(TaxRateId newId, String percent, Instant from, Instant to) {
        return new TaxRateDraft(null, newId, RatePercent.of(new BigDecimal(percent)), EffectivePeriod.of(from, to));
    }

    /**
     * 置き換えの要素を作る。
     *
     * <p>既存の税率を残すなら、その ID を渡す。
     *
     * @param id      既存の税率の ID（新しい税率なら null）
     * @param percent 税率（%）
     * @param from    適用の開始
     * @param to      適用の終了
     * @return 置き換えの要素
     */
    public static TaxRateDraft draft(TaxRateId id, String percent, Instant from, Instant to) {
        return new TaxRateDraft(id, id == null ? new TaxRateId(UUID.randomUUID()) : null, RatePercent.of(new BigDecimal(percent)), EffectivePeriod.of(from, to));
    }
}
