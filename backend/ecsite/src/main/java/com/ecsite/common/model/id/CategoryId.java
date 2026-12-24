package com.ecsite.common.model.id;

import com.ecsite.common.model.base.EntityId;
import lombok.NonNull;

import java.util.UUID;

/**
 * カテゴリーの識別子
 *
 * @param value 識別子の値
 */
public record CategoryId(@NonNull UUID value) implements EntityId {

    /**
     * 新しいカテゴリーの識別子を作る。
     *
     * @return カテゴリーの識別子
     */
    public static CategoryId newId() {
        return new CategoryId(UUID.randomUUID());
    }

    /**
     * 識別子の値を UUID の文字列で返す。
     *
     * <p>record の既定の形（{@code CategoryId[value=...]}）にしない。文字列に連結する所（メッセージ、ログ、ファイルのキー）で、UUID の文字列のままにするため。
     *
     * @return UUID の文字列
     */
    @Override
    public String toString() {
        return value.toString();
    }
}
