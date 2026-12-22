import { screen, waitFor } from '@testing-library/react'
import type { UserEvent } from '@testing-library/user-event'
import { beforeEach, describe, expect, test } from 'vitest'
import type { components } from '@/api/generated/admin'
import { PRODUCT_ID, productDetail, taxCategory } from '@/test/fixtures'
import { renderApp } from '@/test/renderApp'
import { http, problem, type Reply, server } from '@/test/server'

/** 商品の登録のリクエストの本文（送った内容を確認する） */
type CreateProductRequest = components['schemas']['CreateProductRequest']

/**
 * 商品の登録の画面が使う API に応答する。
 *
 * 登録のリクエストは requests に取っておく。
 *
 * @param reply 登録の応答
 * @returns 受け取った登録のリクエスト
 */
function serveCreate(reply: Reply<'/products', 'post', CreateProductRequest>) {
  const requests: CreateProductRequest[] = []
  server.use(
    http.get('/tax-categories', ({ response }) => response(200).json({ items: [taxCategory()] })),
    http.get('/categories', ({ response }) => response(200).json({ items: [] })),
    http.post('/products', async ({ request, response }) => {
      const body = await request.json()
      requests.push(body)
      return reply(body, response)
    }),
  )
  return requests
}

/**
 * 入力欄に文字を貼り付ける。
 *
 * 1 文字ずつ打つと、打つたびにフォームを描き直して遅く、
 * 並べて流すと既定の時間切れを超えることがあるため（打った時点の変換を確認するテストだけは打つ）。
 *
 * @param user  操作する利用者
 * @param input 入力欄
 * @param text  貼り付ける文字
 */
async function paste(user: UserEvent, input: HTMLElement, text: string) {
  await user.click(input)
  await user.paste(text)
}

/**
 * 必須の項目と軸 1 つを入力して「登録」を押す。
 *
 * @param user 操作する利用者
 */
async function registerWithAxis(user: UserEvent) {
  await paste(user, await screen.findByLabelText('商品品番（登録後は変更できません）'), 'abc-001')
  await paste(user, screen.getByLabelText('商品名'), 'T シャツ')
  await user.click(screen.getByRole('combobox', { name: '税区分' }))
  await user.click(await screen.findByRole('option', { name: '標準（現時点の率：10%）' }))
  await paste(user, screen.getByLabelText('税抜価格（円）'), '1000')
  await user.click(screen.getByRole('button', { name: '軸を追加' }))
  await paste(user, screen.getByLabelText('軸 1'), '色')
  await user.click(screen.getByRole('button', { name: '登録' }))
}

