import { describe, it, expect, vi, beforeEach } from "vitest"
import { screen, waitFor } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { Accounts } from "./Accounts"
import * as accountsApi from "@/api/accounts"
import * as ledgersApi from "@/api/ledgers"
import type { AccountResource, LedgerResource } from "@/api/types"
import { renderWithProviders, mockUseAuth, mockAuthenticatedUser } from "@/test/test-utils"
import { makeLedger, makeAccount } from "@/test/fixtures"

// Mock the auth context
vi.mock("@/contexts/AuthContext", () => ({
  useAuth: vi.fn(),
}))

// Mock the APIs
vi.mock("@/api/accounts", () => ({
  getAccounts: vi.fn(),
  copyAccounts: vi.fn(),
  createAccount: vi.fn(),
  updateAccount: vi.fn(),
  deleteAccount: vi.fn(),
}))

vi.mock("@/api/ledgers", () => ({
  getLedgers: vi.fn(),
}))

vi.mock("@/api/envelopes", () => ({
  getEnvelopes: vi.fn().mockResolvedValue({ data: [] }),
  getEnvelopeMappings: vi.fn().mockResolvedValue([]),
  setEnvelopeAccounts: vi.fn(),
  getEnvelopeAccounts: vi.fn().mockResolvedValue([]),
}))

import { useAuth } from "@/contexts/AuthContext"

const mockLedger = makeLedger()

// Non-round balance kept explicit: the display test asserts its pt-BR formatting.
const mockAccount = makeAccount({ attributes: { balance: 1000.5 } })

const renderAccounts = () => renderWithProviders(<Accounts />)

