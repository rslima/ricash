variable "do_token" {
  description = "DigitalOcean API token"
  type        = string
  sensitive   = true
}

variable "do_region" {
  description = "DigitalOcean region"
  type        = string
  default     = "sfo3"
}

variable "auth0_domain" {
  description = "Auth0 tenant domain (e.g. tenant.us.auth0.com)"
  type        = string
}

variable "auth0_client_id" {
  description = "Auth0 Management API client ID (for Terraform provider)"
  type        = string
  sensitive   = true
}

variable "auth0_client_secret" {
  description = "Auth0 Management API client secret (for Terraform provider)"
  type        = string
  sensitive   = true
}

variable "auth0_api_audience" {
  description = "Auth0 API audience identifier (e.g. https://api.ricash.app)"
  type        = string
  default     = "https://api.ricash.app"
}

variable "auth0_admin_user_ids" {
  description = "Auth0 user ids (e.g. google-oauth2|1234567890) given the admin role, which unlocks the admin-only API endpoints"
  type        = list(string)
  default     = []
}

variable "alert_emails" {
  description = "Where platform alerts go (app, uptime and database). DigitalOcean only delivers to verified emails of the team's members"
  type        = list(string)

  validation {
    condition     = length(var.alert_emails) > 0
    error_message = "alert_emails must list at least one address: otherwise every alert goes nowhere."
  }
}

variable "eodhd_api_token" {
  description = "EODHD API token: the API fetches instrument prices and exchange rates with it"
  type        = string
  sensitive   = true

  validation {
    condition     = length(trimspace(var.eodhd_api_token)) > 0
    error_message = "eodhd_api_token must be set: without it production fetches no instrument prices or exchange rates."
  }
}

variable "app_domain" {
  description = "The app's public domain (e.g. ricash.app): Auth0 callbacks, CORS and the frontend's API URL derive from it"
  type        = string

  validation {
    condition     = length(trimspace(var.app_domain)) > 0
    error_message = "app_domain must be set: without it production sign-in, CORS and the frontend's API URL break."
  }
}

variable "environment" {
  description = "Environment name"
  type        = string
  default     = "production"
}
