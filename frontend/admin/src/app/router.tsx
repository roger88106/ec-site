import type { ComponentType } from 'react'
import { Navigate, type RouteObject } from 'react-router'
import { ErrorPage } from '@/app/ErrorPage'
import { Layout } from '@/app/Layout'
import { NotFoundPage } from '@/app/NotFoundPage'
import { paths, routePatterns } from '@/app/paths'
import type { Permission } from '@/auth/permissions'
import { RequirePermission } from '@/auth/RequirePermission'
import { LoadingMessage } from '@/components/LoadingMessage'

/**
 * 画面を開くときに読み込む、ルートの lazy の関数を作る。
 *
 * 画面の export の名前の間違いを、型の検査で見つける。
 *
 * @param load 画面のモジュールを読み込む関数
 * @param name 画面の export の名前
 * @returns ルートの lazy に渡す関数
 */
function lazyPage<K extends string>(load: () => Promise<Record<K, ComponentType>>, name: K) {
  return async () => {
    const module = await load()
    return { Component: module[name] }
  }
}

/**
 * 権限の枠で包んだ画面を開くときに読み込む、ルートの lazy の関数を作る。
 *
 * 権限がなければ、画面の代わりに「権限がない」を示す。
 *
 * @param load       画面のモジュールを読み込む関数
 * @param name       画面の export の名前
 * @param permission 画面を開くのに必要な権限
 * @returns ルートの lazy に渡す関数
 */
function lazyReportPage<K extends string>(
  load: () => Promise<Record<K, ComponentType>>,
  name: K,
  permission: Permission,
) {
  return async () => {
    const Page: ComponentType = (await load())[name]
    return {
      element: (
        <RequirePermission permission={permission}>
          <Page />
        </RequirePermission>
      ),
    }
  }
}

/** 画面の URL（管理画面の構成の「画面の URL」） */
export const routes: RouteObject[] = [
  {
    path: routePatterns.top,
    element: <Layout />,
    // 枠の描画の例外は、画面の全体にエラーの画面を表示する
    errorElement: <ErrorPage />,
    children: [
      // 画面の描画の例外と、画面の JavaScript の読み込みの失敗は、本文の領域にエラーの画面を表示し、枠（メニューとヘッダー）を残す
      {
        errorElement: <ErrorPage />,
        // 最初に開いた画面を読み込む間は、枠を残して「読み込み中…」を表示する
        hydrateFallbackElement: <LoadingMessage />,
        children: [
          { index: true, element: <Navigate replace to={paths.products()} /> },
          {
            path: routePatterns.products,
            lazy: lazyPage(() => import('@/features/product/pages/ProductListPage'), 'ProductListPage'),
          },
          {
            path: routePatterns.productNew,
            lazy: lazyPage(() => import('@/features/product/pages/ProductCreatePage'), 'ProductCreatePage'),
          },
          {
            path: routePatterns.product,
            lazy: lazyPage(() => import('@/features/product/pages/ProductEditPage'), 'ProductEditPage'),
          },
          {
            path: routePatterns.stock,
            lazy: lazyPage(() => import('@/features/inventory/pages/StockPage'), 'StockPage'),
          },
          {
            path: routePatterns.categories,
            lazy: lazyPage(() => import('@/features/category/pages/CategoryPage'), 'CategoryPage'),
          },
          {
            path: routePatterns.taxCategories,
            lazy: lazyPage(() => import('@/features/tax/pages/TaxCategoryListPage'), 'TaxCategoryListPage'),
          },
          {
            path: routePatterns.taxCategory,
            lazy: lazyPage(() => import('@/features/tax/pages/TaxRatesPage'), 'TaxRatesPage'),
          },
          {
            path: routePatterns.orders,
            lazy: lazyPage(() => import('@/features/order/pages/OrderListPage'), 'OrderListPage'),
          },
          {
            path: routePatterns.order,
            lazy: lazyPage(() => import('@/features/order/pages/OrderDetailPage'), 'OrderDetailPage'),
          },
          // レポートは権限で出し分ける（URL で開いても、権限がなければ「権限がない」を示す）
          {
            path: routePatterns.salesTrend,
            lazy: lazyReportPage(
              () => import('@/features/report/pages/SalesTrendPage'),
              'SalesTrendPage',
              'report-sales-trend:read',
            ),
          },
          {
            path: routePatterns.variantSales,
            lazy: lazyReportPage(
              () => import('@/features/report/pages/VariantSalesPage'),
              'VariantSalesPage',
              'report-variant-sales:read',
            ),
          },
          {
            path: routePatterns.customerBreakdown,
            lazy: lazyReportPage(
              () => import('@/features/report/pages/CustomerBreakdownPage'),
              'CustomerBreakdownPage',
              'report-customer:read',
            ),
          },
          { path: '*', element: <NotFoundPage /> },
        ],
      },
    ],
  },
]
