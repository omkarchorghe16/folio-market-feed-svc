---
applyTo: "**"
---

# Project rules: folio-market-feed-svc

Repository-specific rules. The shared rules in the other `.github/instructions/` files (managed by
dev-standards) also apply; where this file is more specific, it wins. Edit this file here.

## Paths and instances

- Paths here are `/api/<area>` without a version: the service is older than the shared `/api/v1` rule, and the web and iPhone
  apps use these paths. New endpoints follow the existing ones; do not mix in `/api/v1`.
- Only one instance may run: the schedules, refresh queues, limits and caches are in its memory.

## Database

Local and dev (Docker, and Kubernetes namespace `dev`) use one database: `folio_pro` on the Mac's PostgreSQL.
Never create another one in Docker or Kubernetes (no database service, StatefulSet or volume). Tests keep their
throwaway databases.

## Layout and reference classes

- Base package `com.stocknews`, one package per feature. A feature package holds its controllers, services, entities,
  repositories, DTOs and `*Properties`; this replaces the shared rules' `controller` / `service` layer packages, while
  the layering itself (controller -> service -> repository) still applies.
  - `stock`, `etf`, `crypto`, `ipo`, `mutualfund`: the AI analyses and catalogs of each asset.
  - `research` (sector and industry research), `sector` (sector and stock records), `prompt` (Admin prompt editor),
    `ai` (Gemini and Groq clients, `ResearchProperties`, shared analysis types).
  - `marketdata`: `us/{finnhub,fmp,yahoo,alphavantage,twelvedata,nasdaq,sec,market}` and `india/{tapetide,upstox,nse,groww,market}`.
  - `marketdata/prices` (saved prices of many symbols) and `latest` (newest analyses of a page) only read what is saved: never add a provider call there.
  - `digest` (with `news` clients and `notification`).
  - `common`: `config` (`AppProperties`, `RestClientConfig`, `WebConfig`), `logging`,
    `exception/GlobalExceptionHandler` (ProblemDetail errors), `model`.
- Resources under `research/`: `prompts/` (editable prompt text), `schemas/` (answer formats), `catalog/` (starter
  sectors and industries).
- Match `StockController` / `StockService` for CRUD and `FmpProfileClient` / `FmpProfileService`
  for a provider. Controller tests: `*ControllerTest` in the same feature package under `src/test/java`.
- Lombok is used: `@RequiredArgsConstructor` and `@Slf4j` where nearby code uses them.

## Naming exceptions

- JPA entities are the domain noun without a suffix: `Stock`, `FmpStockProfile`.
- Controllers never return an entity: the market data controllers (`marketdata/**`) answer with a `*Response` record per saved
  row (`FmpStockProfileResponse.from(entity)`), so a new column reaches the web and iOS apps only when it is added to the record
  on purpose. `MarketDataResponseContractTest` fails when an entity and its Response stop serialising to the same JSON; add a
  new pair to it.
- Single-resource services (`StockService`) keep their short verbs: `create`, `find`, `findById`,
  `update`, `delete`, `createBulk`. Provider services, India controllers and schedulers use
  verb + noun (`fetchProfiles`, `getQuote`, `sendDigest`).
- No wildcard imports.

## Persistence

- Hibernate `ddl-auto: update` manages this service's tables (no Flyway). It cannot add a
  `NOT NULL` column to a non-empty table; backfill manually first.
- The database is the shared `folio_pro` PostgreSQL (`localhost:5432` from the host,
  `host.docker.internal:5432` from the Compose container; Compose does not run PostgreSQL). All
  tables of both services live in the `public` schema. Never alter or map the Flyway-managed tables
  of `../folio-portfolio-api` (`portfolios`, `holdings`, `watchlists_*`, `watchlist_items_*`,
  `user_preferences`), keep table names unique, and never suggest `flyway clean` on this database.
- H2 for tests via `src/test/resources/application.yml`; `PostgresSchemaIntegrationTest` (Testcontainers, tag `postgres`) lets Hibernate create the tables on PostgreSQL 16 in Docker, and `-DexcludedGroups=postgres` leaves it out.
- ETFs and funds get no `ratios-ttm` call, and a refresh without ratios keeps the saved P/E and EPS (the free plan
  gives ratios for some symbols only).
