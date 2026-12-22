import { AmountsSummary } from '@ec-site/shared/components/AmountsSummary'
import { axisValuesLabel, formatNumber, formatYen } from '@ec-site/shared/lib/format'
import { useTranslations } from 'use-intl'
import type { OrderAmounts, OrderLine } from '@/api/types'
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card'
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/components/ui/table'
import { formatRate } from '@/lib/rate'

/**
 * 明細と金額の内訳
 *
 * 明細は注文時点の写しで、今の商品の内容ではない。
 */
export function OrderLinesCard({ lines, amounts }: { lines: OrderLine[]; amounts: OrderAmounts }) {
  const t = useTranslations('order.lines')
  const tApp = useTranslations('app.common')
  return (
    <Card>
      <CardHeader>
        <CardTitle>{t('title') /* 明細 */}</CardTitle>
      </CardHeader>
      <CardContent className="space-y-4">
        <Table>
          <TableHeader>
            <TableRow>
              <TableHead>{t('code') /* 品番 */}</TableHead>
              <TableHead>{t('productName') /* 商品名 */}</TableHead>
              <TableHead className="text-right">{t('unitPriceExclTax') /* 税抜単価 */}</TableHead>
              <TableHead className="text-right">{t('ratePercent') /* 税率 */}</TableHead>
              <TableHead className="text-right">{t('unitPriceInclTax') /* 税込単価 */}</TableHead>
              <TableHead className="text-right">{t('quantity') /* 数量 */}</TableHead>
              <TableHead className="text-right">{t('subtotal') /* 小計 */}</TableHead>
            </TableRow>
          </TableHeader>
          <TableBody>
            {lines.map((line) => (
              <TableRow key={line.variantId}>
                <TableCell className="font-mono">
                  <div>{line.productCode}</div>
                  <div className="text-muted-foreground">{line.variantCode}</div>
                </TableCell>
                <TableCell>
                  <div>{line.productName}</div>
                  {line.axisValues.length > 0 && (
                    <div className="text-muted-foreground">
                      {axisValuesLabel(line.axisValues, tApp('listSeparator') /* 軸の区切り */)}
                    </div>
                  )}
                </TableCell>
                <TableCell className="text-right tabular-nums">{formatYen(line.unitPriceExclTax)}</TableCell>
                <TableCell className="text-right tabular-nums">{formatRate(line.ratePercent)}</TableCell>
                <TableCell className="text-right tabular-nums">{formatYen(line.unitPriceInclTax)}</TableCell>
                <TableCell className="text-right tabular-nums">{formatNumber(line.quantity)}</TableCell>
                <TableCell className="text-right tabular-nums">{formatYen(line.subtotal)}</TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
        <AmountsSummary amounts={amounts} variant="card" />
      </CardContent>
    </Card>
  )
}
