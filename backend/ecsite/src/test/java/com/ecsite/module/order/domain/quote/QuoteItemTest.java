package com.ecsite.module.order.domain.quote;

import com.ecsite.common.model.id.ProductId;
import com.ecsite.common.model.id.TaxCategoryId;
import com.ecsite.common.model.id.VariantId;
import com.ecsite.common.model.value.Money;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 見積もりの品目の単体テスト
 *
 * <p>コンストラクターが、数量の下限を検査することだけを確認する。購入できるかの判定は {@code QuoteTest} が確認する。
 */
class QuoteItemTest {

    // ============================== 定数 ==============================

    /**
     * 税込単価
     */
    private static final Money UNIT_PRICE_INCL_TAX = Money.of(1100);

    // ============================== テスト ==============================

    @Test
    @DisplayName("数量 0 は拒否される")
    void rejectsZeroQuantity() {
        // 操作と確認：IllegalArgumentException で拒否される
        assertThatThrownBy(() -> new QuoteItem(variant(), 0, BigDecimal.TEN, UNIT_PRICE_INCL_TAX, Money.ZERO, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("数量 1 は受け付ける")
    void acceptsOne() {
        // 操作：数量 1 の品目を作る
        var item = new QuoteItem(variant(), 1, BigDecimal.TEN, UNIT_PRICE_INCL_TAX, UNIT_PRICE_INCL_TAX, null);

        // 確認：数量をそのまま持つ
        assertThat(item.quantity()).isEqualTo(1);
    }

    @Test
    @DisplayName("購入できない理由が複数あるとき、「表示されない」が「販売停止」と「在庫切れ」より優先される")
    void notShownOutranksSuspendedAndOutOfStock() {
        // 操作：表示されず、販売停止で、販売可能数もない品目を作る
        var item = QuoteItem.of(variant(false, true), 3, 0, BigDecimal.TEN, UNIT_PRICE_INCL_TAX);

        // 確認：理由は「表示されない」
        assertThat(item.unpurchasableReason()).isEqualTo(UnpurchasableReason.NOT_SHOWN);
    }

    @Test
    @DisplayName("購入できない理由が複数あるとき、販売停止が在庫切れと在庫不足より優先される")
    void suspendedOutranksStockReasons() {
        // 操作：販売停止で、販売可能数が 0 の品目を作る
        var item = QuoteItem.of(variant(true, true), 3, 0, BigDecimal.TEN, UNIT_PRICE_INCL_TAX);

        // 確認：理由は販売停止
        assertThat(item.unpurchasableReason()).isEqualTo(UnpurchasableReason.SALES_SUSPENDED);
    }

    @Test
    @DisplayName("販売可能数が 0 で数量にも足りないとき、在庫切れが在庫不足より優先される")
    void outOfStockOutranksInsufficientStock() {
        // 操作：販売可能数が 0 で、数量 3 に足りない品目を作る
        var item = QuoteItem.of(variant(true, false), 3, 0, BigDecimal.TEN, UNIT_PRICE_INCL_TAX);

        // 確認：理由は在庫切れ
        assertThat(item.unpurchasableReason()).isEqualTo(UnpurchasableReason.OUT_OF_STOCK);
    }

    // ============================== 準備の補助 ==============================

    /**
     * 表示中で販売中のバリアントの情報を作る。
     *
     * @return バリアントの情報
     */
    private static VariantInfo variant() {
        return variant(true, false);
    }

    /**
     * 表示するか・販売停止かを指定したバリアントの情報を作る。
     *
     * @param visible        表示されるか
     * @param salesSuspended 販売停止か
     * @return バリアントの情報
     */
    private static VariantInfo variant(boolean visible, boolean salesSuspended) {
        return new VariantInfo(new VariantId(UUID.randomUUID()), new ProductId(UUID.randomUUID()), "P-1", "P-1-1", "商品", List.of(), Money.of(1000),
                new TaxCategoryId(UUID.randomUUID()), null, visible, salesSuspended);
    }
}
