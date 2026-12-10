# Grafana Cloud alert rules and dashboard over the telemetry the API exports
# (application.yml). Metrics carry job="ricash-api" and logs
# service_name="ricash-api", both from the service.name resource attribute,
# and both deployment_environment_name. Every query keeps to "production",
# so telemetry a dev run sends to the stack can never satisfy or fire a rule.
#
# Rules route straight to the email contact point (notification_settings),
# so the stack's notification policy tree is left alone. They are provisioned:
# edit them here, not in the Grafana UI.
#
# Counters that alerts take increase() of are registered at zero on startup
# (ProviderItemCounter, ClientErrorController): a series that first appears
# already at 1 shows no increase. Framework meters cannot be, so events that
# must never be missed (errors, EODHD calls) are counted from log lines.

data "grafana_data_source" "metrics" {
  uid = var.grafana_metrics_datasource_uid
}

data "grafana_data_source" "logs" {
  uid = var.grafana_logs_datasource_uid
}

resource "grafana_folder" "ricash" {
  title = "Ricash"
}

resource "grafana_apps_notifications_receiver_v1beta1" "email" {
  metadata {
    uid = "ricash-email"
  }

  spec {
    title = "Ricash email"

    email_v1 {
      uid          = "ricash-email"
      addresses    = var.alert_emails
      single_email = true
    }
  }
}

