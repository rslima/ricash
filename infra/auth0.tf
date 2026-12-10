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
  callbacks           = ["https://${var.app_domain}/callback"]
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

resource "auth0_trigger_actions" "post_login" {
  trigger = "post-login"

  actions {
    id           = auth0_action.add_claims.id
    display_name = auth0_action.add_claims.name
  }
}
