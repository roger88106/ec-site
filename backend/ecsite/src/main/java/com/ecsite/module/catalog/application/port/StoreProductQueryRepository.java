package com.ecsite.module.catalog.application.port;

import com.ecsite.common.model.id.ProductId;
import com.ecsite.common.model.id.TaxCategoryId;
import com.ecsite.common.paging.PageRequest;
import com.ecsite.common.paging.PageResult;
import com.ecsite.module.catalog.application.model.query.StoreProductListQuery;
import com.ecsite.module.catalog.application.model.view.StoreProductDetailView;
import com.ecsite.module.catalog.application.model.view.StoreProductSummaryView;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;

/**
 * 店舗の商品照会のクエリリポジトリ
 *
 * <p>対象は店舗に表示される商品だけ。税込価格は、渡された税区分ごとの率で SQL で計算する。
 * 率のない税区分の商品は、税込価格を出せないので対象にしない。
 */
public interface StoreProductQueryRepository {

    /**
     * 店舗の商品一覧を取得する。
     *
     * @param query   絞り込みと並び順
     * @param request ページの指定
     * @param now     表示時刻
     * @param rates   税区分 ID → 表示時刻で有効な率（%）
     * @return 商品の一覧
     */
    PageResult<StoreProductSummaryView> findVisible(StoreProductListQuery query, PageRequest request, Instant now,
                                                Map<TaxCategoryId, BigDecimal> rates);

    /**
     * 店舗の商品の詳細を取得する。
     *
     * @param id    商品 ID
     * @param now   表示時刻
     * @param rates 税区分 ID → 表示時刻で有効な率（%）
     * @return 商品の詳細。表示されない商品なら空
     */
    Optional<StoreProductDetailView> findVisibleDetail(ProductId id, Instant now, Map<TaxCategoryId, BigDecimal> rates);
}
