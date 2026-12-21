import { useTranslations } from 'use-intl'

/**
 * 読み込み中の表示
 *
 * 取得や画面の読み込みの間に表示する。
 */
export function LoadingMessage() {
  const t = useTranslations('components.loadingMessage')
  return <p className="text-muted-foreground text-sm">{t('loading') /* 読み込み中… */}</p>
}
