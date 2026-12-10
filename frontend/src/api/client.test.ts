import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { ApiError } from "./client"

// We need to test ApiError and mock fetch for API client tests
describe("ApiError", () => {
  it("creates error with status and message", () => {
    const error = new ApiError(404, "Not Found")

    expect(error.status).toBe(404)
    expect(error.message).toBe("Not Found")
    expect(error.name).toBe("ApiError")
  })

  it("creates error with data", () => {
    const data = { errors: [{ detail: "Resource not found" }] }
    const error = new ApiError(404, "Not Found", data)

    expect(error.status).toBe(404)
    expect(error.data).toEqual(data)
  })

  it("is instance of Error", () => {
    const error = new ApiError(500, "Internal Server Error")

    expect(error).toBeInstanceOf(Error)
    expect(error).toBeInstanceOf(ApiError)
  })
})

describe("ApiClient", () => {
  let mockFetch: ReturnType<typeof vi.fn>

  beforeEach(() => {
    mockFetch = vi.fn()
    vi.stubGlobal("fetch", mockFetch)
  })

  afterEach(() => {
    vi.unstubAllGlobals()
    vi.unstubAllEnvs()
    vi.resetModules()
  })

  it("builds URL with params", async () => {
    mockFetch.mockResolvedValueOnce({
      ok: true,
      json: () => Promise.resolve({ data: [] }),
    })

    // Import fresh instance
    const { apiClient } = await import("./client")
    await apiClient.get("/test", { page: 1, size: 10 })

    expect(mockFetch).toHaveBeenCalledWith(
      expect.stringContaining("page=1"),
      expect.any(Object)
    )
    expect(mockFetch).toHaveBeenCalledWith(
      expect.stringContaining("size=10"),
      expect.any(Object)
    )
  })

  it("skips undefined params", async () => {
    mockFetch.mockResolvedValueOnce({
      ok: true,
      json: () => Promise.resolve({ data: [] }),
    })

    const { apiClient } = await import("./client")
    await apiClient.get("/test", { page: 1, size: undefined })

    const calledUrl = mockFetch.mock.calls[0]?.[0] as string
    expect(calledUrl).toContain("page=1")
    expect(calledUrl).not.toContain("size=")
  })

  it("sets authorization header when token is set", async () => {
    mockFetch.mockResolvedValueOnce({
      ok: true,
      json: () => Promise.resolve({ data: [] }),
    })

    const { apiClient } = await import("./client")
    apiClient.setAccessToken("test-token")
    await apiClient.get("/test")

    expect(mockFetch).toHaveBeenCalledWith(
      expect.any(String),
      expect.objectContaining({
        headers: expect.objectContaining({
          Authorization: "Bearer test-token",
        }),
      })
    )
  })

  it("sets JSON:API content type headers", async () => {
    mockFetch.mockResolvedValueOnce({
      ok: true,
      json: () => Promise.resolve({ data: [] }),
    })

    const { apiClient } = await import("./client")
    await apiClient.get("/test")

    expect(mockFetch).toHaveBeenCalledWith(
      expect.any(String),
      expect.objectContaining({
        headers: expect.objectContaining({
          "Content-Type": "application/vnd.api+json",
          Accept: "application/vnd.api+json",
        }),
      })
    )
  })

  it("throws ApiError on non-ok response", async () => {
    mockFetch
      .mockResolvedValueOnce({
        ok: false,
        status: 404,
        headers: new Headers(),
        json: () => Promise.resolve({ message: "Not Found" }),
      })
      .mockResolvedValueOnce({
        ok: false,
        status: 404,
        headers: new Headers(),
        json: () => Promise.resolve({ message: "Not Found" }),
      })

    const { apiClient } = await import("./client")

    await expect(apiClient.get("/test")).rejects.toThrow("Not Found")
    await expect(apiClient.get("/test")).rejects.toMatchObject({
      status: 404,
    })
  })

  it("carries the JSON:API error details", async () => {
    mockFetch.mockResolvedValueOnce({
      ok: false,
      status: 400,
      headers: new Headers(),
      json: () => Promise.resolve({
        errors: [
          { status: "400", title: "Bad Request", detail: "currency: must be a 3-letter uppercase currency code, e.g. USD" },
          { status: "400", title: "Bad Request", detail: "name: must not be blank" },
        ],
      }),
    })

    const { apiClient, ApiError: FreshApiError } = await import("./client")
    const error = await apiClient.post("/test", {}).catch((e: unknown) => e)

    expect(error).toBeInstanceOf(FreshApiError)
    expect(error).toMatchObject({
      status: 400,
      message: "currency: must be a 3-letter uppercase currency code, e.g. USD",
      detail: "currency: must be a 3-letter uppercase currency code, e.g. USD\nname: must not be blank",
    })
  })

  it("leaves detail undefined for a body without JSON:API errors", async () => {
    mockFetch.mockResolvedValueOnce({
      ok: false,
      status: 502,
      headers: new Headers(),
      json: () => Promise.reject(new SyntaxError("not JSON")),
    })

    const { apiClient } = await import("./client")
    const error = await apiClient.get("/test").catch((e: unknown) => e)

    expect(error).toMatchObject({ status: 502, message: "Request failed", detail: undefined, requestId: undefined })
  })

  it("carries the request id from the X-Request-Id header", async () => {
    mockFetch.mockResolvedValueOnce({
      ok: false,
      status: 500,
      headers: new Headers({ "X-Request-Id": "req-from-header" }),
      json: () => Promise.resolve({ errors: [{ id: "req-from-body", status: "500", detail: "Unexpected error" }] }),
    })

    const { apiClient } = await import("./client")
    const error = await apiClient.get("/test").catch((e: unknown) => e)

    expect(error).toMatchObject({ status: 500, requestId: "req-from-header" })
  })

  it("falls back to the JSON:API error id when the header is not readable", async () => {
    mockFetch.mockResolvedValueOnce({
      ok: false,
      status: 409,
      headers: new Headers(),
      json: () => Promise.resolve({ errors: [{ id: "req-from-body", status: "409", detail: "Slug taken" }] }),
    })

    const { apiClient } = await import("./client")
    const error = await apiClient.post("/test", {}).catch((e: unknown) => e)

    expect(error).toMatchObject({ status: 409, requestId: "req-from-body" })
  })

  it("carries the request id of a body-less error response", async () => {
    mockFetch.mockResolvedValueOnce({
      ok: false,
      status: 403,
      headers: new Headers({ "X-Request-Id": "req-no-body" }),
      json: () => Promise.reject(new SyntaxError("Unexpected end of JSON input")),
    })

    const { apiClient } = await import("./client")
    const error = await apiClient.get("/test").catch((e: unknown) => e)

    expect(error).toMatchObject({ status: 403, message: "Request failed", requestId: "req-no-body" })
  })

  it("carries the error detail from a failed download", async () => {
    mockFetch.mockResolvedValueOnce({
      ok: false,
      status: 404,
      headers: new Headers(),
      json: () => Promise.resolve({ errors: [{ detail: "Account not found: acct-9" }] }),
    })

    const { apiClient } = await import("./client")
    const error = await apiClient.getBlob("/export").catch((e: unknown) => e)

    expect(error).toMatchObject({ status: 404, message: "Account not found: acct-9", detail: "Account not found: acct-9" })
  })

  it("handles 204 No Content response", async () => {
    mockFetch.mockResolvedValueOnce({
      ok: true,
      status: 204,
    })

    const { apiClient } = await import("./client")
    const result = await apiClient.delete("/test/1")

    expect(result).toEqual({})
  })

  it("makes POST request with body", async () => {
    mockFetch.mockResolvedValueOnce({
      ok: true,
      json: () => Promise.resolve({ data: { id: "1" } }),
    })

    const { apiClient } = await import("./client")
    await apiClient.post("/test", { name: "Test" })

    expect(mockFetch).toHaveBeenCalledWith(
      expect.any(String),
      expect.objectContaining({
        method: "POST",
        body: JSON.stringify({ name: "Test" }),
      })
    )
  })

  it("keeps a same-origin POST alive when asked", async () => {
    mockFetch.mockResolvedValue({ ok: true, status: 204 })

    const { apiClient } = await import("./client")
    await apiClient.post("/test", { name: "Test" }, { keepalive: true })
    await apiClient.post("/test", { name: "Test" })

    expect(mockFetch.mock.calls[0]?.[1]).toMatchObject({ keepalive: true })
    expect(mockFetch.mock.calls[1]?.[1]).not.toHaveProperty("keepalive")
  })

  it("sends a cross-origin POST without keepalive, which would need a preflight", async () => {
    vi.stubEnv("VITE_API_BASE_URL", "https://api.example.com/v1")
    mockFetch.mockResolvedValue({ ok: true, status: 204 })

    const { apiClient } = await import("./client")
    await apiClient.post("/test", { name: "Test" }, { keepalive: true })

    expect(mockFetch).toHaveBeenCalledWith("https://api.example.com/v1/test", expect.any(Object))
    expect(mockFetch.mock.calls[0]?.[1]).not.toHaveProperty("keepalive")
  })

  it("makes PATCH request with body", async () => {
    mockFetch.mockResolvedValueOnce({
      ok: true,
      json: () => Promise.resolve({ data: { id: "1" } }),
    })

    const { apiClient } = await import("./client")
    await apiClient.patch("/test/1", { name: "Updated" })

    expect(mockFetch).toHaveBeenCalledWith(
      expect.any(String),
      expect.objectContaining({
        method: "PATCH",
        body: JSON.stringify({ name: "Updated" }),
      })
    )
  })

  it("makes DELETE request", async () => {
    mockFetch.mockResolvedValueOnce({
      ok: true,
      status: 204,
    })

    const { apiClient } = await import("./client")
    await apiClient.delete("/test/1")

    expect(mockFetch).toHaveBeenCalledWith(
      expect.any(String),
      expect.objectContaining({
        method: "DELETE",
      })
    )
  })
})
