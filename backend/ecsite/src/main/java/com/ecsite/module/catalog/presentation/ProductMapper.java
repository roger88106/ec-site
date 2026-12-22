package com.ecsite.module.catalog.presentation;

import com.ecsite.api.admin.model.AddVariantRequest;
import com.ecsite.api.admin.model.CreateProductRequest;
import com.ecsite.api.admin.model.ImageUpload;
import com.ecsite.api.admin.model.ProductActions;
import com.ecsite.api.admin.model.ProductDeleteBlockedReason;
import com.ecsite.api.admin.model.ProductDetail;
import com.ecsite.api.admin.model.ProductImage;
import com.ecsite.api.admin.model.ProductSummary;
import com.ecsite.api.admin.model.ProductSummaryPage;
import com.ecsite.api.admin.model.PublicationStatus;
import com.ecsite.api.admin.model.ReorderVariantsRequest;
import com.ecsite.api.admin.model.SetPublicationPeriodRequest;
import com.ecsite.api.admin.model.UpdateProductRequest;
import com.ecsite.api.admin.model.Variant;
import com.ecsite.common.conversion.EnumConversion;
import com.ecsite.common.model.id.CategoryId;
import com.ecsite.common.model.id.ProductId;
import com.ecsite.common.model.id.TaxCategoryId;
import com.ecsite.common.model.id.VariantId;
import com.ecsite.common.model.value.Money;
import com.ecsite.common.paging.PageResult;
import com.ecsite.common.presentation.ApiDateTimes;
import com.ecsite.module.catalog.application.model.command.AddVariantCommand;
import com.ecsite.module.catalog.application.model.command.ChangePublicationPeriodCommand;
import com.ecsite.module.catalog.application.model.command.CreateProductCommand;
import com.ecsite.module.catalog.application.model.command.ReorderVariantsCommand;
import com.ecsite.module.catalog.application.model.command.UpdateProductCommand;
import com.ecsite.module.catalog.application.model.query.ProductListQuery;
import com.ecsite.module.catalog.application.model.view.ImageUploadView;
import com.ecsite.module.catalog.application.model.view.ProductDetailView;
import com.ecsite.module.catalog.application.model.view.ProductSummaryView;
import com.ecsite.module.catalog.domain.product.vo.ProductActions.DeleteBlockedReason;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;

/**
 * 商品 API のマッパー
 *
 * <p>商品 API のリクエスト・レスポンスと、アプリケーション層のモデルを変換する。
 */
@Component
class ProductMapper {

    /**
     * 商品の登録コマンドに変換する。
     *
     * @param request 商品の登録リクエスト
     * @return 商品の登録コマンド
     */
    CreateProductCommand toCreateProductCommand(CreateProductRequest request) {
        return new CreateProductCommand(
                request.getProductCode(),
                request.getName(),
                request.getDescription(),
                new TaxCategoryId(request.getTaxCategoryId()),
                Money.of(request.getPriceExclTax()),
                // 所属カテゴリと軸は LinkedHashSet で受け取るので、送られた順を保つ
                request.getCategoryIds().stream().map(CategoryId::new).toList(),
                List.copyOf(request.getAxes()));
    }

    /**
     * 商品の編集コマンドに変換する。
     *
     * @param productId 商品 ID
     * @param request   商品の編集リクエスト
     * @return 商品の編集コマンド
     */
    UpdateProductCommand toUpdateProductCommand(UUID productId, UpdateProductRequest request) {
        return new UpdateProductCommand(
                new ProductId(productId),
                request.getName(),
                request.getDescription(),
                new TaxCategoryId(request.getTaxCategoryId()),
                Money.of(request.getPriceExclTax()),
                request.getCategoryIds().stream().map(CategoryId::new).toList(),
                request.getVersion());
    }

    /**
     * バリアントの登録コマンドに変換する。
     *
     * @param productId 商品 ID
     * @param request   バリアントの登録リクエスト
     * @return バリアントの登録コマンド
     */
    AddVariantCommand toAddVariantCommand(UUID productId, AddVariantRequest request) {
        return new AddVariantCommand(new ProductId(productId), request.getVariantCode(), List.copyOf(request.getAxisValues()),
                request.getVersion());
    }

    /**
     * バリアントの並び順の変更コマンドに変換する。
     *
     * @param productId 商品 ID
     * @param request   バリアントの並び順の変更リクエスト
     * @return バリアントの並び順の変更コマンド
     */
    ReorderVariantsCommand toReorderVariantsCommand(UUID productId, ReorderVariantsRequest request) {
        // variantIds は LinkedHashSet で受け取るので、送られた順を保つ
        return new ReorderVariantsCommand(new ProductId(productId),
                request.getVariantIds().stream().map(VariantId::new).toList(), request.getVersion());
    }

    /**
     * 公開期間の変更コマンドに変換する。
     *
     * <p>日時を省略・null にしたら、その側は限りがない。
     *
     * @param productId 商品 ID
     * @param request   公開期間の設定リクエスト
     * @return 公開期間の変更コマンド
     */
    ChangePublicationPeriodCommand toChangePublicationPeriodCommand(UUID productId, SetPublicationPeriodRequest request) {
        return new ChangePublicationPeriodCommand(new ProductId(productId),
                ApiDateTimes.toInstant(request.getPublishStart().orElse(null)),
                ApiDateTimes.toInstant(request.getPublishEnd().orElse(null)),
                request.getVersion());
    }

