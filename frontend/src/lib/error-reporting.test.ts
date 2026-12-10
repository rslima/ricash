import { afterEach, beforeEach, describe, expect, it, vi, type MockInstance } from "vitest"
import { ApiError, apiClient } from "@/api/client"
import {
  MAX_REPORTS_PER_PAGE,
  installGlobalErrorReporting,
  reportClientError,
  resetErrorReportingForTests,
} from "./error-reporting"

let post: MockInstance

beforeEach(() => {
  resetErrorReportingForTests()
  apiClient.setAccessToken("token")
  post = vi.spyOn(apiClient, "post").mockResolvedValue({})
  window.history.pushState({}, "", "/ledgers/home/transactions?description=Groceries#row-3")
})

afterEach(() => {
  apiClient.setAccessToken(null)
  vi.restoreAllMocks()
  window.history.pushState({}, "", "/")
})

function sentReport(call = 0) {
  return post.mock.calls[call]?.[1] as Record<string, unknown>
}

describe("reportClientError", () => {
  it("sends the error with the route as a path alone", () => {
    const error = new TypeError("Cannot read properties of undefined (reading 'balance')")

    reportClientError("RENDER", error)

    expect(post).toHaveBeenCalledWith("/client-errors", {
      kind: "RENDER",
      message: "TypeError: Cannot read properties of undefined (reading 'balance')",
      stack: error.stack,
      route: "/ledgers/home/transactions",
      release: __APP_RELEASE__,
      platform: "web",
    }, { keepalive: true })
  })

  it("sends nothing without a signed-in user", () => {
    apiClient.setAccessToken(null)

    reportClientError("RENDER", new Error("boom"))

    expect(post).not.toHaveBeenCalled()
  })

  it("reports a message once per page load, whatever kind it arrives as", () => {
    reportClientError("CHUNK_LOAD", new TypeError("Failed to fetch dynamically imported module"))
    reportClientError("RENDER", new TypeError("Failed to fetch dynamically imported module"))
    reportClientError("RENDER", new TypeError("Failed to fetch dynamically imported module"))

    expect(post).toHaveBeenCalledTimes(1)
    expect(sentReport().kind).toBe("CHUNK_LOAD")
  })

  it(`stops after ${MAX_REPORTS_PER_PAGE} reports`, () => {
    for (let i = 0; i < MAX_REPORTS_PER_PAGE + 5; i++) {
      reportClientError("UNHANDLED", new Error(`error ${i}`))
    }

    expect(post).toHaveBeenCalledTimes(MAX_REPORTS_PER_PAGE)
  })

  it("skips API errors, which the backend logged already", () => {
    reportClientError("UNHANDLED", new ApiError(409, "Account 'Groceries' already exists"))

    expect(post).not.toHaveBeenCalled()
  })

  it("drops query strings and fragments from URLs in the message and stack", () => {
    const error = new Error("No state in https://ricash.app/callback?code=secret-code&state=xyz")
    error.stack = "Error: No state\n    at handle (https://ricash.app/assets/index.js#frag:1:2)"

    reportClientError("RENDER", error)

    expect(sentReport().message).toBe("Error: No state in https://ricash.app/callback")
    expect(sentReport().stack).toBe("Error: No state\n    at handle (https://ricash.app/assets/index.js)")
  })

  it("describes a thrown non-Error value by its type, never its content", () => {
    reportClientError("UNHANDLED", { account: "Groceries", amount: 1234.56 })

    expect(sentReport().message).toBe("Non-Error value thrown (object)")
    expect(sentReport().stack).toBeUndefined()
  })

  it("sends no stack for token renewal errors", () => {
    reportClientError("AUTH", new Error("login_required"))

    expect(sentReport()).toMatchObject({ kind: "AUTH", message: "Error: login_required", stack: undefined })
  })

  it("cuts long text to the backend's limits", () => {
    const error = new Error("m".repeat(600))
    error.stack = "s".repeat(5000)

    reportClientError("RENDER", error)

    expect(sentReport().message).toHaveLength(500)
    expect(sentReport().stack).toHaveLength(4000)
  })

  it("ignores browser noise", () => {
    reportClientError("UNHANDLED", "ResizeObserver loop completed with undelivered notifications.")
    reportClientError("UNHANDLED", "Script error.")

    expect(post).not.toHaveBeenCalled()
  })

  it("swallows a failed report", async () => {
    post.mockRejectedValue(new Error("offline"))

    expect(() => reportClientError("RENDER", new Error("boom"))).not.toThrow()
    await Promise.resolve()
    expect(post).toHaveBeenCalledTimes(1)
  })
})

describe("installGlobalErrorReporting", () => {
  function fakeWindow() {
    return new EventTarget() as unknown as Window
  }

  it("reports uncaught exceptions and unhandled rejections", () => {
    const target = fakeWindow()
    installGlobalErrorReporting(target)

    target.dispatchEvent(new ErrorEvent("error", { error: new Error("uncaught"), message: "uncaught" }))
    target.dispatchEvent(Object.assign(new Event("unhandledrejection"), { reason: new Error("rejected") }))

    expect(post).toHaveBeenCalledTimes(2)
    expect(sentReport(0)).toMatchObject({ kind: "UNHANDLED", message: "Error: uncaught" })
    expect(sentReport(1)).toMatchObject({ kind: "UNHANDLED", message: "Error: rejected" })
  })

  it("stops when uninstalled", () => {
    const target = fakeWindow()
    const uninstall = installGlobalErrorReporting(target)

    uninstall()
    target.dispatchEvent(new ErrorEvent("error", { error: new Error("uncaught") }))

    expect(post).not.toHaveBeenCalled()
  })
})
