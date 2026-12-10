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

variable "eodhd_daily_call_limit" {
  description = "The EODHD plan's daily API call limit (dailyRateLimit from EODHD's /api/user endpoint): 100,000 on EOD Historical Data, 20 on the free plan. The quota alert fires at 80% of it"
  type        = number
  default     = 100000

  validation {
    condition     = var.eodhd_daily_call_limit > 0
    error_message = "eodhd_daily_call_limit must be positive."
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

variable "grafana_otlp_endpoint" {
  description = "Grafana Cloud OTLP gateway (stack > OpenTelemetry > Configure), e.g. https://otlp-gateway-prod-us-west-0.grafana.net/otlp"
  type        = string

  validation {
    condition     = can(regex("^https://", var.grafana_otlp_endpoint))
    error_message = "grafana_otlp_endpoint must be the stack's https:// OTLP gateway URL, ending in /otlp."
  }
}

variable "grafana_otlp_instance_id" {
  description = "Grafana Cloud stack instance ID, shown next to the OTLP endpoint"
  type        = string

  validation {
    condition     = can(regex("^[0-9]+$", var.grafana_otlp_instance_id))
    error_message = "grafana_otlp_instance_id must be the stack's numeric instance ID."
  }
}

variable "grafana_otlp_token" {
  description = "Grafana Cloud access policy token with metrics, logs and traces write scopes"
  type        = string
  sensitive   = true

  validation {
    condition     = length(trimspace(var.grafana_otlp_token)) > 0
    error_message = "grafana_otlp_token must be set: without it Grafana Cloud rejects every export."
  }
}

variable "grafana_url" {
  description = "Grafana Cloud stack URL, e.g. https://ricash.grafana.net: Terraform manages the alert rules and dashboard there (grafana.tf)"
  type        = string

  validation {
    condition     = can(regex("^https://[^/]+/?$", var.grafana_url))
    error_message = "grafana_url must be the stack's https:// URL, without a path."
  }
}

variable "grafana_service_account_token" {
  description = "Token of a Grafana service account with the Editor role (stack > Administration > Users and access > Service accounts)"
  type        = string
  sensitive   = true

  validation {
    condition     = length(trimspace(var.grafana_service_account_token)) > 0
    error_message = "grafana_service_account_token must be set: Terraform cannot manage the Grafana alert rules and dashboard without it."
  }
}

variable "grafana_metrics_datasource_uid" {
  description = "UID of the stack's Prometheus data source (Connections > Data sources > the -prom one: the UID ends its URL)"
  type        = string
  default     = "grafanacloud-prom"
}

variable "grafana_logs_datasource_uid" {
  description = "UID of the stack's Loki data source (Connections > Data sources > the -logs one: the UID ends its URL)"
  type        = string
  default     = "grafanacloud-logs"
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
