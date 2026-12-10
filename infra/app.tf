resource "digitalocean_app" "ricash" {
  spec {
    name = "ricash"
    # App Platform regions have no datacenter number (sfo3 -> sfo).
    region = substr(var.do_region, 0, 3)

    alert {
      rule = "DEPLOYMENT_FAILED"
      destinations {
        emails = var.alert_emails
      }
    }
    alert {
      rule = "DOMAIN_FAILED"
      destinations {
        emails = var.alert_emails
      }
    }

    # Backend API service
    service {
      name               = "api"
      instance_count     = 1
      instance_size_slug = "basic-xxs"
      http_port          = 8080

      image {
        registry_type = "DOCR"
        repository    = "ricash-api"
        tag           = "latest"
        deploy_on_push {
          enabled = true
        }
      }

      # Spring's probes, neither of which includes the database: a database
      # outage is the uptime check's to report (monitoring.tf, on the full
      # /actuator/health), not a reason to stop routing traffic or restart.
      # Readiness decides whether the instance gets traffic (and when a new
      # deployment is ready); it fails at startup and once shutdown begins.
      health_check {
        http_path             = "/actuator/health/readiness"
        initial_delay_seconds = 30
        period_seconds        = 15
        timeout_seconds       = 5
      }
      # Liveness restarts the API when it stops answering: after the first
      # minute (startup takes about 35 s), 8 failures 15 s apart, so about
      # two minutes unresponsive. The 5 s timeout rides out GC pauses.
      liveness_health_check {
        http_path             = "/actuator/health/liveness"
        initial_delay_seconds = 60
        period_seconds        = 15
        timeout_seconds       = 5
        failure_threshold     = 8
      }

      # A crash loop: deploys don't count, so these are crashes, out-of-memory
      # kills on the 512 MB instance, or restarts by the liveness check above.
      # DigitalOcean rejects a threshold of 0, so a single restart is left to
      # the Grafana alerts.
      alert {
        rule     = "RESTART_COUNT"
        operator = "GREATER_THAN"
        value    = 1
        window   = "FIVE_MINUTES"
        destinations {
          emails = var.alert_emails
        }
      }
      # The JVM reserves its heap up front, so memory sits high at rest;
      # tune these after a week of baseline.
      alert {
        rule     = "MEM_UTILIZATION"
        operator = "GREATER_THAN"
        value    = 90
        window   = "TEN_MINUTES"
        destinations {
          emails = var.alert_emails
        }
      }
      alert {
        rule     = "CPU_UTILIZATION"
        operator = "GREATER_THAN"
        value    = 85
        window   = "TEN_MINUTES"
        destinations {
          emails = var.alert_emails
        }
      }

      # App Platform hides the instance's memory limit, so the buildpack
      # image's memory calculator assumes a 64 TiB container and appends a
      # matching -Xmx, which overrides any MaxRAM/MaxRAMPercentage. An explicit
      # -Xmx is the one setting it leaves alone (and a Dockerfile image honors
      # too): half of the 512 MB instance, the rest for metaspace, code cache,
      # thread stacks and GC. Without it the platform kills the container
      # before the JVM collects harder, and the Grafana heap alert measures
      # against a meaningless maximum. Change it with instance_size_slug.
      env {
        key   = "JAVA_TOOL_OPTIONS"
        value = "-Xmx256m"
      }
      env {
        key   = "SPRING_PROFILES_ACTIVE"
        value = "prod"
      }
      env {
        key = "DATABASE_URL"
        # The public host: App Platform apps are not on the database's private
        # network, so the private host is unreachable (the firewall admits
        # only this app).
        value = "jdbc:postgresql://${digitalocean_database_cluster.ricash.host}:${digitalocean_database_cluster.ricash.port}/${digitalocean_database_db.ricash.name}?sslmode=require"
        type  = "SECRET"
      }
      # The ricash user, not the cluster's admin (doadmin): it owns the ricash
      # database's tables and functions and may create tables in its public
      # schema (Flyway runs as it), but owns no database and cannot create
      # roles or databases. The ownership was moved by hand once; see
      # CLAUDE.md, Production database.
      env {
        key   = "DATABASE_USERNAME"
        value = digitalocean_database_user.ricash.name
        type  = "SECRET"
      }
      env {
        key   = "DATABASE_PASSWORD"
        value = digitalocean_database_user.ricash.password
        type  = "SECRET"
      }
      env {
        key   = "AUTH0_ISSUER_URI"
        value = "https://${var.auth0_domain}/"
      }
      env {
        key   = "AUTH0_AUDIENCE"
        value = var.auth0_api_audience
      }
      # Deletes a user's Auth0 identity with their account (auth0.tf,
      # ricash_api_management). The API refuses to start without these.
      env {
        key   = "AUTH0_MANAGEMENT_CLIENT_ID"
        value = auth0_client.ricash_api_management.client_id
      }
      env {
        key   = "AUTH0_MANAGEMENT_CLIENT_SECRET"
        value = auth0_client_credentials.ricash_api_management.client_secret
        type  = "SECRET"
      }
      env {
        key   = "CORS_ALLOWED_ORIGINS"
        value = "https://${var.app_domain}"
      }
      env {
        key   = "EODHD_API_TOKEN"
        value = var.eodhd_api_token
        type  = "SECRET"
      }
      # Metrics, traces and logs over OTLP to Grafana Cloud (application.yml).
      env {
        key   = "OTLP_EXPORT_ENABLED"
        value = "true"
      }
      env {
        key   = "OTLP_ENDPOINT"
        value = trimsuffix(var.grafana_otlp_endpoint, "/")
      }
      env {
        key   = "OTLP_AUTHORIZATION"
        value = "Basic ${base64encode("${var.grafana_otlp_instance_id}:${var.grafana_otlp_token}")}"
        type  = "SECRET"
      }
    }

    # Frontend static site
    static_site {
      name          = "frontend"
      build_command = "npm ci && npm run build"
      output_dir    = "/dist"

      github {
        repo           = "rslima/ricash"
        branch         = "develop"
        deploy_on_push = true
      }

      source_dir = "frontend"

      # Baked into the bundle at build time.
      env {
        key   = "VITE_AUTH_AUTHORITY"
        value = "https://${var.auth0_domain}"
        scope = "BUILD_TIME"
      }
      env {
        key   = "VITE_AUTH_CLIENT_ID"
        value = auth0_client.ricash_spa.client_id
        scope = "BUILD_TIME"
      }
      env {
        key   = "VITE_AUTH_AUDIENCE"
        value = var.auth0_api_audience
        scope = "BUILD_TIME"
      }
      env {
        key   = "VITE_API_BASE_URL"
        value = "https://${var.app_domain}/api/v1"
        scope = "BUILD_TIME"
      }

      catchall_document = "index.html"
    }

    # Route API traffic to backend
    ingress {
      rule {
        component {
          name = "api"
        }
        match {
          path {
            prefix = "/api"
          }
        }
      }

      rule {
        component {
          name = "api"
        }
        match {
          path {
            prefix = "/actuator"
          }
        }
      }

      rule {
        component {
          name = "frontend"
        }
        match {
          path {
            prefix = "/"
          }
        }
      }
    }
  }

  # Recreating it would drop the custom domain and its deployment history.
  lifecycle {
    prevent_destroy = true
  }
}
