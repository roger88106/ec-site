import { describe, expect, test } from 'vitest'
import CheckoutPage from '@/app/checkout/[checkoutId]/page'
import { signInAs } from '@/test/auth'
import { CHECKOUT_ID, ORDER_ID } from '@/test/fixtures'
import { expectNotFound, redirectedTo, resetRequest } from '@/test/next'
import { http, server } from '@/test/server'

/** 形の違う ID（UUID でない） */
const MALFORMED_ID = 'not-a-uuid'

/**
 * 注文手続きの画面を、指定の ID で開く。
 *
 * @param checkoutId URL の注文手続きの ID
 * @returns 画面
 */
function openCheckoutPage(checkoutId: string) {
  return CheckoutPage({
    params: Promise.resolve({ checkoutId }),
    searchParams: Promise.resolve({}),
  })
}

describe('注文手続きの画面の確認の順', () => {
  test('DC-135-14 ログインしていない人が形の違う ID で開くと、ログインの画面に移る', async () => {
    resetRequest({ headers: { 'x-pathname': `/checkout/${MALFORMED_ID}` } })

    expect(await redirectedTo(() => openCheckoutPage(MALFORMED_ID))).toBe(
      `/login?returnTo=${encodeURIComponent(`/checkout/${MALFORMED_ID}`)}`,
    )
  })

  test('ログインした人が形の違う ID で開くと、「見つかりません」になる', async () => {
    signInAs()

    await expectNotFound(() => openCheckoutPage(MALFORMED_ID))
  })

  test('注文が成立済みの注文手続きを開くと、その注文の画面へ移る', async () => {
    signInAs()
    server.use(
      http.get('/checkouts/{checkoutId}', ({ response }) =>
        response(200).json({
          id: CHECKOUT_ID,
          items: [],
          amounts: { itemsTotal: 0, shippingFee: 0, total: 0, taxes: [] },
          expiresAt: '2026-10-10T03:15:00Z',
          orderId: ORDER_ID,
        }),
      ),
    )

    expect(await redirectedTo(() => openCheckoutPage(CHECKOUT_ID))).toBe(`/orders/${ORDER_ID}`)
  })
})
