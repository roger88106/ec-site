import { screen, within } from '@testing-library/react'
import { describe, expect, test } from 'vitest'
import type { CustomerBreakdownReport } from '@/api/types'
import { recordDownloads } from '@/test/download'
import { SHIRT_ID } from '@/test/fixtures'
import { getRow } from '@/test/queries'
import { renderApp } from '@/test/renderApp'
import { serveReportBasics } from '@/test/reportServer'
import { http, server } from '@/test/server'

/**
 * 東京都・大阪府・不明の 3 つの都道府県と、すべての年齢層と性別
 *
 * 大阪府は、マスターデータで名前が変わった場合として別の名前にする。
 */
const BREAKDOWN: CustomerBreakdownReport = {
  prefectures: [
    { prefectureCode: '13', prefectureName: '東京都', amount: 52000, orders: 12 },
    { prefectureCode: '27', prefectureName: '大阪都', amount: 31000, orders: 7 },
    { amount: 4000, orders: 1 },
  ],
  ageGroups: [
    { ageGroup: 'TEENS_OR_YOUNGER', amount: 0, orders: 0 },
    { ageGroup: 'TWENTIES', amount: 21000, orders: 5 },
    { ageGroup: 'THIRTIES', amount: 30000, orders: 6 },
    { ageGroup: 'FORTIES', amount: 18000, orders: 4 },
    { ageGroup: 'FIFTIES', amount: 9000, orders: 2 },
    { ageGroup: 'SIXTIES_OR_OLDER', amount: 5000, orders: 1 },
    { ageGroup: 'UNKNOWN', amount: 4000, orders: 2 },
  ],
  genders: [
    { gender: 'MALE', amount: 40000, orders: 9 },
    { gender: 'FEMALE', amount: 41000, orders: 9 },
    { gender: 'OTHER', amount: 2000, orders: 1 },
    { gender: 'UNKNOWN', amount: 4000, orders: 1 },
  ],
  shippingExcluded: false,
}

/** 東京都、20 代、男性だけがある、注文件数が 1,000 以上の集計 */
const MANY_ORDERS: CustomerBreakdownReport = {
  prefectures: [{ prefectureCode: '13', prefectureName: '東京都', amount: 52000, orders: 12345 }],
  ageGroups: [{ ageGroup: 'TWENTIES', amount: 21000, orders: 23456 }],
  genders: [{ gender: 'MALE', amount: 40000, orders: 34567 }],
  shippingExcluded: false,
}

/**
 * 地域・年齢層・性別の API に応答する。
 *
 * 受け取ったクエリは queries に取っておく。
 *
 * @param report 返す集計
 * @returns 受け取ったクエリ
 */
function serveBreakdown(report: CustomerBreakdownReport = BREAKDOWN) {
  serveReportBasics()
  const queries: URLSearchParams[] = []
  server.use(
    http.get('/reports/customer-breakdown', ({ request, response }) => {
      queries.push(new URL(request.url).searchParams)
      return response(200).json(report)
    }),
  )
  return queries
}

/** 分け方の表の範囲を返す。 */
function sectionOf(dimension: string) {
  return within(screen.getByRole('region', { name: `${dimension}ごとの売上額` }))
}

/** 分け方の表のデータの行が、指定した区分の行の順に並んでいる。 */
function expectSegmentsInOrder(dimension: string, segments: string[]) {
  const section = sectionOf(dimension)
  expect(section.getAllByRole('row').slice(1)).toEqual(segments.map((segment) => getRow(segment, section)))
}

