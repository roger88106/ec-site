import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { User } from 'oidc-client-ts'
import type { AuthContextProps } from 'react-oidc-context'
import { createMemoryRouter } from 'react-router'
import { afterEach, describe, expect, test, vi } from 'vitest'
import { App } from '@/app/App'
import { createQueryClient } from '@/app/queryClient'
import { routes } from '@/app/router'
import { AuthGate } from '@/auth/AuthGate'
import { I18nProvider } from '@/i18n/I18nProvider'
import { preloadRoutes } from '@/test/preloadRoutes'
import { http, problem, server } from '@/test/server'

await preloadRoutes(routes)

/** 差し替えた useAuth が返す値（テストごとに再作成する） */
let auth: Partial<AuthContextProps>

vi.mock('react-oidc-context', () => ({
  useAuth: () => auth,
  hasAuthParams: () => false,
}))

/** 401 の応答の文 */
const UNAUTHENTICATED_MESSAGE = '認証が必要です。'

/** 403 の応答の文 */
const FORBIDDEN_MESSAGE = '権限がありません。'

/** ログインした運営者（IdP の token の中身。AuthGate が使わない必須の項目は、固定の値で埋める） */
const USER = new User({
  access_token: 'access-token-1',
  id_token: 'id-token-1',
  token_type: 'Bearer',
  profile: {
    iss: 'http://idp.test',
    sub: 'operator-1',
    aud: 'admin',
    exp: 4102444800,
    iat: 1767225600,
    family_name: '管理',
    given_name: '花子',
  },
})

/**
 * ログインした状態にし、再ログインの関数（signinRedirect）を返す。
 *
 * @returns 呼ばれたかを確認する signinRedirect
 */
function signIn() {
  const signinRedirect = vi.fn(async () => {})
  auth = {
    isLoading: false,
    isAuthenticated: true,
    activeNavigator: undefined,
    error: undefined,
    user: USER,
    signinRedirect,
    signoutRedirect: vi.fn(async () => {}),
  }
  return signinRedirect
}

/**
 * 税区分と注文の一覧の取得を、指定した状態の応答にする。権限の一覧は成功にする。
 *
 * @param status 応答の状態
 */
function failLists(status: 401 | 403) {
  server.use(
    http.get('/me', ({ response }) => response(200).json({ permissions: ['tax:read', 'order:read'] })),
    http.get('/tax-categories', ({ response }) =>
      status === 401
        ? response(401).json(problem(401, 'UNAUTHENTICATED', UNAUTHENTICATED_MESSAGE))
        : response(403).json(problem(403, 'FORBIDDEN', FORBIDDEN_MESSAGE)),
    ),
    http.get('/orders', ({ response }) =>
      status === 401
        ? response(401).json(problem(401, 'UNAUTHENTICATED', UNAUTHENTICATED_MESSAGE))
        : response(403).json(problem(403, 'FORBIDDEN', FORBIDDEN_MESSAGE)),
    ),
  )
}

/**
 * ログインの枠（AuthGate）に包んだ本物の画面を、税区分の一覧を開いた状態で描画する。
 *
 * @returns 操作に使う user（user-event）
 */
function renderGatedApp() {
  const router = createMemoryRouter(routes, { initialEntries: ['/tax-categories'] })
  render(
    <I18nProvider>
      <AuthGate>
        <App queryClient={createQueryClient({ retryDelay: 0 })} router={router} />
      </AuthGate>
    </I18nProvider>,
  )
  return userEvent.setup({ delay: null })
}

describe('401 からの再ログイン', () => {
  afterEach(() => {
    sessionStorage.clear()
  })

  test('管理 API が 401 を返すと、再ログインする', async () => {
    const signinRedirect = signIn()
    failLists(401)

    renderGatedApp()

    expect(await screen.findByText(UNAUTHENTICATED_MESSAGE)).toBeInTheDocument()
    expect(signinRedirect).toHaveBeenCalledTimes(1)
  })

  test('再ログインから 30 秒以内にまた 401 を返すと、再ログインせず、画面にエラーを表示する', async () => {
    const signinRedirect = signIn()
    failLists(401)
    const user = renderGatedApp()
    await screen.findByText(UNAUTHENTICATED_MESSAGE)

    await user.click(
      within(screen.getByRole('navigation', { name: '機能のメニュー' })).getByRole('link', { name: '注文' }),
    )

    expect(await screen.findByRole('heading', { name: '注文' })).toBeInTheDocument()
    expect(await screen.findByText(UNAUTHENTICATED_MESSAGE)).toBeInTheDocument()
    expect(signinRedirect).toHaveBeenCalledTimes(1)
  })

  test('管理 API が 403 を返しても、再ログインせず、画面にエラーを表示する', async () => {
    const signinRedirect = signIn()
    failLists(403)

    renderGatedApp()

    expect(await screen.findByText(FORBIDDEN_MESSAGE)).toBeInTheDocument()
    expect(signinRedirect).not.toHaveBeenCalled()
  })
})
