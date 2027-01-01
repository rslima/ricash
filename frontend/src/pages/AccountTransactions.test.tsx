import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { screen, waitFor, within } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { Link, Route, Routes, useLocation } from "react-router"
import { toast } from "sonner"
import { AccountTransactions } from "./AccountTransactions"
import * as transactionsApi from "@/api/transactions"
import * as accountsApi from "@/api/accounts"
import * as ledgersApi from "@/api/ledgers"
import type { TransactionResource } from "@/api/types"
import { renderWithProviders, mockUseAuth, mockAuthenticatedUser } from "@/test/test-utils"
import { makeLedger, makeAccount } from "@/test/fixtures"

// Mock the auth context
vi.mock("@/contexts/AuthContext", () => ({
  useAuth: vi.fn(),
}))

// Fetch failures surface as a toast (useQueryErrorToast)
vi.mock("sonner", () => ({
  toast: { error: vi.fn(), success: vi.fn() },
}))

// Mock the APIs (every function each *.hooks module imports must exist)
vi.mock("@/api/transactions", () => ({
  getTransactions: vi.fn(),
  getCategoryTransactions: vi.fn(),
  getMonthlyReport: vi.fn(),
  getMonthlyExpenseBreakdown: vi.fn(),
  getMonthlyIncomeBreakdown: vi.fn(),
  getTransactionDescriptions: vi.fn(),
  getTransactionTemplates: vi.fn(),
  createTransaction: vi.fn(),
  updateTransaction: vi.fn(),
  deleteTransaction: vi.fn(),
}))

vi.mock("@/api/accounts", () => ({
  getAccounts: vi.fn(),
  getAccount: vi.fn(),
  getBalanceSummary: vi.fn(),
  createAccount: vi.fn(),
  updateAccount: vi.fn(),
  deleteAccount: vi.fn(),
}))

vi.mock("@/api/ledgers", () => ({
  getLedgers: vi.fn(),
  createLedger: vi.fn(),
  updateLedger: vi.fn(),
  deleteLedger: vi.fn(),
}))

import { useAuth } from "@/contexts/AuthContext"

const bank = makeAccount({ id: "acc-bank", attributes: { name: "Bank" } })
const checking = makeAccount({
  id: "acc-checking",
  attributes: { name: "Checking", currency: "EUR", parentAccountId: "acc-bank" },
})

// Local factory (fixtures.ts has no transaction factory).
function makeTransaction(id: string, attributes?: Partial<TransactionResource["attributes"]>): TransactionResource {
  return {
    type: "transactions",
    id,
    attributes: {
      date: "2026-01-15",
      description: "Grocery shopping",
      amount: 1250.75,
      currency: "EUR",
      entries: [
        { accountId: "acc-checking", accountName: "Checking", amount: 1250.75, currency: "EUR", type: "CREDIT" },
        { accountId: "acc-food", accountName: "Food", amount: 1250.75, currency: "EUR", type: "DEBIT" },
      ],
      createdAt: "2026-01-15T00:00:00Z",
      updatedAt: "2026-01-15T00:00:00Z",
      ...attributes,
    },
  }
}

// Serves `totalPages` pages of one transaction each, described "Page N" (1-based).
function mockPages(totalPages: number) {
  vi.mocked(transactionsApi.getTransactions).mockImplementation(async (_slug, filters) => {
    const number = filters?.["page[number]"] ?? 0
    const size = filters?.["page[size]"] ?? 20
    return {
      data: [makeTransaction(`txn-${number}`, { description: `Page ${number + 1} purchase` })],
      meta: { page: { number, size, totalElements: totalPages * size, totalPages } },
    }
  })
}

// Stands in for the Transactions page and shows what it was sent.
function TransactionsPageStub() {
  const { state } = useLocation()
  return <pre data-testid="transactions-page">{JSON.stringify(state)}</pre>
}

