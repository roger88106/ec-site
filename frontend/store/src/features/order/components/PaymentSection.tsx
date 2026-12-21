import { formatDateTime } from '@ec-site/shared/lib/format'
import { useTranslations } from 'next-intl'
import type { Order } from '@/api/types'
import { PayForm } from '@/components/PayForm'
import { paymentState } from '@/features/order/orderState'

/**
 * 注文の支払
 *
 * 支払えるなら支払の期限と「支払う」を、支払画面から戻った直後なら「確認中」を、期限を過ぎたらまもなくキャンセルになることを示す。
 */
export function PaymentSection({
  order,
  returned,
  action,
  pending,
}: {
  order: Pick<Order, 'id' | 'status' | 'paymentDeadline' | 'actions'>
  /** 支払画面から戻った直後か */
  returned: boolean
  /** 支払う操作（`useActionState` が返すもの。結果は呼ぶ側が持つ） */
  action: (formData: FormData) => void
  /** 支払う操作の送信中か */
  pending: boolean
}) {
  const t = useTranslations('order.payment')
  const state = paymentState(order, returned)
  if (state === 'NONE') {
    // 欄ごと出さない注文は、呼ぶ側が `showsPaymentSection` で除く。ここに来るのは使い方の誤り
    throw new Error(`支払の欄を出さない状況で描かれた：${order.status}`)
  }
  const deadline = order.paymentDeadline === undefined ? '' : formatDateTime(order.paymentDeadline)
  return (
    <div className="space-y-3 text-sm">
      {state === 'PAYABLE' && <p>{t('payable', { deadline }) /* 支払の期限 */}</p>}
      {state === 'CONFIRMING' && <p role="status">{t('confirming') /* 確認中 */}</p>}
      {state === 'CLOSING' && <p>{t('closing') /* まもなくキャンセル */}</p>}
      {order.actions.pay && (
        <PayForm
          action={action}
          label={t('pay') /* 支払う */}
          orderId={order.id}
          pending={pending}
          pendingLabel={t('paying') /* 移っています */}
        />
      )}
    </div>
  )
}
