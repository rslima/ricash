import { afterEach, describe, expect, it, vi } from "vitest"
import { monthsAgoISO, todayISO } from "./dates"

afterEach(() => {
  vi.useRealTimers()
})

describe("todayISO", () => {
  it("runs under the suite's non-UTC zone", () => {
    // Guards the tests below: in UTC they would pass even with the old
    // toISOString() implementation.
    expect(Intl.DateTimeFormat().resolvedOptions().timeZone).toBe("America/Sao_Paulo")
  })

  it("returns the local date late in the evening, not the UTC date", () => {
    // 22:30 on Jan 31 in São Paulo is already Feb 1 in UTC.
    vi.useFakeTimers({ toFake: ["Date"] })
    vi.setSystemTime(new Date("2026-02-01T01:30:00Z"))

    expect(todayISO()).toBe("2026-01-31")
  })

  it("zero-pads month and day", () => {
    vi.useFakeTimers({ toFake: ["Date"] })
    vi.setSystemTime(new Date("2026-03-05T12:00:00Z"))

    expect(todayISO()).toBe("2026-03-05")
  })
})

describe("monthsAgoISO", () => {
  it("keeps the day of the month", () => {
    expect(monthsAgoISO(3, new Date(2026, 11, 9))).toBe("2026-09-09")
  })

  it("crosses into the previous year", () => {
    expect(monthsAgoISO(12, new Date(2026, 0, 15))).toBe("2025-01-15")
    expect(monthsAgoISO(1, new Date(2026, 0, 15))).toBe("2025-12-15")
  })

  it("clamps a day the earlier month lacks to its last day", () => {
    expect(monthsAgoISO(3, new Date(2026, 4, 31))).toBe("2026-02-28")
    expect(monthsAgoISO(3, new Date(2028, 4, 31))).toBe("2028-02-29")
    expect(monthsAgoISO(1, new Date(2026, 4, 31))).toBe("2026-04-30")
  })

  it("counts from the local date late in the evening, not the UTC date", () => {
    // 22:30 on Mar 31 in São Paulo is already Apr 1 in UTC.
    vi.useFakeTimers({ toFake: ["Date"] })
    vi.setSystemTime(new Date("2026-04-01T01:30:00Z"))

    expect(monthsAgoISO(1)).toBe("2026-02-28")
  })
})
