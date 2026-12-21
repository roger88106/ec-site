import { describe, expect, test } from 'vitest'
import { CancellationSection } from '@/features/order/components/CancellationSection'
import { order } from '@/test/fixtures'
import { renderStatic } from '@/test/render'

/** 申請する操作（結果の表示は欄を囲むパネルのテストで確認する） */
const noop = () => {}

/** 申請も支払もできない（API のフラグ） */
const NO_ACTIONS = { requestCancellation: false, pay: false }

describe('注文のキャンセルの欄', () => {
  test('AC-155 支払期限切れでキャンセルされた注文は、そのことを示す', () => {
    const view = renderStatic(
      <CancellationSection
        action={noop}
        contactEmail="contact@shop.example"
        pending={false}
        order={order({
          status: 'CANCELLED',
          actions: NO_ACTIONS,
          cancellation: { cancelledAt: '2026-10-10T15:35:00Z', kind: 'PAYMENT_EXPIRED' },
        })}
      />,
    )

    expect(view.getByText(/お支払い期限までにお支払いがなかったため/)).toBeInTheDocument()
  })

  test('申請中の注文は、申請の日時と、受け付けたことを示す', () => {
    const view = renderStatic(
      <CancellationSection
        action={noop}
        contactEmail="contact@shop.example"
        pending={false}
        order={order({
          status: 'CANCELLATION_REQUESTED',
          actions: NO_ACTIONS,
          cancellationRequest: { requestedAt: '2026-10-11T01:30:00Z', result: 'PENDING' },
        })}
      />,
    )

    expect(
      view.getByText('2026/10/11 10:30 にキャンセルの申請を受け付けました。当店で確認してからキャンセルします。'),
    ).toBeInTheDocument()
  })

  test('申請が承認されなかった注文は、そのことと、問い合わせ先のリンクと注文番号を示す', () => {
    const view = renderStatic(
      <CancellationSection
        action={noop}
        contactEmail="contact@shop.example"
        pending={false}
        order={order({
          status: 'ACCEPTED',
          actions: NO_ACTIONS,
          cancellationRequest: { requestedAt: '2026-10-11T01:30:00Z', result: 'REJECTED' },
        })}
      />,
    )

    expect(view.getByText('キャンセルの申請は承認されませんでした。')).toBeInTheDocument()
    expect(view.getByRole('link', { name: 'contact@shop.example' })).toHaveAttribute(
      'href',
      'mailto:contact@shop.example',
    )
    expect(view.getByText(/までお問い合わせください（注文番号 20261010-482915）/)).toBeInTheDocument()
  })

  test('キャンセル済みの注文は、キャンセルされたことを示す', () => {
    const view = renderStatic(
      <CancellationSection
        action={noop}
        contactEmail="contact@shop.example"
        pending={false}
        order={order({
          status: 'CANCELLED',
          actions: NO_ACTIONS,
          cancellation: { cancelledAt: '2026-10-10T15:35:00Z', kind: 'REQUEST_APPROVED' },
        })}
      />,
    )

    expect(view.getByText('このご注文はキャンセルされました。')).toBeInTheDocument()
  })

  test('欄を出さない状況（支払待ち）の注文で描くと、使い方の誤りとして例外にする', () => {
    expect(() =>
      renderStatic(
        <CancellationSection
          action={noop}
          contactEmail="contact@shop.example"
          pending={false}
          order={order({ status: 'PENDING_PAYMENT', actions: NO_ACTIONS })}
        />,
      ),
    ).toThrow('キャンセルの欄を出さない状況で描かれた：PENDING_PAYMENT')
  })
})
