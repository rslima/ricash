# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project Overview

Ricash is a personal finance management application with a Spring Boot backend API and a React + TypeScript frontend. The system implements double-entry bookkeeping with ledgers, accounts, and transactions.

## Architecture

### Backend (api/)
- **Framework**: Spring Boot 4.2.0 with Java 25
- **Database**: PostgreSQL 18.1 with Flyway migrations
- **Security**: OAuth2 Resource Server with JWT authentication (Keycloak in dev, Auth0 in prod)
- **API Format**: JSON:API standard using spring-hateoas-jsonapi
- **Build Tool**: Maven with Maven Wrapper (./mvnw)
- **Runtime**: virtual threads (`spring.threads.virtual.enabled`) for request handling and `@Scheduled` tasks; prod logs one ECS JSON object per line (`application-prod.yml`). App Platform hides the instance's memory limit, so the production image's buildpack memory calculator would size the heap for a 64 TiB container; `infra/app.tf` sets `JAVA_TOOL_OPTIONS=-Xmx256m` (half of `basic-xxs`), the one heap setting the calculator does not override. Change it with the instance size

### Frontend (frontend/)
- **Framework**: React 19 with TypeScript 5.9, TanStack Query for server state
- **Build Tool**: Vite 7
- **Dev Server**: Vite dev server with HMR; its proxy strips the `/api` prefix, so the frontend calls `/api/v1/...` while the backend serves `/v1/...`
- **Dates**: "today" is the user's local date (`lib/dates.ts` `todayISO`), never `toISOString().slice(0, 10)`, which is the UTC date and already tomorrow in a Brazilian evening. Vitest runs the whole suite under `TZ=America/Sao_Paulo` (`src/test/global-setup.ts`) to catch that class of bug
- **Form inputs**: currency codes go through `components/CurrencyInput` (uppercased, 3 letters, as the API requires); typed money amounts parse with `lib/utils` `parseMoneyInput` (empty → `null`, rounded to cents)
- **Cache invalidation**: mutations invalidate every resource they move, by ledger-scoped key prefix: transactions refresh accounts, envelopes and portfolio positions; account changes refresh transactions and reports (they embed account names/types). All query-key factories live in `frontend/src/api/queryKeys.ts`; hooks files import keys from there, never from each other, which keeps them free of import cycles
- **Error reporting**: `lib/error-reporting` `reportClientError(kind, error)` sends frontend failures to `POST /v1/client-errors`: render errors (`RouteErrorBoundary`), uncaught errors and unhandled rejections (`installGlobalErrorReporting` in `main.tsx`), chunks that still fail after the stale-deploy reload (`lib/chunk-reload`) and silent-renew failures (`lib/oidc`). Never `ApiError`s (the backend logged them already). Only while signed in, once per message and at most 10 per page load, fire and forget, posted with `keepalive` so a page reload (the service worker moving onto a new deploy) cannot cut the upload off; `apiClient.post` honors `keepalive` only same-origin, since browsers have refused it on a request needing a CORS preflight (the native apps); the route is `location.pathname`, URLs lose their query strings, and a thrown non-Error is described by its type, never serialized. Reports carry `__APP_RELEASE__` (the git commit, else the build time, from `vite.config.ts`)

### Domain Model
The backend follows a domain-driven structure organized by business concepts:

