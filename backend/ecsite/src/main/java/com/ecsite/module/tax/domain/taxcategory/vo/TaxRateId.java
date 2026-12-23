package com.ecsite.module.tax.domain.taxcategory.vo;

import com.ecsite.common.model.base.EntityId;
import lombok.NonNull;

import java.util.UUID;

/**
 * 税率の識別子
 *
 * @param value 識別子の値
 */
public record TaxRateId(@NonNull UUID value) implements EntityId {

    /**
     * 新しい税率の識別子を作る。
     *
     * @return 税率の識別子
     */
    public static TaxRateId newId() {
        return new TaxRateId(UUID.randomUUID());
    }

    /**
     * 識別子の値を UUID の文字列で返す。
     *
     * <p>record の既定の形（{@code TaxRateId[value=...]}）にしない。文字列に連結する所（メッセージ、ログ、ファイルのキー）で、UUID の文字列のままにするため。
     *
     * @return UUID の文字列
     */
    @Override
    public String toString() {
        return value.toString();
    }
}
