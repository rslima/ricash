import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { instrumentKeys } from "./queryKeys"
import type { PaginationParams } from "./types"
import {
  getInstruments,
  getAllInstruments,
  getInstrument,
  getInstrumentPrices,
  getInstrumentPriceHistory,
  getPortfolio,
  getAccountPortfolio,
  createInstrument,
  updateInstrument,
  deleteInstrument,
  createInstrumentPrice,
  deleteInstrumentPrice,
  copyInstruments,
  type CreateInstrumentInput,
  type UpdateInstrumentInput,
  type CreateInstrumentPriceInput,
} from "./instruments"

export function useInstruments(ledgerSlug: string, params?: PaginationParams, enabled = true) {
  return useQuery({
    queryKey: instrumentKeys.list(ledgerSlug, params),
    queryFn: () => getInstruments(ledgerSlug, params),
    enabled: enabled && !!ledgerSlug,
  })
}

export function useAllInstruments(ledgerSlug: string, enabled = true) {
  return useQuery({
    queryKey: instrumentKeys.allList(ledgerSlug),
    queryFn: () => getAllInstruments(ledgerSlug),
    enabled: enabled && !!ledgerSlug,
  })
}

export function useInstrument(ledgerSlug: string, instrumentId: string, enabled = true) {
  return useQuery({
    queryKey: instrumentKeys.detail(ledgerSlug, instrumentId),
    queryFn: () => getInstrument(ledgerSlug, instrumentId),
    enabled: enabled && !!ledgerSlug && !!instrumentId,
  })
}

export function useInstrumentPrices(
  ledgerSlug: string,
  params?: PaginationParams & { instrumentId?: string },
  enabled = true
) {
  return useQuery({
    queryKey: instrumentKeys.prices(ledgerSlug, params),
    queryFn: () => getInstrumentPrices(ledgerSlug, params),
    enabled: enabled && !!ledgerSlug,
  })
}

/**
 * One instrument's prices in date order from `since` on, for the price chart.
 * Price mutations refresh it through the ledger-wide instrumentKeys.ledger prefix.
 */
export function useInstrumentPriceHistory(ledgerSlug: string, instrumentId: string, since?: string, enabled = true) {
  return useQuery({
    queryKey: instrumentKeys.priceHistory(ledgerSlug, instrumentId, since),
    queryFn: () => getInstrumentPriceHistory(ledgerSlug, instrumentId, since),
    enabled: enabled && !!ledgerSlug && !!instrumentId,
  })
}

export function usePortfolio(ledgerSlug: string, enabled = true) {
  return useQuery({
    queryKey: instrumentKeys.portfolio(ledgerSlug),
    queryFn: () => getPortfolio(ledgerSlug),
    enabled: enabled && !!ledgerSlug,
  })
}

export function useAccountPortfolio(ledgerSlug: string, accountId: string, enabled = true) {
  return useQuery({
    queryKey: instrumentKeys.accountPortfolio(ledgerSlug, accountId),
    queryFn: () => getAccountPortfolio(ledgerSlug, accountId),
    enabled: enabled && !!ledgerSlug && !!accountId,
  })
}

export function useCreateInstrument(ledgerSlug: string) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (input: CreateInstrumentInput) => createInstrument(ledgerSlug, input),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: instrumentKeys.ledger(ledgerSlug) }),
  })
}

export function useUpdateInstrument(ledgerSlug: string) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: ({ instrumentId, input }: { instrumentId: string; input: UpdateInstrumentInput }) =>
      updateInstrument(ledgerSlug, instrumentId, input),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: instrumentKeys.ledger(ledgerSlug) }),
  })
}

export function useDeleteInstrument(ledgerSlug: string) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (instrumentId: string) => deleteInstrument(ledgerSlug, instrumentId),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: instrumentKeys.ledger(ledgerSlug) }),
  })
}

// Prices and portfolio positions live under the instrument prefix, so this
// refreshes the copied price history too.
export function useCopyInstruments(ledgerSlug: string) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (sourceLedgerSlug: string) => copyInstruments(ledgerSlug, sourceLedgerSlug),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: instrumentKeys.ledger(ledgerSlug) }),
  })
}

export function useCreateInstrumentPrice(ledgerSlug: string) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (input: CreateInstrumentPriceInput) => createInstrumentPrice(ledgerSlug, input),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: instrumentKeys.ledger(ledgerSlug) }),
  })
}

export function useDeleteInstrumentPrice(ledgerSlug: string) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (priceId: string) => deleteInstrumentPrice(ledgerSlug, priceId),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: instrumentKeys.ledger(ledgerSlug) }),
  })
}