    /**
     * 商品の詳細のレスポンスに変換する。
     *
     * @param view 商品の詳細のビュー
     * @return 商品の詳細のレスポンス
     */
    ProductDetail toProductDetail(ProductDetailView view) {
        return new ProductDetail()
                .id(view.id().value())
                .productCode(view.productCode())
                .name(view.name())
                .description(view.description())
                .taxCategoryId(view.taxCategoryId().value())
                .priceExclTax(view.priceExclTax().yen())
                .priceInclTax(view.priceInclTax() == null ? null : view.priceInclTax().yen())
                .categoryIds(view.categoryIds().stream().map(CategoryId::value).toList())
                .axes(view.axes())
                .status(toResponseStatus(view.status()))
                .images(view.images().stream().map(ProductMapper::toImage).toList())
                .variants(view.variants().stream().map(ProductMapper::toVariant).toList())
                .actions(toActions(view.actions()))
                .version(view.version())
                .createdAt(ApiDateTimes.toOffsetDateTime(view.createdAt()))
                .updatedAt(ApiDateTimes.toOffsetDateTime(view.updatedAt()))
                .firstShownAt(ApiDateTimes.toOffsetDateTime(view.firstShownAt()))
                .publishStart(ApiDateTimes.toOffsetDateTime(view.publishStart()))
                .publishEnd(ApiDateTimes.toOffsetDateTime(view.publishEnd()));
    }

    /**
     * 管理画面の商品一覧のレスポンスに変換する。
     *
     * @param page 商品の一覧
     * @return 商品の一覧のレスポンス
     */
    ProductSummaryPage toProductSummaryPage(PageResult<ProductSummaryView> page) {
        return new ProductSummaryPage()
                .page(page.page())
                .size(page.size())
                .totalItems(page.totalItems())
                .totalPages(page.totalPages())
                .items(page.items().stream().map(ProductMapper::toSummary).toList());
    }

    /**
     * 画像のアップロードの受付のレスポンスに変換する。
     *
     * @param view 画像のアップロードの受付
     * @return 画像のアップロードの受付のレスポンス
     */
    ImageUpload toImageUpload(ImageUploadView view) {
        return new ImageUpload()
                .uploadId(view.uploadId().value())
                .uploadUrl(view.uploadUrl())
                .headers(view.headers())
                .expiresAt(ApiDateTimes.toOffsetDateTime(view.expiresAt()));
    }

    /**
     * 管理画面の商品一覧の条件を作る。
     *
     * @param code       商品品番またはバリアント品番の前方一致
     * @param name       商品名の部分一致
     * @param status     公開状態
     * @param categoryId カテゴリ ID（子孫のカテゴリを含む）
     * @return 商品一覧の条件
     */
    ProductListQuery toProductListQuery(@Nullable String code, @Nullable String name, @Nullable PublicationStatus status,
                                      @Nullable UUID categoryId) {
        return new ProductListQuery(code, name, status == null ? null : toDomainStatus(status),
                categoryId == null ? null : new CategoryId(categoryId));
    }

    /**
     * リクエストの公開状態を、ドメインの公開状態に変換する。
     *
     * @param status リクエストの公開状態
     * @return ドメインの公開状態
     */
    static com.ecsite.module.catalog.domain.product.vo.PublicationStatus toDomainStatus(PublicationStatus status) {
        return EnumConversion.byName(status, com.ecsite.module.catalog.domain.product.vo.PublicationStatus.class);
    }

    /**
     * ドメインの公開状態を、レスポンスの公開状態に変換する。
     *
     * @param status ドメインの公開状態
     * @return レスポンスの公開状態
     */
    static PublicationStatus toResponseStatus(com.ecsite.module.catalog.domain.product.vo.PublicationStatus status) {
        return EnumConversion.byName(status, PublicationStatus.class);
    }

    /**
     * 削除できない理由をレスポンスに変換する。
     */
    static ProductDeleteBlockedReason toDeleteBlockedReason(DeleteBlockedReason reason) {
        return EnumConversion.byName(reason, ProductDeleteBlockedReason.class);
    }

// ============================== プライベートメソッド ==============================

    /**
     * バリアントをレスポンスに変換する。
     *
     * <p>画像 ID は指定がなければ null のまま返す。
     */
    private static Variant toVariant(ProductDetailView.VariantView view) {
        return new Variant()
                .id(view.id().value())
                .variantCode(view.variantCode())
                .axisValues(view.axisValues())
                .salesSuspended(view.salesSuspended())
                .imageId(view.imageId() == null ? null : view.imageId().value());
    }

    /**
     * 商品画像をレスポンスに変換する。
     */
    private static ProductImage toImage(ProductDetailView.ImageView view) {
        return new ProductImage()
                .id(view.id().value())
                .url(view.url());
    }

    /**
     * 商品一覧の 1 件をレスポンスに変換する。
     */
    private static ProductSummary toSummary(ProductSummaryView view) {
        return new ProductSummary()
                .id(view.id().value())
                .productCode(view.productCode())
                .name(view.name())
                .status(toResponseStatus(view.status()))
                .variantCount(view.variantCount());
    }

    /**
     * できる操作をレスポンスに変換する。
     */
    private static ProductActions toActions(com.ecsite.module.catalog.domain.product.vo.ProductActions actions) {
        return new ProductActions()
                .publish(actions.publish())
                .unpublish(actions.unpublish())
                .discontinue(actions.discontinue())
                .delete(actions.delete())
                .deleteVariants(actions.deleteVariants())
                .addVariant(actions.addVariant())
                .deleteBlockedReason(actions.deleteBlockedReason() == null
                        ? null : toDeleteBlockedReason(actions.deleteBlockedReason()));
    }
}