// The page reads the ledger and account from the path, so it needs its real
// route. The link outside the routes stands in for the address bar.
function renderAccountTransactions() {
  window.history.pushState({}, "", "/ledgers/personal-finance/accounts/acc-checking/transactions")
  return renderWithProviders(
    <>
      <Link to="/ledgers/personal-finance/accounts/acc-bank/transactions">go to Bank</Link>
      <Routes>
        <Route path="/ledgers/:ledgerSlug/accounts/:accountId/transactions" element={<AccountTransactions />} />
        <Route path="/ledgers/:ledgerSlug/accounts" element={<p>accounts page</p>} />
        <Route path="/ledgers/:ledgerSlug/transactions" element={<TransactionsPageStub />} />
      </Routes>
    </>
  )
}

describe("AccountTransactions", () => {
  afterEach(() => {
    window.history.pushState({}, "", "/")
  })

  describe("when not authenticated", () => {
    it("shows sign in required message and fetches nothing", () => {
      vi.mocked(useAuth).mockReturnValue(mockUseAuth())

      renderAccountTransactions()

      expect(screen.getByText("Sign in Required")).toBeInTheDocument()
      expect(screen.getByText("Please sign in to view your transactions")).toBeInTheDocument()
      expect(transactionsApi.getTransactions).not.toHaveBeenCalled()
    })
  })

  describe("when authenticated", () => {
    beforeEach(() => {
      vi.mocked(useAuth).mockReturnValue(
        mockUseAuth({ isAuthenticated: true, user: mockAuthenticatedUser, accessToken: "test-token" })
      )
      vi.mocked(ledgersApi.getLedgers).mockResolvedValue({ data: [makeLedger()] })
      vi.mocked(accountsApi.getAccounts).mockResolvedValue({ data: [bank, checking] })
      vi.mocked(transactionsApi.getTransactions).mockResolvedValue({ data: [] })
    })

    it("shows skeletons, not the empty state, while loading", () => {
      // A promise that never settles keeps the query in its loading state
      vi.mocked(transactionsApi.getTransactions).mockReturnValue(new Promise(() => {}))

      const { container } = renderAccountTransactions()

      expect(container.querySelectorAll(".animate-pulse").length).toBeGreaterThan(0)
      expect(screen.queryByText("No transactions yet")).not.toBeInTheDocument()
    })

    it("lists the account's transactions under its name and path", async () => {
      vi.mocked(transactionsApi.getTransactions).mockResolvedValue({
        data: [makeTransaction("txn-1")],
        meta: { page: { number: 0, size: 20, totalElements: 1, totalPages: 1 } },
      })

      renderAccountTransactions()

      const row = (await screen.findByText("Grocery shopping")).closest("tr")!
      expect(within(row).getByText("Jan 15, 2026")).toBeInTheDocument()
      expect(within(row).getByText("€1,250.75")).toBeInTheDocument()
      expect(within(row).getByText("Checking: CR")).toBeInTheDocument()
      expect(within(row).getByText("Food: DB")).toBeInTheDocument()

      expect(screen.getByRole("heading", { name: "Transactions for Checking" })).toBeInTheDocument()
      expect(screen.getByText("Personal Finance - Showing all transactions involving this account")).toBeInTheDocument()
      expect(screen.getByText("1 transaction(s) found")).toBeInTheDocument()
      // Breadcrumb: parent, then the account itself
      expect(screen.getByText("Bank")).toBeInTheDocument()
      expect(screen.getByText("Checking")).toBeInTheDocument()
      expect(transactionsApi.getTransactions).toHaveBeenCalledWith("personal-finance", {
        accountId: "acc-checking",
        "page[number]": 0,
        "page[size]": 20,
      })
    })

    it("shows the empty state with a link to the ledger's transactions", async () => {
      const user = userEvent.setup()
      renderAccountTransactions()

      expect(await screen.findByText("No transactions yet")).toBeInTheDocument()
      expect(screen.getByText("This account has no transactions")).toBeInTheDocument()

      await user.click(screen.getByRole("button", { name: "Go to Transactions" }))

      expect(screen.getByTestId("transactions-page")).toBeInTheDocument()
    })

    describe("when a request fails", () => {
      beforeEach(() => {
        // Silence the error log from the page's error handler
        vi.spyOn(console, "error").mockImplementation(() => {})
      })

      afterEach(() => {
        vi.restoreAllMocks()
      })

      it("toasts when the transactions fail to load", async () => {
        vi.mocked(transactionsApi.getTransactions).mockRejectedValue(new Error("boom"))

        const { container } = renderAccountTransactions()

        await waitFor(() => {
          expect(toast.error).toHaveBeenCalledWith("Failed to load data. Please try again.")
        })
        await waitFor(() => {
          expect(container.querySelector(".animate-pulse")).not.toBeInTheDocument()
        })
      })

      it("toasts and still lists the transactions when the accounts fail to load", async () => {
        vi.mocked(accountsApi.getAccounts).mockRejectedValue(new Error("boom"))
        vi.mocked(transactionsApi.getTransactions).mockResolvedValue({ data: [makeTransaction("txn-1")] })

        renderAccountTransactions()

        expect(await screen.findByText("Grocery shopping")).toBeInTheDocument()
        expect(toast.error).toHaveBeenCalledWith("Failed to load data. Please try again.")
        // Creating and exporting need the account itself
        expect(screen.queryByRole("button", { name: "New Transaction" })).not.toBeInTheDocument()
        expect(screen.queryByRole("button", { name: "Export" })).not.toBeInTheDocument()
      })
    })

    it("pages through the transactions", async () => {
      const user = userEvent.setup()
      mockPages(3)
      renderAccountTransactions()
      await screen.findByText("Page 1 purchase")

      await user.click(screen.getByRole("button", { name: "Next page" }))

      expect(await screen.findByText("Page 2 purchase")).toBeInTheDocument()
      expect(screen.getByText("Page 2 of 3")).toBeInTheDocument()
      expect(screen.queryByText("Page 1 purchase")).not.toBeInTheDocument()
    })

    it("starts from the first page when switching accounts", async () => {
      const user = userEvent.setup()
      mockPages(3)
      renderAccountTransactions()
      await screen.findByText("Page 1 purchase")
      await user.click(screen.getByRole("button", { name: "Next page" }))
      await screen.findByText("Page 2 purchase")

      await user.click(screen.getByRole("link", { name: "go to Bank" }))

      expect(await screen.findByText("Page 1 purchase")).toBeInTheDocument()
      expect(screen.getByRole("heading", { name: "Transactions for Bank" })).toBeInTheDocument()
      expect(transactionsApi.getTransactions).toHaveBeenLastCalledWith("personal-finance", {
        accountId: "acc-bank",
        "page[number]": 0,
        "page[size]": 20,
      })
    })

    // it.each runs the test once per row, like JUnit's @ParameterizedTest
    it.each([
      { item: "New Debit", type: "DEBIT" },
      { item: "New Credit", type: "CREDIT" },
    ])("$item opens the create form with this account prefilled", async ({ item, type }) => {
      const user = userEvent.setup()
      renderAccountTransactions()

      await user.click(await screen.findByRole("button", { name: "New Transaction" }))
      await user.click(await screen.findByRole("menuitem", { name: item }))

      const stub = await screen.findByTestId("transactions-page")
      expect(JSON.parse(stub.textContent!)).toEqual({
        createTransaction: true,
        prefilledEntry: { accountId: "acc-checking", currency: "EUR", type },
      })
    })

    it("opens the export dialog", async () => {
      const user = userEvent.setup()
      renderAccountTransactions()

      await user.click(await screen.findByRole("button", { name: "Export" }))

      expect(screen.getByRole("dialog", { name: "Export transactions" })).toBeInTheDocument()
    })

    it("goes back to the accounts page", async () => {
      const user = userEvent.setup()
      renderAccountTransactions()

      await user.click(screen.getByRole("button", { name: "Back" }))

      expect(screen.getByText("accounts page")).toBeInTheDocument()
    })
  })
})