- **users/**: Minimal user records (`User` is just an id: the access token's `sub`, the identity provider's stable identifier). Each sign-in method (Google, email + password) is its own Auth0 identity, so its own user. Users created before V17 are keyed by their `preferred_username` (usually the email) until their first request: `web/LegacyUserLinkInterceptor` runs before every controller and `users/LegacyUserLinker` renames the row to the `sub` (`users/relink.sql`, once per subject per process); every foreign key to `users` is `ON UPDATE CASCADE` so their ledgers and manual rates follow (`UserIdColumnsTest` pins that, and the 255-character id columns, for any table added later). There is no UserService; users are provisioned lazily on first ledger creation (`LedgerServiceBean.create`) or first manual exchange rate (`UserRepository.createIfAbsent`). `GET /v1/me` (`CurrentUserController`) describes the caller from the token alone (id and an `admin` flag) and touches no table. Roles live in the identity provider, not the database (the V1 role tables were dropped in V10); see **Roles** under Security & Authentication.

- **ledgers/**: Core financial domain
  - Each user can have multiple ledgers; every nested resource is addressed by ledger slug
  - Ledgers contain accounts organized in a tree structure (via parent_account_id); envelopes form the same kind of tree (parent_envelope_id). A parent must belong to the same ledger and may not be the node itself or one of its descendants (service check; V15 adds a not-own-parent CHECK)
  - Accounts support different types (ASSET, LIABILITY, INCOME, EXPENSE, ...) and currencies
  - Copy from another ledger: `POST .../{accounts|envelopes|instruments}/copy` with `sourceLedgerSlug` (shared `CopyFromLedgerRequest`), or `copyAccountsFrom`/`copyEnvelopesFrom`/`copyInstrumentsFrom` on ledger creation (same transaction; accounts are copied before envelopes). New ids everywhere; never transactions, balances or envelope allocations. Accounts and envelopes merge through the `TreeMerge` bean: a node whose name matches (case-insensitive, trimmed) under the same parent is kept as is and the source's children go under it, so repeating a copy adds nothing. The envelope copy re-creates each account link for the target account at the same tree path (name path from the root), leaving already-linked target accounts alone. Instruments match by symbol (case-insensitive); a new copy brings the full price history, an existing one keeps its own prices. Responses list only what was created
  - Transactions use double-entry bookkeeping with transaction entries; balance is enforced per original currency in `TransactionServiceBean`
  - Balances and monthly summaries are trigger-maintained rollup tables (`account_balance_summary` from V12, `monthly_account_summary`/`envelope_monthly_summary` from V13); read queries aggregate them with a recursive account-tree CTE (rows map to `ledgers/accounts/DBAccount`). Account-tree CTEs use `UNION`, not `UNION ALL`, so stored cycles terminate instead of recursing forever
  - Subdomains: accounts/, transactions/, envelopes/ (budget envelopes + allocations), exchangerates/ (two kinds of rows, V16: provider rates (source EXTERNAL_API, `user_id` NULL) are shared market data; manual rates (source MANUAL) belong to the user who entered them, `user_id` set, a CHECK ties the two. Every read and conversion is per user: the provider rates plus the caller's own manual rates, never another user's; a conversion takes the latest rate on or before the date, the user's own winning a same-day tie, and a transaction converts with its ledger owner's rates. Separate partial unique indexes give one provider rate and one rate per user per pair and day. A user deletes their own manual rates; only an admin deletes a provider rate (the service throws `AccessDeniedException`, the security filter answers 403); another user's rate is a 404. External rates from EODHD forex end-of-day bars via `ExternalExchangeRateService`: ticker `{FROM}{TO}.FOREX`, else the inverse pair's close inverted; the rate for a date is the latest close on or before it, looked back 10 days; same `EODHD_API_TOKEN`, bound to `ricash.exchange-rates.api-token`, fetches skipped with a warning while blank; a daily scheduled refresh at 18:00 America/Sao_Paulo re-fetches every distinct pair the provider has served before (MANUAL-only pairs stay user-managed; manual rates are separate rows, so the sweep never touches them); `POST /v1/exchange-rates/fetch` (admin only; the page's Fetch from API button) upserts one provider rate; `POST /v1/exchange-rates/refetch` (admin only; the Re-fetch Provider Rates button) re-reads every stored EXTERNAL_API rate, one request per pair over its whole date range, and overwrites only EXTERNAL_API rows. A conversion with no stored rate on or before its date still fetches from the provider for any user and stores the result as a provider rate), instruments/ (holdings, prices, portfolio positions; external price fetch by ISIN via `EodhdPriceService` (EODHD API; token bound from the `EODHD_API_TOKEN` env var to `ricash.instrument-prices.api-token`, fetches are skipped with a warning while blank) — on-demand `POST .../instrument-prices/fetch` (admin only; no frontend control calls it) plus a daily scheduled refresh that fetches each ISIN/currency listing once and saves its bars to every active instrument sharing it, whatever the ledger; the ISIN is resolved through EODHD's search endpoint and only listings whose search-row `Currency` exactly matches the instrument currency are accepted, so GBX/pence listings are rejected, never converted; prices come from the EOD endpoint's raw `close`, never `adjusted_close`)
  - All monetary amounts are numeric(20, 2) with explicit currency fields (instrument quantities numeric(20, 8)); request DTOs carry matching `@Digits` limits, because Postgres would otherwise round silently after the balance check ran on unrounded values

- **configuration/**: SecurityConfiguration (OAuth2 resource server + CORS), property records (`JwtClaimProperties`, `CorsProperties`, `ExchangeRateProviderProperties`, `InstrumentPriceProviderProperties`) bound via `@ConfigurationPropertiesScan`, and `SchedulingConfiguration` — the app's only `@EnableScheduling`, registering two daily refresh schedulers (instrument prices at 06:30, exchange rates at 18:00), each gated by its own property: `ricash.instrument-prices.refresh-enabled` and `ricash.exchange-rates.refresh-enabled` (default on; both forced off for all tests in `api/src/test/resources/application.properties`). HTTP client timeouts bind under `spring.http.clients.*` (Boot 4 renamed the prefix; the old `spring.http.client.*` is silently dead config).

- **telemetry/**: OTLP export shaping: `TelemetryConfiguration` (span scrubbing wiring, request id on server spans, what is not observed), `ScrubbingSpanExporter`, `OpenTelemetryLogExport` (see **Observability**)
- **web/**: Cross-cutting web helpers — `GlobalExceptionHandler` (the single error contract), and the `@Component`s controllers inject: `Pages` (page-request builder with the size cap), `PagedModels` (JSON:API pagination links), `AuthenticatedUser` (user id from the JWT)
- **logging/**: `RequestLogFilter` (request id into the MDC and the `X-Request-Id` response header, one access line per request), `UserLogFilter` (the user pseudonym into the MDC; `SecurityConfiguration` adds it inside the Spring Security chain, deliberately not as a bean), `OutboundRequestLogger` (one line per external API call, registered on the auto-configured `RestClient.Builder`), `ClientErrorController` (`POST /v1/client-errors`: frontend failures, see **Observability**)

### Conventions (follow these when adding code)
- **Manual bean wiring**: services and repositories are framework-free classes registered via `@Bean` factories in `ledgers/LedgerConfiguration` and `users/UserConfiguration`. Do NOT add `@Service`/`@Component`/`@Repository` stereotypes to domain classes.
- **No static utility classes**: a helper is a Spring bean, injected where it is used. Outside `ledgers/`/`users/` it is a `@Component` (`sql/SqlFiles`, `web/Pages`, `web/PagedModels`, `web/AuthenticatedUser`); inside them it gets a `@Bean` factory in `LedgerConfiguration` like any other domain class (`DateRanges`, `SlugService`, `CsvTransactionExporter`, `OfxTransactionExporter`). Constants (`Pages.MAX_PAGE_SIZE`) and private static helper methods inside a class are fine
- **Layering**: Controller → Service interface + `*ServiceBean` → Repository interface + `*JdbcRepository` (JdbcClient with named params; SQL lives in `.sql` files, see **SQL files**). Controllers never touch repositories.
- **Ownership**: every caller-facing service method takes `(userId, ledgerSlug, ...)` and resolves the ledger through `ledgers/LedgerAccess.requireLedger`, a single-row lookup returning a `LedgerRef` (id, slug, currency) that throws `LedgerNotFoundException` (404) for unknown or foreign slugs. Only callers that read the account forest use `requireLedgerWithAccounts`. Repository queries for nested resources are scoped by `ledgerId`.
- **Ids in request bodies**: every id a client sends in a body (parent account/envelope, envelope or instrument on a transaction entry, accounts mapped to an envelope) must be resolved through a ledger-scoped lookup before anything is written: `AccountRepository.findRefsByIds`, `EnvelopeRepository.findIdsIn`, `InstrumentRepository.findIdsIn`. Unknown or foreign ids → `IllegalArgumentException` (400). Foreign keys only prove a row exists, not who owns it. Child-row writes (e.g. transaction entries) are scoped through their parent's `ledger_id` in SQL too.
- **Transactions**: annotate every mutating `*ServiceBean` method with `@Transactional` (multi-statement writes plus the V12/V13 triggers make partial writes corrupting). The `refresh*`/`fetch*`/`refetch*` provider sweeps are the deliberate exception: idempotent single-statement upserts that must not hold a transaction open around HTTP calls.
- **Errors**: never add per-controller `@ExceptionHandler`s. `web/GlobalExceptionHandler` maps `EntityNotFoundException` → 404, `ConflictException` and `DataIntegrityViolationException` → 409 (generic detail, SQL only in the log), `IllegalArgumentException` → 400, bean-validation failures → 400, anything else → 500. Spring MVC's own errors (malformed JSON, missing/mistyped params, 405, ...) go through `handleExceptionInternal`. Everything renders as a JSON:API error document. New not-found/conflict exceptions extend those bases.
- **Pagination**: list endpoints keep the `page[number]`/`page[size]` `@RequestParam` pair, build the pageable with the injected `web/Pages` (`pages.of(page, size)`) (caps the size at 500), and build responses with `pagedModels.toPagedModel(page, p -> methodOn(...).list(..., p, pageable.getPageSize()))`. Pass every filter parameter through to the link invocation. The chart endpoints are deliberately unpaginated: `GET /v1/exchange-rates/pairs` (every pair with stored rates, whatever the source), `GET /v1/exchange-rates/history` and `GET .../instrument-prices/history` (one series in date order, bounded by an optional `since` date)
- **Time**: services take the `Clock` bean from `LedgerConfiguration`; never call `Instant.now()`/`LocalDate.now()` without it. Exchange rates use their own America/Sao_Paulo clock.
- **IDs**: UUIDv7 via `UuidCreator.getTimeOrderedEpoch()` everywhere.
- **Requests/DTOs**: top-level records with jakarta-validation annotations, one per file (e.g. `CreateAccountRequest`, `TransactionEntryRequest` shared by create/update). Currencies use `@CurrencyCode` (three uppercase letters); requests whose service uppercases the code itself (exchange rates, instruments) use `@Pattern(regexp = CurrencyCode.ANY_CASE, message = CurrencyCode.ANY_CASE_MESSAGE)`. Names are capped at 255 characters and descriptions at 1000.
- **SQL files**: every statement lives in `api/src/main/resources/sql/<repository>/<method>.sql` (kebab-case; a method's second statement gets a descriptive name such as `count-…`), read once at startup by `sql/SqlFiles`, a Spring `@Component` that repositories receive through their `@Bean` factory and query where they run the statement: `jdbcClient.sql(sqlFiles.load("accounts/find-by-id.sql"))`. Never put SQL strings in Java. Each file is one complete, self-contained statement you can run in a DB console: shared pieces (the transaction-entry projection, the account-with-balance projection, the account-tree CTE) are copied into each file, not composed in Java. Optional predicates are the one exception: the file carries a `/* optional filters */` comment and the repository fills it via `sqlFiles.splice` (see `TransactionJdbcRepository`). `SqlFilesSchemaTest` has Postgres parse/describe every file against the migrated schema; `SqlFilesTest` fails on a file no main code loads and on a `sqlFiles.load` path with no file
- **Logging**: services log each successful write once at INFO, after it happens, with ids only (`Created account {id} in ledger {slug}`). Repositories never log (`ArchitectureTest`); to see SQL set `LOGGING_LEVEL_ORG_SPRINGFRAMEWORK_JDBC_CORE=DEBUG`. Never log amounts, descriptions, notes, account/envelope/ledger names, tokens, query strings, or the raw user id (the token subject; an old row's id is an email): the MDC `user` is a pseudonym (`AuthenticatedUser.logId`). Ids, slugs, currencies, dates, counts and market data (prices, rates) are fine. Levels: 4xx INFO without a stack trace (`IllegalArgumentException` logs where it was thrown, since its messages can quote names and amounts), integrity violations WARN, 5xx ERROR; provider failures WARN in the calling service. MDC keys: `requestId` and `user` for requests, `job` for scheduled runs. Prod ECS JSON emits them as fields; the dev console prints them in brackets (`logging.pattern.correlation`)
- **Enforced by `ArchitectureTest`** (ArchUnit): no stereotypes on domain classes (generated `*MapperImpl` excepted), controllers never depend on repositories/`JdbcClient`, repositories never log, mutating `*ServiceBean` methods are `@Transactional`, `@ExceptionHandler` only in `web/`, and the exception base classes above.

## Development Commands

### Backend
```bash
# Navigate to API directory
cd api

