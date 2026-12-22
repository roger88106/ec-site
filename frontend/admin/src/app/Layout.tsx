import { Button } from '@ec-site/shared/ui/button'
import { LogOutIcon, type LucideIcon } from 'lucide-react'
import { NavLink, Outlet, useLocation, useNavigation } from 'react-router'
import { useTranslations } from 'use-intl'
import { menu, reportMenu } from '@/app/menu'
import { useOperator } from '@/auth/operator'
import { usePermissions } from '@/auth/permissions'
import { LoadingMessage } from '@/components/LoadingMessage'
import {
  Sidebar,
  SidebarContent,
  SidebarGroup,
  SidebarGroupContent,
  SidebarGroupLabel,
  SidebarHeader,
  SidebarInset,
  SidebarMenu,
  SidebarMenuButton,
  SidebarMenuItem,
  SidebarProvider,
  SidebarTrigger,
} from '@/components/ui/sidebar'

/**
 * 画面の共通の枠
 *
 * 左のメニューと本文を並べ、上に運営者の氏名とログアウトを出す。
 * 移った先の画面を読み込む間は、本文の領域に前の画面の代わりに「読み込み中…」を出す。
 */
export function Layout() {
  const { pathname } = useLocation()
  const navigation = useNavigation()
  const operator = useOperator()
  const t = useTranslations('app')
  const tCommon = useTranslations('common')
  const permissions = usePermissions()
  // 権限のあるレポートだけ（権限の一覧を読み込む間は出さない。取得に失敗したときは、権限が分からないので全て出す）
  const reports =
    permissions.status === 'failed'
      ? reportMenu
      : permissions.status === 'ready'
        ? reportMenu.filter((item) => permissions.has(item.permission))
        : []
  return (
    <SidebarProvider>
      <Sidebar aria-label={t('layout.menu') /* 機能のメニュー */} role="navigation">
        <SidebarHeader className="p-4">
          <span className="font-heading text-lg font-semibold">
            {t('layout.title', { siteName: tCommon('siteName') }) /* 管理画面の名前 */}
          </span>
        </SidebarHeader>
        <SidebarContent>
          <SidebarGroup>
            <SidebarGroupContent>
              <SidebarMenu>
                {menu.map((item) => (
                  <MenuItem item={item} key={item.to} pathname={pathname} />
                ))}
              </SidebarMenu>
            </SidebarGroupContent>
          </SidebarGroup>
          {reports.length > 0 && (
            <SidebarGroup>
              <SidebarGroupLabel>{t('menu.reports') /* レポート */}</SidebarGroupLabel>
              <SidebarGroupContent>
                <SidebarMenu>
                  {reports.map((item) => (
                    <MenuItem item={item} key={item.to} pathname={pathname} />
                  ))}
                </SidebarMenu>
              </SidebarGroupContent>
            </SidebarGroup>
          )}
        </SidebarContent>
      </Sidebar>
      <SidebarInset>
        <header className="flex h-12 items-center gap-4 border-b px-4">
          <SidebarTrigger />
          <span className="ml-auto text-sm">{operator.name}</span>
          <Button onClick={operator.logout} size="sm" variant="ghost">
            <LogOutIcon />
            {tCommon('logout') /* ログアウト */}
          </Button>
        </header>
        <div className="flex-1 p-6">{navigation.state === 'loading' ? <LoadingMessage /> : <Outlet />}</div>
      </SidebarInset>
    </SidebarProvider>
  )
}

/**
 * メニューの項目 1 つ
 *
 * 機能の群とレポートの群で共通。
 */
function MenuItem({
  item,
  pathname,
}: {
  item: { to: string; icon: LucideIcon; labelKey: (typeof menu | typeof reportMenu)[number]['labelKey'] }
  pathname: string
}) {
  const t = useTranslations('app')
  return (
    <SidebarMenuItem>
      <SidebarMenuButton isActive={pathname.startsWith(item.to)} render={<NavLink to={item.to} />}>
        <item.icon />
        <span>{t(`menu.${item.labelKey}`) /* 機能・レポートの名前 */}</span>
      </SidebarMenuButton>
    </SidebarMenuItem>
  )
}
