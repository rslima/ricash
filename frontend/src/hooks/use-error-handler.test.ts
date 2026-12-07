import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { renderHook } from "@testing-library/react"
import { toast, type Action, type ExternalToast } from "sonner"
import { ApiError } from "@/api/client"
import { useErrorHandler } from "./use-error-handler"

vi.mock("sonner", () => ({ toast: { error: vi.fn(), success: vi.fn() } }))

const REQUEST_ID = "0193a7c2-4b5e-7f2a-9c3d-1e2f3a4b5c6d"

describe("useErrorHandler", () => {
  beforeEach(() => {
    vi.spyOn(console, "error").mockImplementation(() => {})
  })

  function handle(error: unknown, operationKey?: string) {
    const { result } = renderHook(() => useErrorHandler())
    result.current(error, operationKey)
  }

  function toastOptions(): ExternalToast {
    return vi.mocked(toast.error).mock.calls[0]?.[1] as ExternalToast
  }

  it("shows the server's validation detail under the localized title", () => {
    handle(new ApiError(400, "x", undefined, "Transaction is not balanced for currency USD"), "createFailed")

    expect(toast.error).toHaveBeenCalledWith("Failed to create. Please try again.",
      { description: "Transaction is not balanced for currency USD" })
  })

  it("shows the conflict detail", () => {
    handle(new ApiError(409, "x", undefined, "Account acct-1 has transactions"), "deleteFailed")

    expect(toast.error).toHaveBeenCalledWith("This operation conflicts with existing data.",
      { description: "Account acct-1 has transactions" })
  })

  it("falls back to the plain message when there is no detail", () => {
    handle(new ApiError(400, "Request failed"), "updateFailed")

    expect(toast.error).toHaveBeenCalledWith("Failed to save changes. Please try again.", undefined)
  })

  it("leaves 401s to session recovery", () => {
    handle(new ApiError(401, "Unauthorized", undefined, undefined, REQUEST_ID), "fetchFailed")

    expect(toast.error).not.toHaveBeenCalled()
  })

  it("keeps the generic server-error message for 5xx", () => {
    handle(new ApiError(503, "x", undefined, "internal detail"), "fetchFailed")

    expect(toast.error).toHaveBeenCalledWith("A server error occurred. Please try again later.", undefined)
  })

  it("shows no request id for a failure that never reached the API", () => {
    handle(new TypeError("Failed to fetch"), "fetchFailed")

    expect(toast.error).toHaveBeenCalledWith("Failed to load data. Please try again.")
  })

  describe("with a request id", () => {
    const writeText = vi.fn<(text: string) => Promise<void>>()

    beforeEach(() => {
      Object.defineProperty(navigator, "clipboard", { value: { writeText }, configurable: true })
    })

    afterEach(() => {
      Reflect.deleteProperty(navigator, "clipboard")
    })

    function clickCopy() {
      const action = toastOptions().action as Action
      action.onClick({} as Parameters<Action["onClick"]>[0])
    }

    it("shows the request id on a server error, and not the server's detail", () => {
      handle(new ApiError(500, "x", undefined, "internal detail", REQUEST_ID), "fetchFailed")

      expect(toast.error).toHaveBeenCalledWith("A server error occurred. Please try again later.",
        expect.objectContaining({ description: `Error ID: ${REQUEST_ID}` }))
    })

    it("puts the request id on its own line under the server's detail", () => {
      handle(new ApiError(400, "x", undefined, "name: must not be blank", REQUEST_ID), "createFailed")

      expect(toastOptions().description).toBe(`name: must not be blank\nError ID: ${REQUEST_ID}`)
    })

    it.each([403, 404, 409, 422])("shows the request id on a %i", (status) => {
      handle(new ApiError(status, "x", undefined, undefined, REQUEST_ID), "deleteFailed")

      expect(toastOptions().description).toBe(`Error ID: ${REQUEST_ID}`)
    })

    it("copies the request id and confirms it", async () => {
      writeText.mockResolvedValueOnce(undefined)
      handle(new ApiError(500, "x", undefined, undefined, REQUEST_ID), "fetchFailed")

      expect((toastOptions().action as Action).label).toBe("Copy ID")
      clickCopy()

      expect(writeText).toHaveBeenCalledWith(REQUEST_ID)
      await vi.waitFor(() => expect(toast.success).toHaveBeenCalledWith("Error ID copied"))
    })

    it("shows the request id again when copying fails", async () => {
      writeText.mockRejectedValueOnce(new DOMException("Denied", "NotAllowedError"))
      handle(new ApiError(500, "x", undefined, undefined, REQUEST_ID), "fetchFailed")

      clickCopy()

      await vi.waitFor(() => expect(toast.error).toHaveBeenLastCalledWith("Couldn't copy the error ID",
        { description: `Error ID: ${REQUEST_ID}` }))
    })

    it("offers no copy button without a clipboard", () => {
      Reflect.deleteProperty(navigator, "clipboard")
      handle(new ApiError(500, "x", undefined, undefined, REQUEST_ID), "fetchFailed")

      expect(toastOptions()).toEqual({ description: `Error ID: ${REQUEST_ID}` })
    })
  })
})
