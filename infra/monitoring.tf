# Platform alerts: what the app cannot report about itself. App-level alerts
# (failed deploys, restarts, CPU and memory) live in the app spec in app.tf.

# From outside, through the public ingress, like a user. The ingress strips
# the /api prefix, so this reaches the API's /actuator/health (the /actuator
# rule would strip that prefix instead and hit a path that needs sign-in).
# The health endpoint includes the database, so a database outage counts as
# down.
resource "digitalocean_uptime_check" "api_health" {
  name    = "ricash-api-health"
  target  = "${digitalocean_app.ricash.live_url}/api/actuator/health"
  type    = "https"
  regions = ["us_east", "us_west", "eu_west"]
}

# Down from every region, so one region's network blip doesn't page.
resource "digitalocean_uptime_alert" "api_down" {
  name     = "ricash-api-down"
  check_id = digitalocean_uptime_check.api_health.id
  type     = "down_global"
  period   = "2m"

  notifications {
    email = var.alert_emails
  }
}

resource "digitalocean_uptime_alert" "api_slow" {
  name       = "ricash-api-slow"
  check_id   = digitalocean_uptime_check.api_health.id
  type       = "latency"
  comparison = "greater_than"
  threshold  = 2000 # ms
  period     = "10m"

  notifications {
    email = var.alert_emails
  }
}

resource "digitalocean_uptime_alert" "api_certificate" {
  name       = "ricash-api-certificate-expiring"
  check_id   = digitalocean_uptime_check.api_health.id
  type       = "ssl_expiry"
  comparison = "less_than"
  threshold  = 14 # days
  period     = "1h"

  notifications {
    email = var.alert_emails
  }
}

locals {
  # One policy per database metric: [type, threshold %, window].
  database_alerts = {
    cpu    = ["v1/dbaas/alerts/cpu_alerts", 85, "10m"]
    memory = ["v1/dbaas/alerts/memory_utilization_alerts", 90, "10m"]
    disk   = ["v1/dbaas/alerts/disk_utilization_alerts", 80, "5m"]
  }
}

resource "digitalocean_monitor_alert" "database" {
  for_each = local.database_alerts

  description = "ricash-db ${each.key} above ${each.value[1]}%"
  type        = each.value[0]
  compare     = "GreaterThan"
  value       = each.value[1]
  window      = each.value[2]
  entities    = [digitalocean_database_cluster.ricash.id]

  alerts {
    email = var.alert_emails
  }
}
