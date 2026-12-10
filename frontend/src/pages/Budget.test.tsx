import { describe, it, expect, vi, beforeEach } from "vitest"
import { screen, waitFor } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { Budget } from "./Budget"
import * as envelopesApi from "@/api/envelopes"
import * as ledgersApi from "@/api/ledgers"
import type { EnvelopeBalance, BudgetSummary } from "@/api/envelopes"
import type { EnvelopeResource } from "@/api/types"
import { renderWithProviders, mockUseAuth, mockAuthenticatedUser } from "@/test/test-utils"
import { makeLedger } from "@/test/fixtures"

// Mock the auth context
vi.mock("@/contexts/AuthContext", () => ({
  useAuth: vi.fn(),
}))

// Mock the APIs (the page uses envelopes hooks; ledgers come in through
// useLedgerSelection; accounts is a transitive dep of envelopes.hooks)
vi.mock("@/api/envelopes", () => ({
  getEnvelopes: vi.fn(),
  getEnvelope: vi.fn(),
  getEnvelopeBalance: vi.fn(),
  getEnvelopeAccounts: vi.fn(),
  getBudgetSummary: vi.fn(),
  getEnvelopeMappings: vi.fn(),
  createEnvelope: vi.fn(),
  updateEnvelope: vi.fn(),
  deleteEnvelope: vi.fn(),
  allocateEnvelope: vi.fn(),
  setEnvelopeAccounts: vi.fn(),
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

// Local envelope factory (fixtures.ts has no makeEnvelope); same two-level
// merge shape as the shared factories.
type EnvelopeOverrides = Omit<Partial<EnvelopeResource>, "attributes"> & {
  attributes?: Partial<EnvelopeResource["attributes"]>
}

function makeEnvelope(overrides?: EnvelopeOverrides): EnvelopeResource {
  const base: EnvelopeResource = {
    type: "envelopes",
    id: "envelope-1",
    attributes: {
      name: "Groceries",
      description: null,
      currency: "USD",
      type: "EXPENSE",
      status: "ACTIVE",
      parentEnvelopeId: null,
      createdAt: "2024-01-01T00:00:00Z",
    },
  }
  return { ...base, ...overrides, attributes: { ...base.attributes, ...overrides?.attributes } }
}

// The page defaults to the current month, so derive the expected period the
// same way it does.
const now = new Date()
const currentYear = now.getFullYear()
const currentMonth = now.getMonth() + 1

function makeBalance(envelopeId: string, overrides?: Partial<EnvelopeBalance>): EnvelopeBalance {
  return {
    envelopeId,
    currency: "USD",
    periodYear: currentYear,
    periodMonth: currentMonth,
    rollover: 0,
    allocated: 0,
    spent: 0,
    available: 0,
    ...overrides,
  }
}

// The mock ledger is in USD: toBeBudgeted alone becomes its only currency.
function makeBudgetSummary(overrides?: Partial<BudgetSummary>): BudgetSummary {
  const toBeBudgeted = overrides?.toBeBudgeted ?? 0
  return {
    id: "budget-1",
    periodYear: currentYear,
    periodMonth: currentMonth,
    toBeBudgeted,
    toBeBudgetedByCurrency: { USD: toBeBudgeted },
    envelopeBalances: [],
    ...overrides,
  }
}

const mockLedger = makeLedger()

function mockLedgerWith(envelopes: EnvelopeResource[], summary: BudgetSummary = makeBudgetSummary()) {
  vi.mocked(ledgersApi.getLedgers).mockResolvedValue({ data: [mockLedger] })
  vi.mocked(envelopesApi.getEnvelopes).mockResolvedValue({ data: envelopes })
  vi.mocked(envelopesApi.getBudgetSummary).mockResolvedValue(summary)
}

const renderBudget = () => renderWithProviders(<Budget />)

describe("Budget", () => {
  describe("when not authenticated", () => {
    beforeEach(() => {
      vi.mocked(useAuth).mockReturnValue(mockUseAuth())
    })

    it("shows sign in required message", () => {
      renderBudget()

      expect(screen.getByText("Sign in Required")).toBeInTheDocument()
      expect(screen.getByText("Please sign in to view your budget")).toBeInTheDocument()
    })
  })

  describe("when authenticated", () => {
    beforeEach(() => {
      vi.mocked(useAuth).mockReturnValue(
        mockUseAuth({ isAuthenticated: true, user: mockAuthenticatedUser, accessToken: "test-token" })
      )
    })

    it("shows page title and no ledger selected when there are no ledgers", async () => {
      vi.mocked(ledgersApi.getLedgers).mockResolvedValue({ data: [] })

      renderBudget()

      expect(screen.getByRole("heading", { name: "Budget" })).toBeInTheDocument()
      expect(screen.getByText("Track your monthly budget allocation and spending")).toBeInTheDocument()

      await waitFor(() => {
        expect(screen.getByText("No ledger selected")).toBeInTheDocument()
      })
    })

    it("displays the amount to be budgeted for the current month", async () => {
      mockLedgerWith([makeEnvelope()], makeBudgetSummary({ toBeBudgeted: 2000 }))

      renderBudget()

      await waitFor(() => {
        // en locale (pinned in test setup) formats the ledger's USD currency
        expect(screen.getByText("$2,000.00")).toBeInTheDocument()
      })

      expect(screen.getByText("To Be Budgeted")).toBeInTheDocument()
      expect(screen.getByText("You have money available to assign to envelopes")).toBeInTheDocument()
      expect(envelopesApi.getBudgetSummary).toHaveBeenCalledWith("personal-finance", currentYear, currentMonth)
    })

    it("shows the overbudgeted warning when to be budgeted is negative", async () => {
      mockLedgerWith([makeEnvelope()], makeBudgetSummary({ toBeBudgeted: -50 }))

      renderBudget()

      await waitFor(() => {
        expect(screen.getByText("-$50.00")).toBeInTheDocument()
      })

      expect(screen.getByText("You've assigned more money than available")).toBeInTheDocument()
    })

    it("shows to be budgeted per currency, the ledger's first, never summed", async () => {
      mockLedgerWith(
        [makeEnvelope()],
        makeBudgetSummary({ toBeBudgeted: 2000, toBeBudgetedByCurrency: { USD: 2000, BRL: -100 } })
      )

      renderBudget()

      const usd = await screen.findByText("$2,000.00")
      const brl = screen.getByText("-R$100.00")
      expect(usd.compareDocumentPosition(brl) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy()
      // Any currency over budget is a warning, even with money left in another.
      expect(screen.getByText("You've assigned more money than available")).toBeInTheDocument()
    })

    it("shows the single figure from an API without per-currency amounts", async () => {
      const olderSummary: Partial<BudgetSummary> = makeBudgetSummary({ toBeBudgeted: 2000 })
      delete olderSummary.toBeBudgetedByCurrency
      mockLedgerWith([makeEnvelope()], olderSummary as BudgetSummary)

      renderBudget()

      expect(await screen.findByText("$2,000.00")).toBeInTheDocument()
      expect(screen.getByText("You have money available to assign to envelopes")).toBeInTheDocument()
    })

    it("displays envelope rows with their balances", async () => {
      const envelopes = [
        makeEnvelope({ id: "env-groceries", attributes: { name: "Groceries", type: "EXPENSE" } }),
        makeEnvelope({ id: "env-salary", attributes: { name: "Salary", type: "INCOME" } }),
      ]
      const summary = makeBudgetSummary({
        toBeBudgeted: 1000,
        envelopeBalances: [
          makeBalance("env-groceries", { rollover: 100, allocated: 500, spent: 200, available: 400 }),
          makeBalance("env-salary", { allocated: 3000, spent: 2500, available: 800 }),
        ],
      })
      mockLedgerWith(envelopes, summary)

      renderBudget()

      await waitFor(() => {
        expect(screen.getByText("Groceries")).toBeInTheDocument()
        expect(screen.getByText("Salary")).toBeInTheDocument()
      })

      // Section cards per envelope type
      expect(screen.getByText("Expense Limits")).toBeInTheDocument()
      expect(screen.getByText("Income Targets")).toBeInTheDocument()
      // Expense row: rollover, allocated (click-to-edit button), spent, available
      expect(screen.getByText("$100.00")).toBeInTheDocument()
      expect(screen.getByRole("button", { name: "$500.00" })).toBeInTheDocument()
      expect(screen.getByText("$200.00")).toBeInTheDocument()
      expect(screen.getByText("$400.00")).toBeInTheDocument()
      // Progress bar footer: spent / allocated and remaining
      expect(screen.getByText("$200.00 / $500.00")).toBeInTheDocument()
      expect(screen.getByText("$400.00 left")).toBeInTheDocument()
      // Income row: allocated, received, available; no rollover shows a dash
      expect(screen.getByRole("button", { name: "$3,000.00" })).toBeInTheDocument()
      expect(screen.getByText("$2,500.00")).toBeInTheDocument()
      expect(screen.getByText("$800.00")).toBeInTheDocument()
      expect(screen.getByText("-")).toBeInTheDocument()
    })

    it("shows child envelopes under their parent, each with its own numbers", async () => {
      const user = userEvent.setup()
      const envelopes = [
        makeEnvelope({ id: "env-food", attributes: { name: "Food" } }),
        makeEnvelope({ id: "env-groceries", attributes: { name: "Groceries", parentEnvelopeId: "env-food" } }),
      ]
      mockLedgerWith(envelopes, makeBudgetSummary({
        envelopeBalances: [
          makeBalance("env-food", { allocated: 100, available: 100 }),
          makeBalance("env-groceries", { allocated: 400, spent: 150, available: 250 }),
        ],
      }))

      renderBudget()

      // The parent's row has only its own allocation, not its child's
      expect(await screen.findByText("Groceries")).toBeInTheDocument()
      expect(screen.getByRole("button", { name: "$100.00" })).toBeInTheDocument()
      expect(screen.getByRole("button", { name: "$400.00" })).toBeInTheDocument()
      expect(screen.getByText("$250.00 left")).toBeInTheDocument()

      await user.click(screen.getByRole("button", { name: "Collapse" }))
      expect(screen.queryByText("Groceries")).not.toBeInTheDocument()

      await user.click(screen.getByRole("button", { name: "Expand" }))
      expect(screen.getByText("Groceries")).toBeInTheDocument()
    })

    it("shows a child of another type than its parent in its own section", async () => {
      const envelopes = [
        makeEnvelope({ id: "env-work", attributes: { name: "Work" } }),
        makeEnvelope({ id: "env-bonus", attributes: { name: "Bonus", type: "INCOME", parentEnvelopeId: "env-work" } }),
      ]
      mockLedgerWith(envelopes)

      renderBudget()

      expect(await screen.findByText("Bonus")).toBeInTheDocument()
      expect(screen.getByText("Income Targets")).toBeInTheDocument()
    })

    it("shows income above its target as good news, and spending over its limit as a warning", async () => {
      const envelopes = [
        makeEnvelope({ id: "env-salary", attributes: { name: "Salary", type: "INCOME" } }),
        makeEnvelope({ id: "env-dining", attributes: { name: "Dining" } }),
      ]
      mockLedgerWith(envelopes, makeBudgetSummary({
        envelopeBalances: [
          makeBalance("env-salary", { allocated: 3000, spent: 3500, available: -500 }),
          makeBalance("env-dining", { allocated: 100, spent: 150, available: -50 }),
        ],
      }))

      renderBudget()

      expect(await screen.findByText("$500.00 above target")).toHaveClass("text-primary")
      expect(screen.getByText("-$500.00")).not.toHaveClass("text-destructive")
      expect(screen.getByText("$50.00 over")).toHaveClass("text-destructive")
      expect(screen.getByText("-$50.00")).toHaveClass("text-destructive")
    })

    it("shows what an income envelope still has to receive", async () => {
      mockLedgerWith(
        [makeEnvelope({ id: "env-salary", attributes: { name: "Salary", type: "INCOME" } })],
        makeBudgetSummary({
          envelopeBalances: [makeBalance("env-salary", { allocated: 3000, spent: 1000, available: 2000 })],
        })
      )

      renderBudget()

      expect(await screen.findByText("$2,000.00 to go")).toBeInTheDocument()
    })

    it("shows empty state when there are no envelopes", async () => {
      mockLedgerWith([])

      renderBudget()

      await waitFor(() => {
        expect(screen.getByText("No envelopes yet")).toBeInTheDocument()
      })

      expect(screen.getByText("Create envelopes first to start budgeting")).toBeInTheDocument()
      expect(screen.getByRole("button", { name: "Go to Envelopes" })).toBeInTheDocument()
    })

    it("allocates money to an envelope", async () => {
      const user = userEvent.setup()
      const envelope = makeEnvelope({ id: "env-groceries", attributes: { name: "Groceries" } })
      const summary = makeBudgetSummary({
        envelopeBalances: [makeBalance("env-groceries", { allocated: 500, spent: 200, available: 300 })],
      })
      mockLedgerWith([envelope], summary)
      vi.mocked(envelopesApi.allocateEnvelope).mockResolvedValueOnce({
        data: {
          type: "envelope-allocations",
          id: "alloc-1",
          attributes: {
            envelopeId: "env-groceries",
            periodYear: currentYear,
            periodMonth: currentMonth,
            allocatedAmount: 750,
            notes: null,
            createdAt: "2024-01-01T00:00:00Z",
            updatedAt: "2024-01-01T00:00:00Z",
          },
        },
      })

      renderBudget()

      await waitFor(() => {
        expect(screen.getByText("Groceries")).toBeInTheDocument()
      })

      // Click the allocated amount to edit it inline
      await user.click(screen.getByRole("button", { name: "$500.00" }))

      const input = screen.getByRole("spinbutton")
      await user.clear(input)
      await user.type(input, "750")
      await user.keyboard("{Enter}")

      await waitFor(() => {
        expect(envelopesApi.allocateEnvelope).toHaveBeenCalledWith("personal-finance", "env-groceries", {
          year: currentYear,
          month: currentMonth,
          allocatedAmount: 750,
        })
      })
    })

    describe("inline allocation editor", () => {
      async function startEditingGroceries(user: ReturnType<typeof userEvent.setup>) {
        const envelope = makeEnvelope({ id: "env-groceries", attributes: { name: "Groceries" } })
        mockLedgerWith(
          [envelope],
          makeBudgetSummary({
            envelopeBalances: [makeBalance("env-groceries", { allocated: 500, spent: 200, available: 300 })],
          })
        )
        vi.mocked(envelopesApi.allocateEnvelope).mockResolvedValue({
          data: {
            type: "envelope-allocations",
            id: "alloc-1",
            attributes: {
              envelopeId: "env-groceries",
              periodYear: currentYear,
              periodMonth: currentMonth,
              allocatedAmount: 0,
              notes: null,
              createdAt: "2024-01-01T00:00:00Z",
              updatedAt: "2024-01-01T00:00:00Z",
            },
          },
        })

        renderBudget()
        await user.click(await screen.findByRole("button", { name: "$500.00" }))
        return screen.getByRole("spinbutton", { name: "Allocated" })
      }

      it("does not save when the value is unchanged", async () => {
        const user = userEvent.setup()
        await startEditingGroceries(user)

        await user.tab()

        expect(screen.queryByRole("spinbutton")).not.toBeInTheDocument()
        expect(envelopesApi.allocateEnvelope).not.toHaveBeenCalled()
      })

      it("cancels instead of allocating 0 when the field is emptied", async () => {
        const user = userEvent.setup()
        const input = await startEditingGroceries(user)

        await user.clear(input)
        await user.keyboard("{Enter}")

        expect(screen.getByRole("button", { name: "$500.00" })).toBeInTheDocument()
        expect(envelopesApi.allocateEnvelope).not.toHaveBeenCalled()
      })

      it("discards the edit on Escape", async () => {
        const user = userEvent.setup()
        const input = await startEditingGroceries(user)

        await user.clear(input)
        await user.type(input, "900")
        await user.keyboard("{Escape}")

        expect(screen.queryByRole("spinbutton")).not.toBeInTheDocument()
        expect(envelopesApi.allocateEnvelope).not.toHaveBeenCalled()
      })

      it("saves once, rounded to cents", async () => {
        const user = userEvent.setup()
        const input = await startEditingGroceries(user)

        await user.clear(input)
        await user.type(input, "10.555")
        await user.keyboard("{Enter}")

        await waitFor(() => {
          expect(envelopesApi.allocateEnvelope).toHaveBeenCalledWith("personal-finance", "env-groceries", {
            year: currentYear,
            month: currentMonth,
            allocatedAmount: 10.56,
          })
        })
        expect(envelopesApi.allocateEnvelope).toHaveBeenCalledTimes(1)
      })
    })

    it("navigates to the previous month", async () => {
      const user = userEvent.setup()
      mockLedgerWith([])

      renderBudget()

      await waitFor(() => {
        expect(envelopesApi.getBudgetSummary).toHaveBeenCalledWith("personal-finance", currentYear, currentMonth)
      })

      await user.click(screen.getByRole("button", { name: "Previous month" }))

      const previousMonth = currentMonth === 1 ? 12 : currentMonth - 1
      const previousYear = currentMonth === 1 ? currentYear - 1 : currentYear

      await waitFor(() => {
        expect(envelopesApi.getBudgetSummary).toHaveBeenCalledWith("personal-finance", previousYear, previousMonth)
      })
    })

    it("navigates to the next month", async () => {
      const user = userEvent.setup()
      mockLedgerWith([])

      renderBudget()

      await waitFor(() => {
        expect(envelopesApi.getBudgetSummary).toHaveBeenCalledWith("personal-finance", currentYear, currentMonth)
      })

      await user.click(screen.getByRole("button", { name: "Next month" }))

      const nextMonth = currentMonth === 12 ? 1 : currentMonth + 1
      const nextYear = currentMonth === 12 ? currentYear + 1 : currentYear

      await waitFor(() => {
        expect(envelopesApi.getBudgetSummary).toHaveBeenCalledWith("personal-finance", nextYear, nextMonth)
      })
    })
  })
})
