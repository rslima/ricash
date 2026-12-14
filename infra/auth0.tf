resource "auth0_resource_server" "ricash_api" {
  name       = "Ricash API"
  identifier = var.auth0_api_audience

  signing_alg                                     = "RS256"
  allow_offline_access                            = true
  token_lifetime                                  = 86400
  skip_consent_for_verifiable_first_party_clients = true
}

resource "auth0_client" "ricash_spa" {
  name            = "ricash-frontend"
  app_type        = "spa"
  oidc_conformant = true

  # Production only: dev signs in through Keycloak, never this client.
  # /link-callback is where signing in with a second method, to link it to
  # the account from Settings, returns (frontend/src/lib/sign-in-linking.ts).
  callbacks = [
    "https://${var.app_domain}/callback",
    "https://${var.app_domain}/link-callback",
  ]
  allowed_logout_urls = ["https://${var.app_domain}"]
  web_origins         = ["https://${var.app_domain}"]

  jwt_configuration {
    alg = "RS256"
  }

  grant_types = [
    "authorization_code",
    "refresh_token",
  ]

  refresh_token {
    rotation_type       = "rotating"
    expiration_type     = "expiring"
    token_lifetime      = 2592000 # 30 days
    idle_token_lifetime = 1296000 # 15 days
  }
}

resource "auth0_action" "add_claims" {
  name    = "Add custom claims"
  runtime = "node22"

  supported_triggers {
    id      = "post-login"
    version = "v3"
  }

  code = <<-EOT
    exports.onExecutePostLogin = async (event, api) => {
      const namespace = "https://ricash.app";

      // The API keys users by sub, but moves a user created before it did so
      // (keyed by preferred_username, usually the email) to their sub on their
      // first request. An unverified email is only a claim: anyone can sign
      // up for a password account with someone else's address, and would
      // then take over that user's old account. Google sign-ins arrive
      // verified.
      if (!event.user.email_verified) {
        api.access.deny(event.request.language?.startsWith("pt")
          ? "Confirme seu e-mail pelo link que enviamos e entre novamente."
          : "Confirm your email address with the link we sent, then sign in again.");
        return;
      }

      // Add preferred_username claim
      const username = event.user.username || event.user.email;
      api.accessToken.setCustomClaim("preferred_username", username);
      api.idToken.setCustomClaim("preferred_username", username);

      // Add roles claim
      const roles = event.authorization?.roles || [];
      api.accessToken.setCustomClaim(namespace + "/roles", roles);
      api.idToken.setCustomClaim(namespace + "/roles", roles);
    };
  EOT

  deploy = true
}

# The API reads roles from the claim the action above sets
# (ricash.security.jwt.roles-claim in application-prod.yml). "admin" unlocks the
# admin-only endpoints: POST /v1/exchange-rates/refetch. A role change reaches
# the API with the user's next access token; signing in again forces one.
resource "auth0_role" "admin" {
  name        = "admin"
  description = "Ricash administrators: may run the admin-only API endpoints"
}

resource "auth0_user_role" "admin" {
  for_each = toset(var.auth0_admin_user_ids)

  user_id = each.value
  role_id = auth0_role.admin.id
}

# The API's own Management API client, for the signed-in user's own Auth0
# user only: deleting it when they delete their Ricash account (DELETE /v1/me,
# delete:users), linking a second sign-in method to it (POST
# /v1/me/sign-in-methods, update:users) and listing its sign-in methods (GET
# /v1/me/sign-in-methods, read:users). The API fetches a client-credentials
# token per call (AUTH0_MANAGEMENT_CLIENT_ID/SECRET in app.tf, required by
# application-prod.yml: the API does not start without them).
resource "auth0_client" "ricash_api_management" {
  name        = "ricash-api-management"
  description = "The Ricash API: deletes, links and lists the signed-in user's sign-in identities"
  app_type    = "non_interactive"
  grant_types = ["client_credentials"]
}

resource "auth0_client_credentials" "ricash_api_management" {
  client_id             = auth0_client.ricash_api_management.id
  authentication_method = "client_secret_post"
}

resource "auth0_client_grant" "ricash_api_management" {
  client_id = auth0_client.ricash_api_management.id
  audience  = "https://${var.auth0_domain}/api/v2/"
  scopes    = ["delete:users", "update:users", "read:users"]
}

resource "auth0_trigger_actions" "post_login" {
  trigger = "post-login"

  actions {
    id           = auth0_action.add_claims.id
    display_name = auth0_action.add_claims.name
  }
}
