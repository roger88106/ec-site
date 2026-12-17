'use client'

import { useTranslations } from 'next-intl'
import { useActionState } from 'react'
import { payPendingOrder } from '@/actions/order'
import { ActionError } from '@/components/ActionError'
import { PayForm } from '@/components/PayForm'

/**
 * 支払待ちの注文の確認の画面の、注文ごとの「支払へ進む」
 *
 * 支払に失敗したときは、画面を表示し直さずに、このボタンの下に失敗の文を示す。
 */
export function PendingOrderPayForm({ orderId }: { orderId: string }) {
  const t = useTranslations('checkout.pendingOrders')
  const [result, formAction, pending] = useActionState(payPendingOrder, null)
  return (
    <div className="flex flex-col items-start gap-2">
      <PayForm
        action={formAction}
        label={t('pay') /* 支払へ進む */}
        orderId={orderId}
        pending={pending}
        pendingLabel={t('paying') /* 移っています */}
      />
      <ActionError result={result} />
    </div>
  )
}
