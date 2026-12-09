import { type ClassValue, clsx } from "clsx"
import { twMerge } from "tailwind-merge"
import slugifyLib from "slugify"
import i18n from "@/i18n"

// Maps the app language to an Intl locale for number/date formatting.
// Defaults to pt-BR (the app's original hardcoded locale) when i18n isn't
// initialized or reports an unknown language.
const INTL_LOCALES: Record<string, string> = {
  en: "en-US",
  "pt-BR": "pt-BR",
}

function currentLocale(): string {
  return INTL_LOCALES[i18n.language] ?? "pt-BR"
}

export function cn(...inputs: ClassValue[]) {
  return twMerge(clsx(inputs))
}

export function slugify(input: string): string {
  return slugifyLib(input, { lower: true, strict: true })
}

// Fallback currency when a ledger/account currency isn't available yet.
export const DEFAULT_CURRENCY = "BRL"

export function formatCurrency(amount: number, currency: string = DEFAULT_CURRENCY): string {
  return new Intl.NumberFormat(currentLocale(), {
    style: "currency",
    currency,
  }).format(amount)
}

/**
 * Parses a typed money amount: `null` when the field is empty or not a number,
 * otherwise the amount rounded to cents, the precision the API accepts
 * (numeric(20, 2); more decimals are a 400).
 */
export function parseMoneyInput(value: string): number | null {
  if (value.trim() === "") return null
  const amount = Number(value)
  if (!Number.isFinite(amount)) return null
  return Math.round((amount + Number.EPSILON) * 100) / 100
}

/** A plain number in the app's locale, e.g. an exchange rate: up to `maximumFractionDigits` decimals. */
export function formatNumber(value: number, maximumFractionDigits: number): string {
  return new Intl.NumberFormat(currentLocale(), { maximumFractionDigits }).format(value)
}

/** A ratio as a signed percentage: 0.0423 → "+4.23%", -0.01 → "-1%", 0 → "0%". */
export function formatSignedPercent(ratio: number): string {
  return new Intl.NumberFormat(currentLocale(), {
    style: "percent",
    maximumFractionDigits: 2,
    signDisplay: "exceptZero",
  }).format(ratio)
}

// Parses a date string as local time to avoid timezone issues:
// "2025-01-30" should be Jan 30 in local time, not UTC.
function toLocalDate(date: string | Date): Date {
  if (typeof date !== "string") return date
  const [datePart = date] = date.split("T")
  const [year = 0, month = 1, day = 1] = datePart.split("-").map(Number)
  return new Date(year, month - 1, day)
}

export function formatDate(date: string | Date): string {
  return new Intl.DateTimeFormat(currentLocale(), {
    year: "numeric",
    month: "short",
    day: "numeric",
  }).format(toLocalDate(date))
}

/** A compact date for chart axes: "Jan 15", or "Jan 2026" for a series spanning years. */
export function formatShortDate(date: string | Date, withYear: boolean): string {
  return new Intl.DateTimeFormat(
    currentLocale(),
    withYear ? { month: "short", year: "numeric" } : { month: "short", day: "numeric" }
  ).format(toLocalDate(date))
}