locals {
  dashboard_uid = "ricash-api"

  # Label matchers for the production API's metrics, and its log stream.
  api      = "job=\"ricash-api\", deployment_environment_name=\"production\""
  api_logs = "{service_name=\"ricash-api\", deployment_environment_name=\"production\"}"

  # One line per external API call (OutboundRequestLogger); EODHD is the only
  # provider. Failed calls count too: they may still use quota.
  eodhd_calls = "${local.api_logs} | scope_name=\"com.rslima.ricash.logging.OutboundRequestLogger\" |= \"eodhd.com/\""
  # Every endpoint the API uses (search, eod) costs one call, so one log line
  # is one call against the plan's daily limit.
  eodhd_quota_alert = floor(var.eodhd_daily_call_limit * 0.8)

  # Every rule: query A (instant) against metrics or logs, firing when
  # A <op> threshold. no_data_state "OK" because each query returns nothing
  # when all is well (no error lines, absent() of a present series, ...).
  # panel is the id, in dashboards/ricash.json, of the panel the alert links
  # to and marks.
  rule_groups = {
    api = {
      name     = "API"
      interval = 60
      rules = [
        {
          name      = "Errors logged"
          panel     = 20
          logs      = true
          expr      = "sum(count_over_time(${local.api_logs} | severity_text=\"ERROR\" [5m]))"
          op        = "gt"
          threshold = 0
          for       = "0s"
          severity  = "critical"
          summary   = "The API logged an error"
          # GlobalExceptionHandler logs 5xx at ERROR and Spring logs a
          # scheduled job that threw at ERROR, so this covers both.
          description = "A 5xx response or a scheduled job that threw in the last 5 minutes. The line carries the request id (the Error ID users see) or the job: see Errors and warnings on the Ricash API dashboard."
        },
        {
          name      = "Slow responses"
          panel     = 4
          logs      = false
          expr      = "histogram_quantile(0.95, sum by (le) (rate(http_server_requests_milliseconds_bucket{${local.api}}[10m]))) and on() sum(increase(http_server_requests_milliseconds_count{${local.api}}[10m])) >= 20"
          op        = "gt"
          threshold = 1000
          for       = "5m"
          severity  = "warning"
          summary   = "p95 response time above 1 s"
          # The buckets are coarse (application.yml slo), and a handful of
          # requests says little, so at least 20 in the window.
          description = "The 95th percentile of API response times stayed above 1 s for 5 minutes (over a 10-minute window with at least 20 requests). See p95 latency by route on the dashboard."
        },
        {
          name        = "Heap nearly full after GC"
          panel       = 15
          logs        = false
          expr        = "max(jvm_memory_usage_after_gc{${local.api}, area=\"heap\", pool=\"long-lived\"})"
          op          = "gt"
          threshold   = 0.85
          for         = "10m"
          severity    = "warning"
          summary     = "Old generation over 85% full after garbage collection"
          description = "What survives garbage collection fills over 85% of the long-lived heap: the 512 MB instance is close to an OutOfMemoryError or constant GC. DigitalOcean's memory alert watches the container as a whole."
        },
        {
          name        = "No telemetry from the API"
          panel       = 2
          logs        = false
          expr        = "absent_over_time(process_uptime_milliseconds{${local.api}}[10m])"
          op          = "gt"
          threshold   = 0
          for         = "0s"
          severity    = "critical"
          summary     = "No metrics from the API for 10 minutes"
          description = "Either the API is down (DigitalOcean's uptime alert should agree) or its OTLP export stopped: check the app's runtime logs for export errors and the OTLP_* settings in infra/app.tf."
        },
      ]
    }

    jobs = {
      name     = "Jobs and providers"
      interval = 300
      rules = [
        # The timer's max gauge is non-zero for about a minute after each
        # run, including a process's first run, which the run counter's
        # increase() would miss after a restart.
        {
          name        = "Exchange-rate refresh did not run"
          panel       = 6
          logs        = false
          expr        = "absent(max_over_time(tasks_scheduled_execution_max_milliseconds{${local.api}, code_function=\"refreshDailyRates\", outcome=\"SUCCESS\"}[26h]) > 0)"
          op          = "gt"
          threshold   = 0
          for         = "0s"
          severity    = "warning"
          summary     = "No successful exchange-rate refresh in 26 hours"
          description = "The daily 18:00 (America/Sao_Paulo) refresh has not completed for 26 hours: the scheduler is off (ricash.exchange-rates.refresh-enabled) or every run threw. See Job runs on the dashboard."
        },
        {
          name        = "Instrument-price refresh did not run"
          panel       = 6
          logs        = false
          expr        = "absent(max_over_time(tasks_scheduled_execution_max_milliseconds{${local.api}, code_function=\"refreshDailyPrices\", outcome=\"SUCCESS\"}[26h]) > 0)"
          op          = "gt"
          threshold   = 0
          for         = "0s"
          severity    = "warning"
          summary     = "No successful instrument-price refresh in 26 hours"
          description = "The daily 06:30 refresh has not completed for 26 hours: the scheduler is off (ricash.instrument-prices.refresh-enabled) or every run threw. See Job runs on the dashboard."
        },
        {
          name        = "EODHD quota nearly used"
          panel       = 7
          logs        = true
          expr        = "sum(count_over_time(${local.eodhd_calls} [24h]))"
          op          = "gt"
          threshold   = local.eodhd_quota_alert
          for         = "0s"
          severity    = "warning"
          summary     = "Over ${local.eodhd_quota_alert} EODHD calls in 24 hours"
          description = "The API made more than ${local.eodhd_quota_alert} EODHD calls in the last 24 hours, 80% of the plan's ${var.eodhd_daily_call_limit} a day (eodhd_daily_call_limit), shared by the exchange-rate and instrument-price refreshes and every user's on-demand fetches. A sudden climb means a loop or abuse. See EODHD calls on the dashboard."
        },
        {
          name        = "EODHD refused calls"
          panel       = 8
          logs        = true
          expr        = "sum(count_over_time(${local.eodhd_calls} |~ `-> (402|429) ` [1h]))"
          op          = "gt"
          threshold   = 0
          for         = "0s"
          severity    = "warning"
          summary     = "EODHD answered 402 or 429"
          description = "EODHD refused at least one call in the last hour: the daily quota or a rate limit is used up, or the plan does not cover the request. Prices and rates stay stale until the limit resets."
        },
        {
          name        = "Provider items without data"
          panel       = 9
          logs        = false
          expr        = "sum by (sweep, result) (increase(ricash_provider_items_total{${local.api}, result=~\"unavailable|failed\"}[1h]))"
          op          = "gt"
          threshold   = 0
          for         = "0s"
          severity    = "info"
          summary     = "{{ $labels.sweep }}: items {{ $labels.result }}"
          description = "A provider sweep left items without data in the last hour (unavailable: the provider had none; failed: the call or the save failed). The WARN lines in Errors and warnings on the dashboard name the pair or instrument."
        },
      ]
    }

    frontend = {
      name     = "Frontend"
      interval = 300
      rules = [
        {
          name        = "Frontend errors"
          panel       = 11
          logs        = false
          expr        = "sum(increase(ricash_client_errors_total{${local.api}}[1h]))"
          op          = "gt"
          threshold   = 5
          for         = "0s"
          severity    = "warning"
          summary     = "More than 5 frontend errors in an hour"
          description = "Users' browsers or apps reported more than 5 errors in the last hour (each message once per page load). See Frontend error reports on the dashboard."
        },
      ]
    }
  }

  # Low-priority notices repeat daily at most; the rest every 4 hours.
  repeat_interval = {
    critical = "4h"
    warning  = "4h"
    info     = "1d" # Grafana's spelling of 24h, so plans show no drift
  }
}

