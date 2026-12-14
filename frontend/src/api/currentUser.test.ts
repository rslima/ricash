import { describe, it, expect, vi } from "vitest"
import { deleteCurrentUser, getCurrentUser, getSignInMethods, linkSignInMethod } from "./currentUser"
import { apiClient } from "./client"
import type { CurrentUserResource, JsonApiListResponse, JsonApiResponse, SignInMethodResource } from "./types"

vi.mock("./client", () => ({
  apiClient: {
    get: vi.fn(),
    post: vi.fn(),
    delete: vi.fn(),
  },
}))

describe("getCurrentUser", () => {
  it("fetches the signed-in user", async () => {
    const mockResponse: JsonApiResponse<CurrentUserResource> = {
      data: { type: "users", id: "someone", attributes: { admin: true } },
    }
    vi.mocked(apiClient.get).mockResolvedValueOnce(mockResponse)

    const result = await getCurrentUser()

    expect(apiClient.get).toHaveBeenCalledWith("/me")
    expect(result.data.attributes.admin).toBe(true)
  })
})

describe("deleteCurrentUser", () => {
  it("deletes the signed-in user's account", async () => {
    vi.mocked(apiClient.delete).mockResolvedValueOnce(undefined)

    await deleteCurrentUser()

    expect(apiClient.delete).toHaveBeenCalledWith("/me")
  })
})

describe("getSignInMethods", () => {
  it("lists the account's sign-in methods", async () => {
    const google: SignInMethodResource = {
      type: "sign-in-methods",
      id: "google-oauth2",
      attributes: { provider: "google-oauth2", connection: "google-oauth2", social: true },
    }
    const mockResponse: JsonApiListResponse<SignInMethodResource> = { data: [google] }
    vi.mocked(apiClient.get).mockResolvedValueOnce(mockResponse)

    await expect(getSignInMethods()).resolves.toEqual([google])
    expect(apiClient.get).toHaveBeenCalledWith("/me/sign-in-methods")
  })
})

describe("linkSignInMethod", () => {
  it("sends the other sign-in's access token", async () => {
    vi.mocked(apiClient.post).mockResolvedValueOnce(undefined)

    await linkSignInMethod("other-token")

    expect(apiClient.post).toHaveBeenCalledWith("/me/sign-in-methods", { accessToken: "other-token" })
  })
})
