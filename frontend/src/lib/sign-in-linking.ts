import { OidcClient } from "oidc-client-ts"
import { oidcConfig, userManager } from "@/lib/oidc"

/**
 * Linking a second sign-in method to the account (Settings, web only): the
 * user signs in once more, with the other method, and the API links that
 * sign-in to the account they are in (POST /me/sign-in-methods), moving its
 * data over.
 *
 * The extra sign-in runs through its own OidcClient returning to
 * /link-callback, never through the app's UserManager: its tokens are sent to
 * the API once and never stored, so the session the app runs on stays the one
 * it was. AuthProvider skips its own sign-in callback on that path.
 */
export const LINK_CALLBACK_PATH = "/link-callback"

let linkClient: OidcClient | null = null

function getLinkClient(): OidcClient {
  linkClient ??= new OidcClient({
    ...oidcConfig,
    redirect_uri: `${window.location.origin}${LINK_CALLBACK_PATH}`,
    // Always ask for credentials: the identity provider's session is the
    // account the user is in, which must not answer for the other method.
    prompt: "login",
    loadUserInfo: false,
  })
  return linkClient
}

/** Leaves the app for the identity provider's sign-in page, to sign in with the other method. */
export async function startLinkingSignIn(): Promise<void> {
  const request = await getLinkClient().createSigninRequest({})
  window.location.assign(request.url)
}

/** On /link-callback: the access token of the sign-in just completed with the other method. */
export async function completeLinkingSignIn(url: string = window.location.href): Promise<string> {
  const response = await getLinkClient().processSigninResponse(url)
  if (!response.access_token) {
    throw new Error("The other sign-in returned no access token")
  }
  return response.access_token
}

/**
 * After a link, the identity provider's session belongs to the other sign-in.
 * Renews the app's tokens right away, while it is clear whose they must be:
 * when the renewal fails or answers for someone else, the app signs in again
 * (either method now reaches this account).
 *
 * @returns whether the page is leaving for the sign-in page
 */
export async function refreshSessionAfterLinking(expectedSubject: string): Promise<boolean> {
  try {
    const renewed = await userManager.signinSilent()
    if (renewed?.profile.sub === expectedSubject) {
      return false
    }
  } catch {
    // Signed in again below.
  }
  await userManager.removeUser()
  await userManager.signinRedirect({ prompt: "login", state: { returnTo: "/settings" } })
  return true
}
