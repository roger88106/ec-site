package com.ecsite.module.order.application.checkout;

import com.ecsite.common.error.CommonErrorCode;
import com.ecsite.common.model.id.ProductId;
import com.ecsite.common.model.id.TaxCategoryId;
import com.ecsite.common.model.id.VariantId;
import com.ecsite.common.model.value.Money;
import com.ecsite.module.order.application.OrderProperties;
import com.ecsite.module.order.application.model.CartSnapshot;
import com.ecsite.module.order.application.port.CatalogDirectory;
import com.ecsite.module.order.application.port.StockDirectory;
import com.ecsite.module.order.domain.quote.Amounts;
import com.ecsite.module.order.domain.quote.QuoteItem;
import com.ecsite.module.order.domain.quote.TaxAmount;
import com.ecsite.module.order.domain.quote.UnpurchasableReason;
import com.ecsite.module.order.domain.quote.VariantInfo;
import com.ecsite.module.order.domain.quote.port.TaxDirectory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import static com.ecsite.support.BusinessErrorAssertions.assertSystemError;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 見積もりのサービスの単体テスト
 *
 * <p>存在しなくなったバリアントの扱いと、税率を税区分ごとにまとめて問い合わせることと、品目と送料に適用する税率を確認する。金額の求め方は
 * {@code QuoteTest} が確認する。
 *
 * <p>商品カタログの削除は表示されたことのない商品に限るので、API の統合テストではカートに入った商品のバリアントを消せない。
 * そのため、商品カタログの腐敗防止層を差し替えて確認する。
 */
class QuoteQueryServiceTest {

    // ============================== 定数 ==============================

    /**
     * 見積もりの時点
     */
    private static final Instant NOW = Instant.parse("2026-10-07T15:00:00Z");

    /**
     * 標準の税率（%）
     */
    private static final BigDecimal RATE = BigDecimal.TEN;

    /**
     * 軽減の税率（%）
     */
    private static final BigDecimal REDUCED_RATE = BigDecimal.valueOf(8);

    /**
     * バリアントの税抜価格
     */
    private static final Money PRICE_EXCL_TAX = Money.of(1000);

    /**
     * 標準の税率のバリアントの税込単価
     */
    private static final Money PRICE_INCL_TAX = Money.of(1100);

    /**
     * 軽減の税率のバリアントの税込単価
     */
    private static final Money REDUCED_PRICE_INCL_TAX = Money.of(1080);

    /**
     * 金額を確認するカートの品目の数量
     */
    private static final int QUANTITY = 2;

    /**
     * 送料（税込）
     */
    private static final Money SHIPPING_FEE = Money.of(1000);

    /**
     * 送料の消費税額
     *
     * <p>送料だけを課税対象として、標準の税率で求めた額。
     */
    private static final Money SHIPPING_TAX = Money.of(90);

    /**
     * 残っているバリアントの品番
     */
    private static final String REMAINING_CODE = "P-1-1";

    // ============================== Bean ==============================

    /**
     * 商品カタログの腐敗防止層（残っているバリアントだけを返す）
     */
    private final CatalogDirectory catalogDirectory = mock(CatalogDirectory.class);

    /**
     * 在庫の腐敗防止層
     */
    private final StockDirectory stockDirectory = mock(StockDirectory.class);

    /**
     * 税の腐敗防止層
     */
    private final TaxDirectory taxDirectory = mock(TaxDirectory.class);

    /**
     * 見積もりのサービス
     */
    private QuoteQueryService service;

    /**
     * 残っているバリアントの ID
     */
    private final VariantId remainingId = new VariantId(UUID.randomUUID());

    /**
     * 残っているバリアントの税区分の ID
     */
    private final TaxCategoryId remainingTaxCategoryId = new TaxCategoryId(UUID.randomUUID());

    /**
     * 存在しなくなったバリアントの ID
     */
    private final VariantId missingId = new VariantId(UUID.randomUUID());

    /**
     * 送料の税区分の ID
     */
    private final TaxCategoryId shippingTaxCategoryId = new TaxCategoryId(UUID.randomUUID());

    /**
     * 残っているバリアントだけを返す商品カタログと、全て在庫のある在庫と、税率のある税で、サービスを作る。
     */
    @BeforeEach
    void setUp() {
        var remaining = new VariantInfo(remainingId, new ProductId(UUID.randomUUID()), "P-1", REMAINING_CODE, "商品", List.of(),
                PRICE_EXCL_TAX, remainingTaxCategoryId, null, true, false);
        when(catalogDirectory.findVariants(anyCollection())).thenReturn(Map.of(remainingId, remaining));
        when(stockDirectory.sellableQuantities(anyCollection(), any())).thenReturn(Map.of(remainingId, 10, missingId, 10));
        stubRates(Map.of(remainingTaxCategoryId, RATE, shippingTaxCategoryId, RATE));
        when(taxDirectory.priceInclTax(PRICE_EXCL_TAX, RATE)).thenReturn(PRICE_INCL_TAX);
        when(taxDirectory.priceInclTax(PRICE_EXCL_TAX, REDUCED_RATE)).thenReturn(REDUCED_PRICE_INCL_TAX);
        service = serviceWithShippingFee(SHIPPING_FEE.yen());
    }

