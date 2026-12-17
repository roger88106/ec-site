'use client'

import { LoadErrorMessage } from '@/components/LoadErrorMessage'

/**
 * 取得の失敗など、予期しないエラーの画面（店舗画面の構成の「結果の知らせ方」）
 *
 * `reset` は表示し直すだけでデータを取得し直さないので、データを取得し直す `retry` を使う。
 */
export default function ErrorPage({ retry }: { error: Error; reset: () => void; retry: () => void }) {
  return <LoadErrorMessage onRetry={retry} />
}
