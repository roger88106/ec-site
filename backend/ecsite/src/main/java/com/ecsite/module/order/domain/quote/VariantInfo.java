package com.ecsite.module.order.domain.quote;

import com.ecsite.common.model.id.ProductId;
import com.ecsite.common.model.id.TaxCategoryId;
import com.ecsite.common.model.id.VariantId;
import com.ecsite.common.model.value.Money;
import lombok.NonNull;
import org.jmolecules.ddd.annotation.ValueObject;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * バリアントの情報
 *
 * @param variantId      バリアント ID
 * @param productId      商品 ID
 * @param productCode    商品品番
 * @param variantCode    バリアント品番
 * @param productName    商品名
 * @param axisValues     軸の名前と値（商品の軸の並び）
 * @param priceExclTax   税抜価格
 * @param taxCategoryId  税区分 ID
 * @param imageUrl       画像の URL。なければ null
 * @param visible        商品が店舗に表示されるか
 * @param salesSuspended 販売停止か
 */
@ValueObject
public record VariantInfo(@NonNull VariantId variantId, @NonNull ProductId productId, @NonNull String productCode, @NonNull String variantCode,
                          @NonNull String productName,
                          @NonNull List<AxisValue> axisValues, @NonNull Money priceExclTax, @NonNull TaxCategoryId taxCategoryId,
                          @Nullable String imageUrl, boolean visible, boolean salesSuspended) {
}
