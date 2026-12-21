import Link from 'next/link'
import { getTranslations } from 'next-intl/server'
import { getApi } from '@/api/client'
import { unwrap } from '@/api/result'
import { CategoryList } from '@/features/catalog/components/CategoryList'
import { ProductGrid } from '@/features/catalog/components/ProductCard'

/** トップに出す新着の商品の数 */
const NEW_ARRIVALS = 8

/**
 * トップ
 *
 * カテゴリの一覧と、新着の商品を出す。
 */
export default async function HomePage() {
  const t = await getTranslations('app.home')
  const tCommon = await getTranslations('common')
  const api = await getApi()
  const [categories, newest] = await Promise.all([
    api.GET('/categories').then(unwrap),
    api.GET('/products', { params: { query: { sort: 'newest', size: NEW_ARRIVALS } } }).then(unwrap),
  ])
  return (
    <>
      {/* 見た目を変えないよう、余白を付ける div の外に置く */}
      <h1 className="sr-only">{tCommon('siteName') /* 店名 */}</h1>
      <div className="space-y-10">
        <section className="space-y-4">
          <h2 className="font-heading text-xl font-semibold">{t('categories') /* カテゴリ */}</h2>
          <CategoryList categories={categories.items} />
        </section>
        <section className="space-y-4">
          <div className="flex items-baseline justify-between">
            <h2 className="font-heading text-xl font-semibold">{t('newest') /* 新着の商品 */}</h2>
            <Link className="text-sm hover:underline" href="/products">
              {t('allProducts') /* すべての商品を見る */}
            </Link>
          </div>
          <ProductGrid emptyMessage={t('empty') /* まだない */} products={newest.items} />
        </section>
      </div>
    </>
  )
}
