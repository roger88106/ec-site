import { describe, expect, test } from 'vitest'
import type { components } from '@/api/generated/store'
import OrdersPage from '@/app/orders/page'
import { signInAs } from '@/test/auth'
import { ORDER_ID } from '@/test/fixtures'
import { redirectedTo, resetRequest } from '@/test/next'
import { renderStatic } from '@/test/render'
import { http, server } from '@/test/server'

/** 注文の一覧の 1 行 */
type OrderSummary = components['schemas']['OrderSummary']

/** 受付済みの注文の 1 行 */
const ACCEPTED_ORDER: OrderSummary = {
  id: ORDER_ID,
  orderNumber: '20261010-482915',
  orderedAt: '2026-10-10T03:00:00Z',
  totalAmount: 3200,
  status: 'ACCEPTED',
}

/**
 * 注文の一覧の画面を開く。
 *
 * @returns 画面
 */
function openOrdersPage() {
  return OrdersPage({ params: Promise.resolve({}), searchParams: Promise.resolve({}) })
}

/**
 * 注文の一覧の API が返す注文を決めて、画面を DOM に読み込む（会員がログインしている）。
 *
 * @param items 注文の API が返す注文
 * @returns 画面を対象にした問い合わせの関数
 */
async function renderOrdersPage(items: OrderSummary[]) {
  signInAs()
  server.use(
    http.get('/me/orders', ({ response }) =>
      response(200).json({
        items,
        page: 1,
        size: 20,
        totalItems: items.length,
        totalPages: items.length === 0 ? 0 : 1,
      }),
    ),
  )
  return renderStatic(await openOrdersPage())
}

describe('注文の一覧の画面', () => {
  test('注文番号（注文の画面へのリンク）、総額、状態を示す', async () => {
    const view = await renderOrdersPage([ACCEPTED_ORDER])

    expect(view.getByRole('link', { name: '20261010-482915' })).toHaveAttribute('href', `/orders/${ORDER_ID}`)
    expect(view.getByText('3,200 円')).toBeInTheDocument()
    expect(view.getByText('受付')).toBeInTheDocument()
  })

  test('注文が 0 件なら、まだないことと商品を探すリンクを示す', async () => {
    const view = await renderOrdersPage([])

    expect(view.getByText('ご注文はまだありません。')).toBeInTheDocument()
    expect(view.getByRole('link', { name: '商品を探す' })).toHaveAttribute('href', '/products')
  })

  test('ログインしていなければ、ログインの画面へ移る', async () => {
    resetRequest({ headers: { 'x-pathname': '/orders' } })

    expect(await redirectedTo(openOrdersPage)).toBe(`/login?returnTo=${encodeURIComponent('/orders')}`)
  })
})
