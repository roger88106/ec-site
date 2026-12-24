import { formatDateTime } from '@ec-site/shared/lib/format'
import { useTranslations } from 'next-intl'
import type { Order } from '@/api/types'
import { CancellationRequestForm } from '@/features/order/components/CancellationRequestForm'
import { cancellationState } from '@/features/order/orderState'

/** キャンセルの欄が使う注文の項目 */
export type CancellationSectionOrder = Pick<
  Order,
  'id' | 'orderNumber' | 'status' | 'actions' | 'cancellation' | 'cancellationRequest'
>

/**
 * 注文のキャンセル
 *
 * 状況に応じて、申請のフォーム、申請中、却下（問い合わせ先）、キャンセル済みを出す。
 */
export function CancellationSection({
  order,
  contactEmail,
  action,
  pending,
}: {
  order: CancellationSectionOrder
  /** 問い合わせ先のメールアドレス */
  contactEmail: string
  /** 申請する操作（`useActionState` が返すもの。結果は呼ぶ側が持つ） */
  action: (formData: FormData) => void
  /** 申請する操作の送信中か */
  pending: boolean
}) {
  const t = useTranslations('order.cancellation')
  const request = order.cancellationRequest
  switch (cancellationState(order)) {
    case 'REQUESTABLE':
      return (
        <div className="space-y-3">
          <p className="text-sm">{t('requestable') /* 申請できる */}</p>
          <CancellationRequestForm action={action} orderId={order.id} pending={pending} />
        </div>
      )
    case 'PENDING':
      return (
        <p className="text-sm">
          {request && t('requestedAt', { date: formatDateTime(request.requestedAt) }) /* 申請の日時 */}
          {t('pending') /* 受け付けた */}
        </p>
      )
    case 'REJECTED':
      return (
        <div className="space-y-1 text-sm">
          <p>{t('rejected') /* 承認されなかった */}</p>
          <p>
            {
              t.rich('contact', {
                email: contactEmail,
                orderNumber: order.orderNumber,
                link: (chunks) => (
                  <a className="underline" href={`mailto:${contactEmail}`}>
                    {chunks}
                  </a>
                ),
              }) /* 問い合わせ先 */
            }
          </p>
        </div>
      )
    case 'CANCELLED':
      return <p className="text-sm">{t('cancelled') /* キャンセルされた */}</p>
    case 'PAYMENT_EXPIRED':
      return <p className="text-sm">{t('paymentExpired') /* 支払期限切れでキャンセルされた */}</p>
    case 'NOT_YET':
    case 'SHIPPED':
    case 'UNAVAILABLE':
      // 欄ごと出さない注文は、呼ぶ側が `showsCancellationSection` で除く。ここに来るのは使い方の誤り
      throw new Error(`キャンセルの欄を出さない状況で描かれた：${order.status}`)
  }
}