- FMP profiles are upserted by unique symbol, keeping `id` and `created_date`; `updated_date` changes
  on each refresh. GET and POST `/api/fmp/profiles` serve rows younger than
  `fmp.profile-refresh-days` (21; days in `fmp.profile-refresh-time-zone`) from PostgreSQL and fetch other symbols from FMP one at a time,
  saving each as soon as it is fetched. Key, US-exchange and quota checks run only when a fetch is
  needed. When the quota cannot cover every stale symbol, as many as fit are fetched (unsaved symbols
  first, then the oldest rows) and the rest are returned from their saved rows (an empty list when none is
  saved). An FMP `429` stops FMP calls for an hour. `marketdata/us/finnhub/FinnhubMarketDataService` is the Angular app's first
  source of US prices and ratios (FMP: company details); it serializes calls and pauses after a rate limit. A failed refresh keeps the saved row.
- Sector research (`/api/research/sectors`, packages `ai` and `research`): US and India have separate tables, one saved
  analysis per sector and provider. Providers return JSON (never HTML) for the schema of each `SectorAnalysisPart`
  (`research/schemas/sector-*-schema.json`);
  `SectorAnalysisParser` checks it. `research/prompts/sector-analysis-prompt.txt` is the owner's prompt: never rewrite it;
  format rules stay in `SectorAnalysisPromptFactory`. A new field needs the schema, `SectorAnalysisContent`, the parser, the prompt's size
  limits and the Angular models. Keep answers within Groq's free 8,000 tokens a minute. Calls run one at a time, are
  counted in `ai_api_calls` and pause after a 429 (`AiUsageInterceptor` counts every HTTP request per model in `ai_model_usage`). Only Gemini has fallback models, asked in turn before Groq after a server error,
  timeout, 404 or 429 (quotas are per model), never after a refusal; a 429 from the last one pauses Gemini. Groq retries once only for `json_validate_failed`. These tables are unrelated to `sectors`/`stocks`. `TickerChecker` compares AI companies with the symbol
  lists when reading; keep the name rules in `CompanyNames` with their test cases. Industries sit under a sector with their own tables and
  reports (`AnalysisTarget`); an industry report has no outlook part.
- Bulk stock-symbol ingestion (`POST /api/stock-symbols`, needs `sectorId` and non-empty `tickers`)
  delegates to `StockService.createBulk`: symbols are normalized, existing tickers in the same
  sector are skipped, and new records are returned.

## Errors

Always `Problems.of(status, message[, fields])`: an RFC 9457 `application/problem+json` body plus `message`, `details`,
`errors` (the same field map; the sector research page reads `errors`) and `timestamp`. Never a hand-built map, also in a
filter (`AdminOnlyFilter` writes the same body). A new handler goes in `GlobalExceptionHandler`; `ErrorContractTest` shows the
shape. Spring's own request errors and `ResponseStatusException` keep their status; only an unknown exception is a 500.

## Paths in filters

A filter that decides who may call something reads the path with `common/config/RequestPaths.of(request)`, never `getRequestURI()`: Spring
decodes the path before it finds the controller, so `/api/ai/%70roviders` would otherwise pass the check and still be answered.

## Rate limit (AI calls)

`common/ratelimit/AiRateLimitFilter` (Bucket4j token buckets, registered by `RateLimitConfig` after the admin check) limits every
POST that starts an AI analysis or screen (the list is the `AI_POST` pattern: add a new AI endpoint there and to
`AiRateLimitFilterTest`): per person when a valid access token names one (`ratelimit.ai-per-user-per-minute`, 6) and always per
client address (`ratelimit.ai-per-address-per-minute`, 20). Past a limit: 429, `Retry-After` and the standard problem with the
wait in the text. A missing or wrong token is not an error, the caller then counts by address only; reading saved analyses is
never limited. The address is the LAST `X-Forwarded-For` entry, which is what nginx appended (earlier entries can be forged); a
call that reaches the service without nginx and with a forged header can pick its own address, so keep the service ports
closed to the outside. Buckets are in memory (at most 50,000, forgotten after 10 idle minutes), so a restart or a second
replica starts fresh. Metric `ratelimit_requests_total{group,scope,result}`; panel "Calls refused by a rate limit" on the
overview dashboard. The address is never logged.

