import { apiClient } from "./client"
import type {
  JsonApiListResponse,
  JsonApiResource,
  JsonApiResponse,
  EnvelopeResource,
  EnvelopeAllocationResource,
  PaginationParams,
  EnvelopeType,
  EnvelopeStatus,
} from "./types"
import { attributesWithId } from "./jsonapi"

// The budget report types, flattened from their JSON:API documents (see attributesWithId)
/** One envelope-month, in the envelope's currency (spending counts in it too). */
export interface EnvelopeBalance {
  envelopeId: string
  currency: string
  periodYear: number
  periodMonth: number
  rollover: number
  allocated: number
  spent: number
  available: number
}

export interface BudgetSummary {
  id: string
  periodYear: number
  periodMonth: number
  /** In the ledger's currency: the first entry of toBeBudgetedByCurrency. */
  toBeBudgeted: number
  /** Income minus allocations per currency, the ledger's first; never summed across currencies. */
  toBeBudgetedByCurrency: Record<string, number>
  envelopeBalances: EnvelopeBalance[]
}

export async function getEnvelopes(
  ledgerSlug: string,
  params?: PaginationParams
): Promise<JsonApiListResponse<EnvelopeResource>> {
  return apiClient.get(`/ledgers/${ledgerSlug}/envelopes`, params)
}

export async function getEnvelope(
  ledgerSlug: string,
  envelopeId: string
): Promise<JsonApiResponse<EnvelopeResource>> {
  return apiClient.get(`/ledgers/${ledgerSlug}/envelopes/${envelopeId}`)
}

export interface CreateEnvelopeData {
  name: string
  description?: string
  currency: string
  type: EnvelopeType
  parentEnvelopeId?: string
}

/**
 * Copies another ledger's envelope tree into this one (no allocations) and
 * links accounts at the same tree path. Envelopes already present by name
 * under the same parent are kept; the response lists only those created.
 */
export async function copyEnvelopes(
  ledgerSlug: string,
  sourceLedgerSlug: string
): Promise<JsonApiListResponse<EnvelopeResource>> {
  return apiClient.post(`/ledgers/${ledgerSlug}/envelopes/copy`, { sourceLedgerSlug })
}

export async function createEnvelope(
  ledgerSlug: string,
  data: CreateEnvelopeData
): Promise<JsonApiResponse<EnvelopeResource>> {
  return apiClient.post(`/ledgers/${ledgerSlug}/envelopes`, data)
}

export interface UpdateEnvelopeData {
  name: string
  description?: string
  currency: string
  type: EnvelopeType
  status: EnvelopeStatus
  parentEnvelopeId?: string | null
}

export async function updateEnvelope(
  ledgerSlug: string,
  envelopeId: string,
  data: UpdateEnvelopeData
): Promise<JsonApiResponse<EnvelopeResource>> {
  return apiClient.put(`/ledgers/${ledgerSlug}/envelopes/${envelopeId}`, data)
}

export async function deleteEnvelope(ledgerSlug: string, envelopeId: string): Promise<void> {
  return apiClient.delete(`/ledgers/${ledgerSlug}/envelopes/${envelopeId}`)
}

export interface AllocateEnvelopeData {
  year: number
  month: number
  allocatedAmount: number
  notes?: string
}

export async function allocateEnvelope(
  ledgerSlug: string,
  envelopeId: string,
  data: AllocateEnvelopeData
): Promise<JsonApiResponse<EnvelopeAllocationResource>> {
  return apiClient.post(`/ledgers/${ledgerSlug}/envelopes/${envelopeId}/allocations`, data)
}

export async function getEnvelopeBalance(
  ledgerSlug: string,
  envelopeId: string,
  year: number,
  month: number
): Promise<EnvelopeBalance> {
  return apiClient.get(`/ledgers/${ledgerSlug}/envelopes/${envelopeId}/balance`, { year, month })
}

export async function getEnvelopeAccounts(
  ledgerSlug: string,
  envelopeId: string
): Promise<{ accountIds: string[] }> {
  return apiClient.get(`/ledgers/${ledgerSlug}/envelopes/${envelopeId}/accounts`)
}

export async function setEnvelopeAccounts(
  ledgerSlug: string,
  envelopeId: string,
  accountIds: string[]
): Promise<{ accountIds: string[] }> {
  return apiClient.put(`/ledgers/${ledgerSlug}/envelopes/${envelopeId}/accounts`, accountIds)
}

export async function getBudgetSummary(
  ledgerSlug: string,
  year: number,
  month: number
): Promise<BudgetSummary> {
  const document: JsonApiResponse<JsonApiResource<"budget-summaries", Omit<BudgetSummary, "id">>> =
    await apiClient.get(`/ledgers/${ledgerSlug}/budget`, { year, month })
  return attributesWithId(document)
}

export async function getEnvelopeMappings(
  ledgerSlug: string
): Promise<Record<string, string>> {
  const document: JsonApiResponse<
    JsonApiResource<"envelope-mappings", { envelopeIdByAccountId: Record<string, string> }>
  > = await apiClient.get(`/ledgers/${ledgerSlug}/envelope-mappings`)
  return document.data.attributes.envelopeIdByAccountId
}
