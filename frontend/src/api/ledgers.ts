import { apiClient } from "./client"
import type { JsonApiListResponse, JsonApiResponse, LedgerResource, PaginationParams } from "./types"

export async function getLedgers(params?: PaginationParams): Promise<JsonApiListResponse<LedgerResource>> {
  return apiClient.get("/ledgers", params)
}

export async function getLedger(slug: string): Promise<JsonApiResponse<LedgerResource>> {
  return apiClient.get(`/ledgers/${slug}`)
}

export interface CreateLedgerData {
  name: string
  description?: string
  currency: string
  // Slugs of other ledgers whose accounts, envelopes (with account links) or
  // instruments (with prices) the new ledger starts with. Never transactions.
  copyAccountsFrom?: string
  copyEnvelopesFrom?: string
  copyInstrumentsFrom?: string
}

export async function createLedger(data: CreateLedgerData): Promise<JsonApiResponse<LedgerResource>> {
  return apiClient.post("/ledgers", data)
}

export interface UpdateLedgerData {
  name: string
  description?: string
}

export async function updateLedger(slug: string, data: UpdateLedgerData): Promise<JsonApiResponse<LedgerResource>> {
  return apiClient.put(`/ledgers/${slug}`, data)
}

/** Deletes the ledger and everything in it. */
export async function deleteLedger(slug: string): Promise<void> {
  return apiClient.delete(`/ledgers/${slug}`)
}
