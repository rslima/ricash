import { describe, it, expect, vi } from "vitest"
import {
  getTransactions,
  getTransaction,
  createTransaction,
  updateTransaction,
  deleteTransaction,
  getTransactionDescriptions,
  getTransactionTemplates,
  getMonthlyReport,
  getMonthlyExpenseBreakdown,
  getMonthlyIncomeBreakdown,
} from "./transactions"
import { apiClient } from "./client"
import type { JsonApiListResponse, JsonApiResponse, TransactionResource } from "./types"

vi.mock("./client", () => ({
  apiClient: {
    get: vi.fn(),
    post: vi.fn(),
    put: vi.fn(),
    delete: vi.fn(),
  },
}))

const mockTransaction: TransactionResource = {
  type: "transactions",
  id: "txn-1",
  attributes: {
    date: "2026-01-15",
    description: "Groceries",
    amount: 50.0,
    currency: "USD",
    entries: [
      {
        accountId: "acc-1",
        accountName: "Checking",
        amount: 50.0,
        currency: "USD",
        type: "DEBIT",
      },
      {
        accountId: "acc-2",
        accountName: "Expenses",
        amount: 50.0,
        currency: "USD",
        type: "CREDIT",
      },
    ],
    createdAt: "2026-01-15T00:00:00Z",
    updatedAt: "2026-01-15T00:00:00Z",
  },
}

describe("getTransactions", () => {
  it("fetches transactions without filters", async () => {
    const mockResponse: JsonApiListResponse<TransactionResource> = { data: [mockTransaction] }
    vi.mocked(apiClient.get).mockResolvedValueOnce(mockResponse)

    const result = await getTransactions("my-ledger")

    expect(apiClient.get).toHaveBeenCalledWith("/ledgers/my-ledger/transactions", undefined)
    expect(result.data).toHaveLength(1)
  })

  it("fetches transactions with filters", async () => {
    const mockResponse: JsonApiListResponse<TransactionResource> = { data: [mockTransaction] }
    vi.mocked(apiClient.get).mockResolvedValueOnce(mockResponse)

    await getTransactions("my-ledger", { accountId: "acc-1", "page[number]": 0, "page[size]": 10 })

    expect(apiClient.get).toHaveBeenCalledWith("/ledgers/my-ledger/transactions", {
      accountId: "acc-1",
      "page[number]": 0,
      "page[size]": 10,
    })
  })
})

describe("getTransaction", () => {
  it("fetches a single transaction", async () => {
    const mockResponse: JsonApiResponse<TransactionResource> = { data: mockTransaction }
    vi.mocked(apiClient.get).mockResolvedValueOnce(mockResponse)

    const result = await getTransaction("my-ledger", "txn-1")

    expect(apiClient.get).toHaveBeenCalledWith("/ledgers/my-ledger/transactions/txn-1")
    expect(result.data.id).toBe("txn-1")
  })
})

describe("createTransaction", () => {
  it("creates a transaction", async () => {
    const mockResponse: JsonApiResponse<TransactionResource> = { data: mockTransaction }
    vi.mocked(apiClient.post).mockResolvedValueOnce(mockResponse)

    const data = {
      date: "2026-01-15",
      description: "Groceries",
      entries: [
        { accountId: "acc-1", amount: 50, currency: "USD", type: "DEBIT" as const },
        { accountId: "acc-2", amount: 50, currency: "USD", type: "CREDIT" as const },
      ],
    }

    const result = await createTransaction("my-ledger", data)

    expect(apiClient.post).toHaveBeenCalledWith("/ledgers/my-ledger/transactions", data)
    expect(result.data.attributes.description).toBe("Groceries")
  })
})

describe("updateTransaction", () => {
  it("updates a transaction", async () => {
    const mockResponse: JsonApiResponse<TransactionResource> = { data: mockTransaction }
    vi.mocked(apiClient.put).mockResolvedValueOnce(mockResponse)

    const data = {
      date: "2026-01-15",
      description: "Updated Groceries",
      entries: [
        { accountId: "acc-1", amount: 60, currency: "USD", type: "DEBIT" as const },
        { accountId: "acc-2", amount: 60, currency: "USD", type: "CREDIT" as const },
      ],
    }

    await updateTransaction("my-ledger", "txn-1", data)

    expect(apiClient.put).toHaveBeenCalledWith("/ledgers/my-ledger/transactions/txn-1", data)
  })
})

describe("deleteTransaction", () => {
  it("deletes a transaction", async () => {
    vi.mocked(apiClient.delete).mockResolvedValueOnce(undefined)

    await deleteTransaction("my-ledger", "txn-1")

    expect(apiClient.delete).toHaveBeenCalledWith("/ledgers/my-ledger/transactions/txn-1")
  })
})

describe("getTransactionDescriptions", () => {
  it("returns the descriptions from the document", async () => {
    vi.mocked(apiClient.get).mockResolvedValueOnce({
      data: { type: "transaction-descriptions", id: "my-ledger", attributes: { descriptions: ["Groceries", "Rent"] } },
    })

    const result = await getTransactionDescriptions("my-ledger")

    expect(apiClient.get).toHaveBeenCalledWith("/ledgers/my-ledger/transactions/descriptions")
    expect(result).toEqual(["Groceries", "Rent"])
  })
})

describe("monthly reports", () => {
  it("flattens the monthly-report document", async () => {
    vi.mocked(apiClient.get).mockResolvedValueOnce({
      data: {
        type: "monthly-reports",
        id: "2026-03",
        attributes: { year: 2026, month: 3, incomeByCurrency: { BRL: 5000 }, expensesByCurrency: { BRL: 1200 } },
      },
    })

    const result = await getMonthlyReport("my-ledger", 2026, 3)

    expect(apiClient.get).toHaveBeenCalledWith("/ledgers/my-ledger/transactions/monthly-report", { year: 2026, month: 3 })
    expect(result).toEqual({
      id: "2026-03",
      year: 2026,
      month: 3,
      incomeByCurrency: { BRL: 5000 },
      expensesByCurrency: { BRL: 1200 },
    })
  })

  it("flattens both breakdown documents", async () => {
    vi.mocked(apiClient.get)
      .mockResolvedValueOnce({
        data: {
          type: "monthly-expense-breakdowns",
          id: "2026-03",
          attributes: { year: 2026, month: 3, expensesByAccountId: { "acc-food": 300 } },
        },
      })
      .mockResolvedValueOnce({
        data: {
          type: "monthly-income-breakdowns",
          id: "2026-03",
          attributes: { year: 2026, month: 3, incomeByAccountId: { "acc-salary": 5000 } },
        },
      })

    const expenses = await getMonthlyExpenseBreakdown("my-ledger", 2026, 3)
    const income = await getMonthlyIncomeBreakdown("my-ledger", 2026, 3)

    expect(expenses).toEqual({ id: "2026-03", year: 2026, month: 3, expensesByAccountId: { "acc-food": 300 } })
    expect(income).toEqual({ id: "2026-03", year: 2026, month: 3, incomeByAccountId: { "acc-salary": 5000 } })
  })
})

describe("getTransactionTemplates", () => {
  it("fetches transaction templates", async () => {
    const mockResponse: JsonApiListResponse<TransactionResource> = { data: [mockTransaction] }
    vi.mocked(apiClient.get).mockResolvedValueOnce(mockResponse)

    const result = await getTransactionTemplates("my-ledger")

    expect(apiClient.get).toHaveBeenCalledWith("/ledgers/my-ledger/transactions/templates")
    expect(result).toHaveLength(1)
  })
})
