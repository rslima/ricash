import { describe, it, expect, vi } from "vitest"
import { deleteCurrentUser, getCurrentUser } from "./currentUser"
import { apiClient } from "./client"
import type { CurrentUserResource, JsonApiResponse } from "./types"

vi.mock("./client", () => ({
  apiClient: {
    get: vi.fn(),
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
