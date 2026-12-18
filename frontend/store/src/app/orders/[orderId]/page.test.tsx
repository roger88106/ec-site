// @vitest-environment jsdom
import { screen } from '@testing-library/react'
import { describe, expect, test, vi } from 'vitest'
import { payOrder, requestCancellation } from '@/actions/order'
import type { Order } from '@/api/types'
import OrderPage from '@/app/orders/[orderId]/page'
import { signInAs } from '@/test/auth'
import { ORDER_ID, order } from '@/test/fixtures'
import { renderInBrowser, renderStatic } from '@/test/render'
import { http, server } from '@/test/server'

// 支払う操作と申請の操作はサーバーアクションを通るので、結果の表示だけを、差し替えた結果で確認する。動作はサーバーアクションのテストと E2E で確認する（テストの書き方の「テストの種類と基準」）
vi.mock('@/actions/order', () => ({
  payOrder: vi.fn(async () => ({ ok: true })),
  requestCancellation: vi.fn(async () => ({ ok: true })),
}))

/** 受付済みの注文（キャンセルを申請できる。支払の欄は出さない） */
const ACCEPTED = order()

/** 支払待ちの注文（支払える。キャンセルの欄は出さない） */
const PENDING_PAYMENT = order({
  status: 'PENDING_PAYMENT',
  paymentDeadline: '2026-10-10T15:35:00Z',
  actions: { requestCancellation: false, pay: true },
})

/** 出荷済みの注文（キャンセルの欄を出さない） */
const SHIPPED = order({ status: 'SHIPPED', actions: { requestCancellation: false, pay: false } })

/**
 * 注文の画面を DOM に読み込む（会員がログインしている）。
 *
 * @param apiOrder 注文の API が返す注文
 * @returns 画面を対象にした問い合わせの関数
 */
async function renderOrderPage(apiOrder: Order) {
  return renderStatic(await orderPage(apiOrder))
}

/**
 * 注文の画面の関数を呼び、描画する前の画面を返す（会員がログインしている）。
 *
 * @param apiOrder 注文の API が返す注文
 * @returns 画面
 */
async function orderPage(apiOrder: Order) {
  signInAs()
  server.use(
    http.get('/orders/{orderId}', ({ response }) => response(200).json(apiOrder)),
    http.get('/shop', ({ response }) => response(200).json({ contactEmail: 'support@example.com' })),
  )
  return OrderPage({
    params: Promise.resolve({ orderId: ORDER_ID }),
    searchParams: Promise.resolve({}),
  })
}

describe('注文の画面の欄の出し分け', () => {
  test('AC-151 支払待ちの注文は、支払の欄を出し、「支払う」を示す', async () => {
    const view = await renderOrderPage(PENDING_PAYMENT)

    expect(view.getByRole('heading', { name: 'お支払い' })).toBeInTheDocument()
    expect(view.getByRole('button', { name: '支払う' })).toBeInTheDocument()
  })

  test('支払待ちでない注文は、支払の欄を出さない', async () => {
    const view = await renderOrderPage(ACCEPTED)

    expect(view.queryByRole('heading', { name: 'お支払い' })).toBeNull()
    expect(view.queryByRole('button', { name: '支払う' })).toBeNull()
  })

  test('AC-158 支払待ちの注文は、キャンセルの欄を出さない', async () => {
    const view = await renderOrderPage(PENDING_PAYMENT)

    expect(view.queryByRole('heading', { name: 'キャンセル' })).toBeNull()
  })

  test('AC-171 出荷済みの注文は、キャンセルの欄を出さない', async () => {
    const view = await renderOrderPage(SHIPPED)

    expect(view.queryByRole('heading', { name: 'キャンセル' })).toBeNull()
  })

  test('キャンセルを申請できる注文は、キャンセルの欄を出す', async () => {
    const view = await renderOrderPage(ACCEPTED)

    expect(view.getByRole('heading', { name: 'キャンセル' })).toBeInTheDocument()
  })
})

describe('操作に失敗した後の欄の見出しと失敗の文', () => {
  /** 失敗の文 */
  const FAILURE = '失敗の理由'

  /** 申請も支払もできない */
  const NO_ACTIONS = { requestCancellation: false, pay: false }

  test.each([
    ['出荷済み', order({ status: 'SHIPPED', actions: NO_ACTIONS })],
    ['キャンセル済み', order({ status: 'CANCELLED', actions: NO_ACTIONS })],
  ])(
    'AC-681-1 申請に失敗した後、画面を再表示して %s になっても、「キャンセル」の見出しと失敗の文を示す',
    async (_name, after) => {
      vi.spyOn(window, 'confirm').mockReturnValue(true)
      vi.mocked(requestCancellation).mockResolvedValueOnce({ ok: false, message: FAILURE })
      const { user, rerender } = renderInBrowser(await orderPage(ACCEPTED))
      await user.click(screen.getByRole('button', { name: 'キャンセルを申請する' }))
      const message = await screen.findByText(FAILURE)

      rerender(await orderPage(after))

      expect(screen.getByRole('heading', { name: 'キャンセル' })).toBeInTheDocument()
      expect(screen.getByText(FAILURE)).toBe(message)
      expect(screen.queryByRole('button', { name: 'キャンセルを申請する' })).toBeNull()
    },
  )

  test.each([
    ['支払済み', order({ status: 'ACCEPTED' })],
    ['期限切れ', { ...PENDING_PAYMENT, actions: NO_ACTIONS }],
  ])(
    'AC-681-2 支払に失敗した後、画面を再表示して %s になっても、「お支払い」の見出しと失敗の文を示す',
    async (_name, after) => {
      vi.mocked(payOrder).mockResolvedValueOnce({ ok: false, message: FAILURE })
      const { user, rerender } = renderInBrowser(await orderPage(PENDING_PAYMENT))
      await user.click(screen.getByRole('button', { name: '支払う' }))
      const message = await screen.findByText(FAILURE)

      rerender(await orderPage(after))

      expect(screen.getByRole('heading', { name: 'お支払い' })).toBeInTheDocument()
      expect(screen.getByText(FAILURE)).toBe(message)
      expect(screen.queryByRole('button', { name: '支払う' })).toBeNull()
    },
  )

  test('AC-193-1 失敗の文は、画面を再表示した後も、同じ状態の知らせ（status）の領域の要素に入っている', async () => {
    vi.mocked(payOrder).mockResolvedValueOnce({ ok: false, message: FAILURE })
    const { user, rerender } = renderInBrowser(await orderPage(PENDING_PAYMENT))
    await user.click(screen.getByRole('button', { name: '支払う' }))
    const region = (await screen.findByText(FAILURE)).closest('[role="status"]')
    expect(region).not.toBeNull()

    rerender(await orderPage(order({ status: 'ACCEPTED' })))

    expect(screen.getByText(FAILURE).closest('[role="status"]')).toBe(region)
  })

  test('AC-681-3 失敗の文がないとき、出荷済みの注文は、「お支払い」と「キャンセル」の見出しを示さない', async () => {
    const view = await renderOrderPage(SHIPPED)

    expect(view.queryByRole('heading', { name: 'お支払い' })).toBeNull()
    expect(view.queryByRole('heading', { name: 'キャンセル' })).toBeNull()
  })
})