describe('商品の登録', () => {
  beforeEach(() => {
    server.use(
      // 登録の後に移る、商品の編集の画面
      http.get('/products/{productId}', ({ response }) => response(200).json(productDetail())),
    )
  })

  test('AC-15 品番の英小文字は、入力した時点で大文字になる', async () => {
    serveCreate((_, response) => response(201).json({ id: PRODUCT_ID }))
    const { user } = renderApp('/products/new')

    await user.type(await screen.findByLabelText('商品品番（登録後は変更できません）'), 'abc-001')

    expect(screen.getByLabelText('商品品番（登録後は変更できません）')).toHaveValue('ABC-001')
  })

  test('AC-15 登録すると、入れた内容（品番は大文字）で登録し、編集の画面に移る', async () => {
    const requests = serveCreate((_, response) => response(201).json({ id: PRODUCT_ID }))
    const { user, router } = renderApp('/products/new')

    await paste(user, await screen.findByLabelText('商品品番（登録後は変更できません）'), 'abc-001')
    await paste(user, screen.getByLabelText('商品名'), 'T シャツ')
    await user.click(screen.getByRole('combobox', { name: '税区分' }))
    await user.click(await screen.findByRole('option', { name: '標準（現時点の率：10%）' }))
    await paste(user, screen.getByLabelText('税抜価格（円）'), '1000')
    await user.click(screen.getByRole('button', { name: '軸を追加' }))
    await paste(user, screen.getByLabelText('軸 1'), '色')
    await user.click(screen.getByRole('button', { name: '登録' }))

    expect(await screen.findByText('商品を登録しました')).toBeInTheDocument()
    expect(router.state.location.pathname).toBe(`/products/${PRODUCT_ID}`)
    expect(requests).toEqual([
      {
        productCode: 'ABC-001',
        name: 'T シャツ',
        description: '',
        taxCategoryId: productDetail().taxCategoryId,
        priceExclTax: 1000,
        categoryIds: [],
        axes: ['色'],
      },
    ])
  })

  test('AC-15 サーバーの入力検証エラーは、その項目の入力欄の下に出て、画面は移らない', async () => {
    serveCreate((_, response) =>
      response(400).json(
        problem(400, 'INVALID_REQUEST', '入力に誤りがあります。', [
          { field: 'productCode', message: '商品品番の形式が正しくありません。' },
        ]),
      ),
    )
    const { user, router } = renderApp('/products/new')

    await paste(user, await screen.findByLabelText('商品品番（登録後は変更できません）'), 'abc--001')
    await paste(user, screen.getByLabelText('商品名'), 'T シャツ')
    await user.click(screen.getByRole('combobox', { name: '税区分' }))
    await user.click(await screen.findByRole('option', { name: '標準（現時点の率：10%）' }))
    await paste(user, screen.getByLabelText('税抜価格（円）'), '1000')
    await user.click(screen.getByRole('button', { name: '登録' }))

    // エラーの文は入力欄の説明（aria-describedby）として関連付いている
    const codeInput = screen.getByLabelText('商品品番（登録後は変更できません）')
    await waitFor(() =>
      expect(codeInput).toHaveAccessibleDescription(expect.stringContaining('商品品番の形式が正しくありません。')),
    )
    // 入力欄の下に出したエラーは、フォームの下に繰り返さない
    expect(screen.getAllByText('商品品番の形式が正しくありません。')).toHaveLength(1)
    expect(router.state.location.pathname).toBe('/products/new')
  })

  test('AC-683-9 軸の入力検証のエラーで拒否された後、軸を直してもう一度「登録」を押すと、2 回目のリクエストが送られて登録が完了する', async () => {
    let calls = 0
    const requests = serveCreate((_, response) => {
      calls += 1
      if (calls === 1) {
        return response(400).json(
          problem(400, 'INVALID_REQUEST', '入力に誤りがあります。', [
            { field: 'axes', message: '軸の名前が重複しています。' },
          ]),
        )
      }
      return response(201).json({ id: PRODUCT_ID })
    })
    const { user, router } = renderApp('/products/new')
    await registerWithAxis(user)
    expect(await screen.findByText('軸の名前が重複しています。')).toBeInTheDocument()

    await user.clear(screen.getByLabelText('軸 1'))
    await paste(user, screen.getByLabelText('軸 1'), '色味')
    await user.click(screen.getByRole('button', { name: '登録' }))

    expect(await screen.findByText('商品を登録しました')).toBeInTheDocument()
    expect(router.state.location.pathname).toBe(`/products/${PRODUCT_ID}`)
    expect(requests).toHaveLength(2)
    expect(requests[1]).toEqual({
      productCode: 'ABC-001',
      name: 'T シャツ',
      description: '',
      taxCategoryId: productDetail().taxCategoryId,
      priceExclTax: 1000,
      categoryIds: [],
      axes: ['色味'],
    })
  })

  test('AC-683-10 軸のエラーの文は、「バリアント軸」のカードの中（軸の欄の下）に 1 つだけ表示され、フォームの下には重ねて表示されない', async () => {
    serveCreate((_, response) =>
      response(400).json(
        problem(400, 'INVALID_REQUEST', '入力に誤りがあります。', [
          { field: 'axes', message: '軸の名前が重複しています。' },
        ]),
      ),
    )
    const { user } = renderApp('/products/new')

    await registerWithAxis(user)

    const message = await screen.findByText('軸の名前が重複しています。')
    expect(screen.getAllByText('軸の名前が重複しています。')).toHaveLength(1)
    // 軸の欄の後、「軸を追加」のボタンの前（カードの中）に出る
    const following = Node.DOCUMENT_POSITION_FOLLOWING
    expect(screen.getByLabelText('軸 1').compareDocumentPosition(message)).toBe(following)
    expect(message.compareDocumentPosition(screen.getByRole('button', { name: '軸を追加' }))).toBe(following)
  })
})
