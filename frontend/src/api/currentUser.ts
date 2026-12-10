import { apiClient } from "./client"
import type { CurrentUserResource, JsonApiResponse } from "./types"

/** The signed-in user, including whether they hold the admin role. */
export async function getCurrentUser(): Promise<JsonApiResponse<CurrentUserResource>> {
  return apiClient.get("/me")
}

/**
 * Deletes the signed-in user's account: every ledger, their manual exchange
 * rates and the sign-in identity they used. Other sign-in methods are other
 * accounts.
 */
export async function deleteCurrentUser(): Promise<void> {
  return apiClient.delete("/me")
}
