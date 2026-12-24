import { screen } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, test, vi } from 'vitest'
import { renderApp } from '@/test/renderApp'

const { reloadPage, failure } = vi.hoisted(() => ({
  reloadPage: vi.fn<() => void>(),
  /** true の間、差し替えた部品が描画で例外を投げる */
  failure: { page: false, layout: false },
}))

/** 例外の中身（画面に出してはいけない英語の文） */
const ERROR_MESSAGE = 'Cannot read properties of undefined'

vi.mock('@/lib/reloadPage', () => ({ reloadPage }))

// 商品の一覧の画面の描画で例外を起こす
vi.mock('@/features/product/pages/ProductListPage', () => ({
  ProductListPage: () => {
    if (failure.page) {
      throw new Error(ERROR_MESSAGE)
    }
    return <h1>商品の一覧</h1>
  },
}))

// 別の画面へ移る先は、API を使わない軽い画面に差し替える
vi.mock('@/features/tax/pages/TaxCategoryListPage', () => ({
  TaxCategoryListPage: () => <h1>税区分の一覧</h1>,
}))

// 共通の枠が使う部品の描画で例外を起こす
vi.mock('@/components/ui/sidebar', async (importOriginal) => {
  const original = await importOriginal<typeof import('@/components/ui/sidebar')>()
  return {
    ...original,
    SidebarProvider: (props: React.ComponentProps<typeof original.SidebarProvider>) => {
      if (failure.layout) {
        throw new Error(ERROR_MESSAGE)
      }
      return <original.SidebarProvider {...props} />
    },
  }
})

describe('エラーの画面', () => {
  beforeEach(() => {
    failure.page = true
    // React が描画の例外を console.error に書くので、このファイルの中だけで抑える
    vi.spyOn(console, 'error').mockImplementation(() => {})
  })

  afterEach(() => {
    failure.page = false
    failure.layout = false
    reloadPage.mockReset()
  })

  test('AC-683-1 画面の描画で例外が起きると、メニューとヘッダーを残し、見出しと文とボタンを表示し、例外の中身は表示しない', async () => {
    renderApp('/products')

    expect(await screen.findByRole('heading', { level: 1, name: '表示できませんでした' })).toBeInTheDocument()
    expect(screen.getByText('時間をおいて、もう一度お試しください。')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'もう一度読み込む' })).toBeInTheDocument()
    expect(screen.getByRole('navigation', { name: '機能のメニュー' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'ログアウト' })).toBeInTheDocument()
    expect(screen.queryByText(ERROR_MESSAGE, { exact: false })).not.toBeInTheDocument()
  })

  test('AC-683-3 「もう一度読み込む」を押すと、ページ全体を読み込み直す', async () => {
    const { user } = renderApp('/products')

    await user.click(await screen.findByRole('button', { name: 'もう一度読み込む' }))

    expect(reloadPage).toHaveBeenCalledTimes(1)
  })

  test('AC-683-4 エラーの画面から左のメニューで別の画面へ移ると、移った先の画面を表示する', async () => {
    const { user } = renderApp('/products')
    await screen.findByRole('heading', { level: 1, name: '表示できませんでした' })

    await user.click(screen.getByRole('link', { name: '税区分' }))

    expect(await screen.findByRole('heading', { level: 1, name: '税区分の一覧' })).toBeInTheDocument()
    expect(screen.queryByRole('heading', { name: '表示できませんでした' })).not.toBeInTheDocument()
  })

  test('AC-683-5 共通の枠の描画で例外が起きると、同じ見出しと文とボタンを、メニューとヘッダーなしで表示する', async () => {
    failure.page = false
    failure.layout = true

    renderApp('/products')

    expect(await screen.findByRole('heading', { level: 1, name: '表示できませんでした' })).toBeInTheDocument()
    expect(screen.getByText('時間をおいて、もう一度お試しください。')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'もう一度読み込む' })).toBeInTheDocument()
    expect(screen.queryByRole('navigation', { name: '機能のメニュー' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'ログアウト' })).not.toBeInTheDocument()
    expect(screen.queryByText(ERROR_MESSAGE, { exact: false })).not.toBeInTheDocument()
  })
})
