import { useTranslation } from "react-i18next"
import { Button } from "@/components/ui/button"
import { HISTORY_RANGES, type HistoryRange } from "@/components/charts/history-range"

interface HistoryRangePickerProps {
  value: HistoryRange
  onChange: (range: HistoryRange) => void
}

/** The 1M / 3M / 6M / 1Y / All toggle row above a history chart. */
export function HistoryRangePicker({ value, onChange }: HistoryRangePickerProps) {
  const { t } = useTranslation()
  return (
    <div role="group" aria-label={t("history.rangeLabel")} className="flex gap-1">
      {HISTORY_RANGES.map((range) => (
        <Button
          key={range}
          type="button"
          size="sm"
          variant={range === value ? "default" : "outline"}
          aria-pressed={range === value}
          onClick={() => onChange(range)}
        >
          {t(`history.range.${range}`)}
        </Button>
      ))}
    </div>
  )
}
