import { describe, it, expect } from "vitest"
import { makeAccount } from "@/test/fixtures"
import { inactiveAccountIds } from "./account-status"

const account = (id: string, parentAccountId: string | null, status: "ACTIVE" | "INACTIVE" = "ACTIVE") =>
  makeAccount({ id, attributes: { name: id, parentAccountId, status } })

describe("inactiveAccountIds", () => {
  it("counts an account inactive when it or any ancestor is", () => {
    const accounts = [
      account("cards", null, "INACTIVE"),
      account("old-card", "cards"),
      account("old-card-fees", "old-card"),
      account("checking", null),
      account("closed-savings", "checking", "INACTIVE"),
    ]

    expect([...inactiveAccountIds(accounts)].sort()).toEqual(
      ["cards", "closed-savings", "old-card", "old-card-fees"]
    )
  })

  it("keeps a child's own status: reactivating the parent brings back only the active children", () => {
    const accounts = [account("cards", null), account("old-card", "cards", "INACTIVE"), account("new-card", "cards")]

    expect([...inactiveAccountIds(accounts)]).toEqual(["old-card"])
  })

  it("stops on a parent missing from the list and on a cycle", () => {
    const accounts = [account("orphan", "missing"), account("a", "b"), account("b", "a")]

    expect(inactiveAccountIds(accounts).size).toBe(0)
  })
})
