import { monthsAgoISO } from "@/lib/dates"

/** The periods a history chart offers, shortest first. */
export const HISTORY_RANGES = ["1M", "3M", "6M", "1Y", "ALL"] as const

export type HistoryRange = (typeof HISTORY_RANGES)[number]

export const DEFAULT_HISTORY_RANGE: HistoryRange = "1Y"

const RANGE_MONTHS: Record<Exclude<HistoryRange, "ALL">, number> = { "1M": 1, "3M": 3, "6M": 6, "1Y": 12 }

/** First date (YYYY-MM-DD, local) of the range's series; undefined for the whole history. */
export function sinceFor(range: HistoryRange, from: Date = new Date()): string | undefined {
  return range === "ALL" ? undefined : monthsAgoISO(RANGE_MONTHS[range], from)
}
