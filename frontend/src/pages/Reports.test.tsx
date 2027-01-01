import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { screen, waitFor, within } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { Route, Routes } from "react-router"
import { toast } from "sonner"
import { Reports } from "./Reports"
import { CategoryTransactions } from "./CategoryTransactions"
import * as ledgersApi from "@/api/ledgers"
import * as accountsApi from "@/api/accounts"
import * as transactionsApi from "@/api/transactions"
import type { AccountResource } from "@/api/types"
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

import { useAuth } from "@/contexts/AuthContext"

const salary = makeAccount({ id: "acc-salary", attributes: { name: "Salary", type: "INCOME" } })
const food = makeAccount({ id: "acc-food", attributes: { name: "Food & Drinks", type: "EXPENSE" } })
const restaurants = makeAccount({
  id: "acc-restaurants",
  attributes: { name: "Restaurants", type: "EXPENSE", parentAccountId: "acc-food" },
})
const rent = makeAccount({ id: "acc-rent", attributes: { name: "Rent", type: "EXPENSE" } })

interface MonthData {
  income?: Record<string, number>
  expenses?: Record<string, number>
}

// Breakdowns per ledger slug and "year-month"; any other combination is a
// month without activity.
function mockBreakdowns(byLedgerAndMonth: Record<string, Record<string, MonthData>>) {
  const find = (slug: string, year: number, month: number) => byLedgerAndMonth[slug]?.[`${year}-${month}`]
  vi.mocked(transactionsApi.getMonthlyIncomeBreakdown).mockImplementation(async (slug, year, month) => ({
    id: `${year}-${month}`,
    year,
    month,
    incomeByAccountId: find(slug, year, month)?.income ?? {},
  }))
  vi.mocked(transactionsApi.getMonthlyExpenseBreakdown).mockImplementation(async (slug, year, month) => ({
    id: `${year}-${month}`,
    year,
    month,
    expensesByAccountId: find(slug, year, month)?.expenses ?? {},
  }))
}

function mockAccounts(bySlug: Record<string, AccountResource[]>) {
  vi.mocked(accountsApi.getAccounts).mockImplementation(async (slug) => ({ data: bySlug[slug] ?? [] }))
}

// The drill-down navigates, so both pages are mounted under the app's routes.
function renderReports() {
  window.history.pushState({}, "", "/reports")
  return renderWithProviders(
    <Routes>
      <Route path="/reports" element={<Reports />} />
      <Route path="/ledgers/:ledgerSlug/reports/categories/:accountId" element={<CategoryTransactions />} />
    </Routes>
  )
}

// The cards have no role or label of their own: find one by its title, then
// climb to the element holding both the title and the content.
const summaryCard = (title: string) => screen.getByText(title).parentElement!.parentElement!
const monthTrigger = () => screen.getAllByRole("combobox")[0]!
const yearTrigger = () => screen.getAllByRole("combobox")[1]!

const NO_DATA = "No income or expense activity for the selected month"

