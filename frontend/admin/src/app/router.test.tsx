import { screen } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, test, vi } from 'vitest'
import { renderApp } from '@/test/renderApp'
import { http, server } from '@/test/server'

/** 差し替えるカテゴリの画面のモジュールの場所 */
const CATEGORY_PAGE_MODULE = '@/features/category/pages/CategoryPage'

/** 差し替えた画面の見出し */
const CATEGORY_HEADING = 'カテゴリ'

/** 遷移元の画面（税区分の一覧）の見出し */
const SOURCE_HEADING = '税区分'

/** 差し替えたカテゴリの画面 */
function StubCategoryPage() {
  return <h1>{CATEGORY_HEADING}</h1>
}

/**
 * 画面とメニューが呼ぶ API に応答する。
 *
 * 遷移元の画面（税区分の一覧）は、空の一覧を返す。カテゴリの画面は差し替えるので、その API は呼ばれない。
 */
function serveApis() {
  server.use(http.get('/tax-categories', ({ response }) => response(200).json({ items: [] })))
}

/**
 * 「読み込み中…」が画面に現れたかを、描画の途中も含めて記録し始める。
 *
 * 画面の変更を 1 つずつ見るので、移った後の画面だけでは見えない、途中で一瞬だけ出た表示も見つける。
 *
 * @returns 記録を止めて、現れたかを返す関数
 */
function watchLoadingMessage() {
  let appeared = false
  const record = (records: MutationRecord[]) => {
    appeared ||= records.some(
      (item) =>
        (item.type === 'characterData' && item.target.textContent?.includes('読み込み中…') === true) ||
        [...item.addedNodes].some((node) => node.textContent?.includes('読み込み中…') === true),
    )
  }
  const observer = new MutationObserver(record)
  observer.observe(document.body, { childList: true, characterData: true, subtree: true })
  return () => {
    record(observer.takeRecords())
    observer.disconnect()
    return appeared
  }
}

/**
 * カテゴリの画面の読み込みを、返された関数を呼ぶまで遅らせる。
 *
 * 読み込みが終わると、見出しだけの軽い画面になる。
 *
 * @returns 読み込みを終わらせる関数
 */
function delayCategoryPage() {
  let finish: () => void = () => {}
  const gate = new Promise<void>((resolve) => {
    finish = resolve
  })
  vi.doMock(CATEGORY_PAGE_MODULE, async () => {
    await gate
    return { CategoryPage: StubCategoryPage }
  })
  return finish
}

/** カテゴリの画面の読み込みを失敗させる。 */
function failCategoryPage() {
  vi.doMock(CATEGORY_PAGE_MODULE, () => {
    throw new Error('読み込みに失敗した')
  })
}

/** 画面の読み込みの失敗を示す、エラーの画面の要素を確認する。 */
async function expectLoadFailure() {
  expect(await screen.findByRole('heading', { level: 1, name: '表示できませんでした' })).toBeInTheDocument()
  expect(screen.getByText('時間をおいて、もう一度お試しください。')).toBeInTheDocument()
  expect(screen.getByRole('button', { name: 'もう一度読み込む' })).toBeInTheDocument()
  expect(screen.getByRole('navigation', { name: '機能のメニュー' })).toBeInTheDocument()
  expect(screen.getByRole('button', { name: 'ログアウト' })).toBeInTheDocument()
}

