package com.ecsite.module.catalog.application.model.command;

import com.ecsite.common.model.id.CategoryId;
import com.ecsite.common.model.id.ProductId;
import com.ecsite.common.model.id.TaxCategoryId;
import com.ecsite.common.model.value.Money;

import java.util.List;

/**
 * 商品の編集コマンド
 *
 * @param productId     商品 ID
 * @param name          商品名
 * @param description   説明
 * @param taxCategoryId 税区分 ID
 * @param priceExclTax  税抜価格（円）
 * @param categoryIds   所属カテゴリの ID
 * @param version       取得時のバージョン
 */
public record UpdateProductCommand(ProductId productId, String name, String description,
                                   TaxCategoryId taxCategoryId, Money priceExclTax,
                                   List<CategoryId> categoryIds, long version) {
}