describe("Accounts", () => {
  describe("when not authenticated", () => {
    beforeEach(() => {
      vi.mocked(useAuth).mockReturnValue(mockUseAuth())
    })

    it("shows sign in required message", () => {
      renderAccounts()

      expect(screen.getByText("Sign in Required")).toBeInTheDocument()
      expect(screen.getByText("Please sign in to view your accounts")).toBeInTheDocument()
    })
  })

  describe("when authenticated", () => {
    beforeEach(() => {
      vi.mocked(useAuth).mockReturnValue(
        mockUseAuth({ isAuthenticated: true, user: mockAuthenticatedUser, accessToken: "test-token" })
      )
    })

    it("shows page title", async () => {
      vi.mocked(ledgersApi.getLedgers).mockResolvedValue({ data: [] })

      renderAccounts()

      expect(screen.getByRole("heading", { name: "Accounts" })).toBeInTheDocument()
      expect(screen.getAllByText("Manage accounts within your ledgers").length).toBeGreaterThanOrEqual(1)

      await waitFor(() => {
        expect(screen.getAllByText("No ledger selected").length).toBeGreaterThanOrEqual(1)
      })
    })

    it("shows no ledger selected when there are no ledgers", async () => {
      vi.mocked(ledgersApi.getLedgers).mockResolvedValue({ data: [] })

      renderAccounts()

      await waitFor(() => {
        expect(screen.getAllByText("No ledger selected").length).toBeGreaterThanOrEqual(1)
      })
    })

    it("loads and displays ledgers as buttons", async () => {
      vi.mocked(ledgersApi.getLedgers).mockResolvedValue({
        data: [mockLedger],
      })
      vi.mocked(accountsApi.getAccounts).mockResolvedValue({
        data: [],
      })

      renderAccounts()

      await waitFor(() => {
        expect(screen.getByRole("button", { name: "Personal Finance" })).toBeInTheDocument()
      })
    })

    it("displays accounts after selecting a ledger", async () => {
      vi.mocked(ledgersApi.getLedgers).mockResolvedValue({
        data: [mockLedger],
      })
      vi.mocked(accountsApi.getAccounts).mockResolvedValue({
        data: [mockAccount],
      })

      renderAccounts()

      await waitFor(() => {
        expect(screen.getByText("Checking Account")).toBeInTheDocument()
      })

      // Accounts are now grouped by type, so we see the group header
      expect(screen.getByText("Assets")).toBeInTheDocument()
      // en locale (pinned in test setup) formats USD as $1,000.50
      expect(screen.getByText(/\$\s*1,000\.50/)).toBeInTheDocument()
    })

    it("shows empty state when no accounts in ledger", async () => {
      vi.mocked(ledgersApi.getLedgers).mockResolvedValue({
        data: [mockLedger],
      })
      vi.mocked(accountsApi.getAccounts).mockResolvedValue({
        data: [],
      })

      renderAccounts()

      await waitFor(() => {
        expect(screen.getByText("No accounts yet")).toBeInTheDocument()
      })

      expect(screen.getByText("Create your first account to start tracking")).toBeInTheDocument()
    })

    it("offers copying accounts only when there is another ledger to copy from", async () => {
      vi.mocked(ledgersApi.getLedgers).mockResolvedValue({ data: [mockLedger] })
      vi.mocked(accountsApi.getAccounts).mockResolvedValue({ data: [] })

      renderAccounts()

      await waitFor(() => {
        expect(screen.getByText("No accounts yet")).toBeInTheDocument()
      })
      expect(screen.queryByRole("button", { name: /copy from/i })).not.toBeInTheDocument()
    })

    it("opens the copy dialog for the selected ledger from the empty state", async () => {
      const user = userEvent.setup()
      const other = makeLedger({ id: "ledger-2", attributes: { slug: "business", name: "Business" } })
      vi.mocked(ledgersApi.getLedgers).mockResolvedValue({ data: [mockLedger, other] })
      vi.mocked(accountsApi.getAccounts).mockResolvedValue({ data: [] })

      renderAccounts()

      await waitFor(() => {
        expect(screen.getByText("No accounts yet")).toBeInTheDocument()
      })
      // One in the page header, one in the empty state.
      const copyButtons = screen.getAllByRole("button", { name: /copy from/i })
      expect(copyButtons).toHaveLength(2)
      await user.click(copyButtons[1]!)

      expect(screen.getByRole("heading", { name: "Copy Accounts from Another Ledger" })).toBeInTheDocument()
      expect(screen.getByText(/to Personal Finance\./)).toBeInTheDocument()
    })

    it("opens create dialog when clicking New Account button", async () => {
      const user = userEvent.setup()
      vi.mocked(ledgersApi.getLedgers).mockResolvedValue({
        data: [mockLedger],
      })
      vi.mocked(accountsApi.getAccounts).mockResolvedValue({
        data: [],
      })

      renderAccounts()

      await waitFor(() => {
        expect(screen.getByText("No accounts yet")).toBeInTheDocument()
      })

      const newAccountButton = screen.getByRole("button", { name: /new account/i })
      await user.click(newAccountButton)

      expect(screen.getByRole("heading", { name: "Create Account" })).toBeInTheDocument()
      expect(screen.getByLabelText("Name")).toBeInTheDocument()
      expect(screen.getByLabelText("Currency")).toBeInTheDocument()
    })

    it("creates an account when form is submitted", async () => {
      const user = userEvent.setup()
      vi.mocked(ledgersApi.getLedgers).mockResolvedValue({
        data: [mockLedger],
      })
      vi.mocked(accountsApi.getAccounts).mockResolvedValue({
        data: [],
      })
      vi.mocked(accountsApi.createAccount).mockResolvedValueOnce({
        data: mockAccount,
      })

      renderAccounts()

      await waitFor(() => {
        expect(screen.getByText("No accounts yet")).toBeInTheDocument()
      })

      // Open dialog
      await user.click(screen.getByRole("button", { name: /new account/i }))

      // Fill form
      await user.type(screen.getByLabelText("Name"), "Checking Account")
      await user.clear(screen.getByLabelText("Currency"))
      // Typed in lowercase: the API accepts only uppercase codes (@CurrencyCode).
      await user.type(screen.getByLabelText("Currency"), "usd")

      // Submit
      await user.click(screen.getByRole("button", { name: /create account/i }))

      await waitFor(() => {
        expect(accountsApi.createAccount).toHaveBeenCalledWith("personal-finance", {
          name: "Checking Account",
          description: undefined,
          currency: "USD",
          type: "ASSET",
        })
      })
    })

    it("displays accounts of different types with correct badges", async () => {
      const accounts: AccountResource[] = [
        { ...mockAccount, id: "1", attributes: { ...mockAccount.attributes, name: "Cash", type: "ASSET" } },
        { ...mockAccount, id: "2", attributes: { ...mockAccount.attributes, name: "Credit Card", type: "LIABILITY" } },
        { ...mockAccount, id: "3", attributes: { ...mockAccount.attributes, name: "Salary", type: "INCOME" } },
        { ...mockAccount, id: "4", attributes: { ...mockAccount.attributes, name: "Groceries", type: "EXPENSE" } },
      ]

      vi.mocked(ledgersApi.getLedgers).mockResolvedValue({
        data: [mockLedger],
      })
      vi.mocked(accountsApi.getAccounts).mockResolvedValue({
        data: accounts,
      })

      renderAccounts()

      await waitFor(() => {
        expect(screen.getByText("Cash")).toBeInTheDocument()
        expect(screen.getByText("Credit Card")).toBeInTheDocument()
        expect(screen.getByText("Salary")).toBeInTheDocument()
        expect(screen.getByText("Groceries")).toBeInTheDocument()
      })

      // Accounts are now grouped by type with group headers
      expect(screen.getByText("Assets")).toBeInTheDocument()
      expect(screen.getByText("Liabilities")).toBeInTheDocument()
      expect(screen.getByText("Income")).toBeInTheDocument()
      expect(screen.getByText("Expenses")).toBeInTheDocument()
    })

    it("switches between ledgers", async () => {
      const user = userEvent.setup()
      const ledger2: LedgerResource = makeLedger({
        id: "ledger-2",
        attributes: { slug: "business", name: "Business", description: null, currency: "EUR" },
      })

      const account2: AccountResource = {
        ...mockAccount,
        id: "account-2",
        attributes: {
          ...mockAccount.attributes,
          name: "Business Account",
          currency: "EUR",
        },
      }

      vi.mocked(ledgersApi.getLedgers).mockResolvedValue({
        data: [mockLedger, ledger2],
      })
      vi.mocked(accountsApi.getAccounts)
        .mockResolvedValueOnce({ data: [mockAccount] })
        .mockResolvedValue({ data: [account2] })

      renderAccounts()

      // First ledger's account should be displayed
      await waitFor(() => {
        expect(screen.getByText("Checking Account")).toBeInTheDocument()
      })

      // Click on second ledger
      await user.click(screen.getByRole("button", { name: "Business" }))

      // Second ledger's account should be displayed
      await waitFor(() => {
        expect(screen.getByText("Business Account")).toBeInTheDocument()
      })

      expect(accountsApi.getAccounts).toHaveBeenCalledWith("business", { "page[size]": 200 })
    })

    it("disables New Account button when no ledger is selected", async () => {
      vi.mocked(ledgersApi.getLedgers).mockResolvedValue({ data: [] })

      renderAccounts()

      await waitFor(() => {
        const newAccountButton = screen.getByRole("button", { name: /new account/i })
        expect(newAccountButton).toBeDisabled()
      })
    })
  })

  describe("account status", () => {
    beforeEach(() => {
      vi.mocked(useAuth).mockReturnValue(
        mockUseAuth({ isAuthenticated: true, user: mockAuthenticatedUser, accessToken: "test-token" })
      )
      vi.mocked(ledgersApi.getLedgers).mockResolvedValue({ data: [mockLedger] })
    })

    it("marks an inactive account, and the sub-accounts under it, as inactive", async () => {
      const user = userEvent.setup()
      vi.mocked(accountsApi.getAccounts).mockResolvedValue({
        data: [
          makeAccount({ id: "cards", attributes: { name: "Cards", status: "INACTIVE" } }),
          makeAccount({ id: "old-card", attributes: { name: "Old Card", parentAccountId: "cards" } }),
          makeAccount({ id: "checking", attributes: { name: "Checking" } }),
        ],
      })

      renderAccounts()
      await user.click(await screen.findByRole("button", { name: /expand/i }))

      expect(await screen.findByText("Old Card")).toBeInTheDocument()
      expect(screen.getAllByText("Inactive")).toHaveLength(2)
    })

    it("deactivates an account from the edit dialog, warning that its balance is not zero", async () => {
      const user = userEvent.setup()
      vi.mocked(accountsApi.getAccounts).mockResolvedValue({ data: [mockAccount] })
      vi.mocked(accountsApi.updateAccount).mockResolvedValueOnce({ data: mockAccount })

      renderAccounts()
      await user.click(await screen.findByRole("button", { name: "Actions" }))
      await user.click(await screen.findByRole("menuitem", { name: /edit/i }))

      expect(screen.queryByRole("alert")).not.toBeInTheDocument()
      await user.click(screen.getByLabelText("Status"))
      await user.click(screen.getByRole("option", { name: "Inactive" }))
      expect(screen.getByRole("alert")).toHaveTextContent("not zero")

      await user.click(screen.getByRole("button", { name: "Save" }))

      await waitFor(() => {
        expect(accountsApi.updateAccount).toHaveBeenCalledWith(
          "personal-finance",
          mockAccount.id,
          expect.objectContaining({ status: "INACTIVE" })
        )
      })
    })
  })
})
