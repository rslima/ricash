import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { screen, waitFor, within } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { Link, Route, Routes } from "react-router"
import { toast } from "sonner"
import { CategoryTransactions } from "./CategoryTransactions"
import * as transactionsApi from "@/api/transactions"
import { ApiError } from "@/api/client"
import type { CategoryTransactionResource } from "@/api/types"
import { renderWithProviders, mockUseAuth, mockAuthenticatedUser } from "@/test/test-utils"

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

import { useAuth } from "@/contexts/AuthContext"

const CATEGORY_PATH = "/ledgers/personal-finance/reports/categories/acc-food"
const JULY = `${CATEGORY_PATH}?year=2026&month=7&name=Food&currency=USD`
const AUGUST = `${CATEGORY_PATH}?year=2026&month=8&name=Food&currency=USD`

function makeCategoryTransaction(
  id: string,
  attributes: Partial<CategoryTransactionResource["attributes"]>
): CategoryTransactionResource {
  return {
    type: "category-transactions",
    id,
    attributes: { date: "2026-07-10", description: "Groceries", amount: 100, currency: "USD", ...attributes },
  }
}

// The page reads the ledger and account from the path and the period from the
// query string, so it needs its real route. The link outside the routes stands
// in for the address bar.
function renderCategoryTransactions(url = JULY) {
  window.history.pushState({}, "", url)
  return renderWithProviders(
    <>
      <Link to={AUGUST}>go to August</Link>
      <Routes>
        <Route path="/ledgers/:ledgerSlug/reports/categories/:accountId" element={<CategoryTransactions />} />
        <Route path="/reports" element={<p>reports page</p>} />
      </Routes>
    </>
  )
}

const EMPTY = "No transactions in this category for this month"

describe("CategoryTransactions", () => {
  afterEach(() => {
    window.history.pushState({}, "", "/")
  })

  describe("when not authenticated", () => {
    it("shows sign in required message and fetches nothing", () => {
      vi.mocked(useAuth).mockReturnValue(mockUseAuth())

      renderCategoryTransactions()

      expect(screen.getByText("Sign in Required")).toBeInTheDocument()
      expect(screen.getByText("Please sign in to view your reports")).toBeInTheDocument()
      expect(transactionsApi.getCategoryTransactions).not.toHaveBeenCalled()
    })
  })

  describe("when authenticated", () => {
    beforeEach(() => {
      vi.mocked(useAuth).mockReturnValue(
        mockUseAuth({ isAuthenticated: true, user: mockAuthenticatedUser, accessToken: "test-token" })
      )
      vi.mocked(transactionsApi.getCategoryTransactions).mockResolvedValue({ data: [] })
    })

    it("shows skeletons, not the empty state, while loading", () => {
      // A promise that never settles keeps the query in its loading state
      vi.mocked(transactionsApi.getCategoryTransactions).mockReturnValue(new Promise(() => {}))

      const { container } = renderCategoryTransactions()

      expect(screen.getByRole("heading", { name: "Food" })).toBeInTheDocument()
      expect(container.querySelectorAll(".animate-pulse").length).toBeGreaterThan(0)
      expect(screen.queryByText(EMPTY)).not.toBeInTheDocument()
    })

    it("lists the category's transactions and their net total", async () => {
      vi.mocked(transactionsApi.getCategoryTransactions).mockResolvedValue({
        data: [
          makeCategoryTransaction("txn-2", { date: "2026-07-20", description: "Supermarket", amount: 120.5 }),
          // A refund lowers the category
          makeCategoryTransaction("txn-1", { date: "2026-07-03", description: "Returned bottles", amount: -20.25 }),
        ],
      })

      renderCategoryTransactions()

      expect(await screen.findByText("Supermarket")).toBeInTheDocument()
      const rows = screen
        .getAllByRole("row")
        .map((row) => within(row).queryAllByRole("cell").map((cell) => cell.textContent))
      expect(rows).toEqual([
        [], // the header row has column headers, not cells
        ["Jul 20, 2026", "Supermarket", "$120.50"],
        ["Jul 3, 2026", "Returned bottles", "-$20.25"],
        ["Total", "$100.25"],
      ])
      expect(screen.getByText("2 transaction(s) found")).toBeInTheDocument()
      expect(screen.getByText("July 2026")).toBeInTheDocument()
      expect(transactionsApi.getCategoryTransactions).toHaveBeenCalledWith("personal-finance", "acc-food", 2026, 7)
    })

    it("shows the empty state when the category has no transactions", async () => {
      renderCategoryTransactions()

      expect(await screen.findByText(EMPTY)).toBeInTheDocument()
      expect(screen.getByText("0 transaction(s) found")).toBeInTheDocument()
      expect(screen.queryByRole("table")).not.toBeInTheDocument()
    })

    it("toasts when the transactions fail to load", async () => {
      // Silence the error log from the page's error handler
      const consoleError = vi.spyOn(console, "error").mockImplementation(() => {})
      vi.mocked(transactionsApi.getCategoryTransactions).mockRejectedValue(new ApiError(404, "Not Found"))

      const { container } = renderCategoryTransactions()

      await waitFor(() => {
        // The second argument holds the request id, which this error lacks
        expect(toast.error).toHaveBeenCalledWith("The requested resource was not found.", undefined)
      })
      expect(container.querySelector(".animate-pulse")).not.toBeInTheDocument()

      consoleError.mockRestore()
    })

    it("loads the other month when the URL's month changes", async () => {
      const user = userEvent.setup()
      vi.mocked(transactionsApi.getCategoryTransactions).mockImplementation(async (_slug, _accountId, _year, month) => ({
        data: [makeCategoryTransaction(`txn-${month}`, { description: month === 7 ? "July groceries" : "August groceries" })],
      }))
      renderCategoryTransactions()
      await screen.findByText("July groceries")

      await user.click(screen.getByRole("link", { name: "go to August" }))

      expect(await screen.findByText("August groceries")).toBeInTheDocument()
      expect(screen.queryByText("July groceries")).not.toBeInTheDocument()
      expect(screen.getByText("August 2026")).toBeInTheDocument()
      expect(transactionsApi.getCategoryTransactions).toHaveBeenLastCalledWith("personal-finance", "acc-food", 2026, 8)
    })

    it("fetches nothing when the URL has no period", () => {
      renderCategoryTransactions(`${CATEGORY_PATH}?name=Food&currency=USD`)

      expect(screen.getByRole("heading", { name: "Food" })).toBeInTheDocument()
      expect(transactionsApi.getCategoryTransactions).not.toHaveBeenCalled()
    })

    it("goes back to the reports page", async () => {
      const user = userEvent.setup()
      renderCategoryTransactions()

      await user.click(screen.getByRole("button", { name: "Back" }))

      expect(screen.getByText("reports page")).toBeInTheDocument()
    })
  })
})
