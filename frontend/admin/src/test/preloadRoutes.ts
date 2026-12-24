import type { RouteObject } from 'react-router'

/**
 * 全ての画面のモジュールを先に読み込む。
 *
 * 最初の `import()` は時間がかかり、画面の要素を待つテストがタイムアウトで失敗しうるため、ルートの lazy を先に 1 回ずつ実行して待つ。読み込みの失敗は、そのルートを使うテストで確認するので許す。
 */
export async function preloadRoutes(targets: RouteObject[]): Promise<void> {
  const loads = targets.flatMap(function collect(route): Promise<unknown>[] {
    const own = typeof route.lazy === 'function' ? [route.lazy()] : []
    return [...own, ...(route.children ?? []).flatMap(collect)]
  })
  await Promise.allSettled(loads)
}
