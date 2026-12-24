import { useTranslations } from 'use-intl'

/** 存在しない URL */
export function NotFoundPage() {
  const t = useTranslations('app.notFound')
  return (
    <>
      <h1 className="sr-only">{t('title') /* ページがない（見出し） */}</h1>
      <p className="text-muted-foreground">{t('message') /* ページがない */}</p>
    </>
  )
}
