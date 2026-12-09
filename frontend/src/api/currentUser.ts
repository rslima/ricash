import { apiClient } from "./client"
import type { CurrentUserResource, JsonApiResponse } from "./types"

/** The signed-in user, including whether they hold the admin role. */
export async function getCurrentUser(): Promise<JsonApiResponse<CurrentUserResource>> {
  return apiClient.get("/me")
}
