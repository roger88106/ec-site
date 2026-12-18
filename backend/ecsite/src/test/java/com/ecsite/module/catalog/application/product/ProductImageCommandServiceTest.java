package com.ecsite.module.catalog.application.product;

import com.ecsite.common.id.IdGenerator;
import com.ecsite.common.model.id.AssetId;
import com.ecsite.common.model.id.ProductId;
import com.ecsite.module.catalog.application.model.PreparedImage;
import com.ecsite.module.catalog.application.port.MediaDirectory;
import com.ecsite.module.catalog.domain.product.Product;
import com.ecsite.module.catalog.domain.product.ProductImage;
import com.ecsite.module.catalog.domain.product.port.ProductRepository;
import com.ecsite.module.catalog.domain.product.vo.ProductImageId;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 商品画像のコマンドサービスの単体テスト
 */
class ProductImageCommandServiceTest {

    // ============================== Bean ==============================

    /**
     * 商品リポジトリ（mock）
     */
    private final ProductRepository productRepository = mock(ProductRepository.class);

    /**
     * メディアの腐敗防止層（mock）
     */
    private final MediaDirectory mediaDirectory = mock(MediaDirectory.class);

    /**
     * 商品の取得と状態の切り替え（mock）
     */
    private final ProductLoader productLoader = mock(ProductLoader.class);

    /**
     * 識別子の生成（mock）
     */
    private final IdGenerator idGenerator = mock(IdGenerator.class);

    /**
     * 商品画像のコマンドサービス
     */
    private final ProductImageCommandService service =
            new ProductImageCommandService(productRepository, mediaDirectory, productLoader, idGenerator);

    // ============================== テスト ==============================

    @Test
    @DisplayName("AC-650-8 商品がそのアセットの画像を既に持つとき、商品を保存せず、既存の画像 ID を返す")
    void returnsExistingImageWithoutSaving() {
        // 準備：用意した画像のアセットを、既に画像として持つ商品
        var productId = new ProductId(UUID.randomUUID());
        var prepared = new PreparedImage(new AssetId(UUID.randomUUID()));
        var existing = new ProductImage(new ProductImageId(UUID.randomUUID()), prepared.assetId(), 0);
        var product = mock(Product.class);
        when(product.images()).thenReturn(List.of(existing));
        when(productLoader.get(productId, 2L)).thenReturn(product);
        when(idGenerator.generate()).thenReturn(UUID.randomUUID());

        // 操作：同じ画像を追加する
        var imageId = service.saveAddedImage(productId, 2L, prepared);

        // 確認：既存の画像 ID を返し、画像を加えず、商品を保存しない
        assertThat(imageId).isEqualTo(existing.id());
        verify(product, never()).addImage(any(), any());
        verify(productRepository, never()).save(any());
    }
}
