package com.ecsite.module.order.application.checkout;

import com.ecsite.common.error.exception.SystemException;
import com.ecsite.common.model.id.TaxCategoryId;
import com.ecsite.common.model.id.VariantId;
import com.ecsite.common.model.value.Money;
import com.ecsite.module.order.application.OrderProperties;
import com.ecsite.module.order.application.model.CartSnapshot;
import com.ecsite.module.order.application.port.CatalogDirectory;
import com.ecsite.module.order.application.port.StockDirectory;
import com.ecsite.module.order.domain.checkout.CheckoutId;
import com.ecsite.module.order.domain.quote.Quote;
import com.ecsite.module.order.domain.quote.QuoteItem;
import com.ecsite.module.order.domain.quote.Shipping;
import com.ecsite.module.order.domain.quote.VariantInfo;
import com.ecsite.module.order.domain.quote.port.TaxDirectory;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * 見積もりのサービス
 *
 * <p>商品カタログ・在庫・税から必要な値を集め、ドメインの見積もりを組み立てる。
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class QuoteQueryService {

    /**
     * 商品カタログの腐敗防止層
     */
    private final CatalogDirectory catalogDirectory;

    /**
     * 在庫の腐敗防止層
     */
    private final StockDirectory stockDirectory;

    /**
     * 税の腐敗防止層
     */
    private final TaxDirectory taxDirectory;

    /**
     * 注文の設定（送料）
     */
    private final OrderProperties properties;

    /**
     * カートの品目を、指定した時点の価格・税率・販売可能数で見積もる。
     *
     * @param lines    品目（カートの並び）
     * @param at       価格と税率を判定する時点
     * @param holderId 販売可能数から除く引当の持ち主（自分の注文手続き）。なければ null
     * @return 見積もり。存在しなくなったバリアントは品目に含めず、注文できないものとする
     */
    public Quote quote(List<CartSnapshot.Line> lines, Instant at, @Nullable CheckoutId holderId) {
        // バリアントの情報と販売可能数の取得
        var variantIds = lines.stream().map(CartSnapshot.Line::variantId).toList();
        var variants = variantIds.isEmpty() ? Map.<VariantId, VariantInfo>of()
                : catalogDirectory.findVariants(variantIds);
        var sellable = variantIds.isEmpty() ? Map.<VariantId, Integer>of()
                : stockDirectory.sellableQuantities(variantIds, holderId);

        // 税区分ごとの率の取得 ※品目と送料の税区分を重複なく集めて、税モジュールには 1 回だけ問い合わせる
        var shippingTaxCategoryId = new TaxCategoryId(properties.shippingTaxCategoryId());
        var taxCategoryIds = Stream.concat(variants.values().stream().map(VariantInfo::taxCategoryId), Stream.of(shippingTaxCategoryId))
                .collect(Collectors.toSet());
        var rates = taxDirectory.ratesAt(taxCategoryIds, at);

        // 品目の組み立て
        var items = new ArrayList<QuoteItem>();
        boolean missingVariant = false;
        for (var line : lines) {
            var variant = variants.get(line.variantId());
            if (variant == null) {
                missingVariant = true;
                continue;
            }
            var rate = rates.get(variant.taxCategoryId());
            Money unitPrice = rate == null ? null : taxDirectory.priceInclTax(variant.priceExclTax(), rate);
            items.add(QuoteItem.of(variant, line.quantity(), sellable.getOrDefault(line.variantId(), 0), rate, unitPrice));
        }

        // 見積もり
        return Quote.of(items, missingVariant, shipping(rates.get(shippingTaxCategoryId)), taxDirectory);
    }

    /**
     * 設定の送料に、送料の税区分の率を付けて返す。
     *
     * @param rate 送料の税区分の率（%）。有効な税率がなければ null
     * @return 送料
     */
    private Shipping shipping(@Nullable BigDecimal rate) {
        // 送料の税区分に有効な税率がなければ、設定の誤りなのでシステムのエラーにする
        if (rate == null) {
            throw SystemException.of("送料の税区分に有効な税率がありません: " + properties.shippingTaxCategoryId(), null);
        }
        return new Shipping(Money.of(properties.shippingFee()), rate);
    }
}
