import { useState } from "react"
import { useTranslation } from "react-i18next"
import { ChartCard } from "@/components/charts/ChartCard"
import { HistoryLineChart } from "@/components/charts/HistoryLineChart"
import { HistoryRangePicker } from "@/components/charts/HistoryRangePicker"
import { DEFAULT_HISTORY_RANGE, sinceFor, type HistoryRange } from "@/components/charts/history-range"
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select"
import { useExchangeRateHistory, useExchangeRatePairs } from "@/api/exchangeRates.hooks"
import type { CurrencyPairResource } from "@/api/types"
import { formatNumber } from "@/lib/utils"

const pairLabel = (pair: CurrencyPairResource) => `${pair.attributes.fromCurrency} → ${pair.attributes.toCurrency}`

const formatRate = (rate: number) => formatNumber(rate, 6)

/** One currency pair's rate over time, the pair picked from every pair with stored rates. */
export function ExchangeRateHistoryChart() {
  const { t } = useTranslation()
  const [selectedPairId, setSelectedPairId] = useState<string | null>(null)
  const [range, setRange] = useState<HistoryRange>(DEFAULT_HISTORY_RANGE)

  const pairsQuery = useExchangeRatePairs()
  const pairs = pairsQuery.data?.data ?? []
  // The first pair until one is picked, and again if the picked one loses its last rate.
  const pair = pairs.find((p) => p.id === selectedPairId) ?? pairs[0]

  const historyQuery = useExchangeRateHistory(
    pair?.attributes.fromCurrency ?? "",
    pair?.attributes.toCurrency ?? "",
    sinceFor(range),
    !!pair
  )

  // Nothing to chart: the rate table below already shows the empty state.
  if (pairsQuery.isSuccess && pairs.length === 0) return null

  const points = (historyQuery.data?.data ?? []).map((rate) => ({
    date: rate.attributes.effectiveDate,
    value: rate.attributes.rate,
  }))
  const failed = pairsQuery.isError || historyQuery.isError

  return (
    <ChartCard
      title={t("exchangeRates.chart.title")}
      description={t("exchangeRates.chart.description")}
      isLoading={pairsQuery.isLoading || historyQuery.isLoading}
      isEmpty={failed || points.length === 0}
      emptyLabel={failed ? t("history.loadFailed") : t("history.noData")}
      controls={
        pair && (
          <div className="flex flex-wrap items-center gap-2">
            <Select value={pair.id} onValueChange={setSelectedPairId}>
              <SelectTrigger className="w-40" aria-label={t("exchangeRates.chart.pair")}>
                <SelectValue />
              </SelectTrigger>
              <SelectContent>
                {pairs.map((p) => (
                  <SelectItem key={p.id} value={p.id}>
                    {pairLabel(p)}
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
            <HistoryRangePicker value={range} onChange={setRange} />
          </div>
        )
      }
    >
      {pair && <HistoryLineChart points={points} formatValue={formatRate} seriesName={pairLabel(pair)} />}
    </ChartCard>
  )
}
