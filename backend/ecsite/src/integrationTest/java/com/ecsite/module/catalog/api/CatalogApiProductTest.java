package com.ecsite.module.catalog.api;

import com.ecsite.common.model.id.ProductId;
import com.ecsite.common.model.id.VariantId;
import com.ecsite.module.catalog.api.model.AxisValue;
import com.ecsite.module.catalog.api.model.ProductVariants;
import com.ecsite.support.MutableClock;
import com.ecsite.support.config.IntegrationTest;
import com.ecsite.support.data.CatalogTestData;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 商品カタログの API の、商品を 1 件取得する {@link CatalogApi#findProduct} の統合テスト
 *
 * <p>商品は B 側の API で作る。テストごとにロールバックする。
 *
 * <p>準備のデータと確認の期待値は、同じ定数から作る（準備した物から期待値を取り出さない）。
 * 商品品番・ID は実行ごとに作るので、確認の補助に引数で渡す。
 */
@IntegrationTest
@Transactional
class CatalogApiProductTest {

    // ============================== 定数 ==============================

    /**
     * 税区分「標準」の税率（%）
     */
    private static final String STANDARD_RATE = "10";

    /**
     * T シャツの商品名
     */
    private static final String PRODUCT_NAME = "T シャツ";

    /**
     * T シャツの税抜価格
     */
    private static final long PRICE_EXCL_TAX = 1800;

    /**
     * 軸「色」
     */
    private static final String COLOR = "色";

    /**
     * 軸「サイズ」
     */
    private static final String SIZE = "サイズ";

    /**
     * 1 つ目のバリアントの色
     */
    private static final String WHITE = "白";

    /**
     * 1 つ目のバリアントのサイズ
     */
    private static final String MEDIUM = "M";

    /**
     * 2 つ目のバリアントの色
     */
    private static final String BLACK = "黒";

    /**
     * 2 つ目のバリアントのサイズ
     */
    private static final String LARGE = "L";

    // ============================== Bean ==============================

    @Autowired
    CatalogApi api;

    @Autowired
    MockMvc mockMvc;

    @Autowired
    MutableClock clock;

    /**
     * 税区分・カテゴリ・商品を作る補助
     */
    private CatalogTestData catalog;

    /**
     * 税区分「標準」の ID
     */
    private UUID standard;

    @BeforeEach
    void setUp() throws Exception {
        catalog = new CatalogTestData(mockMvc, clock);
        standard = catalog.taxCategory("標準", STANDARD_RATE);
    }

    // ============================== テスト ==============================

    @Test
    @DisplayName("商品の ID・商品名と、バリアントの ID・品番・軸の名前と値を、登録の順に返す")
    void returnsProductWithVariants() throws Exception {
        // 準備：T シャツ（白・M、黒・L）
        var product = tShirt();

        // 操作：商品を取得する
        var found = api.findProduct(new ProductId(product.id));

        // 確認：商品の ID と商品名、2 つのバリアントが登録の順
        assertThat(found).isPresent();
        assertThat(found.get().productId()).isEqualTo(new ProductId(product.id));
        assertThat(found.get().name()).isEqualTo(PRODUCT_NAME);
        assertThat(found.get().variants()).containsExactly(
                new ProductVariants.Variant(new VariantId(product.variantIds.get(0)), product.variantCodes.get(0),
                        List.of(new AxisValue(COLOR, WHITE), new AxisValue(SIZE, MEDIUM))),
                new ProductVariants.Variant(new VariantId(product.variantIds.get(1)), product.variantCodes.get(1),
                        List.of(new AxisValue(COLOR, BLACK), new AxisValue(SIZE, LARGE))));
    }

    @Test
    @DisplayName("軸のない商品のバリアントは、軸の値が空")
    void returnsEmptyAxisValuesWithoutAxes() throws Exception {
        // 準備：軸のない商品
        var product = catalog.product(standard, "軸のない商品", PRICE_EXCL_TAX);

        // 操作：商品を取得する
        var found = api.findProduct(new ProductId(product.id));

        // 確認：バリアントが 1 つあり、軸の値が空
        assertThat(found).isPresent();
        assertThat(found.get().variants()).hasSize(1);
        assertThat(found.get().variants().getFirst().axisValues()).isEmpty();
    }

    @Test
    @DisplayName("一度も公開していない商品も返す")
    void returnsNeverPublishedProduct() throws Exception {
        // 準備：公開していない商品
        var product = tShirt();

        // 操作と確認：返る
        assertThat(api.findProduct(new ProductId(product.id))).isPresent();
    }

    @Test
    @DisplayName("販売を終了した商品も返す")
    void returnsDiscontinuedProduct() throws Exception {
        // 準備：公開した後に販売を終了した商品
        var product = tShirt().publish().discontinue();

        // 操作と確認：返り、バリアントも全て返る
        var found = api.findProduct(new ProductId(product.id));
        assertThat(found).isPresent();
        assertThat(found.get().variants()).hasSize(2);
    }

    @Test
    @DisplayName("販売停止のバリアントも含めて返す")
    void returnsSuspendedVariants() throws Exception {
        // 準備：公開し、2 つ目のバリアントを販売停止にした商品
        var product = tShirt().publish().suspend(1);

        // 操作と確認：2 つのバリアントが返る
        var found = api.findProduct(new ProductId(product.id));
        assertThat(found).isPresent();
        assertThat(found.get().variants()).hasSize(2);
    }

    @Test
    @DisplayName("存在しない商品は空を返す")
    void returnsEmptyForUnknownProduct() {
        // 操作と確認：存在しない ID には空を返す
        assertThat(api.findProduct(new ProductId(UUID.randomUUID()))).isEmpty();
    }

    @Test
    @DisplayName("商品 ID が null なら NullPointerException")
    void rejectsNullProductId() {
        // 操作と確認：null は受け付けない
        assertThatThrownBy(() -> api.findProduct(null)).isInstanceOf(NullPointerException.class);
    }

    // ============================== 準備の補助 ==============================

    /**
     * T シャツ（白・M、黒・L）を、定数から登録する（公開しない）。
     *
     * @return 商品
     */
    private CatalogTestData.TestProduct tShirt() throws Exception {
        return catalog.product(standard, PRODUCT_NAME, PRICE_EXCL_TAX, COLOR, SIZE).variant(WHITE, MEDIUM).variant(BLACK, LARGE);
    }
}
