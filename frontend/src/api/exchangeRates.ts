import { apiClient } from "./client"
import type {
  CurrencyPairResource,
  ExchangeRateRefetchResource,
  ExchangeRateResource,
  JsonApiListResponse,
  JsonApiResponse,
  PaginationParams,
} from "./types"

export interface CreateExchangeRateInput {
  fromCurrency: string
  toCurrency: string
  rate: number
  effectiveDate: string
}

export async function getExchangeRates(params?: PaginationParams): Promise<JsonApiListResponse<ExchangeRateResource>> {
  return apiClient.get("/exchange-rates", params)
}

export async function createExchangeRate(input: CreateExchangeRateInput): Promise<JsonApiResponse<ExchangeRateResource>> {
  return apiClient.post("/exchange-rates", {
    fromCurrency: input.fromCurrency,
    toCurrency: input.toCurrency,
    rate: input.rate,
    effectiveDate: input.effectiveDate
  })
}

export async function deleteExchangeRate(id: string): Promise<void> {
  return apiClient.delete(`/exchange-rates/${id}`)
}

export interface FetchExchangeRateInput {
  fromCurrency: string
  toCurrency: string
  date: string
}

/**
 * Force-fetches a rate from the external provider and persists it, overwriting
 * any existing rate for that pair/date. Backed by POST /exchange-rates/fetch.
 */
export async function fetchExchangeRate(input: FetchExchangeRateInput): Promise<JsonApiResponse<ExchangeRateResource>> {
  return apiClient.post("/exchange-rates/fetch", input)
}

/**
 * Re-fetches every stored provider rate (source EXTERNAL_API) from the
 * provider, one request per currency pair, overwriting the rates that
 * changed. MANUAL rates are never touched. Backed by POST /exchange-rates/refetch.
 */
export async function refetchExchangeRates(): Promise<JsonApiResponse<ExchangeRateRefetchResource>> {
  return apiClient.post("/exchange-rates/refetch")
}

/** Every directed pair with at least one stored rate, whatever its source. */
export async function getExchangeRatePairs(): Promise<JsonApiListResponse<CurrencyPairResource>> {
  return apiClient.get("/exchange-rates/pairs")
}

export interface ExchangeRateHistoryParams {
  fromCurrency: string
  toCurrency: string
  /** First date (YYYY-MM-DD) of the series; the whole history when absent. */
  since?: string
}

/** One pair's rates in date order, oldest first. Not paginated. */
export async function getExchangeRateHistory(
  params: ExchangeRateHistoryParams
): Promise<JsonApiListResponse<ExchangeRateResource>> {
  return apiClient.get("/exchange-rates/history", { ...params })
}
