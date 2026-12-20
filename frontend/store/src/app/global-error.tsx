'use client'

import { LOCALE, TIME_ZONE } from '@ec-site/shared/lib/locale'
import { cn } from 'cn'
import { NextIntlClientProvider, useTranslations } from 'next-intl'
import { LoadErrorMessage } from '@/components/LoadErrorMessage'
import { messages } from '@/i18n/messages'
import { geist } from '@/lib/font'
import './globals.css'

/**
 * タブの題名（「画面の題名 | 店名」）
 *
 * 文言は `useTranslations` で引くので、`NextIntlClientProvider` の中に置く。`<title>` は React が head に移す。
 */
function PageTitle() {
  const tError = useTranslations('app.error')
  const tCommon = useTranslations('common')
  const title = tError('title') // 表示できない
  const siteName = tCommon('siteName') // 店名
  return <title>{`${title} | ${siteName}`}</title>
}

/**
 * 共通のレイアウトの中で起きたエラーの画面
 *
 * 共通のレイアウトを置き換えるので、html・body・文言を渡すコンポーネントを自分で持つ（ヘッダーは出さない）。
 * `reset` は表示し直すだけでデータを取得し直さないので、データを取得し直す `retry` を使う。
 */
export default function GlobalError({ retry }: { error: Error; reset: () => void; retry: () => void }) {
  return (
    <html className={cn('font-sans', geist.variable)} lang={LOCALE}>
      <head />
      <body className="bg-background text-foreground min-h-svh">
        <NextIntlClientProvider locale={LOCALE} messages={messages} timeZone={TIME_ZONE}>
          <PageTitle />
          <main className="mx-auto w-full max-w-6xl px-4 py-8">
            <LoadErrorMessage onRetry={retry} />
          </main>
        </NextIntlClientProvider>
      </body>
    </html>
  )
}