## Resilience (provider calls)

Every `RestClient` built in `RestClientConfig` ends with `ProviderResilienceInterceptor` (`common/resilience`): one
Resilience4j circuit breaker per provider host (name = host, never a URL), settings under `resilience:` in `application.yml`.
A call counts as failed for the circuit on a network error, a timeout or HTTP 5xx, never on 4xx or 429. When the circuit is
open the call throws `ProviderUnavailableException` (an `IOException`, so RestClient reports it like any network failure and
the caller's existing handling, saved rows or a 502/503, applies). A GET is tried again once, after a failed connection or
502/503/504 only (never after a 429 or a read timeout, so no quota is spent twice; never a POST), with a jittered wait.
Keep new clients on `withTimeout` so they get this; never build a `RestClient` by hand.

What stays hand-written on purpose: the quota pauses (Tapetide `pausedUntil` with its reason and the status endpoint, Gemini
and Groq `pausedUntil`, FMP's one-hour stop after a 429, Groww's "never retry a 429"), because a person sees why and until
when; the durable daily counts (FMP, Alpha Vantage); and the serialized fetches. `FinnhubRateLimiter` is a Resilience4j
`RateLimiter` (one call per 1.1 s). Metrics: `resilience4j_circuitbreaker_*` (state, not-permitted calls, failure rate),
`resilience4j_ratelimiter_*` and `provider_call_retries_total`; panels are on the "Data and AI providers" dashboard.

## Caching

Caffeine caches (`common/config/CacheConfig`, one place for names, time to live and size) hold plain records, never JPA
entities and never anything that differs per user. A `@Cacheable` read needs a `@CacheEvict` on every method that writes
the same tables, and a time to live as the safety net for writes that bypass the service. Calls inside one bean are not
cached, so a cached method that another method of the same class calls needs its own bean. The eviction runs after the
commit (`@EnableCaching` has a higher precedence than the transaction advice). Caches live in one instance's memory: with
several replicas a change reaches the others when their entries expire. `sectors` (`SectorService.findAll` and
`findByMarket`) and `stockSymbols` (`StockService.find` for all stocks or one sector; a ticker search is not cached because
its keys are unbounded) are dropped by every write of `SectorService` and `StockService`, which are the only writers of
`sectors` and `stocks`. `listedSymbols` (`ListedSymbolService.findSymbols`) is dropped by `replaceLists`. `mutualFundCatalog` (`MutualFundCatalogSnapshot.get`, the list of every listed fund as plain records)
is cleared by `MutualFundSyncService` when a sync changes the funds and expires after an hour. `companyMarketCaps`
(`CompanyMarketCapService.findMarketCaps`, NSE's market values by company name) expires after an hour. `navHistory`
(`NavHistoryService.getHistory`, every past NAV of a fund plan) only expires, after 6 hours. `IpoService` keeps the provider
answers of the IPO page in its own Caffeine cache (`ipo.cache-minutes`, at most 500 answers, one provider call at a time, bound
to the same hit ratio panel as `ipo`). The hit ratio is the panel "Cache hit ratio" of the overview dashboard. Not cached on
purpose: the saved AI analyses, which the Angular app polls while a job runs, and the other provider answers, which have their
own pauses and quotas.

## Editable prompts

- `/api/prompts` (`PromptService`, package `prompt`) edits the prompts from the Admin page. A new prompt needs a `PromptKey` and a
  default file `research/prompts/*-prompt.txt`. Prompt factories read `PromptTexts`, never a file directly.
- The database is the one reference. A saved prompt lives in `ai_prompts.prompts` (the one table outside `public`; Hibernate
  creates the schema) and is the text in use. The file is only the built-in default, read when nothing is saved and after Delete;
  the app never writes it (no file status, no `prompt-source-directory`). A change to a default file therefore reaches a prompt
  only when that prompt has never been saved; to change a saved prompt, save it again in Admin (or PUT `/api/prompts/{key}`).

## Analysis sections and news

The AI answers (stock, ETF, sector) keep their typed fields (the web and iOS apps draw charts from them) and add an open
part: `sections`, a list of `AnalysisSection` (title, text, bullets, and an optional table as columns and rows). The editable
prompt decides what goes there, so a new part of a prompt (products and revenue, raw materials, customers, partners, news)
needs no code change (Groq reads the fixed rules only, so a part that must always be there, such as "Clients and revenue",
"Partners" and "How the business works, start to end" of a stock, is also named in the rules of its prompt factory); `AnalysisSections.clean` limits their number and size. For the sector the open part is its own request
(`SectorAnalysisPart.SECTIONS`, Gemini only, as Groq reads the fixed rules only). A new typed field is still a schema, record,
parser and web change.

News is found by the server, never by the AI, which cannot open a website: `ai/news/AnalysisNewsClient` takes US news from
Finnhub (by ticker; for a sector the general market news filtered by the sector's words) and Indian news from NewsAPI (by
company or sector name), with keys from `FINNHUB_API_KEY` and `NEWSAPI_KEY` sent in headers. The news has no links on the
owner's request: the headline, publisher and date go to the AI (as data) and are saved with the analysis (`news`) for the web app
to show, and the model must not write web links. Only the last 28 days are asked for (`DAYS`): the owner wants current news, and
NewsAPI's free plan answers 426 to a search that starts more than 30 days ago. India is searched by `pressName` (the first two
words of the company name), and headlines that name the company come first. Without a key, or on a failure, no live news is
found: a stock analysis then says so and gives no older news (owner's request, 2026-12-27); the ETF and sector prompts ask the
model for the most important news it knows, each item marked MODEL KNOWLEDGE (it may be out of date; never invented). Results
are cached 30 minutes (`analysisNews`). Tapetide's free access has ended, so it is not used for news.

## Providers

- India fundamentals fall back to Upstox (`UpstoxFundamentalsService`, serialized so a limit error stops further
  calls); the Angular India page merges them over saved Tapetide values.
- IPO page (`/api/ipo`, package `ipo`, clients `marketdata/us/finnhub/FinnhubIpoClient` and `marketdata/india/upstox/UpstoxIpoClient`): the US
  calendar from Finnhub and the India lists and details from Upstox, with the keys already configured. `IpoService`
  reuses answers for `ipo.cache-minutes`, calls providers one at a time and never caches a failure; Upstox issue sizes
  (crores) are converted to rupees there, and only http(s) document links are passed on.
- IPO analysis (`/api/ipo/{us|india}/{id}/analysis`, `IpoAnalysisService`): reuses the Gemini and Groq clients, limits and
  worker of the sector analyses and saves one analysis per market, IPO and provider in `ipo_analyses`. Its editable prompt
  is `research/prompts/ipo-analysis-prompt.txt`, which is the owner's: never rewrite or "improve" it, and keep it under
  `groq.max-prompt-characters`. The answer's format lives in `ipo-analysis-schema.json` (keep it in step with
  `IpoAnalysisContent` and `IpoAnalysisParser`) and the fixed rules in `IpoAnalysisPromptFactory`.
- ETF type analysis (`/api/etf-types/{us|india}/analysis`, `etf/EtfTypeAnalysisService`): same machinery as the IPO analysis,
  saved per market, type name and provider in `etf_type_analyses`. Two requests per analysis (CORE by every provider, EXTRA by
  Gemini only), so Groq's free plan fits; keep `etf-type-analysis-schema.json` small and in step with `EtfTypeAnalysisContent`,
  `EtfTypeAnalysisParser` and the limits in `EtfTypePart`. The editable prompt `research/prompts/etf-type-analysis-prompt.txt` is the
  owner's: never rewrite it.
- Single ETF analysis (`/api/etfs/{us|india}/analysis`, `etf/EtfAnalysisService`): built like the crypto analysis (one
  request per provider), saved per market, upper-case ticker and provider in `etf_fund_analyses`. Keep
  `etf-analysis-schema.json` in step with `EtfAnalysisContent`, `EtfAnalysisParser` and the Angular `EtfAnalysisContent`.
  The editable prompt `research/prompts/etf-analysis-prompt.txt` is the owner's once they replace the starter: never rewrite it.
- ETF splits (`/api/etfs/{us|india}/splits`, `etf/EtfSplitService`): sizes and sectors of ETFs without a public report, one row per market and ticker in
  `etf_splits`. Keep `etf-split-schema.json` in step with `EtfSplitContent` and the Angular `EtfSplitEstimate`; its sector names are those of the Angular
  `sector-names.ts`. Short AI requests that the caller waits for go through `ai/AiRequestRunner` (provider order, limits, pauses).
- Single stock analysis (`/api/stocks/{us|india}/analysis`, `stock/StockAnalysisService`, the watchlists' AI button):
  built like the single ETF analysis, saved per market, upper-case ticker and provider in `stock_ai_analyses`. Keep
  `stock-analysis-schema.json` in step with `StockAnalysisContent`, `StockAnalysisParser` and the Angular
  `StockAnalysisContent`. The editable prompt `research/prompts/stock-analysis-prompt.txt` is the owner's once they replace the
  starter: never rewrite it.
- Past NAVs (`mutualfund/nav`, `NavHistorySource`, mfapi.in): for SIP instalments only; the latest NAV stays the catalog's. The client sits in
  the feature package, not in `marketdata`, so that the recorded package cycle does not grow.
- Mutual funds (`/api/mutual-funds`, package `mutualfund`, Groww in `marketdata/india/groww`): the read endpoints use only the `mf_*`
  tables; only `MutualFundSyncService` calls the source, through `MutualFundSource`. Never retry a Groww 429 and never start
  a sync while `pausedUntil` lies ahead (the owner asked for this, so the page can explain the pause instead). Keep the Groww
  fixtures in `src/test/resources/groww` real (trimmed) answers, and map new fields in `GrowwMutualFundMapper` from what they
  contain. Keep `mf-analysis-schema.json` in step with `MutualFundAnalysisDtos.Content`, `MutualFundAnalysisParser` and the
  Angular `MfAnalysisContent`. The two `research/prompts/mf-*-analysis-prompt.txt` files are the owner's once they replace the
  starters: never rewrite them.
- FMP, Finnhub, Yahoo and Alpha Vantage (US); Tapetide and Upstox (India). Reuse the `RestClient`
  from `RestClientConfig`. Durable daily quotas are counted from persisted calls.
- Tapetide: `TapetideClient` pauses all calls for `tapetide.pause-minutes` (or a 429's Retry-After) after a
  quota/plan-expired tool error, a 429 or rejected credentials, and throws `TapetidePausedException`
  without a network call meanwhile (`tapetide.plan-pause-minutes`, 24 h, when the plan itself has ended). `TapetideStockService` then serves saved rows and logs the skip at DEBUG;
  `GET /api/india/tapetide/status` reports the pause. The pause is in memory, so a restart ends it.
  The Angular India page uses `GET /api/india/upstox/quotes` as its price fallback.
- Every provider with a quota stops calling after its limit error and serves saved rows. Keep fetches serialized so
  concurrent requests cannot continue after the first limit answer, and cover that in a test.
- Symbol lists are in the table `listed_symbols` (`marketdata/symbols`): `ListedSymbolService` replaces a list (`SymbolSource`)
  at a time and merges a market's lists in the enum's order; `SymbolSearch` is the one ranking for both markets. Never store
  them in files again. A company that is only on BSE gets its quote from BSE (`UpstoxMarketDataService.refreshQuotes`).
- India symbol lists (`marketdata/india/nse`): keyless CSV downloads through `nseRestClient` (`nse.timeout-seconds`,
  browser-like `User-Agent`), and Upstox's instrument files for what NSE's lists leave out and for BSE. NSE's main and ETF
  lists are required; a failure of another keeps its stored rows.
- US ETF holdings (`marketdata/us/sec`): SEC EDGAR Form N-PORT through `secRestClient`. The SEC wants a contact address in the
  User-Agent: only from `sec.contact-email`, never in code, tests, logs or Git; without one it is not called.
- US symbol lists (`marketdata/us/nasdaq`): Nasdaq Trader `nasdaqlisted.txt` / `otherlisted.txt` through
  `nasdaqRestClient`; `NasdaqSymbolFileParser` finds columns by header, skips test issues, maps
  `ETF` to `type` and rejects a file without the closing `File Creation Time` line.
  `NasdaqSymbolService` replaces both lists only after both parse.
- `k8s/deployment.yaml` uses the `Recreate` strategy (one scheduler, free database connections first), at most 5
  database connections, and no SQL or Spring web debug logging.
- Scheduling and notifications: see the project skill `spring-boot-scheduling-notifications`.

## Combined market data

- `marketdata/us/market`: `UsMarketDataService` answers from saved rows and never waits for a provider;
  `UsMarketRefreshService` refreshes stale symbols on one background thread; `UsMarketDataMerger` is the only place
  that chooses between providers. Change a merge rule there, with its test, not in the Angular app.
- `marketdata/india/market` is the same for NSE (`IndiaMarketDataMerger`, `TapetideProfileReader`). Both refresh services use
  `marketdata/BackgroundRefresher`; add a kind of work as a lane there.

- Reserves for what the main providers lack: `india/nse/NseDailyStatsService` (NSE's daily files, one download for every
  symbol; take the trading day from the file, as NSE answers a holiday's address with the day before) and, through
  `us/market/UsReserveService`, Twelve Data (quotes) and Alpha Vantage (company figures, 25 calls a day). A reserve is asked last,
  and only for symbols whose merged row still lacks a value when their turn comes.

## Logging

- `common/logging/RequestLoggingFilter` logs each request once (5xx with a stack trace redacted by `ExceptionLog`);
  `RequestExceptionRecorder` hands it the exception without changing the response.
- `common/logging/LoggingAspect` logs public controller, service and component methods; do not add per-method entry or
  exit logs. A new stereotype-annotated class is covered automatically.
- Build every `RestClient` in `common/config/RestClientConfig` so `OutboundCallLoggingInterceptor` logs its calls. Add a
  provider whose URL path holds a credential to the interceptor's redaction.
- The ID in the log pattern is the `requestId` MDC value.

## Secrets and configuration

- Secrets come from environment variables, the git-ignored root `application-secrets.yml`
  (imported by `application.yml`, for host-run Maven/IDE) or the git-ignored `.env` (Compose).
  `application-secrets.yml` is developer-owned: never overwrite, regenerate or move its values.
  `src/main/resources/application-local.yml` is tracked and must stay free of credentials.
- CORS for `/api/**` is in `common/config/WebConfig.java` (`cors.allowed-origins`, env
  `CORS_ALLOWED_ORIGINS`, default `http://localhost:4200`). Restart after config changes.

## Docs, API contract and deployment

- Start from `docs/INDEX.md`: it says which file answers which question and which to update for which change.
  `docs/code-map.md` lists every controller; `bash scripts/check-docs.sh` checks it. The README is a short entry
  point; put detail in the matching `docs/` file. A provider, main flow, technology or design decision changes
  `docs/architecture.md` (Mermaid diagrams of what runs today).
- Postman: `postman/stock-news-scheduler.postman_collection.json` with `{{url}}` and the local
  environment; requests can have real side effects (digests, provider calls).
- `.github/workflows/ci-cd.yml` tests, packages and builds a Docker image on every push and pull request,
  publishes it to GHCR from `main`, and deploys to Docker Desktop Kubernetes through the self-hosted Mac runner
  (label `folio-dev`) when the repository variable `KUBE_DEPLOY_ENABLED` is `true`; optional secret
  `APP_SECRETS_YAML`. `../folio-portfolio-api` has the same workflow and `../folio-pro-ui` the same publish and deploy jobs; keep them alike. The
  deploy job must never run for pull requests (public repository). `k8s/` and `scripts/deploy-local-k8s.sh` are an optional single-replica Docker Desktop
  workflow (scheduling is instance-local). The `Dockerfile` is multi-stage and builds the jar itself.
- `../folio-pro-ui` runs this service with the UI and folio-portfolio-api: its `compose.yaml` includes this
  `compose.yaml` (service name `news-scheduler`) and its `scripts/deploy-local-k8s.sh` calls this repository's
  script (Service `folio-market-feed-svc` in namespace `dev`). Keep those names, or update the UI repository's
  nginx routing (`docker/nginx.conf.template`, `k8s/deployment.yaml`) with them.

## JSON (Jackson 3)

- Spring Boot 4 uses Jackson 3: classes are in `tools.jackson.*` (annotations stay in `com.fasterxml.jackson.annotation`) and
  its exceptions are unchecked. Read a `JsonNode` with a default (`asString("")`, `asInt(0)`): the forms without one throw on
  a missing or odd value. Keep `spring.jackson.use-jackson2-defaults: true`; tests build theirs with
  `JsonMapper.builderWithJackson2Defaults()`.

## Static checks (SpotBugs and ArchUnit)

Both run in `mvn verify` (and so in CI) and fail the build.

- **SpotBugs** (with FindSecBugs, medium confidence and above) scans the compiled main code. Run it alone with
  `mvn compile spotbugs:check`. Fix a finding first. Only when it is not a bug here, accept it in `spotbugs-exclude.xml` with the
  reason written above the entry, as narrow as possible (a bug pattern and a class), never a package.
- **ArchUnit** `ArchitectureTest` holds the structure rules of these instructions: controllers do not use repositories, services
  and repositories do not know controllers, no `@Transactional` on controllers or repositories, names, and no application-wide
  `controller`, `service`, `dto` or `model` package. Only `common/config/RestClientConfig` builds a `RestClient` (so every call has the logging and resilience interceptors).
- The cycles between feature packages that exist today are recorded in `src/test/resources/archunit_store` (a frozen rule): only a
  NEW cycle fails. When you remove a cycle its entry leaves the file at the next run; commit that change. To record a new frozen
  rule, set `freeze.store.default.allowStoreCreation=true` in `src/test/resources/archunit.properties` for one run, commit the
  store, and set it back to `false`. `common` is left out of the cycle rule.
  A new rule goes into `ArchitectureTest`; fix the code before you add an exception.

`common/logging/ControlCharacterFilter` answers 400 to a request with a line break in its path or parameters, which is why the
SpotBugs `CRLF_INJECTION_LOGS` finding is accepted; JSON bodies are not checked.

## Before finishing

- [ ] The tests of the changed code pass: `mvn test -Dtest='Digest*Test'` (add `ArchitectureTest` for a new or moved class,
      `OpenApiSnapshotTest` for an endpoint, `PostgresSchemaIntegrationTest` for a migration). Do not run the whole suite or
      `mvn verify` before a push (owner, 2026-12-28): the pipeline runs everything before it deploys. Run it all only for a change
      that reaches everywhere, such as a version update or `common`.
- [ ] No live provider or notification calls in tests.
- [ ] If an endpoint used by the Angular app (`/api/market/*`, `/api/fmp/*`, `/api/india/*`, `/api/us/*`, `/api/digest/*`,
      `/api/sectors`, `/api/stocks`, `/api/research/*`) changed,
      `../folio-pro-ui/src/app/core/services/` is checked and updated.

## Observability

Micrometer metrics are served at `/actuator/prometheus`; `MeterRegistry` adds your own. Build a new `RestClient` in `RestClientConfig`, so its calls are measured; its metrics
never carry the URL. The dashboards are in
`../folio-pro-ui/k8s/logging/` (see its `docs/monitoring.md`): add or change the panel there for a new signal.
