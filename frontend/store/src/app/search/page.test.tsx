import { describe, expect, test } from 'vitest'
import SearchPage from '@/app/search/page'
import { renderStatic } from '@/test/render'
import { http, server } from '@/test/server'

/**
 * 検索の画面を DOM に読み込む。
 *
 * @param searchParams URL のクエリ
 * @returns 検索の画面を読み込んだ DOM
 */
async function renderSearchPage(searchParams: Record<string, string> = {}) {
  return renderStatic(await SearchPage({ params: Promise.resolve({}), searchParams: Promise.resolve(searchParams) }))
}

describe('検索の画面', () => {
  test('キーワードがなければ、API を呼ばず、入力を促す', async () => {
    let called = false
    server.use(
      http.get('/products/search', ({ response }) => {
        called = true
        return response(200).json({ items: [], page: 1, size: 20, totalItems: 0, totalPages: 0 })
      }),
    )

    const view = await renderSearchPage()

    expect(view.getByText('商品名や説明に含まれる言葉を入力してください。')).toBeInTheDocument()
    expect(called).toBe(false)
  })
})
