'use client'

import { LOCALE, TIME_ZONE } from '@ec-site/shared/lib/locale'
import { cn } from 'cn'
import { NextIntlClientProvider } from 'next-intl'
import { LoadErrorMessage } from '@/components/LoadErrorMessage'
import { messages } from '@/i18n/messages'
import { geist } from '@/lib/font'
import './globals.css'

/**
 * 共通のレイアウトの中で起きたエラーの画面
 *
 * 共通のレイアウトを置き換えるので、html・body・文言の提供者を自分で持つ（ヘッダーは出さない）。
 * `reset` は表示し直すだけでデータを取得し直さないので、データを取得し直す `retry` を使う。
 */
export default function GlobalError({ retry }: { error: Error; reset: () => void; retry: () => void }) {
  const title = messages.app.error.title // 表示できない
  return (
    <html className={cn('font-sans', geist.variable)} lang={LOCALE}>
      <head>
        <title>{`${title} | ${messages.common.siteName}`}</title>
      </head>
      <body className="bg-background text-foreground min-h-svh">
        <NextIntlClientProvider locale={LOCALE} messages={messages} timeZone={TIME_ZONE}>
          <main className="mx-auto w-full max-w-6xl px-4 py-8">
            <LoadErrorMessage onRetry={retry} />
          </main>
        </NextIntlClientProvider>
      </body>
    </html>
  )
}
