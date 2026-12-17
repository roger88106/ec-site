'use client'

import { useTranslations } from 'next-intl'
import { useActionState } from 'react'
import { payOrder } from '@/actions/order'
import type { Order } from '@/api/types'
import { ActionError } from '@/components/ActionError'
import { PaymentSection } from '@/features/order/components/PaymentSection'
import { paymentState, showsPaymentSection } from '@/features/order/orderState'

/**
 * 注文の画面の支払の欄（見出しを含む）
 *
 * 支払う操作の結果を持つ。支払に失敗して画面が表示し直され、支払の欄を出さない注文になっても、
 * 失敗の文を見出しと一緒に残す（何の操作の失敗か分かるように）。画面を開き直すと消える。
 *
 * 欄を出す場合と、失敗の文だけを残す場合で、`section`、見出し、失敗の文の要素を再作成しない（読み上げの領域を保つため）。
 */
export function PaymentPanel({
  order,
  returned,
}: {
  /** 注文のうち、支払の欄が使う項目（クライアントに渡すので、使う分だけにする） */
  order: Pick<Order, 'id' | 'status' | 'paymentDeadline' | 'actions'>
  /** 支払画面から戻った直後か */
  returned: boolean
}) {
  const t = useTranslations('order.detail')
  const [result, formAction, pending] = useActionState(payOrder, null)
  const showsSection = showsPaymentSection(paymentState(order, returned))
  if (!showsSection && result?.ok !== false) {
    return null
  }
  return (
    <section className="flex flex-col gap-3">
      <h2 className="font-semibold">{t('payment') /* お支払い */}</h2>
      <div className="flex flex-col gap-2">
        {showsSection ? (
          <PaymentSection action={formAction} order={order} pending={pending} returned={returned} />
        ) : null}
        <ActionError result={result} />
      </div>
    </section>
  )
}
