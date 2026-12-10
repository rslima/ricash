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
}))

vi.mock("sonner", () => ({ toast: { error: vi.fn(), success: vi.fn() } }))

import { useAuth } from "@/contexts/AuthContext"

describe("Settings", () => {
  let logout: () => void

  beforeEach(() => {
    logout = vi.fn()
    vi.mocked(useAuth).mockReturnValue(
      mockUseAuth({ isAuthenticated: true, user: mockAuthenticatedUser, accessToken: "test-token", logout })
    )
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
})
