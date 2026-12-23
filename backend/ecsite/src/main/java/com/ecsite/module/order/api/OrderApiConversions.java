package com.ecsite.module.order.api;

import com.ecsite.module.order.api.model.Amounts;
import com.ecsite.module.order.api.model.AxisValue;
import com.ecsite.module.order.api.model.TaxAmount;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/**
 * ドメインの値から公開の型への変換
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class OrderApiConversions {

    /**
     * 金額の内訳を、公開する型に変換する。
     *
     * @param amounts 金額の内訳
     * @return 公開する型の金額の内訳
     */
    static Amounts toAmounts(com.ecsite.module.order.domain.quote.Amounts amounts) {
        return new Amounts(
                amounts.itemsTotal(),
                amounts.shippingFee(),
                amounts.total(),
                amounts.taxes().stream().map(OrderApiConversions::toTaxAmount).toList());
    }

    /**
     * 軸の名前と値を、公開する型に変換する。
     *
     * @param axis 軸の名前と値
     * @return 公開する型の軸の名前と値
     */
    static AxisValue toAxisValue(com.ecsite.module.order.domain.quote.AxisValue axis) {
        return new AxisValue(axis.name(), axis.value());
    }

    /**
     * 消費税額を、公開する型に変換する。
     */
    private static TaxAmount toTaxAmount(com.ecsite.module.order.domain.quote.TaxAmount tax) {
        return new TaxAmount(tax.ratePercent(), tax.taxableAmount(), tax.taxAmount());
    }
}
