import { describe, it, expect, vi, beforeEach } from "vitest"
import { screen, waitFor, within, fireEvent } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { ExchangeRates } from "./ExchangeRates"
import * as exchangeRatesApi from "@/api/exchangeRates"
import * as currentUserApi from "@/api/currentUser"
import type { ExchangeRateResource } from "@/api/types"
import { renderWithProviders, mockUseAuth, mockAuthenticatedUser } from "@/test/test-utils"

// Mock the auth context
vi.mock("@/contexts/AuthContext", () => ({
  useAuth: vi.fn(),
}))

// Mock the APIs
vi.mock("@/api/exchangeRates", () => ({
  getExchangeRates: vi.fn(),
  getExchangeRatePairs: vi.fn(),
  getExchangeRateHistory: vi.fn(),
  createExchangeRate: vi.fn(),
  deleteExchangeRate: vi.fn(),
  fetchExchangeRate: vi.fn(),
  refetchExchangeRates: vi.fn(),
}))

vi.mock("@/api/currentUser", () => ({
  getCurrentUser: vi.fn(),
}))

vi.mock("sonner", () => ({
  toast: { error: vi.fn(), success: vi.fn() },
}))

import { toast } from "sonner"

import { useAuth } from "@/contexts/AuthContext"

// Local fixture factory (exchange rates have no factory in @/test/fixtures)
function makeExchangeRate(
  overrides: Omit<Partial<ExchangeRateResource>, "attributes"> & {
    attributes?: Partial<ExchangeRateResource["attributes"]>
  } = {}
): ExchangeRateResource {
  const base: ExchangeRateResource = {
    type: "exchange-rates",
    id: "rate-1",
    attributes: {
      fromCurrency: "USD",
      toCurrency: "BRL",
      rate: 5.5,
      effectiveDate: "2026-01-15",
      source: "MANUAL",
      createdAt: "2026-01-10T00:00:00Z",
    },
  }
  return {
    ...base,
    ...overrides,
    attributes: { ...base.attributes, ...overrides.attributes },
  }
}

const mockRate = makeExchangeRate()

const renderExchangeRates = () => renderWithProviders(<ExchangeRates />)

const signedInAs = (admin: boolean) =>
  vi.mocked(currentUserApi.getCurrentUser).mockResolvedValue({
    data: { type: "users", id: "test-user", attributes: { admin } },
  })