    // ============================== テスト ==============================

    @Test
    @DisplayName("存在しなくなったバリアントは、見積もりの品目に含めない")
    void excludesMissingVariant() {
        // 準備：存在しなくなったバリアントと、残っているバリアントの順のカート
        var lines = List.of(new CartSnapshot.Line(missingId, 1), new CartSnapshot.Line(remainingId, 2));

        // 操作：見積もる
        var quote = service.quote(lines, NOW, null);

        // 確認：品目は残っているバリアントだけ
        assertThat(quote.items()).extracting(item -> item.variant().variantCode()).containsExactly(REMAINING_CODE);
    }

    @Test
    @DisplayName("存在しなくなったバリアントがあれば、残りの品目が全て購入できても注文できない")
    void isNotOrderableWithMissingVariant() {
        // 準備：存在しなくなったバリアントと、残っているバリアントの順のカート
        var lines = List.of(new CartSnapshot.Line(missingId, 1), new CartSnapshot.Line(remainingId, 2));

        // 操作：見積もる
        var quote = service.quote(lines, NOW, null);

        // 確認（前提）：残っているバリアントの品目があり、購入できる
        assertThat(quote.items()).extracting(item -> item.variant().variantCode()).containsExactly(REMAINING_CODE);
        assertThat(quote.items()).allMatch(QuoteItem::purchasable);

        // 確認：注文できない
        assertThat(quote.orderable()).isFalse();
    }

    @Test
    @DisplayName("税区分が複数あり、同じ税区分の品目が複数あっても、税率は送料の税区分も含めて重複なく集めて 1 回だけ問い合わせる")
    void asksRatesOnceForDistinctTaxCategories() {
        // 準備：税区分 2 つに、同じ税区分の品目が 2 つあるカート
        var standardId = new TaxCategoryId(UUID.randomUUID());
        var reducedId = new TaxCategoryId(UUID.randomUUID());
        var firstId = new VariantId(UUID.randomUUID());
        var secondId = new VariantId(UUID.randomUUID());
        var thirdId = new VariantId(UUID.randomUUID());
        var first = variant(firstId, standardId);
        var second = variant(secondId, standardId);
        var third = variant(thirdId, reducedId);
        when(catalogDirectory.findVariants(anyCollection())).thenReturn(Map.of(firstId, first, secondId, second, thirdId, third));
        stubRates(Map.of(standardId, RATE, reducedId, REDUCED_RATE, shippingTaxCategoryId, RATE));
        var lines = List.of(new CartSnapshot.Line(firstId, 1), new CartSnapshot.Line(secondId, 1), new CartSnapshot.Line(thirdId, 1));

        // 操作：見積もる
        service.quote(lines, NOW, null);

        // 確認：税率は、品目と送料の重複のない税区分で 1 回だけ問い合わせる
        assertRatesAskedOnce(standardId, reducedId, shippingTaxCategoryId);
    }

    @Test
    @DisplayName("品目の税区分が送料の税区分と同じなら、税率はその税区分だけで 1 回だけ問い合わせる")
    void asksRatesOnceWhenItemSharesShippingTaxCategory() {
        // 準備：送料と同じ税区分の品目のカート
        when(catalogDirectory.findVariants(anyCollection()))
                .thenReturn(Map.of(remainingId, variant(remainingId, shippingTaxCategoryId)));

        // 操作：見積もる
        service.quote(List.of(new CartSnapshot.Line(remainingId, 1)), NOW, null);

        // 確認：送料の税区分だけで 1 回だけ問い合わせる
        assertRatesAskedOnce(shippingTaxCategoryId);
    }

    @Test
    @DisplayName("品目がなければ、税率は送料の税区分だけで 1 回だけ問い合わせる")
    void asksOnlyShippingRateWithoutItems() {
        // 操作：空のカートを見積もる
        service.quote(List.of(), NOW, null);

        // 確認：送料の税区分だけで 1 回だけ問い合わせる
        assertRatesAskedOnce(shippingTaxCategoryId);
    }

