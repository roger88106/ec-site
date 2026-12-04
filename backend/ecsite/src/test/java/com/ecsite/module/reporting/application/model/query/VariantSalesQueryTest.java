package com.ecsite.module.reporting.application.model.query;

import com.ecsite.common.model.id.ProductId;
import com.ecsite.common.model.id.VariantId;
import com.ecsite.common.model.value.Money;
import com.ecsite.module.reporting.application.VariantSalesQueryService;
import com.ecsite.module.reporting.application.model.CatalogProduct;
import com.ecsite.module.reporting.application.model.CatalogVariant;
import com.ecsite.module.reporting.application.model.VariantTotal;
import com.ecsite.module.reporting.application.model.view.VariantSales;
import com.ecsite.module.reporting.application.port.CatalogDirectory;
import com.ecsite.module.reporting.application.port.ReportQueryRepository;
import com.ecsite.module.reporting.domain.sales.Basis;
import com.ecsite.module.reporting.domain.sales.ReportPeriod;
import com.ecsite.module.reporting.domain.sales.SalesScope;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * バリアントの売れ行きの条件と、並び順の単体テスト
 */
class VariantSalesQueryTest {

    /**
     * 集計の期間
     */
    private static final ReportPeriod PERIOD = new ReportPeriod(LocalDate.parse("2031-04-01"), LocalDate.parse("2031-04-30"));

    /**
     * 写しを集計する問い合わせ（mock）
     */
    private final ReportQueryRepository queryRepository = mock(ReportQueryRepository.class);

    /**
     * 商品カタログの腐敗防止層（mock）
     */
    private final CatalogDirectory catalogDirectory = mock(CatalogDirectory.class);

    @Test
    @DisplayName("商品を選んだ範囲なら、条件を作れる")
    void acceptsScopeWithProduct() {
        // 準備：商品を選んだ範囲
        var scope = SalesScope.ofProduct(new ProductId(UUID.randomUUID()), false);

        // 操作：条件を作る
        var query = new VariantSalesQuery(PERIOD, Basis.ORDER, scope);

        // 確認：範囲をそのまま持つ
        assertThat(query.scope()).isEqualTo(scope);
    }

    @Test
    @DisplayName("商品を選んでいない範囲では、条件を作る時点で NullPointerException")
    void rejectsScopeWithoutProduct() {
        // 準備：商品を選んでいない範囲
        var scope = new SalesScope(null, false, false);

        // 操作と確認：作る時点で止まり、メッセージで理由が分かる
        assertThatThrownBy(() -> new VariantSalesQuery(PERIOD, Basis.ORDER, scope))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("バリアントの売れ行きの範囲は商品を選んだ範囲である");
    }

    @Test
    @DisplayName("販売数量が同じとき、商品カタログにないバリアントの行は、カタログのバリアントの後ろに並ぶ")
    void placesUncatalogedVariantAfterCatalogedOnTie() {
        // 準備：カタログのバリアント 2 つ（販売数量 5 と 3）と、カタログにないバリアント（販売数量 5）
        var productId = new ProductId(UUID.randomUUID());
        var catalogedTop = new VariantId(UUID.randomUUID());
        var catalogedLow = new VariantId(UUID.randomUUID());
        var uncataloged = new VariantId(UUID.randomUUID());
        when(catalogDirectory.findProduct(productId)).thenReturn(Optional.of(new CatalogProduct(productId, "シャツ", List.of(
                new CatalogVariant(catalogedLow, "SHIRT-L", List.of()),
                new CatalogVariant(catalogedTop, "SHIRT-M", List.of())))));
        var scope = SalesScope.ofProduct(productId, false);
        when(queryRepository.variantSales(PERIOD, Basis.ORDER, scope)).thenReturn(List.of(
                new VariantTotal(uncataloged, "SHIRT-OLD", 5, Money.of(5000)),
                new VariantTotal(catalogedLow, "SHIRT-L", 3, Money.of(3000)),
                new VariantTotal(catalogedTop, "SHIRT-M", 5, Money.of(5000))));
        var service = new VariantSalesQueryService(queryRepository, catalogDirectory);

        // 操作：集計する
        var report = service.variants(new VariantSalesQuery(PERIOD, Basis.ORDER, scope));

        // 確認：数量の降順で、同じ 5 ではカタログのバリアントが先、カタログにないバリアントが後ろ
        assertThat(report.variants()).extracting(VariantSales::variantId)
                .containsExactly(catalogedTop, uncataloged, catalogedLow);
    }
}
