'use client'

import { useTranslations } from 'next-intl'
import { useActionState } from 'react'
import { requestCancellation } from '@/actions/order'
import { ActionError } from '@/components/ActionError'
import { CancellationSection, type CancellationSectionOrder } from '@/features/order/components/CancellationSection'
import { cancellationState, showsCancellationSection } from '@/features/order/orderState'

/**
 * 注文の画面のキャンセルの欄（見出しを含む）
 *
 * 申請の結果を持つ。申請に失敗して画面が表示し直され、キャンセルの欄を出さない注文になっても、
 * 失敗の文を見出しと一緒に残す（何の操作の失敗か分かるように）。画面を開き直すと消える。
 *
 * 欄を出す場合と、失敗の文だけを残す場合で、`section`、見出し、失敗の文の要素を再作成しない（読み上げの領域を保つため）。
 */
export function CancellationPanel({
  order,
  contactEmail,
}: {
  /** 注文のうち、キャンセルの欄が使う項目（クライアントに渡すので、使う分だけにする） */
  order: CancellationSectionOrder
  /** 問い合わせ先のメールアドレス */
  contactEmail: string
}) {
  const t = useTranslations('order.detail')
  const [result, formAction, pending] = useActionState(requestCancellation, null)
  const showsSection = showsCancellationSection(cancellationState(order))
  if (!showsSection && result?.ok !== false) {
    return null
  }
  return (
    <section className="flex flex-col gap-3">
      <h2 className="font-semibold">{t('cancellation') /* キャンセル */}</h2>
      <div className="flex flex-col gap-3">
        {showsSection ? (
          <CancellationSection action={formAction} contactEmail={contactEmail} order={order} pending={pending} />
        ) : null}
        <ActionError result={result} />
      </div>
    </section>
  )
}
