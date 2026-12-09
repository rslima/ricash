import { useState } from "react"
import { useTranslation } from "react-i18next"
import { ChartCard } from "@/components/charts/ChartCard"
import { HistoryLineChart } from "@/components/charts/HistoryLineChart"
import { HistoryRangePicker } from "@/components/charts/HistoryRangePicker"
import { DEFAULT_HISTORY_RANGE, sinceFor, type HistoryRange } from "@/components/charts/history-range"
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select"
import { useInstrumentPriceHistory } from "@/api/instruments.hooks"
import type { InstrumentResource } from "@/api/types"
import { formatCurrency } from "@/lib/utils"

interface InstrumentPriceHistoryChartProps {
  ledgerSlug: string
  /** The ledger's instruments, the picker's choices; the chart hides when there are none. */
  instruments: InstrumentResource[]
}

/**
 * One instrument's price over time, the instrument picked from the ledger's.
 * Key it by ledger so another ledger starts from its own first instrument.
 */
export function InstrumentPriceHistoryChart({ ledgerSlug, instruments }: InstrumentPriceHistoryChartProps) {
  const { t } = useTranslation()
  const [selectedInstrumentId, setSelectedInstrumentId] = useState<string | null>(null)
  const [range, setRange] = useState<HistoryRange>(DEFAULT_HISTORY_RANGE)

  // The first instrument until one is picked, and again if the picked one is deleted.
  const instrument = instruments.find((i) => i.id === selectedInstrumentId) ?? instruments[0]

  const historyQuery = useInstrumentPriceHistory(ledgerSlug, instrument?.id ?? "", sinceFor(range), !!instrument)

  if (!instrument) return null

  const points = (historyQuery.data?.data ?? []).map((price) => ({
    date: price.attributes.effectiveDate,
    value: price.attributes.price,
  }))
  const currency = instrument.attributes.currency

  return (
    <ChartCard
      title={t("instrumentPrices.chart.title")}
      description={t("instrumentPrices.chart.description")}
      isLoading={historyQuery.isLoading}
      isEmpty={historyQuery.isError || points.length === 0}
      emptyLabel={historyQuery.isError ? t("history.loadFailed") : t("history.noData")}
      controls={
        <div className="flex flex-wrap items-center gap-2">
          <Select value={instrument.id} onValueChange={setSelectedInstrumentId}>
            <SelectTrigger className="w-64" aria-label={t("instrumentPrices.chart.instrument")}>
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              {instruments.map((i) => (
                <SelectItem key={i.id} value={i.id}>
                  {i.attributes.symbol} - {i.attributes.name}
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
          <HistoryRangePicker value={range} onChange={setRange} />
        </div>
      }
    >
      <HistoryLineChart
        points={points}
        formatValue={(price) => formatCurrency(price, currency)}
        seriesName={instrument.attributes.symbol}
      />
    </ChartCard>
  )
}
