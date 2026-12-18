import { Button } from '@ec-site/shared/ui/button'

/**
 * 支払うボタン
 *
 * 決済サービスの支払画面に移る。結果（失敗の文）は持たず、使うサーバーアクションと送信中かを呼ぶ側から受ける
 * （呼ぶ画面ごとに、失敗したときの扱いが違うため）。
 */
export function PayForm({
  orderId,
  label,
  pendingLabel,
  action,
  pending,
}: {
  orderId: string
  /** ボタンの文言 */
  label: string
  /** 移っている間のボタンの文言 */
  pendingLabel: string
  /** フォームの操作（`useActionState` が返すもの） */
  action: (formData: FormData) => void
  /** 送信中か */
  pending: boolean
}) {
  return (
    <form action={action} className="flex flex-col items-start">
      <input name="orderId" type="hidden" value={orderId} />
      <Button disabled={pending} type="submit">
        {pending ? pendingLabel : label}
      </Button>
    </form>
  )
}
