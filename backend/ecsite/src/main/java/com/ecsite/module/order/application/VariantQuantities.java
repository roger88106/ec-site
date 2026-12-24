package com.ecsite.module.order.application;

import com.ecsite.common.model.id.VariantId;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.ToIntFunction;

/**
 * バリアントごとの数量
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class VariantQuantities {

    /**
     * 行を、バリアントごとの数量にまとめる。
     *
     * <p>同じバリアントの行は数量を合算する。並びは、バリアントが最初に出た行の順。
     *
     * @param lines       行
     * @param variantIdOf 行のバリアント ID
     * @param quantityOf  行の数量
     * @param <T>         行の型
     * @return バリアント ID → 数量
     */
    public static <T> Map<VariantId, Integer> sum(List<T> lines, Function<T, VariantId> variantIdOf, ToIntFunction<T> quantityOf) {
        var quantities = new LinkedHashMap<VariantId, Integer>();
        // 後の行で上書きすると、在庫数の増減が行の数量の合計と食い違うので、合算する
        lines.forEach(line -> quantities.merge(variantIdOf.apply(line), quantityOf.applyAsInt(line), Integer::sum));
        return quantities;
    }
}
