import { useTranslation } from "react-i18next"
import { CartesianGrid, Line, LineChart, ResponsiveContainer, Tooltip, XAxis, YAxis } from "recharts"
import { CHART_TOOLTIP_CONTENT_STYLE } from "@/components/charts/chart-theme"
import { formatDate, formatShortDate, formatSignedPercent } from "@/lib/utils"

export interface HistoryPoint {
  /** YYYY-MM-DD */
  date: string
  value: number
}

interface HistoryLineChartProps {
  /** The series in date order, oldest first. */
  points: HistoryPoint[]
  /** Formats a value for the summary, the y-axis ticks and the tooltip. */
  formatValue: (value: number) => string
  /** What the line is, e.g. "USD → BRL" or "PETR4"; names it in the tooltip and for screen readers. */
  seriesName: string
}

const AXIS_TICK = { fill: "var(--color-muted-foreground)", fontSize: 12 }

/**
 * One value's evolution over time: the latest value and its change over the
 * period, then a single 2px line with a hover crosshair. The y-axis fits the
 * data instead of starting at zero, since a price's moves are what matter.
 */
export function HistoryLineChart({ points, formatValue, seriesName }: HistoryLineChartProps) {
  const { t } = useTranslation()
  const first = points[0]
  const last = points[points.length - 1]
  if (!first || !last) return null

  const spansYears = first.date.slice(0, 4) !== last.date.slice(0, 4)
  const change = first.value !== 0 ? (last.value - first.value) / first.value : null
  const period = { from: formatDate(first.date), to: formatDate(last.date) }

  return (
    <div className="space-y-2">
      <div className="flex flex-wrap items-baseline gap-x-3 gap-y-1">
        <span className="text-2xl font-semibold tabular-nums">{formatValue(last.value)}</span>
        <span className="text-sm text-muted-foreground">
          {change === null
            ? t("history.period", period)
            : t("history.changeOverPeriod", { change: formatSignedPercent(change), ...period })}
        </span>
      </div>
      <div
        role="img"
        aria-label={t("history.chartLabel", { series: seriesName, count: points.length, ...period })}
      >
        <ResponsiveContainer width="100%" height={300}>
          <LineChart data={points} margin={{ top: 8, right: 16, bottom: 0, left: 0 }}>
            <CartesianGrid vertical={false} stroke="var(--color-border)" />
            <XAxis
              dataKey="date"
              tickFormatter={(date: string) => formatShortDate(date, spansYears)}
              minTickGap={32}
              tick={AXIS_TICK}
              tickLine={false}
              axisLine={{ stroke: "var(--color-border)" }}
            />
            <YAxis
              domain={["auto", "auto"]}
              tickFormatter={(value: number) => formatValue(value)}
              width={96}
              tick={AXIS_TICK}
              tickLine={false}
              axisLine={false}
            />
            <Tooltip
              labelFormatter={(date) => formatDate(String(date))}
              formatter={(value) => [formatValue(Number(value)), seriesName]}
              contentStyle={CHART_TOOLTIP_CONTENT_STYLE}
              cursor={{ stroke: "var(--color-muted-foreground)", strokeWidth: 1 }}
            />
            <Line
              type="linear"
              dataKey="value"
              name={seriesName}
              stroke="var(--color-chart-1)"
              strokeWidth={2}
              strokeLinejoin="round"
              strokeLinecap="round"
              // A lone point draws no line; mark it instead.
              dot={points.length === 1 ? { r: 4, fill: "var(--color-chart-1)" } : false}
              activeDot={{ r: 4 }}
              isAnimationActive={false}
            />
          </LineChart>
        </ResponsiveContainer>
      </div>
    </div>
  )
}
