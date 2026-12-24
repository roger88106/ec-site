import { describe, expect, test } from 'vitest'
import HomePage from '@/app/page'
import { renderStatic } from '@/test/render'
import { http, server } from '@/test/server'

/**
 * トップを DOM に読み込む。
 *
 * @returns トップを読み込んだ DOM
 */
async function renderHomePage() {
  server.use(
    http.get('/categories', ({ response }) => response(200).json({ items: [] })),
    http.get('/products', ({ response }) =>
      response(200).json({ items: [], page: 1, size: 8, totalItems: 0, totalPages: 0 }),
    ),
  )
  return renderStatic(await HomePage())
}

describe('トップ', () => {
  test('AC-681-9 店名の h1 が 1 つだけある', async () => {
    const view = await renderHomePage()

    expect(view.getAllByRole('heading', { level: 1 })).toHaveLength(1)
    expect(view.getByRole('heading', { level: 1, name: 'EC Site' })).toBeInTheDocument()
  })

  test('カテゴリと新着の商品の見出しがある', async () => {
    const view = await renderHomePage()

    expect(view.getByRole('heading', { level: 2, name: 'カテゴリ' })).toBeInTheDocument()
    expect(view.getByRole('heading', { level: 2, name: '新着の商品' })).toBeInTheDocument()
  })
})