describe("Reports", () => {
  beforeEach(() => {
    // Only Date is faked: timers stay real, so waitFor and userEvent still work.
    // 22:30 on July 31 in Sao Paulo (the suite's zone) is already August in UTC.
    vi.useFakeTimers({ toFake: ["Date"] })
    vi.setSystemTime(new Date(2026, 6, 31, 22, 30))
  })

  afterEach(() => {
    vi.useRealTimers()
    window.history.pushState({}, "", "/")
  })

  describe("when not authenticated", () => {
    it("asks to sign in and fetches nothing", () => {
      vi.mocked(useAuth).mockReturnValue(mockUseAuth())

      renderReports()

      expect(screen.getByText("Reports")).toBeInTheDocument()
      expect(screen.queryByText("Total Income")).not.toBeInTheDocument()
      expect(ledgersApi.getLedgers).not.toHaveBeenCalled()
    })
  })

  describe("when authenticated", () => {
    beforeEach(() => {
      vi.mocked(useAuth).mockReturnValue(
        mockUseAuth({ isAuthenticated: true, user: mockAuthenticatedUser, accessToken: "test-token" })
      )
      vi.mocked(ledgersApi.getLedgers).mockResolvedValue({ data: [makeLedger()] })
      mockAccounts({ "personal-finance": [salary, food, restaurants, rent] })
      mockBreakdowns({
        "personal-finance": {
          "2026-7": {
            income: { "acc-salary": 5000 },
            expenses: { "acc-food": 500, "acc-restaurants": 200, "acc-rent": 1500 },
          },
          "2026-3": { income: { "acc-salary": 4000 }, expenses: { "acc-rent": 1400 } },
          "2025-7": { expenses: { "acc-food": 90 } },
        },
      })
    })

    it("shows skeletons, not the empty state, while loading", () => {
      // A promise that never settles keeps the query in its loading state
      vi.mocked(ledgersApi.getLedgers).mockReturnValue(new Promise(() => {}))

      const { container } = renderReports()

      expect(container.querySelectorAll(".animate-pulse").length).toBeGreaterThan(0)
      expect(screen.queryByText(NO_DATA)).not.toBeInTheDocument()
      expect(screen.queryByText("—")).not.toBeInTheDocument()
    })

    it("keeps the skeletons until the breakdowns arrive too", async () => {
      vi.mocked(transactionsApi.getMonthlyExpenseBreakdown).mockReturnValue(new Promise(() => {}))

      const { container } = renderReports()

      await waitFor(() => {
        expect(transactionsApi.getMonthlyExpenseBreakdown).toHaveBeenCalled()
      })
      expect(container.querySelectorAll(".animate-pulse").length).toBeGreaterThan(0)
      expect(screen.queryByText("Salary")).not.toBeInTheDocument()
    })

    it("opens on the current local month with its totals", async () => {
      renderReports()

      await screen.findByText("Salary")

      expect(monthTrigger()).toHaveTextContent("July")
      expect(yearTrigger()).toHaveTextContent("2026")
      expect(transactionsApi.getMonthlyIncomeBreakdown).toHaveBeenCalledWith("personal-finance", 2026, 7)
      expect(transactionsApi.getMonthlyExpenseBreakdown).toHaveBeenCalledWith("personal-finance", 2026, 7)

      expect(within(summaryCard("Total Income")).getByText("$5,000.00")).toBeInTheDocument()
      expect(within(summaryCard("Total Income")).getByText("July 2026")).toBeInTheDocument()
      expect(within(summaryCard("Total Expenses")).getByText("$2,000.00")).toBeInTheDocument()
      expect(within(summaryCard("Net Result")).getByText("$3,000.00")).toBeInTheDocument()
    })

    it("lists top-level categories, largest first, with their share", async () => {
      renderReports()

      await screen.findByText("Salary")

      const expenseTable = within(summaryCard("Expenses by Category")).getByRole("table")
      const rows = within(expenseTable)
        .getAllByRole("row")
        .map((row) => within(row).queryAllByRole("cell").map((cell) => cell.textContent))
      // Restaurants is left out: its parent's amount already includes it.
      expect(rows).toEqual([
        [], // the header row has column headers, not cells
        ["Rent", "$1,500.00", "75%"],
        ["Food & Drinks", "$500.00", "25%"],
        ["Total", "$2,000.00", ""],
      ])
    })

    it("adds up the ledgers and keeps currencies apart", async () => {
      const bonus = makeAccount({ id: "acc-bonus", attributes: { name: "Bonus", type: "INCOME" } })
      const market = makeAccount({
        id: "acc-market",
        attributes: { name: "Market", type: "EXPENSE", currency: "EUR" },
      })
      vi.mocked(ledgersApi.getLedgers).mockResolvedValue({
        data: [makeLedger(), makeLedger({ id: "ledger-2", attributes: { slug: "household", name: "Household" } })],
      })
      mockAccounts({ "personal-finance": [salary], household: [bonus, market] })
      mockBreakdowns({
        "personal-finance": { "2026-7": { income: { "acc-salary": 5000 } } },
        household: { "2026-7": { income: { "acc-bonus": 250 }, expenses: { "acc-market": 80 } } },
      })

      renderReports()

      await screen.findByText("Salary")

      expect(screen.getByRole("heading", { name: "USD" })).toBeInTheDocument()
      expect(screen.getByRole("heading", { name: "EUR" })).toBeInTheDocument()
      expect(within(summaryCard("Total Income")).getByText("$5,250.00")).toBeInTheDocument()
      expect(within(summaryCard("Total Expenses")).getByText("€80.00")).toBeInTheDocument()
      expect(within(summaryCard("Net Result")).getByText("$5,250.00")).toBeInTheDocument()
      expect(within(summaryCard("Net Result")).getByText("-€80.00")).toBeInTheDocument()
    })

    it("shows the empty state for a month without activity", async () => {
      mockBreakdowns({})

      renderReports()

      expect(await screen.findByText(NO_DATA)).toBeInTheDocument()
      // Income, expenses and net result
      expect(screen.getAllByText("—")).toHaveLength(3)
      expect(screen.queryByRole("table")).not.toBeInTheDocument()
    })

    it("says which side is empty when only the other has activity", async () => {
      mockBreakdowns({ "personal-finance": { "2026-7": { income: { "acc-salary": 5000 } } } })

      renderReports()

      expect(await screen.findByText("No expenses recorded for this month")).toBeInTheDocument()
      expect(screen.queryByText("No income recorded for this month")).not.toBeInTheDocument()
    })

    describe("when a request fails", () => {
      beforeEach(() => {
        // Silence the error log from the page's error handler
        vi.spyOn(console, "error").mockImplementation(() => {})
      })

      afterEach(() => {
        vi.restoreAllMocks()
      })

      it("toasts when the ledgers fail to load", async () => {
        vi.mocked(ledgersApi.getLedgers).mockRejectedValue(new Error("boom"))

        const { container } = renderReports()

        await waitFor(() => {
          expect(toast.error).toHaveBeenCalledWith("Failed to load data. Please try again.")
        })
        expect(container.querySelector(".animate-pulse")).not.toBeInTheDocument()
      })

      it("toasts and still shows the income when the expenses fail to load", async () => {
        vi.mocked(transactionsApi.getMonthlyExpenseBreakdown).mockRejectedValue(new Error("boom"))

        renderReports()

        expect(await screen.findByText("Salary")).toBeInTheDocument()
        expect(toast.error).toHaveBeenCalledWith("Failed to load data. Please try again.")
      })
    })

    it("loads the picked month", async () => {
      const user = userEvent.setup()
      renderReports()
      await screen.findByText("Salary")

      await user.click(monthTrigger())
      await user.click(screen.getByRole("option", { name: "March" }))

      await waitFor(() => {
        expect(within(summaryCard("Total Income")).getByText("$4,000.00")).toBeInTheDocument()
      })
      expect(within(summaryCard("Total Income")).getByText("March 2026")).toBeInTheDocument()
      expect(within(summaryCard("Total Expenses")).getByText("$1,400.00")).toBeInTheDocument()
      // July's other category is gone
      expect(screen.queryByText("Food & Drinks")).not.toBeInTheDocument()
      expect(transactionsApi.getMonthlyIncomeBreakdown).toHaveBeenLastCalledWith("personal-finance", 2026, 3)
      expect(transactionsApi.getMonthlyExpenseBreakdown).toHaveBeenLastCalledWith("personal-finance", 2026, 3)
    })

    it("loads the picked year", async () => {
      const user = userEvent.setup()
      renderReports()
      await screen.findByText("Salary")

      await user.click(yearTrigger())
      await user.click(screen.getByRole("option", { name: "2025" }))

      await waitFor(() => {
        expect(within(summaryCard("Total Expenses")).getByText("$90.00")).toBeInTheDocument()
      })
      expect(within(summaryCard("Total Expenses")).getByText("July 2025")).toBeInTheDocument()
    })

    it("drills down into a category for the picked month", async () => {
      const user = userEvent.setup()
      vi.mocked(transactionsApi.getCategoryTransactions).mockResolvedValue({
        data: [
          {
            type: "category-transactions",
            id: "txn-1",
            attributes: { date: "2025-07-10", description: "Pizza night", amount: 90, currency: "USD" },
          },
        ],
      })
      renderReports()
      await screen.findByText("Salary")
      await user.click(yearTrigger())
      await user.click(screen.getByRole("option", { name: "2025" }))

      await user.click(await screen.findByText("Food & Drinks"))

      expect(await screen.findByText("Pizza night")).toBeInTheDocument()
      // The "&" in the name survives the trip through the query string
      expect(screen.getByRole("heading", { name: "Food & Drinks" })).toBeInTheDocument()
      expect(screen.getByText("July 2025")).toBeInTheDocument()
      expect(transactionsApi.getCategoryTransactions).toHaveBeenCalledWith("personal-finance", "acc-food", 2025, 7)
    })

    it("drills down into the ledger the category belongs to", async () => {
      const user = userEvent.setup()
      const bonus = makeAccount({ id: "acc-bonus", attributes: { name: "Bonus", type: "INCOME" } })
      vi.mocked(ledgersApi.getLedgers).mockResolvedValue({
        data: [makeLedger(), makeLedger({ id: "ledger-2", attributes: { slug: "household", name: "Household" } })],
      })
      mockAccounts({ "personal-finance": [salary], household: [bonus] })
      mockBreakdowns({ household: { "2026-7": { income: { "acc-bonus": 250 } } } })
      vi.mocked(transactionsApi.getCategoryTransactions).mockResolvedValue({ data: [] })
      renderReports()

      await user.click(await screen.findByText("Bonus"))

      await waitFor(() => {
        expect(transactionsApi.getCategoryTransactions).toHaveBeenCalledWith("household", "acc-bonus", 2026, 7)
      })
    })
  })
})
