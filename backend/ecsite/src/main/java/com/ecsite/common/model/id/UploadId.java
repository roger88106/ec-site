package com.ecsite.common.model.id;

import com.ecsite.common.model.base.EntityId;
import lombok.NonNull;

import java.util.UUID;

/**
 * アップロードの識別子
 *
 * @param value 識別子の値
 */
public record UploadId(@NonNull UUID value) implements EntityId {

    /**
     * 新しいアップロードの識別子を作る。
     *
     * @return アップロードの識別子
     */
    public static UploadId newId() {
        return new UploadId(UUID.randomUUID());
    }

    /**
     * 識別子の値を UUID の文字列で返す。
     *
     * <p>record の既定の形（{@code UploadId[value=...]}）にしない。文字列に連結する所（メッセージ、ログ、ファイルのキー）で、UUID の文字列のままにするため。
     *
     * @return UUID の文字列
     */
    @Override
    public String toString() {
        return value.toString();
    }
}
