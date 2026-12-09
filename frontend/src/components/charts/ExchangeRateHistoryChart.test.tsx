import { beforeEach, describe, expect, it, vi } from "vitest"
import { screen, waitFor } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { ExchangeRateHistoryChart } from "./ExchangeRateHistoryChart"
import * as exchangeRatesApi from "@/api/exchangeRates"
import type { CurrencyPairResource, ExchangeRateResource } from "@/api/types"
import { monthsAgoISO } from "@/lib/dates"
import { renderWithProviders } from "@/test/test-utils"

// exchangeRates.hooks imports every named export below
vi.mock("@/api/exchangeRates", () => ({
  getExchangeRates: vi.fn(),
  getExchangeRatePairs: vi.fn(),
  getExchangeRateHistory: vi.fn(),
  createExchangeRate: vi.fn(),
  deleteExchangeRate: vi.fn(),
  fetchExchangeRate: vi.fn(),
  refetchExchangeRates: vi.fn(),
}))

const pair = (from: string, to: string): CurrencyPairResource => ({
  type: "currency-pairs",
  id: `${from}-${to}`,
  attributes: { fromCurrency: from, toCurrency: to },
})

const rate = (from: string, to: string, effectiveDate: string, value: number): ExchangeRateResource => ({
  type: "exchange-rates",
  id: `${from}-${to}-${effectiveDate}`,
  attributes: {
    fromCurrency: from,
    toCurrency: to,
    rate: value,
    effectiveDate,
    source: "EXTERNAL_API",
    createdAt: "2026-01-01T00:00:00Z",
  },
})

describe("ExchangeRateHistoryChart", () => {
  beforeEach(() => {
    vi.mocked(exchangeRatesApi.getExchangeRatePairs).mockResolvedValue({
      data: [pair("EUR", "BRL"), pair("USD", "BRL")],
    })
    vi.mocked(exchangeRatesApi.getExchangeRateHistory).mockImplementation(async ({ fromCurrency, toCurrency }) => ({
      data:
        fromCurrency === "EUR"
          ? [rate("EUR", "BRL", "2026-01-15", 6), rate("EUR", "BRL", "2026-06-15", 6.3)]
          : [rate(fromCurrency, toCurrency, "2026-06-15", 5.4321)],
    }))
  })

  it("renders nothing when no pair has rates", async () => {
    vi.mocked(exchangeRatesApi.getExchangeRatePairs).mockResolvedValue({ data: [] })

    renderWithProviders(<ExchangeRateHistoryChart />)

    await waitFor(() => {
      expect(screen.queryByText("Rate history")).not.toBeInTheDocument()
    })
    expect(exchangeRatesApi.getExchangeRateHistory).not.toHaveBeenCalled()
  })

  it("charts the first pair over the last year", async () => {
    renderWithProviders(<ExchangeRateHistoryChart />)

    expect(await screen.findByText("6.3")).toBeInTheDocument()
    expect(screen.getByText("+5% from Jan 15, 2026 to Jun 15, 2026")).toBeInTheDocument()
    expect(
      screen.getByRole("img", { name: "EUR → BRL: 2 values from Jan 15, 2026 to Jun 15, 2026" })
    ).toBeInTheDocument()
    expect(screen.getByRole("combobox", { name: "Currency pair" })).toHaveTextContent("EUR → BRL")
    expect(screen.getByRole("button", { name: "1Y" })).toHaveAttribute("aria-pressed", "true")
    expect(exchangeRatesApi.getExchangeRateHistory).toHaveBeenCalledWith({
      fromCurrency: "EUR",
      toCurrency: "BRL",
      since: monthsAgoISO(12),
    })
  })

  it("switches to the picked pair", async () => {
    const user = userEvent.setup()
    renderWithProviders(<ExchangeRateHistoryChart />)
    await screen.findByText("6.3")

    await user.click(screen.getByRole("combobox", { name: "Currency pair" }))
    await user.click(await screen.findByRole("option", { name: "USD → BRL" }))

    expect(await screen.findByText("5.4321")).toBeInTheDocument()
    expect(exchangeRatesApi.getExchangeRateHistory).toHaveBeenLastCalledWith({
      fromCurrency: "USD",
      toCurrency: "BRL",
      since: monthsAgoISO(12),
    })
  })

  it("reads the whole history for All and three months for 3M", async () => {
    const user = userEvent.setup()
    renderWithProviders(<ExchangeRateHistoryChart />)
    await screen.findByText("6.3")

    await user.click(screen.getByRole("button", { name: "All" }))
    await waitFor(() => {
      expect(exchangeRatesApi.getExchangeRateHistory).toHaveBeenLastCalledWith({
        fromCurrency: "EUR",
        toCurrency: "BRL",
        since: undefined,
      })
    })
    expect(screen.getByRole("button", { name: "All" })).toHaveAttribute("aria-pressed", "true")

    await user.click(screen.getByRole("button", { name: "3M" }))
    await waitFor(() => {
      expect(exchangeRatesApi.getExchangeRateHistory).toHaveBeenLastCalledWith({
        fromCurrency: "EUR",
        toCurrency: "BRL",
        since: monthsAgoISO(3),
      })
    })
  })

  it("keeps the pickers when the period has no rates", async () => {
    vi.mocked(exchangeRatesApi.getExchangeRateHistory).mockResolvedValue({ data: [] })

    renderWithProviders(<ExchangeRateHistoryChart />)

    expect(await screen.findByText("No data in this period")).toBeInTheDocument()
    expect(screen.getByRole("combobox", { name: "Currency pair" })).toBeInTheDocument()
    expect(screen.getByRole("button", { name: "All" })).toBeInTheDocument()
  })

  it("says so when the history fails to load", async () => {
    vi.mocked(exchangeRatesApi.getExchangeRateHistory).mockRejectedValue(new TypeError("Failed to fetch"))

    renderWithProviders(<ExchangeRateHistoryChart />)

    expect(await screen.findByText("Could not load the history")).toBeInTheDocument()
  })
})
