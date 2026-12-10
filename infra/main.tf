provider "digitalocean" {
  token = var.do_token
}

provider "auth0" {
  domain        = var.auth0_domain
  client_id     = var.auth0_client_id
  client_secret = var.auth0_client_secret
}

provider "grafana" {
  url  = var.grafana_url
  auth = var.grafana_service_account_token
}
