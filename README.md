# Ricash

Personal finance manager built on double-entry bookkeeping. Ricash tracks ledgers, hierarchical accounts, balanced multi-currency transactions, envelope budgets, exchange rates and investment portfolios, with a Spring Boot JSON:API backend and a React single-page app that also ships as a PWA and as native Android/iOS apps via Capacitor.

## Repository layout

| Path | What it is |
|------|------------|
| `api/` | Spring Boot 4.1 / Java 25 REST API (Maven, Flyway, PostgreSQL 18) |
| `frontend/` | React 19 + TypeScript SPA (Vite 7, TanStack Query, Tailwind 4, shadcn-style Radix UI, Recharts, i18next) |
| `frontend/android`, `frontend/ios` | Capacitor native shells around the same web build |
| `infra/` | Terraform for the production stack (DigitalOcean App Platform, managed Postgres, container registry, Auth0) |
| `docs/` | Longer-form docs, e.g. `frontend-walkthrough.md` |
| `.github/workflows/` | CI for backend and frontend, plus deploy jobs |
| `pom.xml` | Aggregator that builds `api` and `frontend` together (`./mvnw` at the root) |

## Features

- **Ledgers**: one user can own several ledgers; every nested resource is addressed by ledger slug.
- **Accounts**: tree-structured chart of accounts with types (asset, liability, income, expense, ...), per-account currency, and trigger-maintained balance and monthly rollups. A closed account can be made inactive: it keeps its history and balance but leaves the pickers for new transactions, along with its sub-accounts.
- **Transactions**: double-entry with multiple entries per transaction. Debits and credits must balance per original currency. Includes description autocomplete, templates and export.
- **Envelope budgeting**: envelopes mapped to accounts, monthly allocations, rollover with clamp-at-zero carry, budget summary and to-be-budgeted math. Each envelope budgets in its own currency, spending paid in another currency included; to-be-budgeted is shown per currency. Refunds lower an expense envelope's spending, and income envelopes track the income received.
- **Reports**: balance summary, monthly report, income and expense breakdowns, category drill-downs.
- **Exchange rates**: EODHD forex end-of-day rates shared by every user, plus each user's own manual rates, which only they see and which win over the provider rate on the same day. A daily sweep refreshes the currency pairs that transactions from the last 90 days converted, one direction per pair (a rate is read either way). Admins can fetch a rate on demand and re-fetch every stored provider rate. A conversion with no recent stored rate fetches the pair's last year in one request, only for ISO 4217 currency codes, and at most 25 times a day per user and 1,000 across all users (`ricash.exchange-rates.user-lookups-per-day`, `lookups-per-day`).
- **Instruments and portfolio**: holdings, historical prices, portfolio positions, on-demand and daily price fetch by ISIN from EODHD. ISINs are checked (format and check digit), and a user's active instruments fetch prices for at most 50 distinct ISIN/currency listings (`ricash.instrument-prices.listings-per-user`); instruments without an ISIN take manual prices without limit.
- **Auth**: OpenID Connect login in the frontend, JWT resource server in the backend. Keycloak in development, Auth0 in production.

## Prerequisites

- Java 25 (Temurin recommended)
- Docker with Compose (Postgres and Keycloak are started for you in dev)
- Node.js 22 or newer for working on the frontend directly (the Maven build downloads its own Node)

## Running locally

### 1. Backend

```bash
cd api
./mvnw spring-boot:run
```

Spring Boot Docker Compose support brings up the services declared in `api/compose.yaml`:

| Service | Address | Credentials |
|---------|---------|-------------|
| PostgreSQL 18.1 | `localhost:5432`, database `ricash` | `ricash` / `secret` |
| Keycloak 26.5 | `http://localhost:9180` | admin console `admin` / `admin` |

Flyway migrations in `api/src/main/resources/db/migration` run on startup. The API listens on `http://localhost:8080` under the `/v1` base path.