describe('地域・年齢層・性別', () => {
  test('AC-205、220、262 都道府県ごとの売上額と注文件数を、コードの順に応答の名前で出し、コードのないものは不明', async () => {
    serveBreakdown()
    renderApp('/reports/customer-breakdown?from=2026-09-01&to=2026-09-30')

    await screen.findByRole('region', { name: '都道府県ごとの売上額' })
    expectSegmentsInOrder('都道府県', ['東京都', '大阪都', '不明'])
    const tokyo = getRow('東京都', sectionOf('都道府県'))
    expect(within(tokyo).getByRole('cell', { name: '52,000 円' })).toBeInTheDocument()
    expect(within(tokyo).getByRole('cell', { name: '12' })).toBeInTheDocument()
  })

  test('AC-683-7 都道府県・年齢層・性別の表の注文件数が 1,000 以上のとき、3 桁ごとに区切って表示する', async () => {
    serveBreakdown(MANY_ORDERS)
    renderApp('/reports/customer-breakdown?from=2026-09-01&to=2026-09-30')

    await screen.findByRole('region', { name: '都道府県ごとの売上額' })
    const prefecture = getRow('東京都', sectionOf('都道府県'))
    expect(within(prefecture).getByRole('cell', { name: '12,345' })).toBeInTheDocument()
    const ageGroup = getRow('20 代', sectionOf('年齢層'))
    expect(within(ageGroup).getByRole('cell', { name: '23,456' })).toBeInTheDocument()
    const gender = getRow('男性', sectionOf('性別'))
    expect(within(gender).getByRole('cell', { name: '34,567' })).toBeInTheDocument()
  })

  test('AC-206、208、219 年齢層と性別は、すべての区分（不明を含む）を出す', async () => {
    serveBreakdown()
    renderApp('/reports/customer-breakdown?from=2026-09-01&to=2026-09-30')

    await screen.findByRole('region', { name: '年齢層ごとの売上額' })
    expectSegmentsInOrder('年齢層', ['10 代以下', '20 代', '30 代', '40 代', '50 代', '60 代以上', '不明'])
    expectSegmentsInOrder('性別', ['男性', '女性', 'その他', '不明'])
  })

  test('AC-207 商品を選ぶと、その商品で取り直し、送料を含めていないことを示す', async () => {
    const queries = serveBreakdown({ ...BREAKDOWN, shippingExcluded: true })
    renderApp(`/reports/customer-breakdown?from=2026-09-01&to=2026-09-30&productId=${SHIRT_ID}&basis=SHIPMENT`)

    expect(await screen.findByText('送料を含めていません。')).toBeInTheDocument()
    expect(queries).toHaveLength(1)
    const [query] = queries
    expect(query.get('productId')).toBe(SHIRT_ID)
    expect(query.get('basis')).toBe('SHIPMENT')
  })

  test('AC-218 3 つの表を 1 つにまとめた CSV で取り出せる', async () => {
    serveBreakdown()
    const recorder = recordDownloads()
    const { user } = renderApp('/reports/customer-breakdown?from=2026-09-01&to=2026-09-30')
    await screen.findByRole('region', { name: '都道府県ごとの売上額' })

    await user.click(screen.getByRole('button', { name: 'CSV で取り出す' }))

    const downloads = await recorder.downloads()
    expect(downloads).toHaveLength(1)
    const [download] = downloads
    expect(download.filename).toBe('地域・年齢層・性別_2026-09-01_2026-09-30.csv')
    expect(download.text).toBe(
      [
        '\uFEFF分け方,区分,売上額,注文件数',
        '都道府県,東京都,52000,12',
        '都道府県,大阪都,31000,7',
        '都道府県,不明,4000,1',
        '年齢層,10 代以下,0,0',
        '年齢層,20 代,21000,5',
        '年齢層,30 代,30000,6',
        '年齢層,40 代,18000,4',
        '年齢層,50 代,9000,2',
        '年齢層,60 代以上,5000,1',
        '年齢層,不明,4000,2',
        '性別,男性,40000,9',
        '性別,女性,41000,9',
        '性別,その他,2000,1',
        '性別,不明,4000,1',
        '',
      ].join('\r\n'),
    )
  })

  test('AC-683-8 CSV の注文件数が 1,000 以上のとき、区切らない', async () => {
    serveBreakdown(MANY_ORDERS)
    const recorder = recordDownloads()
    const { user } = renderApp('/reports/customer-breakdown?from=2026-09-01&to=2026-09-30')
    await screen.findByRole('region', { name: '都道府県ごとの売上額' })

    await user.click(screen.getByRole('button', { name: 'CSV で取り出す' }))

    const downloads = await recorder.downloads()
    expect(downloads).toHaveLength(1)
    expect(downloads[0].text).toBe(
      [
        '\uFEFF分け方,区分,売上額,注文件数',
        '都道府県,東京都,52000,12345',
        '年齢層,20 代,21000,23456',
        '性別,男性,40000,34567',
        '',
      ].join('\r\n'),
    )
  })
})
