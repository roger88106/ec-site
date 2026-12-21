/**
 * ページ全体を読み込み直す。
 *
 * 画面の部品だけを描き直さないのは、デプロイの後は古いファイル名の JavaScript を取得できず、ページの HTML から取得し直す必要があるため。
 */
export function reloadPage(): void {
  window.location.reload()
}
