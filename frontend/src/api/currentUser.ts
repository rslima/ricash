import { apiClient } from "./client"
import type { CurrentUserResource, JsonApiListResponse, JsonApiResponse, SignInMethodResource } from "./types"

/** The signed-in user, including whether they hold the admin role. */
export async function getCurrentUser(): Promise<JsonApiResponse<CurrentUserResource>> {
  return apiClient.get("/me")
}

/**
 * Deletes the signed-in user's account: every ledger, their manual exchange
 * rates and their user at the identity provider, with every sign-in method
 * linked to it. A sign-in method that is not linked is another account.
 */
export async function deleteCurrentUser(): Promise<void> {
  return apiClient.delete("/me")
}

/** The ways to sign in to the account. Empty where the API does not manage the identity provider (development). */
export async function getSignInMethods(): Promise<SignInMethodResource[]> {
  const document: JsonApiListResponse<SignInMethodResource> = await apiClient.get("/me/sign-in-methods")
  return document.data
}

/**
 * Links another sign-in method to the account, proven by the access token of
 * a sign-in with it just now (lib/sign-in-linking). Its account's ledgers and
 * manual exchange rates move into this one.
 */
export async function linkSignInMethod(accessToken: string): Promise<void> {
  return apiClient.post("/me/sign-in-methods", { accessToken })
}
