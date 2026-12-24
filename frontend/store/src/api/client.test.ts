import { HttpResponse, http as mswHttp } from 'msw'
import { describe, expect, test, vi } from 'vitest'
import { getApi, getMemberApi, UNCACHED } from '@/api/client'
import { TRACEPARENT_HEADER } from '@/lib/server/trace'
import { ACCESS_TOKEN, signInAs } from '@/test/auth'
import { NEW_CART_ID, TRACEPARENT } from '@/test/fixtures'
import { resetRequest } from '@/test/next'
import { http, problem, STORE_API, server } from '@/test/server'
import { recordStderr } from '@/test/stderr'

describe('店舗 API の口', () => {
  test('会員の口のリクエストには、いまのリクエストの traceparent を付ける（バックエンドのログと同じ追跡の ID にする）', async () => {
    resetRequest({ headers: { [TRACEPARENT_HEADER]: TRACEPARENT } })
    let received: string | null = null
    server.use(
      http.get('/me/orders', ({ request, response }) => {
        received = request.headers.get(TRACEPARENT_HEADER)
        return response(200).json({ items: [], page: 1, size: 20, totalItems: 0, totalPages: 0 })
      }),
    )

    await (await getMemberApi()).GET('/me/orders')

    expect(received).toBe(TRACEPARENT)
  })

  test('公開の情報を取るクライアントのリクエストにも、いまのリクエストの traceparent を付ける（キャッシュする GET も同じ）', async () => {
    resetRequest({ headers: { [TRACEPARENT_HEADER]: TRACEPARENT } })
    let received: string | null = null
    server.use(
      http.get('/categories', ({ request, response }) => {
        received = request.headers.get(TRACEPARENT_HEADER)
        return response(200).json({ items: [] })
      }),
    )

    await (await getApi()).GET('/categories')

    expect(received).toBe(TRACEPARENT)
  })

  test('会員の口は、呼ぶ側が Authorization を付けたリクエストには、セッションの token を重ねて付けずそのまま使う', async () => {
    signInAs()
    let received: string | null = null
    server.use(
      http.get('/me/orders', ({ request, response }) => {
        received = request.headers.get('Authorization')
        return response(200).json({ items: [], page: 1, size: 20, totalItems: 0, totalPages: 0 })
      }),
    )

    await (await getMemberApi()).GET('/me/orders', { headers: { Authorization: 'Bearer caller-token' } })

    expect(received).toBe('Bearer caller-token')
  })

  test('UNCACHED を付けて呼ぶと、Next.js のキャッシュを使わずに取り直す（no-store）', async () => {
    server.use(http.get('/categories', ({ response }) => response(200).json({ items: [] })))
    const fetchSpy = vi.spyOn(globalThis, 'fetch')

    await (await getApi()).GET('/categories', { ...UNCACHED })

    expect(fetchSpy.mock.calls.map((call) => call[1])).toEqual([expect.objectContaining({ cache: 'no-store' })])
    fetchSpy.mockRestore()
  })

  test('NFR-681-1 公開の情報を取るクライアントの GET には、キャッシュの秒数（next.revalidate）の指定を付ける', async () => {
    server.use(http.get('/categories', ({ response }) => response(200).json({ items: [] })))
    const fetchSpy = vi.spyOn(globalThis, 'fetch')

    await (await getApi()).GET('/categories')

    expect(fetchSpy.mock.calls.map((call) => call[1])).toEqual([
      expect.objectContaining({ next: { revalidate: expect.any(Number) } }),
    ])
    fetchSpy.mockRestore()
  })

  test('NFR-681-1 公開の情報を取るクライアントの更新の操作（POST）には、キャッシュの指定を付けない', async () => {
    server.use(http.post('/carts', ({ response }) => response(201).json({ id: NEW_CART_ID })))
    const fetchSpy = vi.spyOn(globalThis, 'fetch')

    await (await getApi()).POST('/carts')

    // fetch が 1 回呼ばれ、その呼び出しに next の指定がない
    expect(fetchSpy.mock.calls.map((call) => call[1]?.next)).toEqual([undefined])
    fetchSpy.mockRestore()
  })

  test('リクエストに traceparent がなければ、付けない', async () => {
    let received: string | null = 'unset'
    server.use(
      http.get('/categories', ({ request, response }) => {
        received = request.headers.get(TRACEPARENT_HEADER)
        return response(200).json({ items: [] })
      }),
    )

    await (await getApi()).GET('/categories')

    expect(received).toBeNull()
  })
})

