import { screen, waitFor, within } from '@testing-library/react'
import { describe, expect, test } from 'vitest'
import type { ProductSummary } from '@/api/types'
import { productSummary } from '@/test/fixtures'
import { getCell } from '@/test/queries'
import { renderApp } from '@/test/renderApp'
import { getServerError, http, problem, type Reply, SERVER_ERROR_MESSAGE, server } from '@/test/server'

/** 一覧に出す商品（公開中） */
const SHIRT = productSummary()

/** 一覧に出す商品（非公開） */
const CAP = productSummary({
  id: '00000000-0000-0000-0000-000000000102',
  productCode: 'ABC-002',
  name: '帽子',
  status: 'UNPUBLISHED',
  variantCount: 1,
})

/**
 * 商品の一覧の画面が使う API に応答する。
 *
 * 一覧は 2 ページあるものとし、どの条件でも items を返す。
 * 一覧と在庫の集計のリクエストのクエリは、それぞれ listQueries、summaryQueries に取っておく。
 *
 * @param items   返す商品
 * @param summary 在庫の集計の応答
 * @returns 受け取ったクエリ
 */
function serveList(items: ProductSummary[], summary: Reply<'/inventory/stock-summaries', 'get', string>) {
  const state = { listQueries: [] as string[], summaryQueries: [] as string[] }
  server.use(
    http.get('/categories', ({ response }) => response(200).json({ items: [] })),
    http.get('/products', ({ request, response }) => {
      state.listQueries.push(new URL(request.url).search)
      return response(200).json({ items, page: 1, size: 20, totalItems: 25, totalPages: 2 })
    }),
    http.get('/inventory/stock-summaries', ({ request, response }) => {
      const productIds = new URL(request.url).searchParams.get('productIds') ?? ''
      state.summaryQueries.push(productIds)
      return summary(productIds, response)
    }),
  )
  return state
}

/**
 * 商品品番の行の、在庫数の合計の欄を返す。
 *
 * 列は見出し「在庫数の合計」で選ぶ。
 *
 * @param productCode 商品品番
 * @returns 在庫数の合計の欄
 */
function totalOf(productCode: string): HTMLElement {
  return getCell(productCode, '在庫数の合計')
}

describe('商品の一覧', () => {
  test('AC-49 表示中のページの商品の在庫数の合計を、集計の API から取って組み合わせる', async () => {
    const state = serveList([SHIRT, CAP], (_, response) =>
      response(200).json({
        items: [
          { productId: CAP.id, totalQuantity: 0 },
          { productId: SHIRT.id, totalQuantity: 12 },
        ],
      }),
    )
    renderApp('/products')

    expect(await screen.findByRole('cell', { name: 'T シャツ' })).toBeInTheDocument()
    expect(await within(totalOf('ABC-001')).findByText('12')).toBeInTheDocument()
    expect(totalOf('ABC-002')).toHaveTextContent(/^0$/)
    expect(state.summaryQueries).toEqual([`${SHIRT.id},${CAP.id}`])
  })

  test('AC-683-7 在庫数の合計が 1,000 以上のとき、3 桁ごとに区切って表示する', async () => {
    serveList([SHIRT], (_, response) => response(200).json({ items: [{ productId: SHIRT.id, totalQuantity: 12345 }] }))
    renderApp('/products')

    expect(await screen.findByRole('cell', { name: 'T シャツ' })).toBeInTheDocument()
    expect(await within(totalOf('ABC-001')).findByText('12,345')).toBeInTheDocument()
  })

  test('AC-49 在庫の集計の取得に失敗しても、一覧は出し、在庫数の合計は取得できないと出す', async () => {
    // 4xx にする。5xx は取得を繰り返すので、失敗を表示するまでに時間がかかる
    serveList([SHIRT], (_, response) => response(400).json(problem(400, 'INVALID_REQUEST', '入力に誤りがあります。')))
    renderApp('/products')

    expect(await screen.findByRole('cell', { name: 'T シャツ' })).toBeInTheDocument()
    expect(await within(totalOf('ABC-001')).findByText('取得できません')).toBeInTheDocument()
  })

  test('AC-559-3 ページを移った取得が失敗したら、前のページの一覧を残さず、全体を取得の失敗の表示にする', async () => {
    serveList([SHIRT], (_, response) => response(200).json({ items: [] }))
    const { user } = renderApp('/products')
    await screen.findByRole('cell', { name: 'T シャツ' })
    server.use(getServerError('/products'))

    await user.click(screen.getByRole('button', { name: '次へ' }))

    expect(await screen.findByText(SERVER_ERROR_MESSAGE)).toBeInTheDocument()
    expect(screen.queryByRole('cell', { name: 'T シャツ' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: '再試行' })).not.toBeInTheDocument()
  })

  test('AC-48 絞り込みは URL のクエリになり、1 ページ目から API に送る', async () => {
    const state = serveList([SHIRT], (_, response) => response(200).json({ items: [] }))
    const { user, router } = renderApp('/products?page=2')
    await screen.findByRole('cell', { name: 'T シャツ' })

    await user.type(screen.getByLabelText('品番（前方一致）'), 'abc')
    await user.type(screen.getByLabelText('商品名（部分一致）'), ' シャツ ')
    await user.click(screen.getByRole('combobox', { name: '状態' }))
    await user.click(await screen.findByRole('option', { name: '公開' }))
    await user.click(screen.getByRole('button', { name: '絞り込む' }))

    const expected = `?code=ABC&name=${encodeURIComponent('シャツ')}&status=PUBLISHED`
    expect(new URLSearchParams(router.state.location.search).toString()).toBe(expected.slice(1))
    // 取得し直す間は前の一覧を出したままなので、リクエストが届くのを待つ
    await waitFor(() => expect(state.listQueries.at(-1)).toBe(`${expected}&page=1`))
  })

  test('AC-48 URL のクエリの絞り込みとページで一覧を取得し、入力欄にも出す（戻る・再読み込みで同じ一覧）', async () => {
    const state = serveList([SHIRT], (_, response) => response(200).json({ items: [] }))
    const { user, router } = renderApp('/products?code=ABC&status=PUBLISHED&page=2')

    await screen.findByRole('cell', { name: 'T シャツ' })
    expect(state.listQueries).toEqual(['?code=ABC&status=PUBLISHED&page=2'])
    expect(screen.getByLabelText('品番（前方一致）')).toHaveValue('ABC')
    expect(screen.getByRole('combobox', { name: '状態' })).toHaveTextContent('公開')

    await user.click(screen.getByRole('button', { name: 'クリア' }))
    expect(router.state.location.search).toBe('')
    expect(await screen.findByLabelText('品番（前方一致）')).toHaveValue('')
  })
})
