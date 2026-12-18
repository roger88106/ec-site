package com.ecsite.module.inventory.application.model.command;

import com.ecsite.common.model.id.VariantId;
import com.ecsite.common.model.value.Operator;
import com.ecsite.module.inventory.domain.stock.StockAdjustmentReason;
import org.jspecify.annotations.Nullable;

/**
 * 在庫の調整コマンド
 *
 * @param variantId バリアント ID
 * @param delta     増減量
 * @param reason    調整理由
 * @param memo      メモ。理由が「その他」なら必須
 * @param operator  調整した運営者
 */
public record AdjustStockCommand(VariantId variantId, int delta, StockAdjustmentReason reason,
                                 @Nullable String memo, Operator operator) {
}
