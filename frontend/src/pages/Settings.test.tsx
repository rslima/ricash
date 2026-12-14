import { describe, it, expect, vi, beforeEach, afterEach } from "vitest"
import { screen, waitFor } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { QueryClient } from "@tanstack/react-query"
import { Settings } from "./Settings"
import * as currentUserApi from "@/api/currentUser"
import { ApiError } from "@/api/client"
import { renderWithProviders, mockUseAuth, mockAuthenticatedUser } from "@/test/test-utils"

vi.mock("@/contexts/AuthContext", () => ({
  useAuth: vi.fn(),
}))

vi.mock("@/contexts/ThemeContext", () => ({
  useTheme: () => ({ theme: "system", resolvedTheme: "light", setTheme: vi.fn() }),
}))

vi.mock("@/api/currentUser", () => ({
  getCurrentUser: vi.fn(),
  deleteCurrentUser: vi.fn(),
  getSignInMethods: vi.fn(),
}))

vi.mock("@/lib/sign-in-linking", () => ({ startLinkingSignIn: vi.fn() }))

vi.mock("@/lib/capacitor", () => ({ isNativePlatform: vi.fn(() => false) }))

vi.mock("sonner", () => ({ toast: { error: vi.fn(), success: vi.fn() } }))

import { useAuth } from "@/contexts/AuthContext"
import { startLinkingSignIn } from "@/lib/sign-in-linking"
import { isNativePlatform } from "@/lib/capacitor"

describe("Settings", () => {
  let logout: () => void

  beforeEach(() => {
    logout = vi.fn()
    vi.mocked(useAuth).mockReturnValue(
      mockUseAuth({ isAuthenticated: true, user: mockAuthenticatedUser, accessToken: "test-token", logout })
    )
    vi.mocked(currentUserApi.getSignInMethods).mockResolvedValue([])
    vi.mocked(isNativePlatform).mockReturnValue(false)
  })

  afterEach(() => {
    vi.restoreAllMocks()
  })

  async function confirmAccountDeletion() {
    const user = userEvent.setup()
    renderWithProviders(<Settings />)
    await user.click(screen.getByRole("button", { name: "Delete account" }))
    // The phrase is the signed-in user's email.
    await user.type(screen.getByLabelText("Type test@example.com to confirm"), "test@example.com")
    await user.click(screen.getByRole("button", { name: "Delete" }))
  }

  it("deletes the account, clears the cache and signs out", async () => {
    const clear = vi.spyOn(QueryClient.prototype, "clear")
    vi.mocked(currentUserApi.deleteCurrentUser).mockResolvedValueOnce(undefined)

    await confirmAccountDeletion()

    await waitFor(() => expect(logout).toHaveBeenCalledOnce())
    expect(currentUserApi.deleteCurrentUser).toHaveBeenCalledOnce()
    expect(clear).toHaveBeenCalled()
  })

  it("stays signed in when the deletion fails", async () => {
    vi.mocked(currentUserApi.deleteCurrentUser).mockRejectedValueOnce(
      new ApiError(500, "Internal Server Error")
    )

    await confirmAccountDeletion()

    await waitFor(() => expect(currentUserApi.deleteCurrentUser).toHaveBeenCalledOnce())
    expect(logout).not.toHaveBeenCalled()
    // The dialog stays open, so the user can retry.
    expect(screen.getByRole("button", { name: "Delete" })).toBeEnabled()
  })

  describe("sign-in methods", () => {
    it("lists the account's sign-in methods by name", async () => {
      vi.mocked(currentUserApi.getSignInMethods).mockResolvedValue([
        { type: "sign-in-methods", id: "google-oauth2", attributes: { provider: "google-oauth2", connection: "google-oauth2", social: true } },
        {
          type: "sign-in-methods",
          id: "Username-Password-Authentication",
          attributes: { provider: "auth0", connection: "Username-Password-Authentication", social: false },
        },
      ])

      renderWithProviders(<Settings />)

      const list = await screen.findByRole("list", { name: "Sign-in methods" })
      expect(list).toHaveTextContent("Google")
      expect(list).toHaveTextContent("Email and password")
    })

    it("links another method only after the user confirms the merge", async () => {
      const user = userEvent.setup()
      vi.mocked(startLinkingSignIn).mockResolvedValueOnce(undefined)
      renderWithProviders(<Settings />)

      await user.click(screen.getByRole("button", { name: "Link another sign-in method" }))
      expect(startLinkingSignIn).not.toHaveBeenCalled()
      expect(screen.getByText(/ledgers and manual exchange rates move into this one/)).toBeInTheDocument()

      await user.click(screen.getByRole("button", { name: "Continue" }))
      expect(startLinkingSignIn).toHaveBeenCalledOnce()
    })

    it("points the native apps to the web for linking", () => {
      vi.mocked(isNativePlatform).mockReturnValue(true)

      renderWithProviders(<Settings />)

      expect(screen.getByText("To link another sign-in method, open Ricash on the web.")).toBeInTheDocument()
      expect(screen.queryByRole("button", { name: "Link another sign-in method" })).not.toBeInTheDocument()
    })
  })
})
