import { describe, it, expect, vi, beforeEach } from "vitest"
import { screen, waitFor } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { Ledgers } from "./Ledgers"
import * as ledgersApi from "@/api/ledgers"
import { renderWithProviders, mockUseAuth, mockAuthenticatedUser } from "@/test/test-utils"
import { makeLedger } from "@/test/fixtures"

// Mock the auth context
vi.mock("@/contexts/AuthContext", () => ({
  useAuth: vi.fn(),
}))

// Mock the ledgers API
vi.mock("@/api/ledgers", () => ({
  getLedgers: vi.fn(),
  createLedger: vi.fn(),
  updateLedger: vi.fn(),
  deleteLedger: vi.fn(),
}))

import { useAuth } from "@/contexts/AuthContext"

const mockLedger = makeLedger()

const renderLedgers = () => renderWithProviders(<Ledgers />)

describe("Ledgers", () => {
  describe("when not authenticated", () => {
    beforeEach(() => {
      vi.mocked(useAuth).mockReturnValue(mockUseAuth())
    })

    it("shows sign in required message", () => {
      renderLedgers()

      expect(screen.getByText("Sign in Required")).toBeInTheDocument()
      expect(screen.getByText("Please sign in to view your ledgers")).toBeInTheDocument()
    })
  })

  describe("when authenticated", () => {
    beforeEach(() => {
      vi.mocked(useAuth).mockReturnValue(
        mockUseAuth({ isAuthenticated: true, user: mockAuthenticatedUser, accessToken: "test-token" })
      )
    })

    it("shows loading state initially", () => {
      vi.mocked(ledgersApi.getLedgers).mockImplementation(() => new Promise(() => {}))

      renderLedgers()

      expect(screen.getByRole("heading", { name: "Ledgers" })).toBeInTheDocument()
    })

    it("displays ledgers after loading", async () => {
      vi.mocked(ledgersApi.getLedgers).mockResolvedValue({
        data: [mockLedger],
      })

      renderLedgers()

      await waitFor(() => {
        expect(screen.getByText("Personal Finance")).toBeInTheDocument()
      })

      expect(screen.getByText("USD")).toBeInTheDocument()
      expect(screen.getByText("My personal ledger")).toBeInTheDocument()
    })

    it("shows empty state when no ledgers", async () => {
      vi.mocked(ledgersApi.getLedgers).mockResolvedValue({
        data: [],
      })

      renderLedgers()

      await waitFor(() => {
        expect(screen.getByText("No ledgers yet")).toBeInTheDocument()
      })

      expect(screen.getByText("Create your first ledger to start tracking your finances")).toBeInTheDocument()
    })

    it("opens create dialog when clicking New Ledger button", async () => {
      const user = userEvent.setup()
      vi.mocked(ledgersApi.getLedgers).mockResolvedValue({
        data: [],
      })

      renderLedgers()

      await waitFor(() => {
        expect(screen.getByText("No ledgers yet")).toBeInTheDocument()
      })

      const newLedgerButton = screen.getByRole("button", { name: /new ledger/i })
      await user.click(newLedgerButton)

      expect(screen.getByRole("heading", { name: "Create Ledger" })).toBeInTheDocument()
      expect(screen.getByLabelText("Name")).toBeInTheDocument()
      expect(screen.getByLabelText("Currency")).toBeInTheDocument()
    })

    it("creates a ledger when form is submitted", async () => {
      const user = userEvent.setup()
      vi.mocked(ledgersApi.getLedgers).mockResolvedValue({
        data: [],
      })
      vi.mocked(ledgersApi.createLedger).mockResolvedValueOnce({
        data: mockLedger,
      })

      renderLedgers()

      await waitFor(() => {
        expect(screen.getByText("No ledgers yet")).toBeInTheDocument()
      })

      // Open dialog
      await user.click(screen.getByRole("button", { name: /new ledger/i }))

      // Fill form
      await user.type(screen.getByLabelText("Name"), "Personal Finance")
      await user.clear(screen.getByLabelText("Currency"))
      await user.type(screen.getByLabelText("Currency"), "USD")

      // Submit
      await user.click(screen.getByRole("button", { name: /create ledger/i }))

      await waitFor(() => {
        expect(ledgersApi.createLedger).toHaveBeenCalledWith({
          name: "Personal Finance",
          description: undefined,
          currency: "USD",
        })
      })
    })

    it("creates a ledger that starts with another ledger's accounts, envelopes and instruments", async () => {
      const user = userEvent.setup()
      vi.mocked(ledgersApi.getLedgers).mockResolvedValue({ data: [mockLedger] })
      vi.mocked(ledgersApi.createLedger).mockResolvedValueOnce({ data: mockLedger })

      renderLedgers()

      await waitFor(() => {
        expect(screen.getByText("Personal Finance")).toBeInTheDocument()
      })
      await user.click(screen.getByRole("button", { name: /new ledger/i }))
      await user.type(screen.getByLabelText("Name"), "Next Year")
      await user.click(screen.getByRole("combobox", { name: /copy from ledger/i }))
      await user.click(screen.getByRole("option", { name: "Personal Finance" }))

      expect(screen.getByText(/Transactions, balances and budget allocations are not copied/)).toBeInTheDocument()
      await user.click(screen.getByRole("button", { name: /create ledger/i }))

      await waitFor(() => {
        expect(ledgersApi.createLedger).toHaveBeenCalledWith({
          name: "Next Year",
          description: undefined,
          currency: "BRL",
          copyAccountsFrom: "personal-finance",
          copyEnvelopesFrom: "personal-finance",
          copyInstrumentsFrom: "personal-finance",
        })
      })
    })

    it("copies only the parts left ticked", async () => {
      const user = userEvent.setup()
      vi.mocked(ledgersApi.getLedgers).mockResolvedValue({ data: [mockLedger] })
      vi.mocked(ledgersApi.createLedger).mockResolvedValueOnce({ data: mockLedger })

      renderLedgers()

      await waitFor(() => {
        expect(screen.getByText("Personal Finance")).toBeInTheDocument()
      })
      await user.click(screen.getByRole("button", { name: /new ledger/i }))
      await user.type(screen.getByLabelText("Name"), "Next Year")
      await user.click(screen.getByRole("combobox", { name: /copy from ledger/i }))
      await user.click(screen.getByRole("option", { name: "Personal Finance" }))
      await user.click(screen.getByRole("checkbox", { name: "Envelopes" }))
      await user.click(screen.getByRole("checkbox", { name: "Instruments" }))
      await user.click(screen.getByRole("button", { name: /create ledger/i }))

      await waitFor(() => {
        expect(ledgersApi.createLedger).toHaveBeenCalledWith(
          expect.objectContaining({
            copyAccountsFrom: "personal-finance",
            copyEnvelopesFrom: undefined,
            copyInstrumentsFrom: undefined,
          })
        )
      })
    })

    it("offers no copy when there is no other ledger", async () => {
      const user = userEvent.setup()
      vi.mocked(ledgersApi.getLedgers).mockResolvedValue({ data: [] })

      renderLedgers()

      await waitFor(() => {
        expect(screen.getByText("No ledgers yet")).toBeInTheDocument()
      })
      await user.click(screen.getByRole("button", { name: /new ledger/i }))

      expect(screen.queryByRole("combobox", { name: /copy from ledger/i })).not.toBeInTheDocument()
    })

    it("displays multiple ledgers", async () => {
      const ledger2 = makeLedger({
        id: "ledger-2",
        attributes: {
          slug: "business",
          name: "Business",
          description: "Business expenses",
          currency: "EUR",
          createdAt: "2024-02-01T00:00:00Z",
          updatedAt: "2024-02-01T00:00:00Z",
        },
      })

      vi.mocked(ledgersApi.getLedgers).mockResolvedValue({
        data: [mockLedger, ledger2],
      })

      renderLedgers()

      await waitFor(() => {
        expect(screen.getByText("Personal Finance")).toBeInTheDocument()
        expect(screen.getByText("Business")).toBeInTheDocument()
      })

      expect(screen.getByText("USD")).toBeInTheDocument()
      expect(screen.getByText("EUR")).toBeInTheDocument()
    })

    async function openDeleteDialog() {
      const user = userEvent.setup()
      vi.mocked(ledgersApi.getLedgers).mockResolvedValue({ data: [mockLedger] })
      renderLedgers()
      await waitFor(() => {
        expect(screen.getByText("Personal Finance")).toBeInTheDocument()
      })
      await user.click(screen.getByRole("button", { name: "Actions" }))
      await user.click(await screen.findByRole("menuitem", { name: /delete/i }))
      return user
    }

    it("deletes a ledger once its name is typed", async () => {
      vi.mocked(ledgersApi.deleteLedger).mockResolvedValueOnce(undefined)
      const user = await openDeleteDialog()

      expect(screen.getByText(/permanently deletes Personal Finance/)).toBeInTheDocument()
      const deleteButton = screen.getByRole("button", { name: "Delete" })
      expect(deleteButton).toBeDisabled()

      await user.type(screen.getByLabelText("Type Personal Finance to confirm"), "Personal Finance")
      await user.click(deleteButton)

      await waitFor(() => {
        expect(ledgersApi.deleteLedger).toHaveBeenCalledWith("personal-finance")
      })
    })

    it("deletes nothing when cancelled", async () => {
      const user = await openDeleteDialog()

      await user.click(screen.getByRole("button", { name: "Cancel" }))

      await waitFor(() => {
        expect(screen.queryByLabelText("Type Personal Finance to confirm")).not.toBeInTheDocument()
      })
      expect(ledgersApi.deleteLedger).not.toHaveBeenCalled()
    })
  })
})
