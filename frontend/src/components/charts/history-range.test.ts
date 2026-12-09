import { describe, expect, it } from "vitest"
import { HISTORY_RANGES, sinceFor } from "./history-range"

describe("sinceFor", () => {
  const today = new Date(2026, 11, 9)

  it("starts each range that many months back", () => {
    expect(HISTORY_RANGES.filter((r) => r !== "ALL").map((r) => sinceFor(r, today))).toEqual([
      "2026-11-09",
      "2026-09-09",
      "2026-06-09",
      "2025-12-09",
    ])
  })

  it("has no start for the whole history", () => {
    expect(sinceFor("ALL", today)).toBeUndefined()
  })
})
