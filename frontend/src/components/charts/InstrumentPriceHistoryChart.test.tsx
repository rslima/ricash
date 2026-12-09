import { useState } from "react"
import { beforeEach, describe, expect, it, vi } from "vitest"
import { screen, waitFor } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { InstrumentPriceHistoryChart } from "./InstrumentPriceHistoryChart"
import * as instrumentsApi from "@/api/instruments"
import type { InstrumentPriceResource, InstrumentResource } from "@/api/types"
import { monthsAgoISO } from "@/lib/dates"
import { renderWithProviders } from "@/test/test-utils"

// instruments.hooks imports every named export below
vi.mock("@/api/instruments", () => ({
  getInstruments: vi.fn(),
  getAllInstruments: vi.fn(),
  getInstrument: vi.fn(),
  getInstrumentPrices: vi.fn(),
  getInstrumentPriceHistory: vi.fn(),
  getPortfolio: vi.fn(),
  getAccountPortfolio: vi.fn(),
  createInstrument: vi.fn(),
  updateInstrument: vi.fn(),
  deleteInstrument: vi.fn(),
  createInstrumentPrice: vi.fn(),
  deleteInstrumentPrice: vi.fn(),
}))

const instrument = (id: string, symbol: string, name: string, currency: string): InstrumentResource => ({
  type: "instruments",
  id,
  attributes: {
    ledgerId: "ledger-1",
    symbol,
    name,
    type: "STOCK",
    currency,
    market: "B3",
    status: "ACTIVE",
    createdAt: "2024-01-01T00:00:00Z",
  },
})

const price = (instrumentId: string, effectiveDate: string, value: number): InstrumentPriceResource => ({
  type: "instrument-prices",
  id: `${instrumentId}-${effectiveDate}`,
  attributes: { instrumentId, price: value, effectiveDate, source: "EODHD", createdAt: "2026-01-01T00:00:00Z" },
})

const petr4 = instrument("instrument-1", "PETR4", "Petrobras PN", "BRL")
const iwda = instrument("instrument-2", "IWDA", "iShares World", "USD")

const renderChart = (instruments: InstrumentResource[] = [petr4, iwda]) =>
  renderWithProviders(<InstrumentPriceHistoryChart ledgerSlug="personal-finance" instruments={instruments} />)

describe("InstrumentPriceHistoryChart", () => {
  beforeEach(() => {
    vi.mocked(instrumentsApi.getInstrumentPriceHistory).mockImplementation(async (_slug, instrumentId) => ({
      data:
        instrumentId === "instrument-1"
          ? [price("instrument-1", "2026-03-02", 40), price("instrument-1", "2026-06-15", 36)]
          : [price("instrument-2", "2026-06-15", 101.25)],
    }))
  })

  it("renders nothing without instruments", () => {
    renderChart([])

    expect(screen.queryByText("Price history")).not.toBeInTheDocument()
    expect(instrumentsApi.getInstrumentPriceHistory).not.toHaveBeenCalled()
  })

  it("charts the first instrument over the last year in its currency", async () => {
    renderChart()

    expect(await screen.findByText(/R\$\s*36\.00/)).toBeInTheDocument()
    expect(screen.getByText("-10% from Mar 2, 2026 to Jun 15, 2026")).toBeInTheDocument()
    expect(screen.getByRole("combobox", { name: "Instrument" })).toHaveTextContent("PETR4 - Petrobras PN")
    expect(instrumentsApi.getInstrumentPriceHistory).toHaveBeenCalledWith(
      "personal-finance",
      "instrument-1",
      monthsAgoISO(12)
    )
  })

  it("switches to the picked instrument", async () => {
    const user = userEvent.setup()
    renderChart()
    await screen.findByText(/R\$\s*36\.00/)

    await user.click(screen.getByRole("combobox", { name: "Instrument" }))
    await user.click(await screen.findByRole("option", { name: "IWDA - iShares World" }))

    expect(await screen.findByText("$101.25")).toBeInTheDocument()
    expect(screen.getByRole("img", { name: "IWDA: 1 value on Jun 15, 2026" })).toBeInTheDocument()
    expect(instrumentsApi.getInstrumentPriceHistory).toHaveBeenLastCalledWith(
      "personal-finance",
      "instrument-2",
      monthsAgoISO(12)
    )
  })

  it("reads six months for 6M", async () => {
    const user = userEvent.setup()
    renderChart()
    await screen.findByText(/R\$\s*36\.00/)

    await user.click(screen.getByRole("button", { name: "6M" }))

    await waitFor(() => {
      expect(instrumentsApi.getInstrumentPriceHistory).toHaveBeenLastCalledWith(
        "personal-finance",
        "instrument-1",
        monthsAgoISO(6)
      )
    })
  })

  it("falls back to the first instrument when the picked one is gone", async () => {
    // The page passes a new list after a delete; the harness stands in for it.
    function Harness() {
      const [instruments, setInstruments] = useState([petr4, iwda])
      return (
        <>
          <button onClick={() => setInstruments([petr4])}>Delete IWDA</button>
          <InstrumentPriceHistoryChart ledgerSlug="personal-finance" instruments={instruments} />
        </>
      )
    }
    const user = userEvent.setup()
    renderWithProviders(<Harness />)
    await screen.findByText(/R\$\s*36\.00/)
    await user.click(screen.getByRole("combobox", { name: "Instrument" }))
    await user.click(await screen.findByRole("option", { name: "IWDA - iShares World" }))
    await screen.findByText("$101.25")

    await user.click(screen.getByRole("button", { name: "Delete IWDA" }))

    expect(await screen.findByText(/R\$\s*36\.00/)).toBeInTheDocument()
    expect(screen.getByRole("combobox", { name: "Instrument" })).toHaveTextContent("PETR4 - Petrobras PN")
  })
})
