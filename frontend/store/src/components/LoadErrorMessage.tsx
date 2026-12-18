'use client'

import { useTranslations } from 'next-intl'

/**
 * 取得の失敗など、予期しないエラーの表示（`app/error.tsx` と `app/global-error.tsx` で共有する）
 *
 * @param onRetry 「もう一度読み込む」を押したときの操作
 */
export function LoadErrorMessage({ onRetry }: { onRetry: () => void }) {
  const t = useTranslations('app.error')
  return (
    <div className="space-y-4 py-16 text-center">
      <h1 className="font-heading text-2xl font-semibold">{t('title') /* 表示できない */}</h1>
      <p className="text-muted-foreground">{t('message') /* もう一度の案内 */}</p>
      <button className="text-sm underline" onClick={onRetry} type="button">
        {t('retry') /* もう一度読み込む */}
      </button>
    </div>
  )
}
