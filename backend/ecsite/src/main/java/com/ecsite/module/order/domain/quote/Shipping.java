package com.ecsite.module.order.domain.quote;

import com.ecsite.common.model.value.Money;
import lombok.NonNull;
import org.jmolecules.ddd.annotation.ValueObject;

import java.math.BigDecimal;

/**
 * 送料
 *
 * @param fee         送料（税込）
 * @param ratePercent 送料の税区分の率（%）
 */
@ValueObject
public record Shipping(@NonNull Money fee, @NonNull BigDecimal ratePercent) {
}
