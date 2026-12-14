import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { waitFor } from "@testing-library/react"
import { useAuth as useOidcAuth } from "react-oidc-context"
import { toast } from "sonner"
import { renderWithProviders } from "@/test/test-utils"
import { ApiError } from "@/api/client"
import { linkSignInMethod } from "@/api/currentUser"
import { completeLinkingSignIn, refreshSessionAfterLinking } from "@/lib/sign-in-linking"
import { LinkCallback } from "./LinkCallback"

vi.mock("react-oidc-context", () => ({ useAuth: vi.fn() }))
vi.mock("@/api/currentUser", () => ({ linkSignInMethod: vi.fn() }))
vi.mock("@/lib/sign-in-linking", () => ({
  completeLinkingSignIn: vi.fn(),
  refreshSessionAfterLinking: vi.fn(),
}))
vi.mock("sonner", () => ({ toast: { error: vi.fn(), success: vi.fn() } }))

function mockOidcAuth(overrides: Record<string, unknown> = {}) {
  vi.mocked(useOidcAuth).mockReturnValue({
    isLoading: false,
    isAuthenticated: true,
    user: { profile: { sub: "auth0|me" } },
    ...overrides,
  } as unknown as ReturnType<typeof useOidcAuth>)
}

beforeEach(() => {
  vi.clearAllMocks()
  window.history.pushState({}, "", "/link-callback?code=c&state=s")
})

afterEach(() => {
  window.history.pushState({}, "", "/")
})

describe("LinkCallback", () => {
  it("links the other sign-in, renews the session and returns to Settings", async () => {
    mockOidcAuth()
    vi.mocked(completeLinkingSignIn).mockResolvedValueOnce("other-token")
    vi.mocked(linkSignInMethod).mockResolvedValueOnce(undefined)
    vi.mocked(refreshSessionAfterLinking).mockResolvedValueOnce(false)

    renderWithProviders(<LinkCallback />)

    await waitFor(() => expect(window.location.pathname).toBe("/settings"))
    expect(linkSignInMethod).toHaveBeenCalledWith("other-token")
    expect(refreshSessionAfterLinking).toHaveBeenCalledWith("auth0|me")
    expect(toast.success).toHaveBeenCalledWith("Sign-in method linked")
  })

  it("stays put while the session renewal leaves for the sign-in page", async () => {
    mockOidcAuth()
    vi.mocked(completeLinkingSignIn).mockResolvedValueOnce("other-token")
    vi.mocked(linkSignInMethod).mockResolvedValueOnce(undefined)
    vi.mocked(refreshSessionAfterLinking).mockResolvedValueOnce(true)

    renderWithProviders(<LinkCallback />)

    await waitFor(() => expect(refreshSessionAfterLinking).toHaveBeenCalled())
    expect(window.location.pathname).toBe("/link-callback")
  })

  it("shows the API's refusal and returns to Settings", async () => {
    mockOidcAuth()
    vi.mocked(completeLinkingSignIn).mockResolvedValueOnce("other-token")
    vi.mocked(linkSignInMethod).mockRejectedValueOnce(
      new ApiError(409, "Conflict", undefined, "This sign-in method cannot be linked to your account")
    )

    renderWithProviders(<LinkCallback />)

    await waitFor(() => expect(window.location.pathname).toBe("/settings"))
    expect(toast.error).toHaveBeenCalled()
    expect(refreshSessionAfterLinking).not.toHaveBeenCalled()
  })

  it("waits for the app's session to load before redeeming the response", () => {
    mockOidcAuth({ isLoading: true, user: undefined })

    renderWithProviders(<LinkCallback />)

    expect(completeLinkingSignIn).not.toHaveBeenCalled()
  })
})
