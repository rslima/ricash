import { describe, it, expect, vi } from "vitest"
import {
  getExchangeRates,
  createExchangeRate,
  deleteExchangeRate,
  refetchExchangeRates,
  getExchangeRatePairs,
  getExchangeRateHistory,
} from "./exchangeRates"
import { apiClient } from "./client"
import type { JsonApiListResponse, JsonApiResponse, ExchangeRateResource } from "./types"

vi.mock("./client", () => ({
  apiClient: {
    get: vi.fn(),
    post: vi.fn(),
    delete: vi.fn(),
  },
}))

const mockRate: ExchangeRateResource = {
  type: "exchange-rates",
  id: "rate-1",
  attributes: {
    fromCurrency: "USD",
    toCurrency: "BRL",
    rate: 5.5,
    effectiveDate: "2026-01-15",
    source: "MANUAL",
    createdAt: "2026-01-15T00:00:00Z",
  },
}

describe("getExchangeRates", () => {
  it("fetches exchange rates", async () => {
    const mockResponse: JsonApiListResponse<ExchangeRateResource> = { data: [mockRate] }
    vi.mocked(apiClient.get).mockResolvedValueOnce(mockResponse)

    const result = await getExchangeRates()

    expect(apiClient.get).toHaveBeenCalledWith("/exchange-rates", undefined)
    expect(result.data).toHaveLength(1)
    expect(result.data[0]?.attributes.fromCurrency).toBe("USD")
  })
})

describe("createExchangeRate", () => {
  it("creates an exchange rate", async () => {
    const mockResponse: JsonApiResponse<ExchangeRateResource> = { data: mockRate }
    vi.mocked(apiClient.post).mockResolvedValueOnce(mockResponse)

    const input = {
      fromCurrency: "USD",
      toCurrency: "BRL",
      rate: 5.5,
      effectiveDate: "2026-01-15",
    }
    const result = await createExchangeRate(input)

    expect(apiClient.post).toHaveBeenCalledWith("/exchange-rates", {
      fromCurrency: "USD",
      toCurrency: "BRL",
      rate: 5.5,
      effectiveDate: "2026-01-15",
    })
    expect(result.data.attributes.rate).toBe(5.5)
  })
})

describe("deleteExchangeRate", () => {
  it("deletes an exchange rate", async () => {
    vi.mocked(apiClient.delete).mockResolvedValueOnce(undefined)

    await deleteExchangeRate("rate-1")

    expect(apiClient.delete).toHaveBeenCalledWith("/exchange-rates/rate-1")
  })
})

describe("refetchExchangeRates", () => {
  it("posts to the refetch endpoint and returns the counts", async () => {
    const mockResponse = {
      data: {
        type: "exchange-rate-refetches" as const,
        id: "run-1",
        attributes: { pairs: 1, changed: 2, unchanged: 0, unavailable: 0 },
      },
    }
    vi.mocked(apiClient.post).mockResolvedValueOnce(mockResponse)

    const result = await refetchExchangeRates()

    expect(apiClient.post).toHaveBeenCalledWith("/exchange-rates/refetch")
    expect(result.data.attributes.changed).toBe(2)
  })
})

describe("getExchangeRatePairs", () => {
  it("fetches the pairs with stored rates", async () => {
    vi.mocked(apiClient.get).mockResolvedValueOnce({ data: [] })

    await getExchangeRatePairs()

    expect(apiClient.get).toHaveBeenCalledWith("/exchange-rates/pairs")
  })
})

describe("getExchangeRateHistory", () => {
  it("fetches one pair's series from a date", async () => {
    vi.mocked(apiClient.get).mockResolvedValueOnce({ data: [mockRate] })

    const result = await getExchangeRateHistory({ fromCurrency: "USD", toCurrency: "BRL", since: "2026-01-01" })

    expect(apiClient.get).toHaveBeenCalledWith("/exchange-rates/history", {
      fromCurrency: "USD",
      toCurrency: "BRL",
      since: "2026-01-01",
    })
    expect(result.data).toHaveLength(1)
  })
})