    @Test
    @DisplayName("送料と品目の税区分が同じなら、送料と品目に同じ税率を適用する")
    void appliesSameRateWhenItemSharesShippingTaxCategory() {
        // 準備：送料と同じ税区分の品目のカートと、その消費税額
        when(catalogDirectory.findVariants(anyCollection()))
                .thenReturn(Map.of(remainingId, variant(remainingId, shippingTaxCategoryId)));
        var itemsTotal = PRICE_INCL_TAX.times(QUANTITY);
        var total = itemsTotal.plus(SHIPPING_FEE);
        var taxes = List.of(new TaxAmount(RATE, total, Money.of(290)));
        stubTaxes(RATE, itemsTotal, taxes);

        // 操作：見積もる
        var quote = service.quote(List.of(new CartSnapshot.Line(remainingId, QUANTITY)), NOW, null);

        // 確認：金額の内訳と、送料の消費税
        assertThat(quote.amounts()).isEqualTo(new Amounts(itemsTotal, SHIPPING_FEE, total, taxes));
        assertThat(quote.shippingTax()).isEqualTo(SHIPPING_TAX);
    }

    @Test
    @DisplayName("送料と品目の税区分が違えば、送料と品目にそれぞれの税区分の税率を適用する")
    void appliesOwnRatesWhenTaxCategoriesDiffer() {
        // 準備：軽減の税率の品目のカートと、その消費税額
        stubRates(Map.of(remainingTaxCategoryId, REDUCED_RATE, shippingTaxCategoryId, RATE));
        var itemsTotal = REDUCED_PRICE_INCL_TAX.times(QUANTITY);
        var taxes = List.of(new TaxAmount(RATE, SHIPPING_FEE, SHIPPING_TAX),
                new TaxAmount(REDUCED_RATE, itemsTotal, Money.of(160)));
        stubTaxes(REDUCED_RATE, itemsTotal, taxes);

        // 操作：見積もる
        var quote = service.quote(List.of(new CartSnapshot.Line(remainingId, QUANTITY)), NOW, null);

        // 確認：金額の内訳と、送料の消費税
        assertThat(quote.amounts()).isEqualTo(new Amounts(itemsTotal, SHIPPING_FEE, itemsTotal.plus(SHIPPING_FEE), taxes));
        assertThat(quote.shippingTax()).isEqualTo(SHIPPING_TAX);
    }

    @Test
    @DisplayName("品目の税区分に有効な税率がなくても、送料の税率があれば、その品目を購入できないものとして見積もる")
    void quotesItemWithoutRateAsUnpurchasable() {
        // 準備：税の腐敗防止層が、送料の税区分の税率だけを返す
        stubRates(Map.of(shippingTaxCategoryId, RATE));

        // 操作：見積もる
        var quote = service.quote(List.of(new CartSnapshot.Line(remainingId, 1)), NOW, null);

        // 確認：品目は税率がなく、価格は税抜価格のままで、非表示の扱いになり購入できない
        assertThat(quote.items()).singleElement().satisfies(item -> {
            assertThat(item.ratePercent()).isNull();
            assertThat(item.unitPriceInclTax()).isEqualTo(PRICE_EXCL_TAX);
            assertThat(item.unpurchasableReason()).isEqualTo(UnpurchasableReason.NOT_SHOWN);
        });

        // 確認：送料も消費税もかからず、注文できない
        assertNothingCharged(quote.amounts());
        assertThat(quote.orderable()).isFalse();
    }

    @Test
    @DisplayName("品目がなければ、送料も消費税もかからず、注文できない")
    void quotesEmptyCartWithoutCharge() {
        // 操作：空のカートを見積もる
        var quote = service.quote(List.of(), NOW, null);

        // 確認：品目がなく、何もかからず、注文できない
        assertThat(quote.items()).isEmpty();
        assertNothingCharged(quote.amounts());
        assertThat(quote.orderable()).isFalse();
    }

    @Test
    @DisplayName("全てのバリアントが存在しなくなっていれば、送料も消費税もかからず、注文できない")
    void quotesOnlyMissingVariantsWithoutCharge() {
        // 準備：商品カタログが、どのバリアントも返さない
        when(catalogDirectory.findVariants(anyCollection())).thenReturn(Map.of());

        // 操作：見積もる
        var quote = service.quote(List.of(new CartSnapshot.Line(missingId, 1)), NOW, null);

        // 確認：品目がなく、何もかからず、注文できない
        assertThat(quote.items()).isEmpty();
        assertNothingCharged(quote.amounts());
        assertThat(quote.orderable()).isFalse();
    }

    @Test
    @DisplayName("送料の税区分に有効な税率がなければ、設定の誤りとして、システムエラー（API では 500）になる")
    void failsWhenShippingTaxCategoryHasNoRate() {
        // 準備：税の腐敗防止層が、送料の税区分だけ有効な税率を返さない（他の税区分は税率を返す）
        stubRates(Map.of(remainingTaxCategoryId, RATE));
        var lines = List.of(new CartSnapshot.Line(remainingId, 1));

        // 操作と確認：送料の税区分を示す SYSTEM_ERROR のシステム例外になる
        assertShippingRateMissing(lines);
    }