# Run application (starts Spring Boot and Docker Compose services)
./mvnw spring-boot:run

# Run tests
./mvnw test

# Build
./mvnw clean package

# Build the production image: Paketo buildpacks, tagged rslima/ricash (pom.xml imageName).
# Production runs it retagged registry.digitalocean.com/ricash/ricash-api:latest; pushing
# that tag triggers the App Platform deploy. CI's deploy job does this for every push to
# develop that changes api/** (or backend.yml), so code merged there ships
./mvnw spring-boot:build-image

# Alternative image from the multi-stage Dockerfile (not what production runs)
docker build -t ricash-api .
```

### Frontend
```bash
# Navigate to frontend directory
cd frontend

# Install dependencies
npm install

# Run dev server
npm run dev

# Build for production
npm run build

# Preview production build
npm run preview

# Lint
npm run lint
```

### Docker Services
The `api/compose.yaml` defines required services:
- **PostgreSQL**: localhost:5432 (db: ricash, user: ricash, pass: secret)
- **Keycloak**: localhost:9180 (admin/admin, realm: Ricash)

Services start automatically with `spring-boot:run` via spring-boot-docker-compose support.

## Observability
- Platform alerts are Terraform (`infra/app.tf` app-spec `alert` blocks, `infra/monitoring.tf` uptime check and database policies), emailed to `alert_emails`. They cover what the app cannot report itself: failed deploys, restarts, CPU/memory, the public health endpoint being down or slow, the TLS certificate, and database CPU/memory/disk. Thresholds are first guesses; tune them from the baseline rather than silencing them
- Grafana alert rules and the dashboard are Terraform too (`infra/grafana.tf`, dashboard JSON in `infra/dashboards/ricash.json`), emailed to the same `alert_emails` through one receiver. Rules route by their own `notification_settings`, never the stack's notification policy tree. They cover what only the telemetry shows: ERROR log lines (5xx and jobs that threw), p95 latency, old-gen heap after GC, telemetry stopping, a daily job not completing in 26 h, EODHD quota use and refusals, provider items without data, and frontend errors. Metrics carry `job="ricash-api"`, logs `{service_name="ricash-api"}` with `severity_text` and `scope_name` (the logger) as fields; each process also sends `service.instance.id` (its hostname, else a random UUID; the metrics' `instance` label), so the two containers alive during a deploy write separate series, and queries must aggregate across instances (`sum`, `max`, `absent`) rather than assume one series; both carry `deployment_environment_name`, and every rule and panel keeps to `"production"` so telemetry from a dev run never counts. Each rule links to a dashboard panel by its id in the JSON; keep the ids when editing the dashboard. Rules and dashboard are provisioned: change them here, not in the Grafana UI
- The API pushes metrics, traces and logs over OTLP (`spring-boot-starter-opentelemetry`) to Grafana Cloud in prod (`OTLP_*` env from `infra/app.tf`). Export is off unless `OTLP_EXPORT_ENABLED=true`, so dev and tests never call out; `management.opentelemetry.map-environment-variables: false` makes Boot ignore `OTEL_*` variables, which would otherwise override `application.yml` endpoint and credentials included. Every request and job is traced (sampling 1.0), with one span per SQL statement (datasource-micrometer, statement text only, never parameter values). `telemetry/TelemetryConfiguration` decides what is recorded: server spans carry the request id as `ricash.request_id` (find a trace from a quoted "Error ID"); actuator requests and SQL outside a request or job are not observed; Spring Security observations are off
- **Spans leave the process only through `telemetry/ScrubbingSpanExporter`** (it wraps every `SpanExporter` bean via the app's own `SpanExporters`): URL attributes lose their query string, exception events keep only `exception.type`, status descriptions are dropped, and `...token=`-style parameters are masked. Never export spans another way. Exported logs are the console lines, attached in code by `telemetry/OpenTelemetryLogExport` (no `logback-spring.xml`, which would replace Boot's console setup), so the logging rules above are what keeps them clean
- Frontend failures arrive at `logging/ClientErrorController`: one WARN line per report (`Client error <KIND> on <platform> at <route>`; the stack in a separate `stack` field, which the prod JSON and the exported log record carry and the dev console does not) and `ricash.client.errors` tagged `kind` and `platform`. A failed sign-in cannot be reported: the endpoint needs a signed-in user
- Meters: dotted lowercase names under `ricash.` (`ricash.provider.items`, tagged `sweep` and `result` from the closed enums in `ledgers/ProviderItemCounter`; `ricash.client.errors`). Tags must come from a small fixed set: never a user, ledger, slug, id, currency, ISIN or free text. Never name a tag `job` or `instance`: the OTLP-to-Prometheus translation overwrites them from the resource (`service.name`). A counter an alert takes `increase()` of is registered at zero for every tag combination on startup, since a series that first appears already at 1 shows no increase; where that is impossible (framework meters), alert on log lines instead. Latency histograms are a few SLO buckets (`management.metrics.distribution.slo`), not full percentile histograms, to stay inside the free tier's series limit

## Database Migrations
- Located in `api/src/main/resources/db/migration/`
- Flyway naming convention: V{version}__{description}.sql
- Migrations run automatically on application startup
- Never edit an applied migration (checksums); add a compensating one instead (see V14)
- **Production database**: the API, and so Flyway, connects as the `ricash` user (`digitalocean_database_user.ricash`), never the cluster admin `doadmin`. `ricash` owns the `ricash` database's tables and functions and holds `CREATE` on its `public` schema; `doadmin` still owns the databases themselves and reaches the tables through its membership in `ricash`. A migration needing more than that (an extension, roles, grants to another user) must be run as `doadmin` by hand; the database firewall admits only the app, so that means a temporary `ip_addr` rule (`doctl databases firewalls append`), which the next `terraform apply` removes. Never `REASSIGN OWNED BY doadmin` there: it also hands over the databases `doadmin` owns, `defaultdb` included

## Testing
- Frontend: Vitest strips types without checking them, so `frontend/tsconfig.test.json` (a `tsc -b` reference) type-checks the tests; `npm run build` and CI fail on test type errors as on app code
- Unit tests: Mockito for `*ServiceBean`s and mappers
- Integration tests: `@SpringBootTest` + Testcontainers (postgres pinned to 18.1 in `TestRicashApplication`); shared raw-SQL seeding via `testsupport/DbFixtures`
- Web tests: `@WebMvcTest` + `@Import({WebTestConfiguration.class, SecurityConfiguration.class})` + `@ImportAutoConfiguration(JsonApiMediaTypeConfiguration.class)` (the JSON:API converter is not part of the slice by default; `WebTestConfiguration` also imports the helper beans controllers inject, which the slice skips); authenticate requests with `WebTestConfiguration.jwtFor(userId)`, or `adminJwtFor(userId)` for a user holding the admin role
- Atomicity tests (`TransactionJdbcRepositoryTest`, `EnvelopeAccountMappingJdbcRepositoryTest`) intentionally omit `@Transactional` on the test class so rollback behavior is observable. They force a mid-write failure the services cannot pre-check (numeric overflow, a duplicate unique key). `EnvelopeAllocationJdbcRepositoryTest` omits it too, so a second, uncommitted connection can race the allocation upsert
- Cross-tenant tests: one `*OwnershipTest` per domain (accounts, envelopes, exchange rates, instruments, transactions). Each covers foreign ids in the URL and in request bodies, and asserts the victim's rows and trigger-maintained summaries are unchanged

## Security & Authentication
- All endpoints except GET /index.html, GET /actuator/health and the GET /actuator/health/liveness|readiness probes require authentication. Neither probe includes the database. App Platform's readiness check (`health_check` in `infra/app.tf`, which only stops routing traffic) uses `/actuator/health/readiness`, and its liveness check (`liveness_health_check`, which restarts the API) `/actuator/health/liveness`; the uptime check (`infra/monitoring.tf`) watches the full `/actuator/health`, database included
- 401s are logged at INFO with the failed check (missing, expired or malformed token, issuer/audience mismatch), never the token: `SecurityConfiguration.authenticationEntryPoint` wraps the resource server's own entry point
- Dev JWTs issued by Keycloak (issuer: http://localhost:9180/realms/Ricash); prod uses Auth0 with audience validation (`application-prod.yml`). The Auth0 post-login action (`infra/auth0.tf`) sets `preferred_username` to the username or email, and denies a login whose email is unverified. The API keys users by `sub`, but still moves a pre-V17 user to their `sub` by that claim, so a password sign-up with someone else's address would otherwise take over their old account. Terraform does not manage the tenant's connections or their sign-up settings
- Stateless session management (no server-side sessions)
- Offline/PWA: no API data outlives sign-out: the service worker precaches only the app shell and never caches API responses (Workbox keys by URL, not by the `Authorization` header). `frontend/src/lib/purge-api-cache.ts` deletes the `api-cache` older builds left on devices
- Controllers obtain the user id via the injected `web/AuthenticatedUser` (`authenticatedUser.userId(principal)`): the token's `sub`, the converter's principal claim. `ricash.security.jwt.legacy-user-claim` (`preferred_username`) is read only to link pre-V17 users
- **Roles**: `configuration/JwtRolesConverter` turns each role name in the access token into a `ROLE_<name>` authority. The claim is a path, one claim name per level, in `ricash.security.jwt.roles-claim`: Keycloak's `[realm_access, roles]` in dev, the flat `https://ricash.app/roles` that the Auth0 post-login action sets in prod (`JwtClaimPropertiesBindingTest` pins both; a wrong path fails closed, silently). The only role checked is `admin` (`AuthenticatedUser.ADMIN_ROLE`, case-sensitive), required by a URL rule in `SecurityConfiguration` for the on-demand provider fetches (`POST /v1/exchange-rates/fetch`, `POST /v1/exchange-rates/refetch`, `POST /v1/ledgers/*/instrument-prices/fetch`; an admin still reaches only their own ledgers); anyone else gets a bodyless 403 from the security filter. Admin-only endpoints are URL rules there, not method security; the one exception is deleting a provider exchange rate, which depends on the row, so `ExchangeRateServiceBean.deleteRate` throws `AccessDeniedException` and `GlobalExceptionHandler` rethrows it to the same 403. The frontend hides admin-only controls with `useIsAdmin` (`GET /v1/me`); the API enforces the role either way. Granting it: a Keycloak realm role `admin` in dev; in prod, Terraform's `auth0_role.admin` for the users in `auth0_admin_user_ids`. A role change reaches the API with the user's next access token; signing in again forces one
- Frontend sessions: oidc-client-ts renews tokens automatically on every platform (refresh-token grant on native, which requests `offline_access` via `VITE_AUTH_SCOPE` in `.env.android`/`.env.ios`; the silent-renew iframe on web). Any API 401 goes to `frontend/src/lib/session-recovery.ts`: one silent renew, else a local sign-out (cache cleared, sign-in card, one toast). `ApiError.detail` carries the backend's JSON:API `errors[].detail`, which `useErrorHandler` shows under the localized title for 400/409. `ApiError.requestId` (the `X-Request-Id` header, else `errors[].id`) appears on every API error toast as "Error ID", with a Copy ID button where the clipboard API exists, so bug reports can quote the id the backend logged

