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
  /** Slug of another ledger whose accounts (not transactions) the new one starts with. */
  copyAccountsFrom?: string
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

export async function deleteLedger(id: string): Promise<void> {
  return apiClient.delete(`/ledgers/${id}`)
}