    @Test
    @DisplayName("品目がなくても、送料の税区分に有効な税率がなければ、システムエラーになる")
    void failsWithoutShippingRateEvenWithoutItems() {
        // 準備：どの税区分にも有効な税率がない
        stubRates(Map.of());

        // 操作と確認：送料の税区分を示す SYSTEM_ERROR のシステム例外になる
        assertShippingRateMissing(List.of());
    }

    @Test
    @DisplayName("設定の送料が 0 でも、送料の税区分に有効な税率がなければ、システムエラーになる")
    void failsWithoutShippingRateEvenWhenFeeIsZero() {
        // 準備：設定の送料が 0 で、送料の税区分だけ有効な税率がない
        service = serviceWithShippingFee(0);
        stubRates(Map.of(remainingTaxCategoryId, RATE));

        // 操作と確認：送料の税区分を示す SYSTEM_ERROR のシステム例外になる
        assertShippingRateMissing(List.of(new CartSnapshot.Line(remainingId, 1)));
    }

    // ============================== 確認の補助 ==============================

    /**
     * 税率を、指定した税区分で、見積もりの時点について 1 回だけ問い合わせたことを確認する。
     */
    private void assertRatesAskedOnce(TaxCategoryId... taxCategoryIds) {
        var captor = ArgumentCaptor.<Collection<TaxCategoryId>>captor();
        verify(taxDirectory, times(1)).ratesAt(captor.capture(), eq(NOW));
        assertThat(captor.getValue()).containsExactlyInAnyOrder(taxCategoryIds);
        verify(taxDirectory, never()).rateAt(any(), any());
    }

    /**
     * 商品の合計・送料・総額が 0 で、消費税額がないことを確認する。
     */
    private static void assertNothingCharged(Amounts amounts) {
        assertThat(amounts).isEqualTo(new Amounts(Money.ZERO, Money.ZERO, Money.ZERO, List.of()));
    }

    /**
     * 見積もりが、送料の税区分に有効な税率がないことを示すシステムエラーになることを確認する。
     */
    private void assertShippingRateMissing(List<CartSnapshot.Line> lines) {
        var error = assertSystemError(() -> service.quote(lines, NOW, null), CommonErrorCode.SYSTEM_ERROR);
        assertThat(error).hasMessage("送料の税区分に有効な税率がありません: " + shippingTaxCategoryId).hasNoCause();
    }

    // ============================== 準備の補助 ==============================

    /**
     * 指定した送料で、サービスを作る。
     */
    private QuoteQueryService serviceWithShippingFee(long shippingFee) {
        var properties = new OrderProperties(shippingFee, shippingTaxCategoryId.value(), Duration.ofMinutes(15), 3);
        return new QuoteQueryService(catalogDirectory, stockDirectory, taxDirectory, properties);
    }

    /**
     * 税の腐敗防止層が、問い合わせた税区分のうち、指定した税率のあるものだけを返すようにする。
     */
    private void stubRates(Map<TaxCategoryId, BigDecimal> rates) {
        doAnswer(invocation -> {
            Collection<TaxCategoryId> asked = invocation.getArgument(0);
            return asked.stream().filter(rates::containsKey).collect(Collectors.toMap(Function.identity(), rates::get));
        }).when(taxDirectory).ratesAt(anyCollection(), any());
    }

    /**
     * 税の腐敗防止層が、「品目 1 つと送料を合わせた消費税額」と「送料だけの消費税額」を返すようにする。
     *
     * <p>送料の税率が {@link #RATE} でなければ、消費税額を返さない。
     *
     * @param itemRate     品目の税率（%）
     * @param itemSubtotal 品目の小計（税込）
     * @param taxes        品目と送料を合わせた、税率ごとの消費税額
     */
    private void stubTaxes(BigDecimal itemRate, Money itemSubtotal, List<TaxAmount> taxes) {
        var shipping = new TaxDirectory.Taxable(RATE, SHIPPING_FEE);
        when(taxDirectory.consumptionTaxes(List.of(new TaxDirectory.Taxable(itemRate, itemSubtotal), shipping))).thenReturn(taxes);
        when(taxDirectory.consumptionTaxes(List.of(shipping)))
                .thenReturn(List.of(new TaxAmount(RATE, SHIPPING_FEE, SHIPPING_TAX)));
    }

    /**
     * 指定した税区分のバリアントを作る。
     */
    private VariantInfo variant(VariantId variantId, TaxCategoryId taxCategoryId) {
        return new VariantInfo(variantId, new ProductId(UUID.randomUUID()), "P-" + variantId, "C-" + variantId, "商品", List.of(),
                PRICE_EXCL_TAX, taxCategoryId, null, true, false);
    }
}
