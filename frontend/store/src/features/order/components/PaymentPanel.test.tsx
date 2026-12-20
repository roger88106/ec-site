// @vitest-environment jsdom
import { screen } from '@testing-library/react'
import { describe, expect, test, vi } from 'vitest'
import { payOrder } from '@/actions/order'
import { PaymentPanel } from '@/features/order/components/PaymentPanel'
import { order } from '@/test/fixtures'
import { renderInBrowser } from '@/test/render'

// 支払う操作はサーバーアクションを通るので、結果の表示だけを、差し替えた結果で確認する。動作はサーバーアクションのテストと E2E で確認する（テストの書き方の「テストの種類と基準」）
vi.mock('@/actions/order', () => ({ payOrder: vi.fn(async () => ({ ok: true })) }))

/** 支払待ちの注文（支払える） */
const pending = order({
  status: 'PENDING_PAYMENT',
  paymentDeadline: '2026-10-10T15:35:00Z',
  actions: { requestCancellation: false, pay: true },
})

describe('注文の支払のパネル', () => {
  test('AC-193-1 支払う操作の失敗の文は、送る前からある状態の知らせ（status）の領域に入る', async () => {
    vi.mocked(payOrder).mockResolvedValueOnce({
      ok: false,
      message: '支払画面に移れませんでした。',
      errorCode: 'ORDER_NOT_PAYABLE',
    })
    const { user } = renderInBrowser(<PaymentPanel order={pending} returned={false} />)

    // 送る前も、領域は 1 つあり、文はない
    expect(screen.getAllByRole('status')).toHaveLength(1)
    const statusRegion = screen.getByRole('status')
    expect(statusRegion).toBeEmptyDOMElement()

    await user.click(screen.getByRole('button', { name: '支払う' }))

    // 失敗の後は、同じ領域に文が入る
    expect(await screen.findByText('支払画面に移れませんでした。')).toBeInTheDocument()
    expect(screen.getAllByRole('status')).toHaveLength(1)
    expect(screen.getByRole('status')).toBe(statusRegion)
    expect(statusRegion).toHaveTextContent('支払画面に移れませんでした。')
  })
})