**First run only: create the Keycloak realm.** The Keycloak container starts with just the `master` realm and no import, so the API fails to boot with "Unable to resolve the Configuration with the provided Issuer" until a realm named `Ricash` exists. Create it once per container, either in the admin console at `http://localhost:9180` or through the admin REST API:

1. Create a realm called `Ricash`.
2. Add a public client with client id `ricash-frontend`, valid redirect URIs `http://localhost:5173/*` and web origins `http://localhost:5173`.
3. Add a user with a password, email verified, and no required actions.
4. Optional, for the admin-only actions (the Exchange Rates page's Fetch from API and Re-fetch Provider Rates buttons, deleting provider rates): create a realm role called `admin` and assign it to that user. Sign out and in again to pick it up.

The realm persists across `docker stop` and `docker start`, but not across removing the container.

Optional environment variables for the backend in dev:

| Variable | Purpose |
|----------|---------|
| `EODHD_API_TOKEN` | Enables instrument price and exchange rate fetching from EODHD. When blank, fetches are skipped with a warning. |
| `OTLP_EXPORT_ENABLED` | `true` sends metrics, traces and logs over OTLP. Off by default, so dev and tests never call out. |
| `OTLP_ENDPOINT` | Where they go; defaults to `http://localhost:4318` |
| `OTLP_AUTHORIZATION` | `Authorization` header value for the OTLP endpoint, if it needs one |

To see the API's telemetry locally, run Grafana's all-in-one image, then start the API with export on and open `http://localhost:3000` (Explore: Prometheus for metrics, Tempo for traces, Loki for logs):

```bash
docker run --rm -p 3000:3000 -p 4318:4318 grafana/otel-lgtm
OTLP_EXPORT_ENABLED=true ./mvnw spring-boot:run
```

`OTEL_*` environment variables (such as the ones Grafana Cloud's setup page suggests) are ignored, so a shell set up for another tool cannot send this app's telemetry anywhere.

### 2. Frontend

```bash
cd frontend
npm install
npm run dev
```

Open `http://localhost:5173`. The Vite dev server proxies `/api/*` to the backend on port 8080 and strips the `/api` prefix, so the app calls `/api/v1/...` and the backend serves `/v1/...`. In production a reverse proxy does the same rewrite.

Frontend configuration lives in committed `.env` files, read by Vite at build time:

| Variable | Dev default |
|----------|-------------|
| `VITE_AUTH_AUTHORITY` | `http://localhost:9180/realms/Ricash` |
| `VITE_AUTH_CLIENT_ID` | `ricash-frontend` |
| `VITE_AUTH_AUDIENCE` | empty in dev, Auth0 API audience in prod |
| `VITE_API_BASE_URL` | `/api/v1` |

`.env.android` and `.env.ios` override the authority with the emulator host `10.0.2.2`. `.env.production` is filled from CI secrets.

### 3. Whole project through Maven

The root aggregator builds and tests both modules. The frontend module uses `frontend-maven-plugin` to install Node, run `npm ci`, build and run Vitest.

```bash
./mvnw clean verify
```

## Everyday commands

### Backend (`api/`)

```bash
./mvnw test                     # unit + integration tests (Testcontainers Postgres)
./mvnw clean package            # build the jar
./mvnw spring-boot:build-image  # buildpack image
docker build -t ricash-api .    # multi-stage Dockerfile alternative
```

### Frontend (`frontend/`)

```bash
npm run dev            # Vite dev server with HMR
npm run build          # type-check and production bundle into dist/
npm run preview        # serve the production bundle
npm run lint           # ESLint
npm run test           # Vitest in watch mode
npm run test:run       # Vitest single run
npm run test:coverage  # Vitest with V8 coverage
```

### Native apps

The Capacitor projects wrap the `dist/` build. After `npm run build`, sync and open the platform project with the Capacitor CLI:

```bash
npx cap sync
npx cap open android   # or ios
```

## API overview

All endpoints require a bearer JWT except `GET /index.html` and `GET /actuator/health`. Responses follow JSON:API with HATEOAS links. Errors are JSON:API error documents: 400 for invalid input, 404 for unknown or foreign resources, 409 for conflicts, 500 otherwise.

| Resource | Base path |
|----------|-----------|
| Current user | `/v1/me` (`GET`: id and admin flag; `DELETE`: deletes the account, its ledgers, manual rates and Auth0 identity) |
| Ledgers | `/v1/ledgers`, `/v1/ledgers/{slug}` (`DELETE` removes the ledger and everything in it) |
| Accounts | `/v1/ledgers/{ledgerSlug}/accounts` (+ `/balance-summary`) |
| Transactions | `/v1/ledgers/{ledgerSlug}/transactions` (+ `/descriptions`, `/templates`, `/export`, `/monthly-report`, `/monthly-expense-breakdown`, `/monthly-income-breakdown`, `/category-transactions`) |
| Envelopes | `/v1/ledgers/{ledgerSlug}/envelopes` (+ `/{id}/allocations`, `/{id}/balance`, `/{id}/accounts`) |
| Budget | `/v1/ledgers/{ledgerSlug}/budget`, `/v1/ledgers/{ledgerSlug}/envelope-mappings` |
| Instruments | `/v1/ledgers/{ledgerSlug}/instruments` (+ `/all`) |
| Instrument prices | `/v1/ledgers/{ledgerSlug}/instrument-prices` (+ `POST /fetch`) |
| Portfolio | `/v1/ledgers/{ledgerSlug}/portfolio` |
| Exchange rates | `/v1/exchange-rates` (not per ledger: provider rates plus the caller's own manual rates) |

List endpoints paginate with `page[number]` and `page[size]` (default size 20). Ownership is enforced by resolving the ledger slug against the authenticated user, so another user's ledger looks like a 404.

## Architecture notes

- **Backend layering**: Controller → Service interface + `*ServiceBean` → Repository interface + `*JdbcRepository` using `JdbcClient` with SQL text blocks. Beans are wired manually in `LedgerConfiguration` and `UserConfiguration` rather than with stereotypes.
- **Data integrity**: balances and monthly summaries are rollup tables maintained by database triggers, so every mutating service method runs in a transaction.
- **Users**: a user record is just an id, the JWT `sub` claim (each sign-in method is its own user until linked), created lazily on first ledger creation or manual exchange rate. Users created before the switch, keyed by `preferred_username`, move to their `sub` on their first request. In Settings (web), a user can link another sign-in method (for example Google to email and password): they sign in with it once more, its account's ledgers and manual exchange rates move into theirs, and from then on both methods reach the same account. Deleting an account removes everything Ricash stores for that user and their Auth0 user with every linked sign-in method, all or nothing. Roles come from the identity provider's token; the only one checked is `admin`, which unlocks the on-demand provider fetches (exchange rates and instrument prices) and deleting a shared provider rate.
- **Scheduling**: two daily jobs, instrument prices at 06:30 and exchange rates at 18:00 (America/Sao_Paulo), each toggled by `ricash.instrument-prices.refresh-enabled` and `ricash.exchange-rates.refresh-enabled`. Both are off in tests.
- **Frontend**: pages under `src/pages`, API clients under `src/api`, TanStack Query for server state, `react-oidc-context` for login, React Router 8, i18next for translations. `docs/frontend-walkthrough.md` is a guided tour of the code.
- **Testing**: Mockito unit tests for services and mappers, `@SpringBootTest` with Testcontainers for integration tests, `@WebMvcTest` slices for controllers. Frontend pages have Vitest + Testing Library specs next to them.

## Deployment

CI runs on pushes and pull requests to `develop` and `master`, scoped by path so backend and frontend changes trigger their own workflow. The backend workflow runs `./mvnw verify` and packages the jar. The frontend workflow lints, builds and runs Vitest.

Production runs on DigitalOcean App Platform. A push to `develop` that changes `api/` (or the backend workflow) also runs the backend workflow's deploy job: it builds the buildpack image and pushes it to the DigitalOcean container registry as `:<commit>` and `:latest`, and App Platform deploys the new `:latest`. App Platform builds the frontend static site from `develop` itself, on every push. The infrastructure itself is described in `infra/` with Terraform: copy `terraform.tfvars.example`, fill in the DigitalOcean, Auth0 and EODHD credentials, and apply. `auth0_admin_user_ids` lists the Auth0 users given the `admin` role.

Platform alerts are part of that Terraform and go by email to `alert_emails`, which must be verified emails of DigitalOcean team members:

- App Platform: a failed deploy or custom domain, more than one API restart in 5 minutes (crashes, out-of-memory kills or failed health checks), memory above 90% or CPU above 85% for 10 minutes.
- Uptime check on `https://<app_domain>/api/actuator/health` from three regions: down everywhere for 2 minutes, slower than 2 s for 10 minutes, or a certificate expiring within 14 days.
- Managed database: CPU above 85%, memory above 90% or disk above 80%.

The API sends its metrics, traces and logs to Grafana Cloud over OTLP, with the stack's OTLP endpoint, instance ID and an access policy token (metrics, logs and traces write scopes) from `grafana_otlp_endpoint`, `grafana_otlp_instance_id` and `grafana_otlp_token`. Find them in the Grafana Cloud portal: your stack, OpenTelemetry, Configure.

Grafana alert rules and a dashboard over that telemetry are in the same Terraform (`infra/grafana.tf`) and email `alert_emails` too. Terraform reaches the stack with `grafana_url` (`https://<stack>.grafana.net`) and `grafana_service_account_token`: in Grafana, Administration, Users and access, Service accounts, add one with the Editor role and generate a token. The rules query the stack's own data sources, `grafanacloud-prom` and `grafanacloud-logs` by default; if yours differ, set `grafana_metrics_datasource_uid` and `grafana_logs_datasource_uid` (Connections, Data sources: the UID ends each one's URL). The rules and the Ricash API dashboard land in a Ricash folder; change them in Terraform, not in the UI. Every `terraform plan` now needs these Grafana values too, and the email receiver needs Grafana 13.4 or later (Grafana Cloud runs it). The rules:

- Any ERROR log line (a 5xx response or a scheduled job that threw), p95 response time above 1 s, the old generation over 85% full after garbage collection, or no metrics for 10 minutes.
- A daily refresh not completing in 26 hours, EODHD calls in 24 hours above 80% of the plan's daily limit (`eodhd_daily_call_limit`, 100,000 on EOD Historical Data), any EODHD 402 or 429, and provider sweeps leaving items without data (a daily notice at most).
- More than 5 frontend error reports in an hour.

Production configuration for the API comes from `application-prod.yml` and these environment variables:

| Variable | Purpose |
|----------|---------|
| `DATABASE_URL`, `DATABASE_USERNAME`, `DATABASE_PASSWORD` | Managed Postgres connection |
| `AUTH0_ISSUER_URI`, `AUTH0_AUDIENCE` | JWT issuer and required audience |
| `CORS_ALLOWED_ORIGINS` | Comma-separated frontend origins |
| `EODHD_API_TOKEN` | Instrument price and exchange rate provider token |
| `OTLP_EXPORT_ENABLED`, `OTLP_ENDPOINT`, `OTLP_AUTHORIZATION` | Telemetry export to Grafana Cloud |

## Contributing

Work happens on `develop`. Read `CLAUDE.md` for the coding conventions the codebase follows (manual bean wiring, layering, ownership checks, error handling, pagination, UUIDv7 ids) and the list of known follow-ups. Never edit an applied Flyway migration; add a compensating one instead.