describe('画面の読み込み', () => {
  beforeEach(() => {
    serveApis()
  })

  afterEach(() => {
    vi.doUnmock(CATEGORY_PAGE_MODULE)
  })

  test('AC-683-6 最初に開いた画面を読み込む間は、メニューとログアウトを残し「読み込み中…」を表示し、読み込みが終わると画面を表示する', async () => {
    const finish = delayCategoryPage()

    renderApp('/categories')

    expect(await screen.findByText('読み込み中…')).toBeInTheDocument()
    expect(screen.queryByRole('heading', { level: 1, name: CATEGORY_HEADING })).not.toBeInTheDocument()
    expect(screen.getByRole('navigation', { name: '機能のメニュー' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'ログアウト' })).toBeInTheDocument()

    finish()

    expect(await screen.findByRole('heading', { level: 1, name: CATEGORY_HEADING })).toBeInTheDocument()
    expect(screen.queryByText('読み込み中…')).not.toBeInTheDocument()
  })

  test('AC-683-6 メニューから移った画面を読み込む間は、前の画面を消し、メニューとログアウトを残し「読み込み中…」を表示し、読み込みが終わると画面を表示する', async () => {
    const finish = delayCategoryPage()
    const { user } = renderApp('/tax-categories')
    expect(await screen.findByRole('heading', { level: 1, name: SOURCE_HEADING })).toBeInTheDocument()

    await user.click(screen.getByRole('link', { name: 'カテゴリ' }))

    expect(await screen.findByText('読み込み中…')).toBeInTheDocument()
    expect(screen.queryByRole('heading', { level: 1, name: SOURCE_HEADING })).not.toBeInTheDocument()
    expect(screen.queryByRole('heading', { level: 1, name: CATEGORY_HEADING })).not.toBeInTheDocument()
    expect(screen.getByRole('navigation', { name: '機能のメニュー' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'ログアウト' })).toBeInTheDocument()

    finish()

    expect(await screen.findByRole('heading', { level: 1, name: CATEGORY_HEADING })).toBeInTheDocument()
  })

  test('AC-683-6 一度読み込んだ画面へもう一度移ると、「読み込み中…」を表示せずに画面を表示する', async () => {
    const finish = delayCategoryPage()
    const { user } = renderApp('/categories')
    finish()
    expect(await screen.findByRole('heading', { level: 1, name: CATEGORY_HEADING })).toBeInTheDocument()
    await user.click(screen.getByRole('link', { name: '税区分' }))
    // 税区分の一覧の取得中にも「読み込み中…」が出るので、取得が終わってから記録を始める
    expect(await screen.findByRole('columnheader', { name: '名称' })).toBeInTheDocument()
    const stopWatching = watchLoadingMessage()

    await user.click(screen.getByRole('link', { name: 'カテゴリ' }))

    expect(await screen.findByRole('heading', { level: 1, name: CATEGORY_HEADING })).toBeInTheDocument()
    expect(stopWatching()).toBe(false)
  })

  describe('読み込みの失敗', () => {
    beforeEach(() => {
      // 読み込みの失敗を React と React Router が console.error に書くので、このファイルの中だけで抑える
      vi.spyOn(console, 'error').mockImplementation(() => {})
    })

    test('AC-683-2 最初に開いた画面の読み込みに失敗すると、メニューを残し、エラーの画面を表示する', async () => {
      failCategoryPage()

      renderApp('/categories')

      await expectLoadFailure()
      expect(screen.queryByRole('heading', { level: 1, name: CATEGORY_HEADING })).not.toBeInTheDocument()
    })

    test('AC-683-2 メニューから移った画面の読み込みに失敗すると、前の画面を消し、メニューを残し、エラーの画面を表示する', async () => {
      failCategoryPage()
      const { user } = renderApp('/tax-categories')
      expect(await screen.findByRole('heading', { level: 1, name: SOURCE_HEADING })).toBeInTheDocument()

      await user.click(screen.getByRole('link', { name: 'カテゴリ' }))

      await expectLoadFailure()
      expect(screen.queryByRole('heading', { level: 1, name: SOURCE_HEADING })).not.toBeInTheDocument()
    })

    test('AC-683-4 読み込みに失敗した画面から左のメニューで別の画面へ移ると、移った先の画面を表示する', async () => {
      failCategoryPage()
      const { user } = renderApp('/categories')
      await expectLoadFailure()

      await user.click(screen.getByRole('link', { name: '税区分' }))

      expect(await screen.findByRole('heading', { level: 1, name: SOURCE_HEADING })).toBeInTheDocument()
      expect(screen.queryByRole('heading', { name: '表示できませんでした' })).not.toBeInTheDocument()
    })
  })
})
