package com.ecsite.module.order.domain.quote.port;

import com.ecsite.common.model.id.TaxCategoryId;
import com.ecsite.common.model.value.Money;
import com.ecsite.module.order.domain.quote.TaxAmount;
import lombok.NonNull;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 税の腐敗防止層の port
 *
 * <p>税込単価と消費税額の計算は、税モジュールに任せる。
 */
public interface TaxDirectory {

    /**
     * 指定した時点の率を返す。
     *
     * @param taxCategoryId 税区分 ID
     * @param instant       時点
     * @return 率（%）。税区分がない、またはその時点の税率がなければ空
     */
    Optional<BigDecimal> rateAt(TaxCategoryId taxCategoryId, Instant instant);

    /**
     * 指定した時点の率を、税区分ごとにまとめて返す。
     *
     * <p>存在しない税区分と、その時点の税率がない税区分は、結果に含めない。
     *
     * @param taxCategoryIds 税区分 ID
     * @param instant        時点
     * @return 税区分 ID → 率（%）。変更できない
     */
    Map<TaxCategoryId, BigDecimal> ratesAt(Collection<TaxCategoryId> taxCategoryIds, Instant instant);

    /**
     * 税込価格を計算する。
     *
     * @param priceExclTax 税抜価格
     * @param ratePercent  率（%）
     * @return 税込価格
     */
    Money priceInclTax(Money priceExclTax, BigDecimal ratePercent);

    /**
     * 税率ごとの消費税額を計算する。
     *
     * @param taxables 税率と税込金額の組の一覧
     * @return 税率ごとの消費税額（税率の高い順）
     */
    List<TaxAmount> consumptionTaxes(List<Taxable> taxables);

    /**
     * 消費税額の計算の対象
     *
     * @param ratePercent   率（%）
     * @param amountInclTax 税込金額
     */
    record Taxable(@NonNull BigDecimal ratePercent, @NonNull Money amountInclTax) {
    }
}
