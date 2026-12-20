// @vitest-environment jsdom
import { screen, within } from '@testing-library/react'
import { describe, expect, test, vi } from 'vitest'
import { startCheckout } from '@/actions/cart'
import { payPendingOrder } from '@/actions/order'
import { PendingOrdersConfirmation } from '@/features/checkout/components/PendingOrdersConfirmation'
import { ORDER_ID, OTHER_ORDER_ID, order } from '@/test/fixtures'
import { renderInBrowser } from '@/test/render'

// 支払う操作と開始の操作はサーバーアクションを通るので、送る内容だけを、差し替えた関数で確認する。動作はサーバーアクションのテストと E2E で確認する（テストの書き方の「テストの種類と基準」）
vi.mock('@/actions/cart', () => ({ startCheckout: vi.fn(async () => ({ ok: true })) }))
vi.mock('@/actions/order', () => ({ payPendingOrder: vi.fn(async () => ({ ok: true })) }))

/** 支払待ちの注文（支払える） */
const PAYABLE = order({
  status: 'PENDING_PAYMENT',
  paymentDeadline: '2026-10-10T15:35:00Z',
  actions: { requestCancellation: false, pay: true },
})

/** もう 1 つの支払待ちの注文（期限を過ぎて支払えない） */
const EXPIRED = order({
  id: OTHER_ORDER_ID,
  status: 'PENDING_PAYMENT',
  paymentDeadline: '2026-10-09T15:35:00Z',
  actions: { requestCancellation: false, pay: false },
})

describe('支払待ちの注文の確認の操作', () => {
  test('AC-406-5 「支払へ進む」は、選んだ注文の ID で支払う操作を呼ぶ', async () => {
    const { user } = renderInBrowser(<PendingOrdersConfirmation orders={[PAYABLE, EXPIRED]} />)

    await user.click(screen.getByRole('button', { name: '支払へ進む' }))

    const sent = vi.mocked(payPendingOrder).mock.calls.at(-1)?.[1]
    expect(sent?.get('orderId')).toBe(ORDER_ID)
  })

  test('AC-406-7 「新しく注文する」は、示した全ての注文の ID を送って開始する', async () => {
    const { user } = renderInBrowser(<PendingOrdersConfirmation orders={[PAYABLE, EXPIRED]} />)

    await user.click(screen.getByRole('button', { name: '新しく注文する' }))

    const sent = vi.mocked(startCheckout).mock.calls.at(-1)?.[1]
    expect(sent?.getAll('acknowledgedOrderIds')).toEqual([ORDER_ID, OTHER_ORDER_ID])
  })

  test('AC-411-9、AC-411-10 上限に達しているときは、新しく注文できないことを知らせる文を、画面を開いたときの知らせ（Alert）として示す', () => {
    renderInBrowser(<PendingOrdersConfirmation limitReached orders={[PAYABLE]} />)

    expect(screen.getByRole('alert')).toHaveTextContent(
      'お支払い待ちのご注文が上限に達しているため、新しく注文できません。',
    )
  })

  test('AC-411-9 上限に達しているときは、食い違う案内文（このまま新しく注文すると、別のご注文になります）を示さない', () => {
    renderInBrowser(<PendingOrdersConfirmation limitReached orders={[PAYABLE]} />)

    expect(screen.queryByText(/このまま新しく注文すると、別のご注文になります/)).toBeNull()
  })

  test('AC-411-9 上限に達していないときは、上限の文を示さず、案内文を示す', () => {
    renderInBrowser(<PendingOrdersConfirmation orders={[PAYABLE]} />)

    expect(screen.queryByText(/上限に達しているため/)).toBeNull()
    expect(screen.getByText(/このまま新しく注文すると、別のご注文になります/)).toBeInTheDocument()
  })

  test('AC-411-11 上限に達しているときも、支払える注文にだけ「支払へ進む」を示し、「新しく注文する」と「戻る」も示す', () => {
    renderInBrowser(<PendingOrdersConfirmation limitReached orders={[PAYABLE, EXPIRED]} />)

    expect(screen.getAllByRole('button', { name: '支払へ進む' })).toHaveLength(1)
    expect(screen.getByRole('button', { name: '新しく注文する' })).toBeInTheDocument()
    expect(screen.getByRole('link', { name: '戻る' })).toHaveAttribute('href', '/cart')
  })

  test('AC-406-7 在庫不足などの失敗は、API のメッセージを示す', async () => {
    vi.mocked(startCheckout).mockResolvedValueOnce({
      ok: false,
      message: '在庫が足りない商品があります。',
      errorCode: 'OUT_OF_STOCK',
    })
    const { user } = renderInBrowser(<PendingOrdersConfirmation orders={[PAYABLE]} />)

    await user.click(screen.getByRole('button', { name: '新しく注文する' }))

    expect(await screen.findByText('在庫が足りない商品があります。')).toBeInTheDocument()
  })
})