describe("ExchangeRates", () => {
  describe("when not authenticated", () => {
    beforeEach(() => {
      vi.mocked(useAuth).mockReturnValue(mockUseAuth())
    })

    it("shows sign in required message", () => {
      renderExchangeRates()

      expect(screen.getByText("Sign in Required")).toBeInTheDocument()
      expect(screen.getByText("Please sign in to view your exchange rates")).toBeInTheDocument()
    })
  })

  describe("when authenticated", () => {
    beforeEach(() => {
      vi.mocked(useAuth).mockReturnValue(
        mockUseAuth({ isAuthenticated: true, user: mockAuthenticatedUser, accessToken: "test-token" })
      )
      // No pair has rates: the chart stays hidden unless a test says otherwise.
      vi.mocked(exchangeRatesApi.getExchangeRatePairs).mockResolvedValue({ data: [] })
      vi.mocked(exchangeRatesApi.getExchangeRateHistory).mockResolvedValue({ data: [] })
      signedInAs(false)
    })

    it("shows the rate chart above the table once a pair has rates", async () => {
      vi.mocked(exchangeRatesApi.getExchangeRates).mockResolvedValue({ data: [mockRate] })
      vi.mocked(exchangeRatesApi.getExchangeRatePairs).mockResolvedValue({
        data: [{ type: "currency-pairs", id: "USD-BRL", attributes: { fromCurrency: "USD", toCurrency: "BRL" } }],
      })
      vi.mocked(exchangeRatesApi.getExchangeRateHistory).mockResolvedValue({ data: [mockRate] })

      renderExchangeRates()

      expect(await screen.findByText("Rate history")).toBeInTheDocument()
      expect(await screen.findByRole("img", { name: "USD → BRL: 1 value on Jan 15, 2026" })).toBeInTheDocument()
    })

    it("shows page title and requests the first page of rates", async () => {
      vi.mocked(exchangeRatesApi.getExchangeRates).mockResolvedValue({ data: [] })

      renderExchangeRates()

      expect(screen.getByRole("heading", { name: "Exchange Rates" })).toBeInTheDocument()
      expect(screen.getByText("View historical exchange rate data")).toBeInTheDocument()

      await waitFor(() => {
        expect(exchangeRatesApi.getExchangeRates).toHaveBeenCalledWith({ "page[number]": 0, "page[size]": 50 })
      })
    })

    it("displays rates with formatted values, dates and source badges", async () => {
      vi.mocked(exchangeRatesApi.getExchangeRates).mockResolvedValue({
        data: [
          mockRate,
          makeExchangeRate({
            id: "rate-2",
            attributes: {
              fromCurrency: "EUR",
              toCurrency: "GBP",
              rate: 0.85123,
              effectiveDate: "2026-02-01",
              source: "EXTERNAL_API",
              createdAt: "2026-02-02T00:00:00Z",
            },
          }),
        ],
      })

      renderExchangeRates()

      await waitFor(() => {
        expect(screen.getByText("USD")).toBeInTheDocument()
      })

      expect(screen.getByText("BRL")).toBeInTheDocument()
      expect(screen.getByText("EUR")).toBeInTheDocument()
      expect(screen.getByText("GBP")).toBeInTheDocument()

      // Rates are rendered with 6 decimal places
      expect(screen.getByText("5.500000")).toBeInTheDocument()
      expect(screen.getByText("0.851230")).toBeInTheDocument()

      // Dates formatted for the en locale pinned in test setup
      expect(screen.getByText("Jan 15, 2026")).toBeInTheDocument()
      expect(screen.getByText("Jan 10, 2026")).toBeInTheDocument()
      expect(screen.getByText("Feb 1, 2026")).toBeInTheDocument()

      expect(screen.getByText("MANUAL")).toBeInTheDocument()
      expect(screen.getByText("EXTERNAL_API")).toBeInTheDocument()
    })

    it("shows empty state when there are no rates", async () => {
      vi.mocked(exchangeRatesApi.getExchangeRates).mockResolvedValue({ data: [] })

      renderExchangeRates()

      await waitFor(() => {
        expect(screen.getByText("No exchange rates")).toBeInTheDocument()
      })

      expect(
        screen.getByText("Exchange rates will appear here when you create transactions with different currencies")
      ).toBeInTheDocument()
    })

    it("opens create dialog with a disabled submit until the form is valid", async () => {
      const user = userEvent.setup()
      vi.mocked(exchangeRatesApi.getExchangeRates).mockResolvedValue({ data: [] })

      renderExchangeRates()

      await user.click(screen.getByRole("button", { name: /new rate/i }))

      expect(screen.getByRole("heading", { name: "Create Exchange Rate" })).toBeInTheDocument()
      expect(screen.getByLabelText("From")).toBeInTheDocument()
      expect(screen.getByLabelText("To")).toBeInTheDocument()
      expect(screen.getByLabelText("Rate")).toBeInTheDocument()
      expect(screen.getByLabelText("Effective Date")).toBeInTheDocument()
      expect(screen.getByRole("button", { name: "Create" })).toBeDisabled()
    })

    it("creates a rate when the form is submitted", async () => {
      const user = userEvent.setup()
      vi.mocked(exchangeRatesApi.getExchangeRates).mockResolvedValue({ data: [] })
      vi.mocked(exchangeRatesApi.createExchangeRate).mockResolvedValueOnce({ data: mockRate })

      renderExchangeRates()

      await user.click(screen.getByRole("button", { name: /new rate/i }))

      // Currencies are uppercased by the input's onChange
      await user.type(screen.getByLabelText("From"), "usd")
      await user.type(screen.getByLabelText("To"), "brl")
      await user.type(screen.getByLabelText("Rate"), "5.5")
      fireEvent.change(screen.getByLabelText("Effective Date"), { target: { value: "2026-02-01" } })

      await user.click(screen.getByRole("button", { name: "Create" }))

      await waitFor(() => {
        expect(exchangeRatesApi.createExchangeRate).toHaveBeenCalledWith({
          fromCurrency: "USD",
          toCurrency: "BRL",
          rate: 5.5,
          effectiveDate: "2026-02-01",
        })
      })

      // Dialog closes on success
      await waitFor(() => {
        expect(screen.queryByRole("heading", { name: "Create Exchange Rate" })).not.toBeInTheDocument()
      })
    })

    it("deletes a rate after confirming", async () => {
      const user = userEvent.setup()
      vi.spyOn(window, "confirm").mockReturnValueOnce(true)
      vi.mocked(exchangeRatesApi.getExchangeRates).mockResolvedValue({ data: [mockRate] })
      vi.mocked(exchangeRatesApi.deleteExchangeRate).mockResolvedValueOnce(undefined)

      renderExchangeRates()

      await waitFor(() => {
        expect(screen.getByText("5.500000")).toBeInTheDocument()
      })

      await user.click(screen.getByRole("button", { name: "Delete" }))

      await waitFor(() => {
        expect(exchangeRatesApi.deleteExchangeRate).toHaveBeenCalledWith("rate-1")
      })
    })

    it("does not delete when the confirmation is dismissed", async () => {
      const user = userEvent.setup()
      vi.spyOn(window, "confirm").mockReturnValueOnce(false)
      vi.mocked(exchangeRatesApi.getExchangeRates).mockResolvedValue({ data: [mockRate] })

      renderExchangeRates()

      await waitFor(() => {
        expect(screen.getByText("5.500000")).toBeInTheDocument()
      })

      await user.click(screen.getByRole("button", { name: "Delete" }))

      expect(exchangeRatesApi.deleteExchangeRate).not.toHaveBeenCalled()
    })

    it("fetches a rate from the external provider", async () => {
      const user = userEvent.setup()
      signedInAs(true)
      vi.mocked(exchangeRatesApi.getExchangeRates).mockResolvedValue({ data: [] })
      vi.mocked(exchangeRatesApi.fetchExchangeRate).mockResolvedValueOnce({ data: mockRate })

      renderExchangeRates()

      await user.click(await screen.findByRole("button", { name: /fetch from api/i }))

      const dialog = screen.getByRole("dialog")
      expect(within(dialog).getByRole("heading", { name: "Fetch Exchange Rate" })).toBeInTheDocument()

      await user.type(within(dialog).getByLabelText("From"), "usd")
      await user.type(within(dialog).getByLabelText("To"), "brl")
      fireEvent.change(within(dialog).getByLabelText("Effective Date"), { target: { value: "2026-03-01" } })

      // The page header also has a "Fetch from API" button, so scope to the dialog
      await user.click(within(dialog).getByRole("button", { name: /fetch from api/i }))

      await waitFor(() => {
        expect(exchangeRatesApi.fetchExchangeRate).toHaveBeenCalledWith({
          fromCurrency: "USD",
          toCurrency: "BRL",
          date: "2026-03-01",
        })
      })
    })

    it("disables the fetch submit when both currencies are the same", async () => {
      const user = userEvent.setup()
      signedInAs(true)
      vi.mocked(exchangeRatesApi.getExchangeRates).mockResolvedValue({ data: [] })

      renderExchangeRates()

      await user.click(await screen.findByRole("button", { name: /fetch from api/i }))

      const dialog = screen.getByRole("dialog")
      await user.type(within(dialog).getByLabelText("From"), "usd")
      await user.type(within(dialog).getByLabelText("To"), "usd")

      expect(within(dialog).getByRole("button", { name: /fetch from api/i })).toBeDisabled()

      expect(exchangeRatesApi.fetchExchangeRate).not.toHaveBeenCalled()
    })

    it("pages through the rates", async () => {
      const user = userEvent.setup()
      vi.mocked(exchangeRatesApi.getExchangeRates).mockImplementation(async (params) => {
        const page = params?.["page[number]"] ?? 0
        return {
          data: [makeExchangeRate({ id: `rate-${page}`, attributes: { fromCurrency: page === 0 ? "USD" : "EUR" } })],
          meta: { page: { number: page, size: 50, totalElements: 120, totalPages: 3 } },
        }
      })

      renderExchangeRates()

      expect(await screen.findByText("Page 1 of 3")).toBeInTheDocument()
      expect(screen.getByText("120 rate(s)")).toBeInTheDocument()
      expect(screen.getByText("USD")).toBeInTheDocument()

      await user.click(screen.getByRole("button", { name: "Next page" }))

      expect(await screen.findByText("Page 2 of 3")).toBeInTheDocument()
      expect(screen.getByText("EUR")).toBeInTheDocument()
      expect(exchangeRatesApi.getExchangeRates).toHaveBeenLastCalledWith({ "page[number]": 1, "page[size]": 50 })
    })

    it("steps back to the last page when the current one empties", async () => {
      const user = userEvent.setup()
      // Page 1 had one rate, gone by the time it is shown: the list now fits on page 0.
      vi.mocked(exchangeRatesApi.getExchangeRates).mockImplementation(async (params) =>
        (params?.["page[number]"] ?? 0) === 0
          ? { data: [mockRate], meta: { page: { number: 0, size: 50, totalElements: 51, totalPages: 2 } } }
          : { data: [], meta: { page: { number: 1, size: 50, totalElements: 50, totalPages: 1 } } }
      )

      renderExchangeRates()

      await user.click(await screen.findByRole("button", { name: "Next page" }))

      await waitFor(() => {
        expect(exchangeRatesApi.getExchangeRates).toHaveBeenLastCalledWith({ "page[number]": 0, "page[size]": 50 })
      })
      expect(await screen.findByText("USD")).toBeInTheDocument()
    })

    it("hides the provider fetches from users without the admin role", async () => {
      vi.mocked(exchangeRatesApi.getExchangeRates).mockResolvedValue({ data: [] })

      renderExchangeRates()

      await waitFor(() => expect(currentUserApi.getCurrentUser).toHaveBeenCalled())
      expect(await screen.findByRole("button", { name: /new rate/i })).toBeInTheDocument()
      expect(screen.queryByRole("button", { name: /re-fetch provider rates/i })).not.toBeInTheDocument()
      expect(screen.queryByRole("button", { name: /fetch from api/i })).not.toBeInTheDocument()
    })

    it("hides the provider fetches when the user cannot be loaded", async () => {
      vi.mocked(exchangeRatesApi.getExchangeRates).mockResolvedValue({ data: [] })
      vi.mocked(currentUserApi.getCurrentUser).mockRejectedValue(new TypeError("Failed to fetch"))

      renderExchangeRates()

      await waitFor(() => expect(currentUserApi.getCurrentUser).toHaveBeenCalled())
      expect(await screen.findByRole("button", { name: /new rate/i })).toBeInTheDocument()
      expect(screen.queryByRole("button", { name: /re-fetch provider rates/i })).not.toBeInTheDocument()
      expect(screen.queryByRole("button", { name: /fetch from api/i })).not.toBeInTheDocument()
    })

    it("offers a non-admin the delete on their own manual rates only", async () => {
      vi.mocked(exchangeRatesApi.getExchangeRates).mockResolvedValue({
        data: [mockRate, makeExchangeRate({ id: "rate-2", attributes: { source: "EXTERNAL_API", rate: 5.7 } })],
      })

      renderExchangeRates()

      await waitFor(() => expect(currentUserApi.getCurrentUser).toHaveBeenCalled())
      expect(await screen.findByText("5.700000")).toBeInTheDocument()
      const providerRow = screen.getByText("5.700000").closest("tr") as HTMLElement
      const manualRow = screen.getByText("5.500000").closest("tr") as HTMLElement
      expect(within(manualRow).getByRole("button", { name: "Delete" })).toBeInTheDocument()
      expect(within(providerRow).queryByRole("button", { name: "Delete" })).not.toBeInTheDocument()
    })

    it("offers an admin the delete on provider rates too", async () => {
      signedInAs(true)
      vi.mocked(exchangeRatesApi.getExchangeRates).mockResolvedValue({
        data: [mockRate, makeExchangeRate({ id: "rate-2", attributes: { source: "EXTERNAL_API", rate: 5.7 } })],
      })

      renderExchangeRates()

      const providerRow = (await screen.findByText("5.700000")).closest("tr") as HTMLElement
      expect(await within(providerRow).findByRole("button", { name: "Delete" })).toBeInTheDocument()
    })

    it("re-fetches the stored provider rates after confirmation", async () => {
      const user = userEvent.setup()
      signedInAs(true)
      vi.mocked(exchangeRatesApi.getExchangeRates).mockResolvedValue({ data: [] })
      vi.mocked(exchangeRatesApi.refetchExchangeRates).mockResolvedValueOnce({
        data: {
          type: "exchange-rate-refetches",
          id: "run-1",
          attributes: { pairs: 2, changed: 5, unchanged: 3, unavailable: 1 },
        },
      })

      renderExchangeRates()

      await user.click(await screen.findByRole("button", { name: /re-fetch provider rates/i }))
      const dialog = screen.getByRole("dialog")
      expect(within(dialog).getByText(/Rates you entered manually are never touched/)).toBeInTheDocument()
      expect(exchangeRatesApi.refetchExchangeRates).not.toHaveBeenCalled()

      await user.click(within(dialog).getByRole("button", { name: "Re-fetch" }))

      await waitFor(() => {
        expect(toast.success).toHaveBeenCalledWith(
          "Provider rates re-fetched: 5 changed, 3 unchanged, 1 unavailable"
        )
      })
      expect(exchangeRatesApi.refetchExchangeRates).toHaveBeenCalledTimes(1)
      await waitFor(() => expect(screen.queryByRole("dialog")).not.toBeInTheDocument())
    })

    it("keeps the re-fetch dialog open and reports a failure", async () => {
      const user = userEvent.setup()
      signedInAs(true)
      vi.mocked(exchangeRatesApi.getExchangeRates).mockResolvedValue({ data: [] })
      vi.mocked(exchangeRatesApi.refetchExchangeRates).mockRejectedValueOnce(new TypeError("Failed to fetch"))

      renderExchangeRates()

      await user.click(await screen.findByRole("button", { name: /re-fetch provider rates/i }))
      await user.click(within(screen.getByRole("dialog")).getByRole("button", { name: "Re-fetch" }))

      await waitFor(() => expect(toast.error).toHaveBeenCalled())
      expect(vi.mocked(toast.error).mock.calls[0]?.[0]).toBe("Could not re-fetch the provider rates. Please try again.")
      expect(screen.getByRole("dialog")).toBeInTheDocument()
    })
  })
})
