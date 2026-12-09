import type { TFunction } from "i18next"

/** English month names as used by the budget.months.* i18n keys (index 0 = January). */
export const MONTH_KEYS = [
  "January", "February", "March", "April", "May", "June",
  "July", "August", "September", "October", "November", "December",
] as const

/**
 * Today's date in the user's time zone, as the YYYY-MM-DD string date inputs
 * and the API expect. Not `toISOString()`: that is the UTC date, which is
 * already tomorrow in the evening west of Greenwich.
 */
export function todayISO(): string {
  return toLocalISODate(new Date())
}

/**
 * The local date `months` months before `from` (default: now), as YYYY-MM-DD.
 * A day the earlier month lacks becomes its last day: 3 months before
 * 31 May is 28 (or 29) February, not 3 March.
 */
export function monthsAgoISO(months: number, from: Date = new Date()): string {
  const target = new Date(from.getFullYear(), from.getMonth() - months, 1)
  const lastDay = new Date(target.getFullYear(), target.getMonth() + 1, 0).getDate()
  target.setDate(Math.min(from.getDate(), lastDay))
  return toLocalISODate(target)
}

function toLocalISODate(date: Date): string {
  const month = String(date.getMonth() + 1).padStart(2, "0")
  const day = String(date.getDate()).padStart(2, "0")
  return `${date.getFullYear()}-${month}-${day}`
}

/** Localized "Month YYYY" label for a 1-based month. */
export function getMonthLabel(t: TFunction, year: number, month: number): string {
  return `${t(`budget.months.${MONTH_KEYS[month - 1]}`)} ${year}`
}
