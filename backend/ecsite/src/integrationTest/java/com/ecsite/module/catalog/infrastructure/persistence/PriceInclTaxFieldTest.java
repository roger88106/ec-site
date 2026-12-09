package com.ecsite.module.catalog.infrastructure.persistence;

import com.ecsite.common.model.id.TaxCategoryId;
import com.ecsite.common.model.value.Money;
import com.ecsite.module.tax.domain.taxcategory.TaxCalculator;
import com.ecsite.module.tax.domain.taxcategory.vo.RatePercent;
import com.ecsite.support.config.IntegrationTest;
import org.jooq.DSLContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static com.ecsite.jooq.catalog.Tables.PRODUCT;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * 店舗画面の一覧・検索の税込価格（SQL の式）と、税モジュールの計算（Java）が同じ結果になることの検証
 *
 * <p>税込価格の計算は 2 か所にあるので、片方だけを変えると、一覧と詳細・カートで価格が食い違う。
 */
@IntegrationTest
@Transactional
class PriceInclTaxFieldTest {

    // ============================== 定数 ==============================

    /**
     * 税抜価格の上限（円）
     *
     * <p>{@code PriceExclTax.MAX_YEN} と同じ値。本番の定数は private で、統合テストから見えないので、ここに置く。
     * 商品の登録で受け付ける最大の税抜価格なので、DB に入る税抜価格の上限になる。
     */
    private static final long MAX_PRICE_EXCL_TAX = 9_999_999;

    // ============================== Bean ==============================

    @Autowired
    DSLContext dsl;

    // ============================== テスト ==============================

    @ParameterizedTest(name = "税抜 {0} 円、率 {1}%")
    @CsvSource({
            "1, 8", "1, 10", "99, 8", "99, 10", "999, 8", "999, 10", "12345, 8",
            "1000, 10", "1000, 0", "1, 0",
    })
    @DisplayName("税込価格の SQL の式は、税モジュールの計算と同じ結果になる（1 円未満を切り捨てる）")
    void matchesTaxCalculator(long priceExclTax, BigDecimal ratePercent) {
        // 準備：税抜価格の商品を DB に入れる
        var taxCategoryId = UUID.randomUUID();
        var productId = insertProduct(taxCategoryId, priceExclTax);

        // 操作：その税区分の率を埋め込んだ SQL の式で、税込価格を求める
        var sql = dsl.select(PriceInclTaxField.of(Map.of(new TaxCategoryId(taxCategoryId), ratePercent)))
                .from(PRODUCT).where(PRODUCT.ID.eq(productId))
                .fetchOne().value1();

        // 確認：税モジュールの計算と同じ
        assertThat(sql).isEqualTo(TaxCalculator.priceInclTax(Money.of(priceExclTax), RatePercent.of(ratePercent)).yen());
    }

    @ParameterizedTest(name = "上限の税抜 9,999,999 円、率 {0}%")
    @CsvSource({"8", "10", "0"})
    @DisplayName("税抜価格の上限でも、税込価格の SQL の式は、税モジュールの計算と同じ結果になる")
    void matchesTaxCalculatorAtMaxPrice(BigDecimal ratePercent) {
        // 準備：税抜価格が上限の商品を DB に入れる
        var taxCategoryId = UUID.randomUUID();
        var productId = insertProduct(taxCategoryId, MAX_PRICE_EXCL_TAX);

        // 操作：その税区分の率を埋め込んだ SQL の式で、税込価格を求める
        var sql = dsl.select(PriceInclTaxField.of(Map.of(new TaxCategoryId(taxCategoryId), ratePercent)))
                .from(PRODUCT).where(PRODUCT.ID.eq(productId))
                .fetchOne().value1();

        // 確認：税モジュールの計算と同じ
        assertThat(sql).isEqualTo(TaxCalculator.priceInclTax(Money.of(MAX_PRICE_EXCL_TAX), RatePercent.of(ratePercent)).yen());
    }

    // ============================== 準備の補助 ==============================

    /**
     * 税区分と税抜価格だけを決めた商品を、DB に直接入れる。
     *
     * <p>式が商品の表の列を読むため、表に行を入れる。
     *
     * @param taxCategoryId 税区分 ID
     * @param priceExclTax  税抜価格
     * @return 商品 ID
     */
    private UUID insertProduct(UUID taxCategoryId, long priceExclTax) {
        var id = UUID.randomUUID();
        var now = Instant.now();
        dsl.insertInto(PRODUCT)
                .set(PRODUCT.ID, id)
                .set(PRODUCT.PRODUCT_CODE, "PIT-" + id.toString().substring(0, 8))
                .set(PRODUCT.NAME, "税込価格の確認")
                .set(PRODUCT.DESCRIPTION, "")
                .set(PRODUCT.TAX_CATEGORY_ID, taxCategoryId)
                .set(PRODUCT.PRICE_EXCL_TAX, priceExclTax)
                .set(PRODUCT.STATUS, "UNPUBLISHED")
                .set(PRODUCT.VERSION, 0L)
                .set(PRODUCT.CREATED_AT, now)
                .set(PRODUCT.UPDATED_AT, now)
                .execute();
        return id;
    }
}
