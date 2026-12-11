import { apiClient } from "./client"
import type {
  JsonApiListResponse,
  JsonApiResource,
  JsonApiResponse,
  TransactionResource,
  CategoryTransactionResource,
  PaginationParams,
} from "./types"
import { attributesWithId } from "./jsonapi"

export type TransactionFilters = PaginationParams & {
  accountId?: string
  description?: string
  year?: number
  month?: number
}

export async function getTransactions(
  ledgerSlug: string,
  params?: TransactionFilters
): Promise<JsonApiListResponse<TransactionResource>> {
  return apiClient.get(`/ledgers/${ledgerSlug}/transactions`, params)
}

// Lists every transaction in a category (the account plus all its
// subcategories) for the given month. Each transaction's amount is the signed
// sum of only the entries belonging to that category subtree (converted to the
// category's currency), so the amounts add up to the category total shown on
// the report. Used by the report drill-down page.
export async function getCategoryTransactions(
  ledgerSlug: string,
  accountId: string,
  year: number,
  month: number
): Promise<JsonApiListResponse<CategoryTransactionResource>> {
  return apiClient.get(`/ledgers/${ledgerSlug}/transactions/category-transactions`, {
    accountId,
    year,
    month,
    "page[size]": 200,
  })
}

export async function getTransaction(
  ledgerSlug: string,
  transactionId: string
): Promise<JsonApiResponse<TransactionResource>> {
  return apiClient.get(`/ledgers/${ledgerSlug}/transactions/${transactionId}`)
}

export interface TransactionEntryInput {
  accountId: string
  amount: number
  currency: string
  toAmount?: number
  toCurrency?: string
  type: "DEBIT" | "CREDIT"
  instrumentId?: string
  quantity?: number
  envelopeId?: string
}

export interface CreateTransactionData {
  date: string
  description: string
  entries: TransactionEntryInput[]
}

export async function createTransaction(
  ledgerSlug: string,
  data: CreateTransactionData
): Promise<JsonApiResponse<TransactionResource>> {
  return apiClient.post(`/ledgers/${ledgerSlug}/transactions`, data)
}

export interface UpdateTransactionData {
  date: string
  description: string
  entries: TransactionEntryInput[]
}

export async function updateTransaction(
  ledgerSlug: string,
  transactionId: string,
  data: UpdateTransactionData
): Promise<JsonApiResponse<TransactionResource>> {
  return apiClient.put(`/ledgers/${ledgerSlug}/transactions/${transactionId}`, data)
}

export async function deleteTransaction(ledgerSlug: string, transactionId: string): Promise<void> {
  return apiClient.delete(`/ledgers/${ledgerSlug}/transactions/${transactionId}`)
}

export interface MonthlyReport {
  id: string
  year: number
  month: number
  incomeByCurrency: Record<string, number>
  expensesByCurrency: Record<string, number>
}

export async function getMonthlyReport(
  ledgerSlug: string,
  year: number,
  month: number
): Promise<MonthlyReport> {
  const document: JsonApiResponse<JsonApiResource<"monthly-reports", Omit<MonthlyReport, "id">>> =
    await apiClient.get(`/ledgers/${ledgerSlug}/transactions/monthly-report`, { year, month })
  return attributesWithId(document)
}

export interface MonthlyExpenseBreakdown {
  id: string
  year: number
  month: number
  expensesByAccountId: Record<string, number>
}

export async function getMonthlyExpenseBreakdown(
  ledgerSlug: string,
  year: number,
  month: number
): Promise<MonthlyExpenseBreakdown> {
  const document: JsonApiResponse<JsonApiResource<"monthly-expense-breakdowns", Omit<MonthlyExpenseBreakdown, "id">>> =
    await apiClient.get(`/ledgers/${ledgerSlug}/transactions/monthly-expense-breakdown`, { year, month })
  return attributesWithId(document)
}

export interface MonthlyIncomeBreakdown {
  id: string
  year: number
  month: number
  incomeByAccountId: Record<string, number>
}

export async function getMonthlyIncomeBreakdown(
  ledgerSlug: string,
  year: number,
  month: number
): Promise<MonthlyIncomeBreakdown> {
  const document: JsonApiResponse<JsonApiResource<"monthly-income-breakdowns", Omit<MonthlyIncomeBreakdown, "id">>> =
    await apiClient.get(`/ledgers/${ledgerSlug}/transactions/monthly-income-breakdown`, { year, month })
  return attributesWithId(document)
}

export async function getTransactionDescriptions(ledgerSlug: string): Promise<string[]> {
  const document: JsonApiResponse<JsonApiResource<"transaction-descriptions", { descriptions: string[] }>> =
    await apiClient.get(`/ledgers/${ledgerSlug}/transactions/descriptions`)
  return document.data.attributes.descriptions
}

export async function getTransactionTemplates(ledgerSlug: string): Promise<TransactionResource[]> {
  const response: JsonApiListResponse<TransactionResource> = await apiClient.get(`/ledgers/${ledgerSlug}/transactions/templates`)
  return response.data
}
