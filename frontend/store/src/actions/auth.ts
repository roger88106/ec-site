'use server'

import type { Route } from 'next'
import { redirect } from 'next/navigation'
import { deleteCartId, deleteCartMergeNotice } from '@/api/cartCookie'
import { idpLogoutUrl, signOut } from '@/auth'

/**
 * ログアウトする。
 *
 * セッションの Cookie、Cookie のカート ID、カートを移した結果の知らせを消し、IdP のログアウトへ移る
 * （IdP のログインの状態も終え、パスワードなしではログインし直せないようにする）。
 * 知らせは商品名を含むので、共用の端末で前の会員のカートの商品名が次の人に見えないよう、ここで消す。
 */
export async function logout(): Promise<void> {
  // ID token を添えるので、セッションの Cookie を消す前に URL を作る
  const logoutUrl = await idpLogoutUrl()
  await signOut({ redirect: false })
  await deleteCartId()
  await deleteCartMergeNotice()
  // IdP の URL は店舗画面の外なので、画面の URL の型（typedRoutes）では確認できない
  redirect(logoutUrl as Route)
}
