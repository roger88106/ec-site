import { Button } from '@ec-site/shared/ui/button'
import { useTranslations } from 'use-intl'
import { reloadPage } from '@/lib/reloadPage'

/**
 * エラーの画面
 *
 * 画面の描画の例外と、画面の JavaScript の読み込みの失敗のときは、本文の領域に表示する。
 * 共通の枠の描画の例外のときは、画面の全体に表示する。例外の中身は表示しない。
 *
 * 画面の全体に表示するときも文字が端に付かないように、左右に余白を取る。
 */
export function ErrorPage() {
  const t = useTranslations('app.error')
  return (
    <div className="space-y-4 px-4 py-16 text-center">
      <h1 className="font-heading text-2xl font-semibold">{t('title') /* 表示できなかった */}</h1>
      <p className="text-muted-foreground">{t('message') /* 再試行の案内 */}</p>
      <Button onClick={reloadPage} variant="outline">
        {t('reload') /* もう一度読み込む */}
      </Button>
    </div>
  )
}
