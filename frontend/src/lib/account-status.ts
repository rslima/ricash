import type { AccountResource } from "@/api/types"

/**
 * The ids of the accounts that count as inactive: their own status is
 * INACTIVE, or an ancestor's is. A sub-account keeps its own status, so
 * reactivating the parent brings back exactly the children that were active.
 */
export function inactiveAccountIds(accounts: AccountResource[]): Set<string> {
  const byId = new Map(accounts.map((account) => [account.id, account]))
  const inactive = new Set<string>()
  for (const account of accounts) {
    const seen = new Set<string>()
    let current: AccountResource | undefined = account
    // Stops at the root, at a parent outside the list, and on a (corrupt) cycle.
    while (current && !seen.has(current.id)) {
      if (current.attributes.status === "INACTIVE") {
        inactive.add(account.id)
        break
      }
      seen.add(current.id)
      const parentId: string | null = current.attributes.parentAccountId
      current = parentId ? byId.get(parentId) : undefined
    }
  }
  return inactive
}
