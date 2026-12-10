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
  # App-platform resources (the alert receiver) live in the stack's
  # namespace, stacks-<id>; without it they target the OSS default namespace,
  # which Grafana Cloud refuses with a 403. The OTLP gateway's instance ID is
  # that stack ID.
  stack_id = tonumber(var.grafana_otlp_instance_id)
}