## API Conventions
- Backend base path: `/v1/` (the frontend proxy exposes it as `/api/v1/`)
- Pagination: query params `page[number]` and `page[size]` (default size 20; instrument prices default 50, category drill-downs 200; capped at 500)
- Response format: JSON:API with HATEOAS links (self/first/last/next/prev on lists)
- Error format: JSON:API error documents from `GlobalExceptionHandler` (404 not-found, 409 conflicts and constraint violations, 400 bad input/validation, 500 unexpected), including Spring MVC's own errors. Each error's `id` is the request id, also sent as the `X-Request-Id` header (exposed to CORS clients)

## Key Technologies
- **MapStruct**: DTO mapping (configured with Lombok binding)
- **Lombok**: Boilerplate reduction (configured as annotation processor)
- **Testcontainers**: Integration tests with PostgreSQL containers
- **ESLint**: Frontend linting with TypeScript support

## Known Follow-ups (out of scope so far, confirm before "fixing")
- `EnvelopeBalance` has no currency; envelope spent/to-be-budgeted math sums across currencies for multi-currency ledgers (API-shape change to fix)
- Several report endpoints serve plain JSON DTOs (BalanceSummary, MonthlyReport, BudgetSummary, envelope-account maps) under the JSON:API media type
- Account `status` cannot be changed after creation (`UpdateAccountRequest` has no status field) — possibly intentional
- Exchange-rate sweep enrollment is permanent: once a pair has an EXTERNAL_API row it is refreshed daily forever (opt-out = an admin deletes its EXTERNAL_API rows). Any user can enroll a pair: a conversion with no stored rate fetches and stores one. Each directed pair costs one EODHD call per day (two when only the inverse ticker has data) — no batching per base currency, and inverse duplicates (USD→BRL and BRL→USD) each count. The calls share the token's daily quota with the instrument-price refresh (the EOD Historical Data plan allows 100,000 a day, `eodhd_daily_call_limit` in `infra/variables.tf`; the free plan allowed 20 and one year of forex history); batching would need an ExternalExchangeRateService API change
- EODHD dates forex bars by UTC day and the current day's bar keeps moving until the day ends; the sweep stores it at 18:00 BRT (21:00 UTC) and only the manual stored-rate re-fetch settles it afterwards
- Deploys: the API ships from CI (`backend.yml`'s deploy job, gated on pushes to `develop` touching `api/**` or the workflow itself): it builds `rslima/ricash` (the pom's `imageName`, which `-Dspring-boot.build-image.imageName` cannot override), tags it and pushes `:<sha>` and `:latest`, and App Platform's `deploy_on_push` deploys `:latest`. The frontend static site is built by App Platform from `develop` on every push; `frontend.yml`'s own deploy job is gated on `refs/heads/main`, a branch that does not exist, so it never runs (it would also need a `DO_APP_ID` secret the repository lacks). Change either gate only when asked
- Transaction-list pagination links render unset optional filters as a URI template (`...{&description,year,month}`, `meta.isTemplated: true`), pinned by `PaginationLinksGoldenTest`. Expanding them (`Link.expand()` in `PagedModels`) would be a deliberate contract change
- One user per sign-in method: someone who signs in with Google and with email + password (same email) has two separate accounts, and after V17 their old data went to whichever they used first. Auth0 account linking would merge them; not done
- Pre-V17 users who never sign in again keep their email-keyed row; the linker stays until no such rows remain
- The frontend account form does not uppercase the currency it sends (the transaction, exchange-rate and instrument forms do), so a lowercase code there gets a 400 from `@CurrencyCode`

## Envelope rollover semantics
Budget balances are computed from one activity query (`EnvelopeAllocationRepository.findMonthlyActivityBy*`) folded in `EnvelopeServiceBean`. The semantics are pinned by `EnvelopeRolloverGoldenTest` — clamp-at-zero carry, gap months break the chain, spend-only months keep it alive, 2020-01 floor. Do not change those numbers without deciding so deliberately.
