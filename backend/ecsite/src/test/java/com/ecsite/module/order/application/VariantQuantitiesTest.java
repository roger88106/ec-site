package com.ecsite.module.order.application;

import com.ecsite.common.model.id.VariantId;
import com.ecsite.module.order.application.model.CartSnapshot;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;

/**
 * バリアントごとの数量の単体テスト
 */
class VariantQuantitiesTest {

    // ============================== 定数 ==============================

    /**
     * 1 つ目のバリアントの ID
     *
     * <p>並びの確認のため、2 つ目のバリアントより大きい値にする。
     */
    private static final VariantId FIRST_VARIANT = new VariantId(UUID.fromString("00000000-0000-0000-0000-000000000002"));

    /**
     * 2 つ目のバリアントの ID
     */
    private static final VariantId SECOND_VARIANT = new VariantId(UUID.fromString("00000000-0000-0000-0000-000000000001"));

    /**
     * 1 つ目の行の数量
     */
    private static final int FIRST_QUANTITY = 2;

    /**
     * 2 つ目の行の数量
     */
    private static final int SECOND_QUANTITY = 3;

    /**
     * 3 つ目の行の数量
     */
    private static final int THIRD_QUANTITY = 5;

    // ============================== テスト ==============================

    @Test
    @DisplayName("同じバリアントの行が 2 つあると、数量を合算して 1 つにまとめる")
    void sumsSameVariant() {
        // 準備：同じバリアントの 2 行
        var lines = List.of(new CartSnapshot.Line(FIRST_VARIANT, FIRST_QUANTITY), new CartSnapshot.Line(FIRST_VARIANT, SECOND_QUANTITY));

        // 操作：バリアントごとの数量にまとめる
        var quantities = sum(lines);

        // 確認：2 行の数量の合計が 1 つだけある
        assertThat(quantities).containsExactly(entry(FIRST_VARIANT, FIRST_QUANTITY + SECOND_QUANTITY));
    }

    @Test
    @DisplayName("異なるバリアントの行は、合算せずに別々に残す")
    void keepsDifferentVariants() {
        // 準備：異なるバリアントの 2 行
        var lines = List.of(new CartSnapshot.Line(FIRST_VARIANT, FIRST_QUANTITY), new CartSnapshot.Line(SECOND_VARIANT, SECOND_QUANTITY));

        // 操作：バリアントごとの数量にまとめる
        var quantities = sum(lines);

        // 確認：それぞれの数量がそのまま残る
        assertThat(quantities).containsOnly(entry(FIRST_VARIANT, FIRST_QUANTITY), entry(SECOND_VARIANT, SECOND_QUANTITY));
    }

    @Test
    @DisplayName("同じバリアントの行が離れていると、最初に出た行の位置にまとめる")
    void keepsOrderOfFirstAppearance() {
        // 準備：1 つ目のバリアントの行の間に、2 つ目のバリアントの行がある
        var lines = List.of(new CartSnapshot.Line(FIRST_VARIANT, FIRST_QUANTITY), new CartSnapshot.Line(SECOND_VARIANT, SECOND_QUANTITY),
                new CartSnapshot.Line(FIRST_VARIANT, THIRD_QUANTITY));

        // 操作：バリアントごとの数量にまとめる
        var quantities = sum(lines);

        // 確認：最初に出た順に並ぶ
        assertThat(quantities).containsExactly(entry(FIRST_VARIANT, FIRST_QUANTITY + THIRD_QUANTITY), entry(SECOND_VARIANT, SECOND_QUANTITY));
    }

    // ============================== 準備の補助 ==============================

    /**
     * カートの品目を、バリアントごとの数量にまとめる。
     *
     * @param lines 品目
     * @return バリアント ID → 数量
     */
    private static Map<VariantId, Integer> sum(List<CartSnapshot.Line> lines) {
        return VariantQuantities.sum(lines, CartSnapshot.Line::variantId, CartSnapshot.Line::quantity);
    }
}
