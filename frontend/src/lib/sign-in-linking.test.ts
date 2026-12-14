import { describe, it, expect, vi, beforeEach } from "vitest"

const { createSigninRequest, processSigninResponse, OidcClient } = vi.hoisted(() => {
  const createSigninRequest = vi.fn()
  const processSigninResponse = vi.fn()
  const OidcClient = vi.fn(function (this: Record<string, unknown>) {
    this.createSigninRequest = createSigninRequest
    this.processSigninResponse = processSigninResponse
  })
  return { createSigninRequest, processSigninResponse, OidcClient }
})

vi.mock("oidc-client-ts", () => ({ OidcClient }))

vi.mock("@/lib/oidc", () => ({
  oidcConfig: { authority: "https://idp.example.com", client_id: "ricash-frontend", redirect_uri: "x", scope: "openid" },
  userManager: {
    signinSilent: vi.fn(),
    removeUser: vi.fn(),
    signinRedirect: vi.fn(),
  },
}))

import { userManager } from "@/lib/oidc"
import { completeLinkingSignIn, refreshSessionAfterLinking, startLinkingSignIn } from "./sign-in-linking"

describe("sign-in linking", () => {
  beforeEach(() => {
    vi.clearAllMocks()
  })

  it("signs in with the other method through its own client, returning to /link-callback and always prompting", async () => {
    createSigninRequest.mockResolvedValueOnce({ url: "https://idp.example.com/authorize?x=1" })
    const assign = vi.fn()
    vi.spyOn(window, "location", "get").mockReturnValue({ ...window.location, assign, origin: "https://ricash.app" })

    await startLinkingSignIn()

    expect(OidcClient).toHaveBeenCalledWith(expect.objectContaining({
      redirect_uri: "https://ricash.app/link-callback",
      prompt: "login",
      loadUserInfo: false,
    }))
    expect(assign).toHaveBeenCalledWith("https://idp.example.com/authorize?x=1")
    vi.restoreAllMocks()
  })

  it("returns the other sign-in's access token without storing it", async () => {
    processSigninResponse.mockResolvedValueOnce({ access_token: "other-token" })

    await expect(completeLinkingSignIn("https://ricash.app/link-callback?code=c&state=s")).resolves.toBe("other-token")
    expect(processSigninResponse).toHaveBeenCalledWith("https://ricash.app/link-callback?code=c&state=s")
  })

  it("fails when the other sign-in returned no access token", async () => {
    processSigninResponse.mockResolvedValueOnce({ access_token: "" })

    await expect(completeLinkingSignIn("https://ricash.app/link-callback")).rejects.toThrow("no access token")
  })

  it("keeps the session when the renewed tokens are still the account's", async () => {
    vi.mocked(userManager.signinSilent).mockResolvedValueOnce({ profile: { sub: "auth0|me" } } as never)

    await expect(refreshSessionAfterLinking("auth0|me")).resolves.toBe(false)
    expect(userManager.signinRedirect).not.toHaveBeenCalled()
  })

  it("signs in again when the renewal answers for someone else", async () => {
    vi.mocked(userManager.signinSilent).mockResolvedValueOnce({ profile: { sub: "google-oauth2|other" } } as never)

    await expect(refreshSessionAfterLinking("auth0|me")).resolves.toBe(true)
    expect(userManager.removeUser).toHaveBeenCalledOnce()
    expect(userManager.signinRedirect).toHaveBeenCalledWith({ prompt: "login", state: { returnTo: "/settings" } })
  })

  it("signs in again when the renewal fails", async () => {
    vi.mocked(userManager.signinSilent).mockRejectedValueOnce(new Error("login_required"))

    await expect(refreshSessionAfterLinking("auth0|me")).resolves.toBe(true)
    expect(userManager.signinRedirect).toHaveBeenCalledOnce()
  })
})