describe('店舗 API の 5xx のログ', () => {
  test('AC-308 会員の口が 5xx を受けたら、warn のログに状態コード・エラーコード・メソッド・API の定義のパスを出す', async () => {
    signInAs()
    const stderr = recordStderr()
    server.use(
      http.post('/orders/{orderId}/payment-page', ({ response }) =>
        response(502).json(problem(502, 'PAYMENT_GATEWAY_UNAVAILABLE', '決済サービスに接続できませんでした。')),
      ),
    )

    const { error } = await (await getMemberApi()).POST('/orders/{orderId}/payment-page', {
      params: { path: { orderId: 'order-1' } },
    })

    // 呼ぶ側は、今どおり応答の本文を読める
    expect(error).toMatchObject({ errorCode: 'PAYMENT_GATEWAY_UNAVAILABLE' })
    expect(stderr.entries()).toEqual([
      expect.objectContaining({
        level: 'warn',
        status: 502,
        errorCode: 'PAYMENT_GATEWAY_UNAVAILABLE',
        method: 'POST',
        path: '/orders/{orderId}/payment-page',
      }),
    ])
  })

  test('AC-308 公開の情報を取るクライアントが 5xx を受けたときも、warn のログに出す', async () => {
    const stderr = recordStderr()
    // 本文が JSON でない 503 は、store.yaml にない応答なので、型のない msw のハンドラーで作る
    server.use(mswHttp.get(`${STORE_API}/categories`, () => new HttpResponse('Service Unavailable', { status: 503 })))

    await (await getApi()).GET('/categories')

    expect(stderr.entries()).toEqual([
      expect.objectContaining({ level: 'warn', status: 503, method: 'GET', path: '/categories' }),
    ])
  })

  test('AC-308 5xx の本文にエラーコードがなければ、エラーコードを null にして出す', async () => {
    const stderr = recordStderr()
    // エラーコードのない 500 は、store.yaml にない応答なので、型のない msw のハンドラーで作る
    server.use(mswHttp.get(`${STORE_API}/categories`, () => HttpResponse.json({ message: 'down' }, { status: 500 })))

    await (await getApi()).GET('/categories')

    expect(stderr.entries()).toEqual([expect.objectContaining({ level: 'warn', status: 500, errorCode: null })])
  })

  test('AC-308 4xx では、ログに出さない', async () => {
    const stderr = recordStderr()
    server.use(
      http.get('/products/{productId}', ({ response }) =>
        response(404).json(problem(404, 'NOT_FOUND', '見つかりません。')),
      ),
    )

    await (await getApi()).GET('/products/{productId}', { params: { path: { productId: 'product-1' } } })

    expect(stderr.text()).toBe('')
  })

  test('AC-309 ログに token、Cookie、リクエストの本文、クエリを出さない', async () => {
    signInAs()
    const stderr = recordStderr()
    // 500 は store.yaml にない応答なので、型のない msw のハンドラーで作る
    server.use(
      mswHttp.post(`${STORE_API}/carts/:cartId/items`, () =>
        HttpResponse.json(problem(500, 'SYSTEM_ERROR', 'システムエラー'), { status: 500 }),
      ),
      mswHttp.get(`${STORE_API}/products/search`, () =>
        HttpResponse.json(problem(500, 'SYSTEM_ERROR', 'システムエラー'), { status: 500 }),
      ),
    )

    await (await getMemberApi()).POST('/carts/{cartId}/items', {
      params: { path: { cartId: 'cart-1' } },
      body: { variantId: 'variant-secret-body', quantity: 1 },
      headers: { Cookie: 'cartId=cookie-secret' },
    })
    await (await getApi()).GET('/products/search', { params: { query: { q: 'query-secret@example.com' } } })

    expect(stderr.entries()).toHaveLength(2)
    for (const secret of [ACCESS_TOKEN, 'cookie-secret', 'variant-secret-body', 'query-secret', 'cart-1']) {
      expect(stderr.text()).not.toContain(secret)
    }
    expect(stderr.entries().map((entry) => entry.path)).toEqual(['/carts/{cartId}/items', '/products/search'])
  })
})
