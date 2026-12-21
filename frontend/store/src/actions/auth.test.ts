import { describe, expect, test } from 'vitest'
import { logout } from '@/actions/auth'
import { signInAs } from '@/test/auth'
import { COOKIE_CART_ID } from '@/test/fixtures'
import { cookieValue, redirectedTo, resetRequest } from '@/test/next'

describe('ログアウト', () => {
  test('カート ID の Cookie を消し、IdP のログアウトの URL へ移る', async () => {
    resetRequest({ cookies: { cart_id: COOKIE_CART_ID } })
    signInAs()

    const to = await redirectedTo(() => logout())

    expect(cookieValue('cart_id')).toBeUndefined()
    expect(to).toContain('logout')
  })

  test('AC-681-8 カートを移した結果の知らせの Cookie も消す', async () => {
    resetRequest({ cookies: { cart_id: COOKIE_CART_ID, cart_merge_notice: 'x' } })
    signInAs()

    await redirectedTo(() => logout())

    expect(cookieValue('cart_merge_notice')).toBeUndefined()
  })
})
