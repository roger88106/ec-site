import { render } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { delay } from 'msw'
import { createMemoryRouter, type RouteObject } from 'react-router'
import { vi } from 'vitest'
import { App } from '@/app/App'
import { createQueryClient } from '@/app/queryClient'
import { routes } from '@/app/router'
import { type Operator, OperatorProvider } from '@/auth/operator'
import { I18nProvider } from '@/i18n/I18nProvider'
import { getNetworkError, getServerError, http, server } from '@/test/server'

/**
 * 全ての画面のモジュールを先に読み込む。
 *
 * 最初の `import()` は時間がかかり、画面の要素を待つテストがタイムアウトで失敗しうるため、ルートの lazy を先に 1 回ずつ実行して待つ。読み込みの失敗は、そのルートを使うテストで確認するので許す。
 */
async function preloadRoutes(targets: RouteObject[]): Promise<void> {
  const loads = targets.flatMap(function collect(route): Promise<unknown>[] {
    const own = typeof route.lazy === 'function' ? [route.lazy()] : []
    return [...own, ...(route.children ?? []).flatMap(collect)]
  })
  await Promise.allSettled(loads)
}

await preloadRoutes(routes)

/** 運営者の realm の職務「管理者」と同じ、すべての権限 */
const ALL_PERMISSIONS = [
  'tax:read',
  'tax:write',
  'category:read',
  'category:write',
  'product:read',
  'product:write',
  'inventory:read',
  'inventory:write',
  'order:read',
  'order:write',
  'report-sales-trend:read',
  'report-variant-sales:read',
  'report-customer:read',
] as const

/**
 * 結合テストでログインしている運営者
 *
 * IdP を使わずに差し替える（管理画面の構成の「ログイン」）。
 */
export const TEST_OPERATOR_NAME = '管理 花子'

/**
 * 管理画面を、指定した URL を開いた状態で描画する（フロントのテストの書き方の「管理画面の結合テストは、本物の描画で、API だけを差し替える」）。
 *
 * ルーター・サーバー状態のキャッシュ・toast・日本語の文言は本物と同じものを使い、テストごとに新しく作る。
 * API の応答は、先に `server.use(...)` で与えておく。
 * ログインは置き換え、運営者（{@link TEST_OPERATOR_NAME}）がログインしている状態にする。token は付けない。
 * 運営者の権限（自分の権限の一覧の API の応答）は、既定ですべての権限にする。
 * 結合テストのキャッシュは、失敗した取得を繰り返す間隔を 0 にする（回数は本番と同じ）。
 * user はキーとキーの間で待たない（`delay: null`）。既定では 1 文字ごとにタイマーで待ち、入力の多いテストが遅くなるため（フロントのテストの書き方の「キーとキーの間で待たない」）。
 * キーの間の非同期の処理を確認するテストでは、この user でなく、既定の delay の `userEvent.setup()` を使う。
 *
 * @param url                 開く画面の URL（例：/tax-categories）
 * @param options.permissions 運営者の権限（既定は {@link ALL_PERMISSIONS}）
 * @param options.me          自分の権限の一覧の応答（既定は成功。serverError は 500 の応答、networkError は通信の失敗、pending は応答しない）
 * @returns 操作に使う user（user-event）、URL を確認するための router、ログアウトの操作（呼ばれたかを確認する）
 */
export function renderApp(
  url: string,
  {
    permissions = ALL_PERMISSIONS,
    me = 'ok',
  }: { permissions?: readonly string[]; me?: 'ok' | 'serverError' | 'networkError' | 'pending' } = {},
) {
  const meHandlers = {
    ok: () => http.get('/me', ({ response }) => response(200).json({ permissions: [...permissions] })),
    pending: () =>
      http.get('/me', async ({ response }) => {
        await delay('infinite')
        return response(200).json({ permissions: [...permissions] })
      }),
    serverError: () => getServerError('/me'),
    networkError: () => getNetworkError('/me'),
  }
  server.use(meHandlers[me]())
  const router = createMemoryRouter(routes, { initialEntries: [url] })
  const user = userEvent.setup({ delay: null })
  const logout = vi.fn()
  const operator: Operator = { name: TEST_OPERATOR_NAME, logout }
  render(
    <I18nProvider>
      <OperatorProvider value={operator}>
        <App queryClient={createQueryClient({ retryDelay: 0 })} router={router} />
      </OperatorProvider>
    </I18nProvider>,
  )
  return { user, router, logout }
}
