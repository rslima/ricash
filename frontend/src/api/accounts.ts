import { apiClient } from "./client"
import type { JsonApiListResponse, JsonApiResource, JsonApiResponse, AccountResource, AccountStatus, PaginationParams } from "./types"
import { attributesWithId } from "./jsonapi"

// The balance-summary report, flattened from its JSON:API document (see attributesWithId)
export interface BalanceSummary {
  id: string
  balanceByCurrency: Record<string, number>
}

export async function getAccounts(
  ledgerSlug: string,
  params?: PaginationParams
): Promise<JsonApiListResponse<AccountResource>> {
  return apiClient.get(`/ledgers/${ledgerSlug}/accounts`, params)
}

export async function getAccount(ledgerSlug: string, accountId: string): Promise<JsonApiResponse<AccountResource>> {
  return apiClient.get(`/ledgers/${ledgerSlug}/accounts/${accountId}`)
}

export interface CreateAccountData {
  name: string
  type: "ASSET" | "LIABILITY" | "EQUITY" | "INCOME" | "EXPENSE"
  currency: string
  description?: string
  parentAccountId?: string
}

export async function createAccount(
  ledgerSlug: string,
  data: CreateAccountData
): Promise<JsonApiResponse<AccountResource>> {
  return apiClient.post(`/ledgers/${ledgerSlug}/accounts`, data)
}

export interface UpdateAccountData {
  name: string
  description?: string
  type: "ASSET" | "LIABILITY" | "EQUITY" | "INCOME" | "EXPENSE"
  currency: string
  parentAccountId?: string | null
  /** Omitted: the account keeps its status. */
  status?: AccountStatus
}

export async function updateAccount(
  ledgerSlug: string,
  accountId: string,
  data: UpdateAccountData
): Promise<JsonApiResponse<AccountResource>> {
  return apiClient.put(`/ledgers/${ledgerSlug}/accounts/${accountId}`, data)
}

export async function deleteAccount(ledgerSlug: string, accountId: string): Promise<void> {
  return apiClient.delete(`/ledgers/${ledgerSlug}/accounts/${accountId}`)
}

/**
 * Copies another ledger's account tree into this one (no transactions).
 * Accounts already present by name under the same parent are kept; the
 * response lists only the accounts created.
 */
export async function copyAccounts(
  ledgerSlug: string,
  sourceLedgerSlug: string
): Promise<JsonApiListResponse<AccountResource>> {
  return apiClient.post(`/ledgers/${ledgerSlug}/accounts/copy`, { sourceLedgerSlug })
}

export async function getBalanceSummary(ledgerSlug: string): Promise<BalanceSummary> {
  const document: JsonApiResponse<JsonApiResource<"balance-summaries", Omit<BalanceSummary, "id">>> =
    await apiClient.get(`/ledgers/${ledgerSlug}/accounts/balance-summary`)
  return attributesWithId(document)
}
