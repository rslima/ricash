import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { accountKeys, envelopeKeys, instrumentKeys, ledgerKeys, transactionKeys } from "./queryKeys"
import {
  getLedgers,
  createLedger,
  updateLedger,
  deleteLedger,
  type CreateLedgerData,
  type UpdateLedgerData,
} from "./ledgers"

/**
 * Fetches the current user's ledgers. Pass `enabled` to gate on auth.
 *
 * Convention (shared by every query hook in this app): the hook passes the API
 * function's return value straight through, so callers read `.data` / `.meta`
 * exactly as they would from the raw API function.
 */
export function useLedgers(enabled = true) {
  return useQuery({
    queryKey: ledgerKeys.all,
    queryFn: () => getLedgers(),
    enabled,
  })
}

export function useCreateLedger() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (data: CreateLedgerData) => createLedger(data),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ledgerKeys.all }),
  })
}

export function useUpdateLedger() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: ({ slug, data }: { slug: string; data: UpdateLedgerData }) =>
      updateLedger(slug, data),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ledgerKeys.all }),
  })
}

export function useDeleteLedger() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (slug: string) => deleteLedger(slug),
    onSuccess: (_, slug) => {
      // Everything cached for the ledger is gone with it: drop it rather than refetch into 404s.
      for (const keys of [accountKeys, envelopeKeys, instrumentKeys, transactionKeys]) {
        queryClient.removeQueries({ queryKey: keys.ledger(slug) })
      }
      return queryClient.invalidateQueries({ queryKey: ledgerKeys.all })
    },
  })
}