describe('支払に失敗したとき', () => {
  /** 失敗の文 */
  const FAILURE = 'この注文は支払えません。'

  /** もう 1 つの支払待ちの注文（支払える） */
  const OTHER_PAYABLE = order({
    id: OTHER_ORDER_ID,
    orderNumber: '20261010-222222',
    status: 'PENDING_PAYMENT',
    paymentDeadline: '2026-10-10T15:35:00Z',
    actions: { requestCancellation: false, pay: true },
  })

  test('AC-681-4 失敗の文は、選んだ注文の中だけに示し、もう 1 件の中には示さない', async () => {
    vi.mocked(payPendingOrder).mockResolvedValueOnce({ ok: false, message: FAILURE })
    const { user } = renderInBrowser(<PendingOrdersConfirmation orders={[PAYABLE, OTHER_PAYABLE]} />)
    const firstOrder = screen.getByText('20261010-482915').closest('li')
    const secondOrder = screen.getByText('20261010-222222').closest('li')

    await user.click(within(secondOrder as HTMLElement).getByRole('button', { name: '支払へ進む' }))

    expect(await within(secondOrder as HTMLElement).findByText(FAILURE)).toBeInTheDocument()
    expect(within(firstOrder as HTMLElement).queryByText(FAILURE)).toBeNull()
    expect(screen.getAllByText(FAILURE)).toHaveLength(1)
  })

  test('AC-193-1 支払の失敗の文は、送る前からある状態の知らせ（status）の領域に入る', async () => {
    vi.mocked(payPendingOrder).mockResolvedValueOnce({
      ok: false,
      message: FAILURE,
      errorCode: 'ORDER_NOT_PAYABLE',
    })
    const { user } = renderInBrowser(<PendingOrdersConfirmation orders={[PAYABLE, OTHER_PAYABLE]} />)
    const firstOrder = within(screen.getByText('20261010-482915').closest('li') as HTMLElement)
    const secondOrder = within(screen.getByText('20261010-222222').closest('li') as HTMLElement)

    // 送る前も、支払える注文ごとに領域は 1 つあり、文はない
    expect(firstOrder.getAllByRole('status')).toHaveLength(1)
    expect(secondOrder.getAllByRole('status')).toHaveLength(1)
    const statusRegion = secondOrder.getByRole('status')
    expect(statusRegion).toBeEmptyDOMElement()
    expect(firstOrder.getByRole('status')).toBeEmptyDOMElement()

    await user.click(secondOrder.getByRole('button', { name: '支払へ進む' }))

    // 失敗の後は、選んだ注文の同じ領域に文が入る
    expect(await secondOrder.findByText(FAILURE)).toBeInTheDocument()
    expect(secondOrder.getAllByRole('status')).toHaveLength(1)
    expect(secondOrder.getByRole('status')).toBe(statusRegion)
    expect(statusRegion).toHaveTextContent(FAILURE)
    expect(firstOrder.getByRole('status')).toBeEmptyDOMElement()
  })

  test('AC-681-4 支払待ちの注文が 1 件でも、失敗の文を示し、画面に残る', async () => {
    vi.mocked(payPendingOrder).mockResolvedValueOnce({ ok: false, message: FAILURE })
    const { user } = renderInBrowser(<PendingOrdersConfirmation orders={[PAYABLE]} />)

    await user.click(screen.getByRole('button', { name: '支払へ進む' }))

    expect(await screen.findByText(FAILURE)).toBeInTheDocument()
    expect(screen.getByRole('button', { name: '支払へ進む' })).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: 'お支払い待ちのご注文があります' })).toBeInTheDocument()
  })
})
