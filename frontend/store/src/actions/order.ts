'use server'

import type { Route } from 'next'
import { revalidatePath } from 'next/cache'
import { redirectIfUnauthenticated, redirectOnSuccess } from '@/actions/memberAction'
import { withActionResult } from '@/actions/withActionResult'
import { getMemberApi } from '@/api/client'
import { type ActionResult, SUCCESS, toFailure } from '@/lib/actionResult'
import { PENDING_ORDERS_PATH } from '@/lib/pendingOrders'
import { readString } from '@/lib/server/formData'

/**
 * 注文のキャンセルを申請する。
 *
 * 成功したら、注文の画面を表示し直す。
 *
 * フォームの項目：orderId、reason（任意）。
 *
 * @param _previous 前の結果（使わない）
 * @param formData  フォームの値
 * @returns 結果
 */
export async function requestCancellation(_previous: ActionResult | null, formData: FormData): Promise<ActionResult> {
  const orderId = readString(formData, 'orderId')
  const reason = readString(formData, 'reason')
  return withActionResult(async () => {
    const api = await getMemberApi()
    const { error, response } = await api.PUT('/orders/{orderId}/cancellation-request', {
      params: { path: { orderId } },
      body: { reason: reason === '' ? null : reason },
    })
    await redirectIfUnauthenticated(response)
    revalidatePath(`/orders/${orderId}`)
    return response.ok ? SUCCESS : toFailure(response.status, error)
  })
}

/**
 * 決済サービスの支払画面に移る。
 *
 * 支払えなければ（支払済み、期限の後）API のメッセージを返し、注文の画面と確認の画面を表示し直す。
 * フォームの項目：orderId。
 *
 * @param _previous 前の結果（使わない）
 * @param formData  フォームの値
 * @returns 結果
 */
export async function payOrder(_previous: ActionResult | null, formData: FormData): Promise<ActionResult> {
  const orderId = readString(formData, 'orderId')
  return payAndRedirect(orderId, () => {
    revalidatePath(`/orders/${orderId}`)
    revalidatePath(PENDING_ORDERS_PATH)
  })
}

/**
 * 支払待ちの注文の確認の画面から、決済サービスの支払画面に移る。
 *
 * 支払えなければ（支払済み、期限の後）API のメッセージを返す。画面は表示し直さない（表示し直すと、支払えなくなった注文が一覧から消え、失敗の文も消えるため）。
 * フォームの項目：orderId。
 *
 * @param _previous 前の結果（使わない）
 * @param formData  フォームの値
 * @returns 結果
 */
export async function payPendingOrder(_previous: ActionResult | null, formData: FormData): Promise<ActionResult> {
  return payAndRedirect(readString(formData, 'orderId'), () => {})
}

/**
 * 支払画面の URL を求めて移る。`payOrder` と `payPendingOrder` の共通の処理。
 *
 * @param orderId 注文の ID
 * @param onFailure 支払えなかったときの、画面の表示し直し
 * @returns 失敗の結果（成功したら移動するので戻らない）
 */
async function payAndRedirect(orderId: string, onFailure: () => void) {
  return redirectOnSuccess(async () => {
    const api = await getMemberApi()
    const { data, error, response } = await api.POST('/orders/{orderId}/payment-page', {
      params: { path: { orderId } },
    })
    await redirectIfUnauthenticated(response)
    if (!data) {
      onFailure()
      return toFailure(response.status, error)
    }
    // 決済サービスの画面（外部の URL）
    return data.url as Route
  })
}