resource "grafana_rule_group" "ricash" {
  for_each = local.rule_groups

  name             = each.value.name
  folder_uid       = grafana_folder.ricash.uid
  interval_seconds = each.value.interval

  dynamic "rule" {
    for_each = each.value.rules

    content {
      name           = rule.value.name
      condition      = "C"
      for            = rule.value.for
      no_data_state  = "OK"
      exec_err_state = "Error"

      labels = {
        severity = rule.value.severity
      }

      annotations = {
        summary          = rule.value.summary
        description      = rule.value.description
        __dashboardUid__ = local.dashboard_uid
        __panelId__      = tostring(rule.value.panel)
      }

      data {
        ref_id         = "A"
        datasource_uid = rule.value.logs ? data.grafana_data_source.logs.uid : data.grafana_data_source.metrics.uid
        # Grafana copies a Loki model's queryType here; set it, or every plan
        # shows a change.
        query_type = rule.value.logs ? "instant" : null

        relative_time_range {
          from = 600
          to   = 0
        }

        model = rule.value.logs ? jsonencode({
          refId     = "A"
          expr      = rule.value.expr
          queryType = "instant"
          }) : jsonencode({
          refId   = "A"
          expr    = rule.value.expr
          instant = true
          range   = false
        })
      }

      data {
        ref_id         = "C"
        datasource_uid = "__expr__"

        relative_time_range {
          from = 0
          to   = 0
        }

        model = jsonencode({
          refId      = "C"
          type       = "threshold"
          expression = "A"
          conditions = [{
            evaluator = {
              type   = rule.value.op
              params = [rule.value.threshold]
            }
          }]
        })
      }

      notification_settings {
        contact_point   = grafana_apps_notifications_receiver_v1beta1.email.spec.title
        repeat_interval = local.repeat_interval[rule.value.severity]
      }
    }
  }
}

# The dashboard JSON can be edited in Grafana and exported back into the
# file. Its two datasource variables are set here, so the file never holds a
# stack's datasource uids.
resource "grafana_dashboard" "ricash" {
  folder = grafana_folder.ricash.uid

  config_json = jsonencode(merge(jsondecode(file("${path.module}/dashboards/ricash.json")), {
    uid = local.dashboard_uid
    templating = {
      list = [
        for ds in [
          { name = "metrics", label = "Metrics", source = data.grafana_data_source.metrics },
          { name = "logs", label = "Logs", source = data.grafana_data_source.logs },
          ] : {
          name    = ds.name
          label   = ds.label
          type    = "datasource"
          query   = ds.source.type
          current = { text = ds.source.name, value = ds.source.uid }
          hide    = 0
          refresh = 1
          regex   = ""
          options = []
        }
      ]
    }
  }))
}
