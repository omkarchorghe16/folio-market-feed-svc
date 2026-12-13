# Stock News Scheduler Service

A complete Java Spring Boot application that fetches daily stock market news for a configurable watchlist (US and India markets) and sends formatted digests to Slack, Telegram, and WhatsApp on a schedule.

## Features

- **Scheduled Digest**: Automatic daily news digest (configurable cron, default: 9 AM weekdays)
- **Multi-Market Support**: Separate fetches for US (NYSE/NASDAQ) and India (NSE) markets
- **Multiple News Sources**: Integrates Finnhub and NewsAPI.org
- **Smart Deduplication**: SHA-256 based dedup with 3-day history stored in PostgreSQL
- **Multi-Channel Notifications**: Slack, Telegram, WhatsApp (Twilio)
- **On-Demand Triggers**: REST endpoints to manually trigger digests without waiting for schedule
- **Stock Profiles**: Fetch Finnhub, Yahoo Finance, Alpha Vantage, and FMP company information and persist it in PostgreSQL
- **US Symbols**: Every US-listed stock and ETF ticker and name (NASDAQ, NYSE, NYSE American, NYSE Arca, Cboe, IEX) from Nasdaq Trader's free symbol directory, synced daily, under `/api/us/nasdaq/*`
- **India Stocks**: Tapetide (NSE/BSE fundamentals, profiles, financials, shareholding, forecasts, history) and Upstox (live quotes, candles) under `/api/india/*`, cached in PostgreSQL to save provider quota
- **IPOs**: the US IPO calendar from Finnhub and the India IPO lists and details from Upstox under `/api/ipo/*`, reused for 15 minutes (`ipo.cache-minutes`) so the page cannot use up the providers' limits; they use the Finnhub key and Upstox token you already set
- **Mutual funds (India)**: every fund Groww lists, copied from Groww's internal API into this service's `mf_*` tables by a background sync (no retry on 429) and served under `/api/mutual-funds`, with AI analyses of a category or a fund
- **Browser access (CORS)**: `/api/**` accepts calls from the Folio Pro Angular app (`http://localhost:4200` by default)
- **Sector and Stock Management**: CRUD endpoints for sectors and sector-associated stock tickers, including bulk stock creation
- **Sector Research**: US and India sector lists with AI-written analyses (Gemini or Groq, free tiers) under `/api/research/sectors`
- **API Documentation**: Interactive Swagger UI and generated OpenAPI specification
- **Database**: PostgreSQL for application data; H2 is used only by tests
- **Local Development**: Docker Compose starts the Spring Boot service with local PostgreSQL
- **Development Standards**: Repository-specific Copilot instructions and reusable backend skills for architecture, REST APIs, JPA, provider integrations, scheduling/notifications, and testing
- **Configurable Everything**: @ConfigurationProperties binds all settings from environment variables

## Sector research

Used by the Folio Pro **Sectors** page. US and India are separate: their own sector lists and saved analyses.

| Method | Path | Does |
|---|---|---|
| GET | `/api/research/sectors?market=US\|INDIA` | Sectors A to Z, with the providers that have a saved analysis and when the newest one was written (`lastGeneratedAt`) |
| POST | `/api/research/sectors` | Add a missing sector: `{"market":"US","name":"…","description":"…"}`. 201; 409 if the name exists. No update or delete |
| GET | `/api/research/sectors/{id}/analyses?market=` | Saved analyses, running requests and failures. Never calls AI |
| POST | `/api/research/sectors/{id}/analyses?market=&provider=AUTO\|GEMINI\|GROQ` | 202; writes in the background. `AUTO` tries Gemini, then Groq |

**Keys.** Add them to `application-secrets.yml` (`gemini.api-key`, `groq.api-key`) or set `GEMINI_API_KEY` and
`GROQ_API_KEY` in `.env`, then restart. Free keys: [Google AI Studio](https://aistudio.google.com/apikey) and
[Groq console](https://console.groq.com/keys). Without a key that provider is reported as not configured.

**What is saved.** One analysis per sector and provider, as checked JSON (text plus the data behind the charts and
diagrams); a new one replaces it, and a failed request keeps it. Tables: `us_research_sectors`,
`india_research_sectors`, `us_sector_analyses`, `india_sector_analyses`, `ai_api_calls`. The starter lists in
`src/main/resources/research/` are added at startup when missing. They are unrelated to the `sectors` table.

**Ticker check.** Reading analyses adds `tickerChecks` for the companies and competitors of each: `MATCH`,
`OTHER_COMPANY` (with the listed name) or `NOT_LISTED`, compared with the stored US or NSE symbol list. No AI call is
made and nothing is saved, so saved reports are checked too. Only the company and ticker pair is checked; foreign
listings show as not listed, and unusual spellings of a name can be reported as another company. Without a downloaded
list there are no checks.

**Industries.** Each built-in sector has a starter list of industries (`common-industries.json`, replaced per sector by
`us-industries.json` / `india-industries.json`), added at startup when missing. `GET`/`POST
/api/research/sectors/{id}/industries?market=` lists or adds them (no update or delete), and
`…/industries/{industryId}/analyses` reads or requests an industry report like a sector's. An industry report has the
core sections and, from Gemini, competition (two requests, no outlook). A sector analysis is asked to name its
industries as in the list. Tables: `*_research_industries`, `*_industry_analyses`.

**Sections.** Groq writes the core sections. Gemini makes three requests per analysis: core, competition (global
landscape, Five Forces, competitors, typical profitability, costs) and outlook (life cycle, demand, regulation,
opportunities, risk map, cycle position, verdict). Without the core nothing is saved. If an extra request fails, a saved
analysis with extra sections is kept; otherwise the rest is saved and the gap reported. Groq asks once more, after
`GROQ_RETRY_DELAY_SECONDS` (60), when its answer does not fit the format (`json_validate_failed`). ETF and fund
holdings, returns and valuations are not asked for, as they need real data.

**Prompt.** Edit `src/main/resources/research/sector-analysis-prompt.txt`; one file serves both markets. It can use
`{{sector}}`, `{{description}}`, `{{country}}`, `{{currency}}` and `{{date}}` (also `[SECTOR]`, `[COUNTRY/REGION]` and
`[today's date]`). It is added after fixed rules in `SectorAnalysisPromptFactory` (JSON only, section sizes, no advice,
no claimed sources), which win in a conflict. The file chooses what to focus on; it cannot add sections, because the
answer must match `sector-analysis-schema.json`. Gemini gets the whole file. Groq gets it only up to
`GROQ_MAX_PROMPT_CHARACTERS` (2,500), because its free plan counts the prompt in 8,000 tokens a minute; a longer file
is left out for Groq, which then answers from the fixed rules. The file is built into the jar, so rebuild and restart
after a change, or point `RESEARCH_PROMPT_LOCATION` at a `file:` path, which is read for every request. Saved analyses
change only after **Fetch new**. This repository is public.

**Accuracy.** The free tiers used here have no live web search, so figures come from the model's training data and can be
outdated or wrong. Free-tier Gemini requests may be used by Google to improve its products; only sector names and
descriptions are sent.

**Gemini fallback.** When `gemini-3.6-flash` is busy, fails with a server error, takes too long or reaches its rate
limit (each model has its own free quota), `GEMINI_FALLBACK_MODEL` (`gemini-3.5-flash-lite`) is asked once; the saved
analysis names the model that wrote it. The first model is then skipped for the wait the rate limit names, else
`GEMINI_BUSY_MINUTES`. Gemini as a whole is paused only when the fallback model reports a rate limit too. A fallback
attempt or the Groq retry is not counted separately in the daily limit.

**Limits.** 50 requests per provider in 24 hours (a Gemini analysis uses 3) (`research.daily-call-limit`), 60 seconds between fetches of the same
analysis, one request at a time, and a pause after a provider's rate limit. Models are `GEMINI_MODEL`
(`gemini-3.6-flash`) and `GROQ_MODEL` (`openai/gpt-oss-120b`, 8,000 tokens a minute on the free plan). Running and
failed requests are kept in memory, so a restart forgets them.

## Tech Stack

- **Java 21**
- **Spring Boot 3.5.16**
- **Maven**
- **Spring Data JPA + PostgreSQL** (H2 for tests)
- **Spring RestClient (6.1+)**
- **Lombok**
- **SLF4J Logging**

## Project Structure

```
com/stocknews/
├── StockNewsApplication.java
├── config/
│   ├── AppProperties.java          # app.* (notifications, APIs, schedule)
│   ├── FmpProperties.java / TapetideProperties.java / UpstoxProperties.java / NseProperties.java
│   ├── OpenApiConfiguration.java
│   ├── RestClientConfig.java       # one RestClient per provider
│   └── WebConfig.java              # CORS for /api/** (cors.allowed-origins)
├── scheduler/
│   ├── DigestScheduler.java        # Scheduled cron job
│   ├── NseSymbolSyncScheduler.java # Weekly NSE stock/ETF symbol-list download
│   └── NasdaqSymbolSyncScheduler.java # Daily US (Nasdaq Trader) stock/ETF symbol-list download
├── digest/
│   ├── DigestService.java          # Orchestrates fetch → dedup → format → notify
│   └── DigestFormatter.java        # Formats messages for each channel
├── client/
│   ├── NewsItem.java               # Record: title, url, source, publishedAt, symbol, market
│   ├── NewsSourceClient.java       # Interface
│   ├── FinnhubNewsClient.java      # Finnhub API integration
│   ├── NewsApiClient.java          # NewsAPI.org integration
│   └── FmpProfileClient.java       # FMP HTTP request and response parsing
├── notification/
│   ├── Notifier.java               # Interface
│   ├── SlackNotifier.java          # Slack Webhook
│   ├── TelegramNotifier.java       # Telegram Bot API
│   └── WhatsAppNotifier.java       # Twilio WhatsApp API
├── controller/
│   ├── DigestController.java        # /api/digest/* (on-demand daily digest)
│   ├── FmpProfileController.java    # /api/fmp/profiles
│   ├── NasdaqSymbolController.java  # /api/us/nasdaq/* (US stock + ETF ticker search)
│   ├── NseSymbolController.java     # /api/india/nse/* (stock + ETF ticker search)
│   ├── SectorController.java
│   ├── ResearchSectorController.java / SectorAnalysisController.java # /api/research/sectors
│   ├── StockController.java
│   ├── StockSymbolController.java
│   ├── TapetideStockController.java # /api/india/tapetide/* (fundamentals)
│   ├── UpstoxMarketDataController.java # /api/india/upstox/* (quotes, candles)
│   ├── IpoController.java           # /api/ipo/* (US calendar, India lists and details)
│   └── UsStockProfileController.java # Finnhub / Yahoo / Alpha Vantage profiles
├── india/
│   ├── IndiaSymbols.java            # NSE symbol normalization
│   ├── nse/                         # NSE symbol-list CSV client, parser + search service
│   ├── tapetide/                    # Tapetide client + service (PostgreSQL-cached)
│   └── upstox/                      # Upstox market-data, fundamentals and IPO clients + services
├── ipo/                             # IpoService: caches and combines the IPO calendar and lists
├── us/
│   ├── finnhub/                     # Finnhub market-data and IPO-calendar clients + service
│   └── nasdaq/                      # Nasdaq Trader symbol-directory client, parser + search service
├── ai/                              # Gemini and Groq sector-analysis clients and the shared prompt
├── research/                        # Sector research storage, starter lists, answer checks, background runner
├── dto/                            # Validated requests and API response records
├── model/                          # JPA entities and provider-specific records
├── repository/                     # Spring Data repositories (PostgreSQL)
├── alphavantage/
│   ├── AlphaVantageOverviewClient.java
│   ├── AlphaVantageOverviewService.java
│   └── AlphaVantageRateLimiter.java
├── service/                        # Stock/profile workflows, FMP quotas, normalization, and rate limits
└── exception/                      # API exceptions and centralized ProblemDetail mapping
```

Repository coding guidance lives in `.github/copilot-instructions.md` and focused standards in
`.github/instructions/`. Reusable workflows are in `.github/skills/`:

- `spring-boot-architecture`: cross-layer design, boundaries, and architecture changes
- `spring-boot-rest-api`: controllers, validation, OpenAPI, MockMvc, and Postman
- `spring-boot-jpa`: entities, repositories, transactions, and database-backed services
- `spring-boot-provider-integration`: provider clients, quotas, parsing, and safe errors
- `spring-boot-scheduling-notifications`: digest scheduling, orchestration, and delivery
- `spring-boot-testing`: focused JUnit, MockMvc, provider, and persistence tests

For every feature or behavior change, review **all** skills and update those affected by the code or
shared conventions. Keep this README and directly related API, configuration, and operational
documentation synchronized with the implementation. Do not leave relevant documentation stale or
make unrelated skill edits just to create churn.

## Prerequisites

### Required API Keys & Credentials

1. **Finnhub API** (optional but recommended for US market news)
   - Sign up: https://finnhub.io/
   - Get API key from dashboard

2. **NewsAPI.org** (optional but recommended for general market news)
   - Sign up: https://newsapi.org/
   - Get API key from dashboard

3. **Alpha Vantage** (optional, for company financial overviews)
   - Create an API key: https://www.alphavantage.co/support/#api-key
   - Free-tier quota used by this service: 25 requests/day and 5 requests/minute

4. **Slack** (optional for Slack notifications)
   - Create an Incoming Webhook: https://api.slack.com/apps/
   - Webhook URL format: `https://hooks.slack.com/services/YOUR/WEBHOOK/URL`
   - Optionally create a second webhook for portfolio channel

5. **Telegram** (optional for Telegram notifications)
   - Create a bot via @BotFather on Telegram
   - Get Bot Token and Chat ID

6. **Twilio WhatsApp** (optional for WhatsApp notifications)
   - Sign up: https://www.twilio.com/
   - Set up WhatsApp Sandbox: https://www.twilio.com/console/sms/whatsapp/learn
   - Get Account SID, Auth Token, and WhatsApp numbers
   - Note: Requires message template approval for production use

7. **Tapetide** (optional, for India/NSE fundamentals and profiles)
   - Create a token: https://tapetide.com/settings/tokens
   - Set `TAPETIDE_TOKEN` (or `tapetide.token` in `application-secrets.yml`). Free plan: 100 calls/day
     for the first 7 days after signup, then a paid plan

8. **Upstox** (optional, for India live quotes and candles)
   - Create a read-only Analytics Token: https://account.upstox.com/developer/apps (Analytics tab)
   - Set `UPSTOX_ACCESS_TOKEN` (or `upstox.access-token` in `application-secrets.yml`)

## Setup & Running Locally

### Keeping API keys and credentials out of Git

`application.yml` reads secrets from environment variables (for example, `FINNHUB_API_KEY`). The
`.env` file is git-ignored; copy the committed template with `cp .env.example .env` and fill in
local development values before running.

#### Shared `folio_pro` database

This service shares one PostgreSQL database, `folio_pro`, with
[folio-portfolio-api](https://github.com/omkarchorghe16/folio-portfolio-api) (folio-pro).
Both applications keep their tables together in the `public` schema:

| Tables | Owner application | Managed by |
| --- | --- | --- |
| `portfolios`, `holdings`, `watchlists_*`, `watchlist_items_*`, `user_preferences`, `flyway_schema_history` | folio-portfolio-api | Flyway migrations (`ddl-auto: validate`) |
| `sectors`, `stocks`, `sent_articles`, `*_research_sectors`, `*_sector_analyses`, `*_research_industries`, `*_industry_analyses`, `ai_api_calls`, `fmp_*`, `finnhub_*`, `yahoo_*`, `alpha_vantage_*` | this service | Hibernate `ddl-auto: update` |

Because the schema is shared:

- Keep table names unique across both services. A folio-pro migration that creates a table with one of
  this service's names (or the reverse) will fail or collide.
- Never run `flyway clean` against `folio_pro`; it drops every object in `public`, including this
  service's tables and data.
- Hibernate `update` only adds tables/columns for this service's entities and never drops folio-pro's
  tables, while folio-pro's `validate` ignores tables it does not map.

Connect as the `folio_pro` role, which owns the database; do not use a superuser for the application.

The database runs on the Mac (Homebrew PostgreSQL on `localhost:5432`). To run Spring Boot from a
terminal, start Maven; the defaults already point at the shared database:

```bash
# Defaults: POSTGRES_URL=jdbc:postgresql://localhost:5432/folio_pro, POSTGRES_USER=folio_pro
export POSTGRES_PASSWORD="your-local-postgres-password"   # leave unset if local auth is trust
mvn spring-boot:run
```

For an IDE run configuration, set `POSTGRES_URL`, `POSTGRES_USER`, and `POSTGRES_PASSWORD` under
**Environment variables** if they differ from the defaults. Compose reads `.env` automatically, but
Maven and IDE run configurations do not. An ignored `application-secrets.yml` overrides these values,
so keep its `spring.datasource` entries pointing at `folio_pro` too. Do not commit `.env` or IDE run
configuration files containing credentials, or paste secrets into Postman exports.

An optional local YAML override is also supported: copy
`src/main/resources/application-local.yml` to the repository root as
`application-local.yml`, then run with the `local` Spring profile. The root override is ignored by Git.
Prefer referencing environment variables in the local file rather than writing literal secrets:

```yaml
app:
  apis:
    finnhub-key: ${FINNHUB_API_KEY}
```

If you specifically want a local secrets file, create `application-secrets.yml` in the repository
root (the same directory as `pom.xml`). `application.yml` imports this file at startup, and
`.gitignore` excludes it. Put credentials under the matching configuration keys:

```yaml
app:
  notifications:
    telegram:
      bot-token: "your-new-telegram-bot-token"
      chat-id: "your-telegram-chat-id"
  apis:
    finnhub-key: "your-finnhub-api-key"
    newsapi-key: "your-newsapi-key"
```

Create it locally without adding it to Git, restrict its filesystem permissions (for example,
`chmod 600 application-secrets.yml` on macOS/Linux), and check `git status` to confirm it is ignored.
The import is optional for direct local runs. Docker Compose passes configuration through `.env` and
does not mount this file. The optional Docker Desktop Kubernetes workflow can mount it as a local
Kubernetes Secret; it is excluded from the Docker build context and image.

Keep credentials in local environment variables or ignored local files; never put them in the image,
source repository, Postman exports, or committed manifests. Automated tests use mocks and do not
require live provider keys.

Credentials pasted into chat or other shared systems should be treated as exposed. Revoke/regenerate
credentials immediately if they are accidentally exposed.

### Run Spring Boot in Docker for development

Compose automatically reads `.env` from the repository root. Create it from the template with
`cp .env.example .env` (the template has blank secret values) and populate it with development-only
credentials. `.env` is git-ignored. Compose runs only the
application container; it does not start its own PostgreSQL. The container connects to the shared
`folio_pro` database on the Mac through `host.docker.internal:${POSTGRES_HOST_PORT}` (default
`5432`), so that PostgreSQL server must be running and accept connections from Docker Desktop.

Set `POSTGRES_PASSWORD` in `.env` if your server requires one, as well as the
`FMP_API_KEY`, `FINNHUB_API_KEY`, `NEWSAPI_KEY`, `ALPHA_VANTAGE_API_KEY`, and notification
credentials you use. Do not commit real credentials in `.env`.
Compose passes these environment variables to Spring Boot, where `application.yml` already maps them
to the corresponding settings. Database credentials also come from `.env`. The app container does not need `application-secrets.yml`; that file remains optional for direct
local Spring Boot runs and the separate Kubernetes setup. Only `.env.example` is tracked; keep real
values in the ignored `.env`. The template also
includes provider URLs/limits, WhatsApp enablement, provider timeout/retries, and
digest schedule/timezone settings. Leave defaults unchanged unless you want to override them.

Start the service from the repository root:

```bash
docker compose up --build -d
```

The image builds the jar itself (multi-stage `Dockerfile`), so no local JDK or Maven is needed. NSE and
NASDAQ symbol files are stored in the `market-feed-data` volume (`/app/data`), so they survive
`docker compose up --build`; they are downloaded again only when missing.

To run this service together with the UI and folio-portfolio-api, use `docker compose up --build -d` in
`../folio-pro-ui` (http://localhost:8080); it includes this `compose.yaml` and reads this `.env`.

On your Mac, browse the data with DBeaver, pgAdmin, or IntelliJ's Database tool using `localhost`,
port `5432`, database `folio_pro`, user `folio_pro`, and schema `public`. With the PostgreSQL
command-line client:

```bash
psql -h localhost -p 5432 -U folio_pro -d folio_pro -c '\dt'
```

View logs with `docker compose logs -f news-scheduler`, stop with `docker compose down`, or restart
with `docker compose up -d`. `docker compose down` never touches database data, because the database
lives outside Compose. The Kubernetes configuration below targets the same database at
`host.docker.internal:5432/folio_pro`.

### CI image build and Kubernetes deployment

`.github/workflows/ci-cd.yml` runs on every push, pull request and manual run:

| Job | Runs on | Does |
|---|---|---|
| Build | every run | `mvn -DskipTests package` |
| Tests and Docker image | every run | `mvn package` (all tests) and `docker build`; uploads the Surefire reports |
| Publish image to GHCR | pushes to `main`, manual runs | pushes `ghcr.io/omkarchorghe16/folio-market-feed-svc:<sha>` and `:latest` to the GitHub Container Registry |
| Deploy to dev (Docker Desktop Kubernetes) | pushes to `main` and manual runs on `main`, once enabled | on the self-hosted runner on the Mac: builds the image, updates the `news-scheduler-secrets` Secret from the repository secret `APP_SECRETS_YAML` (the contents of `application-secrets.yml`) when set, otherwise keeps the one `scripts/deploy-local-k8s.sh` created, applies `k8s/` to namespace `dev` and waits for the rollout |

The deploy job runs on a GitHub Actions runner installed on the Mac (label `folio-dev`), because GitHub's own machines
cannot reach Docker Desktop. It is skipped until the repository variable `KUBE_DEPLOY_ENABLED` is `true`, and it never
runs for pull requests. It uses the same names as `scripts/deploy-local-k8s.sh`, so local deploys work as before. The
one-time setup for all three repositories (fork pull request approval, runner install, the variable) is in the
folio-pro-ui README, section "Deploy from GitHub to Docker Desktop (dev)".

Keep the deployment at one replica because each instance runs the scheduled digest job.
The Deployment uses the `Recreate` strategy and at most 5 database connections: the old pod stops before the new
one starts, so the service is briefly unavailable on each deploy.

**Merged branches are deleted automatically.** `.github/workflows/delete-merged-branches.yml` deletes a pull request's
branch when the pull request is merged (not for forks, and not while another open pull request uses the branch). To
clean up branches merged earlier, run **Actions → Delete merged branches → Run workflow**: with *dry run* ticked it only
lists them. A deleted branch can be restored with **Restore branch** on its pull request page.

### Deploy to Docker Desktop Kubernetes

The `k8s/` manifests target the **Docker Desktop Kubernetes cluster on this Mac** and keep PostgreSQL
on the Mac host. The pod connects to `host.docker.internal:5432`; this requires PostgreSQL to accept
connections from Docker Desktop's Kubernetes network. Do not use this database arrangement for a
remote cluster. Keep the deployment at one replica because every application instance runs the
scheduled digest job; increasing replicas can send duplicate digests.

1. Enable Kubernetes in Docker Desktop and make sure its context is active:

   ```bash
   kubectl config use-context docker-desktop
   kubectl get nodes
   kubectl apply -f k8s/00-namespace.yaml
   ```

2. Build the image locally; Docker Desktop Kubernetes uses the image from the local Docker engine:

   ```bash
   tag="local-$(date +%Y%m%d%H%M%S)"   # a new tag per build: the cluster can reuse a cached copy of an old tag
   docker build -t "folio-market-feed-svc:$tag" .
   ```

   The multi-stage `Dockerfile` runs the Maven build inside Docker. The pod keeps symbol files in an
   `emptyDir` volume at `/app/data`: they survive container restarts and a new pod downloads them again.

3. Add your actual PostgreSQL credentials and provider/notification keys to the ignored
   repository-root `application-secrets.yml`. The deploy helper uploads this file as the Kubernetes
   Secret `news-scheduler-secrets`, mounted read-only at `/app/application-secrets.yml`. Spring
   already imports that path from `application.yml`, so no secret values are baked into the image or
   passed on the command line. The Deployment sets `SPRING_DATASOURCE_URL` to
   `jdbc:postgresql://host.docker.internal:5432/folio_pro` (the shared database); change that value in
   `k8s/deployment.yaml` if your database name or port differs.

   Put credentials under the same Spring property hierarchy used by the application, for example:

   ```yaml
   spring:
     datasource:
       username: "your-postgres-user"
       password: "your-postgres-password"
   fmp:
     api-key: "your-fmp-key"
   app:
     apis:
       finnhub-key: "your-finnhub-key"
       newsapi-key: "your-newsapi-key"
       alpha-vantage-key: "your-alpha-vantage-key"
   ```

   `application.yml` resolves environment variables such as `FMP_API_KEY` for local/Compose use;
   Kubernetes instead supplies the same Spring properties through the mounted secrets YAML file.

   Kubernetes Secrets are not encrypted just because their values are base64-encoded. This local
   workflow assumes a single-user Docker Desktop cluster; restrict cluster access and use a managed
   secret store for shared or production clusters.

4. Pass the local image tag to the helper. It verifies the Docker Desktop context and image,
   syncs the local secrets file into the cluster, applies the manifests, restarts/waits for the
   Deployment, and runs a readiness smoke test through a temporary port-forward on port `18080`:

   ```bash
   bash scripts/deploy-local-k8s.sh "$tag"
   kubectl get pods,services,ingress -n dev
   kubectl logs -n dev deployment/folio-market-feed-svc
   ```

   Rebuild the image before redeploying after application changes. On every deployment, the helper
   refreshes the cluster Secret from the local file and restarts the pod, so updates to credentials
   are picked up. The deploy command fails if the readiness endpoint does not return a successful
   response. The Actuator dependency and health probe settings are already enabled in `pom.xml` and
   `application.yml`.

5. The ingress manifest expects an NGINX Ingress Controller with class `nginx`. If one is installed,
   map `dev.news-scheduler.example.com` to `127.0.0.1` in `/etc/hosts` on this Mac and open
   `http://dev.news-scheduler.example.com`. Otherwise, access the service without ingress:

   ```bash
   kubectl port-forward -n dev service/folio-market-feed-svc 8082:80
   ```

   Then use `http://localhost:8082` (the same port as a host run, so the UI's Swagger link works).
   Readiness and liveness endpoints are at `/actuator/health/readiness` and
   `/actuator/health/liveness`.

6. To deploy this service, folio-portfolio-api and the UI together, run
   `bash scripts/deploy-local-k8s.sh` in `../folio-pro-ui`. It builds all three images and calls this
   script with this `application-secrets.yml`; the UI's nginx (http://localhost:8090) reaches this
   service as `folio-market-feed-svc.dev.svc.cluster.local`, so no ingress is needed.

### 1. Clone the Repository

```bash
git clone https://github.com/omkarchorghe16/folio-market-feed-svc.git
cd folio-market-feed-svc
```

### 2. Set Up Environment Variables

Export environment variables in your shell (Spring Boot does not automatically load a plain `.env` file):

```bash
# News APIs
export FINNHUB_API_KEY="your_finnhub_api_key"
export NEWSAPI_KEY="your_newsapi_key"

# Slack
export SLACK_WEBHOOK_URL="https://hooks.slack.com/services/YOUR/WEBHOOK/URL"
export SLACK_PORTFOLIO_WEBHOOK_URL="https://hooks.slack.com/services/YOUR/PORTFOLIO/URL"

# Telegram
export TELEGRAM_BOT_TOKEN="your_telegram_bot_token"
export TELEGRAM_CHAT_ID="your_telegram_chat_id"

# Twilio WhatsApp (optional; disabled by default)
export TWILIO_ACCOUNT_SID="your_account_sid"
export TWILIO_AUTH_TOKEN="your_auth_token"
export TWILIO_WHATSAPP_FROM="whatsapp:+1234567890"
export TWILIO_WHATSAPP_TO="whatsapp:+0987654321"
```

For local Maven or IDE runs, you can instead keep credentials in the ignored root-level
`application-secrets.yml`. Copy `application-secrets.example.yml` to `application-secrets.yml` and
fill in the values there. The application imports that file automatically when the `local` profile
is active (the default). Set IntelliJ's working directory to the repository root so the file is
found. Restart the application after changing secrets; Spring reads the file at startup. Never put
real credentials in `src/main/resources` or commit `application-secrets.yml`.

### 3. Build the Project

```bash
mvn clean install
```

### 4. Run Locally

**Run the application from Maven/IDE against the shared `folio_pro` database**
```bash
mvn spring-boot:run
```

The default Spring profile is `local`. The datasource defaults to
`jdbc:postgresql://localhost:5432/folio_pro` with user `folio_pro` (tables in `public`); set
`POSTGRES_URL`, `POSTGRES_USER`, or `POSTGRES_PASSWORD` only to override them.
`.env` is read by Docker Compose, not automatically by Maven or IDEs.
The application listens on `http://localhost:8082` by default; override this with `SERVER_PORT` if
needed. Docker Compose also exposes it at `http://localhost:8082`.

**Optional local schedule override (every 5 minutes)**
```bash
cp src/main/resources/application-local.yml application-local.yml
mvn spring-boot:run
```

### 5. Verify the Application

Check health endpoint:
```bash
curl http://localhost:8082/api/digest/health
```

Expected response:
```
Stock News Scheduler Service is running
```

## REST Endpoints

### Swagger / OpenAPI

With the application running on its default local port `8082`, browse to
`http://localhost:8082/swagger-ui/index.html` for interactive API documentation. The generated
OpenAPI JSON is available at `http://localhost:8082/v3/api-docs`.

### Stock Profiles

Fetch one or more symbols by POSTing a JSON list. Each provider has a separate endpoint:

```bash
curl -X POST http://localhost:8082/api/stocks/finnhub/profiles \
  -H "Content-Type: application/json" \
  -d '{"symbols":["AAPL","MSFT"]}'

curl -X POST http://localhost:8082/api/stocks/yahoo/profiles \
  -H "Content-Type: application/json" \
  -d '{"symbols":["AAPL","MSFT"]}'

curl -X POST http://localhost:8082/api/stocks/alphavantage/overview \
  -H "Content-Type: application/json" \
  -d '{"symbols":["AAPL","MSFT"]}'

curl -X POST http://localhost:8082/api/fmp/profiles \
  -H "Content-Type: application/json" \
  -d '{"symbols":["AAPL","MSFT"]}'
```

The Finnhub response includes company name, industry, IPO date, market capitalization (in millions),
logo, country, currency, exchange, shares outstanding, phone, and website. Finnhub's `stock/profile2`
does not provide a business summary. Yahoo Finance provides business summary, sector, industry,
employee count, company/address details, market capitalization, and the raw provider payload.
Alpha Vantage's OVERVIEW includes description, sector, industry, market capitalization, P/E, EPS,
margins, and other financial metrics when returned by the provider. Profiles are upserted by symbol
in provider-specific PostgreSQL tables.

FMP profiles use `FMP_API_KEY` and the `https://financialmodelingprep.com/stable` base URL by
default. You can override it with `FMP_BASE_URL`. The service enforces the configurable
`FMP_DAILY_REQUEST_LIMIT` (default 250 calls in a rolling 24-hour window), tracked in PostgreSQL.
Every `fmp_stock_profiles` row has `created_date` (set once, when the symbol is first saved) and
`updated_date` (set on every FMP refresh). Both `GET` and `POST /api/fmp/profiles` apply the same
per-symbol rule:

- `updated_date` within the last `fmp.profile-refresh-days` days (`FMP_PROFILE_REFRESH_DAYS`, default 21;
  calendar days in `fmp.profile-refresh-time-zone`) → the saved row is returned from PostgreSQL; no FMP call.
- Older, or not saved yet → FMP is called **for that symbol only**, the row is upserted by
  ticker symbol (keeping its `id` and `created_date`), and the fresh record is returned.

Days are counted in `FMP_PROFILE_REFRESH_TIME_ZONE` (default `America/Chicago`), so host and
container runs agree on the date. Each refreshed symbol is saved as soon as it is fetched, so if a later
symbol fails, earlier ones are kept. The API key, US-exchange, and quota checks apply only when at least
one symbol needs an FMP call.

When the daily limit cannot cover every stale symbol (2 FMP calls each), the service fetches as many as
fit, symbols with no saved row first and then the oldest rows, and returns the **saved row unchanged** for
the rest. A symbol whose refresh fails also keeps its saved row. Symbols with no saved row that could not
be fetched are left out, so the response can be an empty list. When FMP itself answers with a rate limit, no further
FMP call is made for an hour.

Each company costs two FMP calls (profile and `ratios-ttm`); ETFs and funds cost one. FMP's free plan returns ratios
for a limited list of symbols, so P/E and EPS are often empty; a refresh without them keeps the saved values, and the
Folio Pro app takes P/E from Finnhub.

**Combined US market data.** `POST /api/market/us` with `{"symbols": ["AAPL"], "details": false}` answers at once
from PostgreSQL with one merged row per symbol; each value carries its `source` and `asOf`:
`{"rows": [{"symbol": "AAPL", "price": {"value": 358.54, "source": "Finnhub", "asOf": "2026-11-29T07:00:00Z"}}],
"refreshing": ["AAPL"]}`. Stale prices (15 minutes) are refreshed in the background, one call at a time, and with
`details` also ratios (a day) and FMP profiles; `refreshing` lists what is still running, so ask again shortly. The symbols asked for last are refreshed first
(prices, then profiles, then ratios). `company` holds the other saved FMP profile facts.
A symbol is not retried for 15 minutes. The merge rules are in `us/market/UsMarketDataMerger`: price and change from
the more recently saved provider (Finnhub when equal); P/E, EPS, beta and 52-week range from Finnhub (FMP for the
first three when missing); market cap and company texts from FMP (Finnhub when missing); volume, sector and
description from FMP.

**Combined India market data.** `POST /api/market/india` with `{"symbols": ["RELIANCE", "M&M"], "details": false}`
works the same way with Upstox and Tapetide. Quotes older than 50 seconds are refreshed (up to 500 symbols in one
Upstox call), and with `details` Tapetide profiles older than a day and, for those, Upstox ratios. `company` holds the
other Tapetide figures (growth, analysts, pros and cons), in rupees. The merge rules are in
`india/market/IndiaMarketDataMerger`: price and the day's values from the newer of the Upstox quote and the Tapetide
price; P/E, P/B, ROE, ROA and ROCE from Upstox when saved after the Tapetide profile (either fills the other's gaps);
name, industry and description from Tapetide, else Upstox; everything else from Tapetide.

**Finnhub first.** `GET /api/us/finnhub/market-data/{symbol}?details=true` returns a price (and, with `details`,
company name, industry, market cap, P/E, EPS, beta and 52-week range), saved to `finnhub_market_data`. Prices are
reused for 15 minutes, details for a day. Calls are one a second; after a rate limit none is made for a minute.
The Folio Pro US watchlist and dashboard take prices and ratios from it for every US stock, and use FMP for company
details (and as the price when Finnhub has none). For companies reporting in another currency, market cap, EPS and
the 52-week range are left out.
FMP Basic/free accounts are US-exchange-only; requests containing `.NS` or `.BO` are rejected by
default. Set `FMP_US_EXCHANGES_ONLY=false` only when your FMP plan supports those symbols.
Every FMP profile record includes the complete raw provider record in `raw_payload`.

`GET /api/fmp/profiles?symbols=AAPL,MSFT` takes symbols as a query parameter (comma-separated or
repeated, `?symbols=AAPL&symbols=MSFT`); `POST /api/fmp/profiles` takes `{"symbols": [...]}`. Both return
one full profile per symbol in request order. Because a stale symbol is refreshed from FMP, `GET` can
call FMP and write to PostgreSQL, and a symbol FMP does not know returns `404`.

```json
[
  {
    "id": 1,
    "symbol": "AAPL",
    "companyName": "Apple Inc.",
    "currency": "USD",
    "exchange": "NASDAQ Global Select",
    "industry": "Consumer Electronics",
    "marketCap": 3000000000000,
    "price": 210.5,
    "sector": "Technology",
    "country": "US",
    "description": "Company description...",
    "createdDate": "2026-09-29T23:34:18",
    "updatedDate": "2026-11-14T16:30:26"
  }
]
```

The response contains the persisted FMP profile fields; provider fields may be null, and
`rawPayload` contains the provider record. The Postman collection includes both the FMP upsert request
and the GET lookup request.
Finnhub requests are spaced to stay within the provider's 60-calls-per-minute limit for this endpoint.
Yahoo Finance is an unofficial API and may rate-limit requests or change its response format.
Alpha Vantage requests are limited to 25 per day and 5 per minute. The daily count is persisted in
PostgreSQL, and requests wait when the per-minute quota is reached. Each symbol consumes one call.
Create your own API key at [alphavantage.co](https://www.alphavantage.co/support/#api-key) and set
`ALPHA_VANTAGE_API_KEY` in your local environment or ignored `.env` file.
The Postman collection includes profile requests for all four providers and a validation test for an
empty symbol list. Import one collection, `postman/stock-news-scheduler.postman_collection.json`,
and the Local environment from `postman/`. The Local environment points to
`http://localhost:8082`; configure Finnhub, Alpha Vantage, and FMP API keys in the running application
to run Stock Profiles. The Yahoo request does not require a key.

The collection includes requests that create/update/delete database records, trigger digests and
notifications, and call provider APIs. Review the request before sending it because some requests
have database, notification, or provider side effects.

### India Stocks (Tapetide + Upstox)

All India endpoints are under `/api/india`. Tapetide responses are saved to `tapetide_stock_datasets`
(and quotes to `tapetide_stock_quotes`) and served from PostgreSQL while they are fresher than
`tapetide.quote-refresh-minutes` (default 60) or `tapetide.data-refresh-minutes` (default 1440). A
symbol Tapetide does not know returns **204 No Content** and is logged, not treated as an error.

When Tapetide answers with a quota or plan-expired message (for example "Your free Tapetide access is now
over"), a `429`, or rejects the token, the service **pauses Tapetide calls** for `tapetide.pause-minutes`
(`TAPETIDE_PAUSE_MINUTES`, default 180; a `429` with `Retry-After` uses that delay; a message that the plan has
ended or must be upgraded uses `TAPETIDE_PLAN_PAUSE_MINUTES`, default 1440). While paused, no request
reaches Tapetide: each endpoint returns the saved row, however old, or `204` when nothing is saved. The pause
is logged once as a warning. `GET /api/india/tapetide/status` reports it. The Folio Pro India page then takes
prices from the Upstox quotes endpoint and merges Upstox fundamentals over the saved Tapetide ones. Restart the service after
upgrading the plan or changing the token to end a pause early.
Symbols are bare NSE tickers (`RELIANCE`, not `RELIANCE.NS`).

| Method | Path | Purpose |
|---|---|---|
| GET | `/api/india/tapetide/status` | `available`, `pausedUntil`, `reason`: whether Tapetide calls are paused (no Tapetide call) |
| GET | `/api/india/tapetide/search?query=&limit=` | Find a symbol by name, symbol, BSE code or ISIN (not saved) |
| GET | `/api/india/tapetide/quote/{symbol}` | Price, P/E (TTM), P/B, 52-week high/low |
| GET | `/api/india/tapetide/quotes?symbols=A,B` | Quotes for up to 200 symbols; unknown symbols are skipped |
| GET | `/api/india/tapetide/profile/{symbol}?include=ratings,peers` | Company overview, fundamentals, growth, pros/cons; `include` adds `technicals`, `ratings`, `peers`. Used by the Folio Pro India watchlist page |
| GET | `/api/india/tapetide/financials/{symbol}?section=&periods=` | Quarterly/annual P&L, balance sheet, cash flow, ratios |
| GET | `/api/india/tapetide/shareholding/{symbol}?type=quarterly` | Promoter, FII, DII and public holdings |
| GET | `/api/india/tapetide/forecasts/{symbol}` | Analyst estimates vs actuals, price target |
| GET | `/api/india/tapetide/history/{symbol}?days=&interval=daily` | Daily or weekly OHLCV with delivery % |
| GET | `/api/india/upstox/quotes?symbols=A,B&exchange=NSE` | Live quotes for up to 500 symbols, saved to PostgreSQL |
| GET | `/api/india/upstox/candles/{symbol}?exchange=NSE&unit=days&interval=1&from=&to=` | Historical candles, saved to PostgreSQL |
| GET | `/api/india/upstox/fundamentals/{symbol}` | Company profile, P/E, P/B, ROE, ROA, ROCE, EV/EBITDA, quick ratio (NSE company shares), saved to PostgreSQL; `204` when there is nothing |

Upstox fundamentals are saved to `upstox_stock_fundamentals` and reused for `upstox.fundamentals-refresh-minutes`
(default 1440). Calls run one at a time: after a rate limit (`429`) or a refused token or plan (`401`/`403`), none
is made for `upstox.fundamentals-pause-minutes` (default 60) and saved rows are returned. ETFs and funds are not
requested.

```bash
curl 'http://localhost:8082/api/india/tapetide/profile/RELIANCE?include=ratings,peers'
```

Postman requests are in the "India Stocks (Tapetide + Upstox)" folder of the collection.

### India NSE Symbols (stock + ETF ticker search)

Type-ahead data for an India stock/ETF dropdown. `NseSymbolSyncScheduler` downloads NSE's free,
official lists once a week (default **Sunday 06:00 Asia/Kolkata**) — no API key needed:

- Equities: `https://nsearchives.nseindia.com/content/equities/EQUITY_L.csv`
- ETFs: `https://nsearchives.nseindia.com/content/equities/eq_etfseclist.csv`

They are saved as `nse-equities.csv` and `nse-etfs.csv` in `nse.storage-directory` (default
`./data/nse`, git-ignored). Both files are replaced only after both downloads parse, so a failed or
blocked download keeps the previous lists. When the files are missing at startup (first run, new
container) they are downloaded once immediately (`nse.sync-on-startup`). The search endpoint reads
the CSV files and keeps the parsed rows in memory until a file changes.

| Method | Path | Purpose |
|---|---|---|
| GET | `/api/india/nse/symbols?query=reli&type=EQUITY&limit=20` | Search by ticker or name, best matches first (exact ticker, ticker prefix, name prefix, word prefix, then contains). `type` is `EQUITY` or `ETF` (omit for both); `limit` 1–5000 (omit for all). Omit `query` for the full list. **503** until the lists have been downloaded once |
| POST | `/api/india/nse/sync` | Download both lists now; returns `{equities, etfs, syncedAt}`. **502** if NSE fails (previous lists kept) |

```bash
curl 'http://localhost:8082/api/india/nse/symbols?query=nifty&type=ETF&limit=10'
```

```json
[{"symbol":"NIFTYBEES","name":"Nippon India ETF Nifty 50 BeES","type":"ETF","series":null,"isin":"INF204KB14I2"}]
```

Symbols are bare NSE tickers (`RELIANCE`), the same format the Tapetide and Upstox endpoints take.
For a dropdown, debounce typing (~250 ms) and call with `limit=20`. Postman requests are in the
"India NSE Symbols" folder.

### US Symbols (stock + ETF ticker search, Nasdaq Trader)

Type-ahead data for a US stock/ETF dropdown, built the same way as the NSE search above.
`NasdaqSymbolSyncScheduler` downloads Nasdaq Trader's free, official symbol directory every day
(default **06:00 America/New_York**); no API key needed:

- NASDAQ: `https://www.nasdaqtrader.com/dynamic/SymDir/nasdaqlisted.txt`
- NYSE, NYSE American, NYSE Arca, Cboe, IEX: `https://www.nasdaqtrader.com/dynamic/SymDir/otherlisted.txt`

The files are pipe-delimited; each row's `ETF` column (Y/N) sets `type`, and test issues are skipped
(about 13,000 symbols in total). They are saved as `nasdaq-listed.txt` and `other-listed.txt` in
`nasdaq.storage-directory` (default `./data/us`, git-ignored). A download is accepted only when it
parses and ends with Nasdaq Trader's `File Creation Time` line, and both files are replaced only after
both downloads pass, so a failed or truncated download keeps the previous lists. Missing files are
downloaded once at startup (`nasdaq.sync-on-startup`).

| Method | Path | Purpose |
|---|---|---|
| GET | `/api/us/nasdaq/symbols?query=appl&type=EQUITY&limit=20` | Search by ticker or name with the same ranking as the NSE search. `type` is `EQUITY` or `ETF` (omit for both); `limit` 1–20000 (omit for all). Omit `query` for the full list. **503** until the lists have been downloaded once |
| POST | `/api/us/nasdaq/sync` | Download both files now; returns `{equities, etfs, syncedAt}`. **502** if Nasdaq Trader fails (previous lists kept) |

```bash
curl 'http://localhost:8082/api/us/nasdaq/symbols?query=spy&type=ETF&limit=5'
```

```json
[{"symbol":"SPY","name":"State Street SPDR S&P 500 ETF Trust","type":"ETF","exchange":"NYSE Arca"}]
```

`exchange` is `NASDAQ`, `NYSE`, `NYSE American`, `NYSE Arca`, `Cboe BZX` or `IEX`; any other exchange
code Nasdaq Trader adds is returned as its one-letter code. Symbols use Nasdaq Trader's format
(`BRK.B`; preferred shares like `ABR$D`; units and warrants like `AAC.U`, `AAC.W`), and names are
returned as published (`Apple Inc. - Common Stock`). Postman requests are in the "US Symbols (Nasdaq
Trader)" folder.

### Sectors by market

`GET /api/sectors?market=US|INDIA` lists one market's sectors A to Z (`GET /api/sectors` lists both), and
`POST /api/sectors` takes an optional `market` (default `US`). A name is stored once and can be offered for both markets
(`is_us`, `is_india`). `scripts/seed-sectors.sql` adds the names already in `folio_pro`: sectors of saved FMP profiles for
the US; India watchlist names and sectors of saved Tapetide profiles for India. It can be run again at any time:

```bash
psql -h localhost -U folio_pro -d folio_pro -v ON_ERROR_STOP=1 -f scripts/seed-sectors.sql
```

### Adding Stock Symbols

Add a list of ticker symbols to an existing sector. The service normalizes tickers, creates records
that do not already exist in that sector, and reports already-present tickers in `skipped`:

```bash
curl -X POST http://localhost:8082/api/stock-symbols \
  -H "Content-Type: application/json" \
  -d '{"sectorId":3,"tickers":["AAPL","MSFT","NVDA"]}'
```

The request requires a non-empty `tickers` array and an existing `sectorId`. The response contains
`created` stock records and a `skipped` ticker list. The existing `POST /api/stocks/bulk` endpoint
continues to support the same bulk-creation operation.

### On-Demand Triggers

#### Trigger Daily Digest
```bash
curl -X POST http://localhost:8082/api/digest/run
```

Response:
```json
{
  "message": "Daily digest executed successfully"
}
```

#### Health Check
```bash
curl http://localhost:8082/api/digest/health
```

Response:
```
Stock News Scheduler Service is running
```

## Configuration

All configuration is managed through `application.yml` and environment variables. Edit `src/main/resources/application.yml` to override defaults.

### Key Configuration Properties

CORS for browser clients (the Folio Pro Angular dev server):

```yaml
cors:
  # Comma-separated origins allowed to call /api/** (configured in config/WebConfig.java).
  allowed-origins: ${CORS_ALLOWED_ORIGINS:http://localhost:4200}
```

```yaml
app:
  notifications:
    slack:
      webhook-url: ${SLACK_WEBHOOK_URL}  # Main channel
      portfolio-webhook-url: ${SLACK_PORTFOLIO_WEBHOOK_URL}  # Portfolio channel
    telegram:
      bot-token: ${TELEGRAM_BOT_TOKEN}
      chat-id: ${TELEGRAM_CHAT_ID}
    whatsapp:
      enabled: false  # Disabled by default
      twilio-sid: ${TWILIO_ACCOUNT_SID}
      twilio-token: ${TWILIO_AUTH_TOKEN}
      from-number: ${TWILIO_WHATSAPP_FROM}
      to-number: ${TWILIO_WHATSAPP_TO}
  apis:
    finnhub-key: ${FINNHUB_API_KEY:}
    newsapi-key: ${NEWSAPI_KEY:}
    finnhub-base-url: ${FINNHUB_BASE_URL:https://finnhub.io/api/v1}
    yahoo-base-url: ${YAHOO_FINANCE_BASE_URL:https://query1.finance.yahoo.com}
    alpha-vantage-key: ${ALPHA_VANTAGE_API_KEY:}
    alpha-vantage-base-url: ${ALPHA_VANTAGE_BASE_URL:https://www.alphavantage.co/query}
    timeout-seconds: 5  # HTTP timeout
    max-retries: 1  # Retry attempts
  schedule:
    cron-expression: "0 0 9 * * MON-FRI"  # 9 AM weekdays
    timezone: "America/Chicago"
```

NSE symbol lists (no key; see "India NSE Symbols" above):

```yaml
nse:
  equity-list-url: ${NSE_EQUITY_LIST_URL:https://nsearchives.nseindia.com/content/equities/EQUITY_L.csv}
  etf-list-url: ${NSE_ETF_LIST_URL:https://nsearchives.nseindia.com/content/equities/eq_etfseclist.csv}
  storage-directory: ${NSE_STORAGE_DIRECTORY:./data/nse}
  timeout-seconds: ${NSE_TIMEOUT_SECONDS:30}
  sync-on-startup: ${NSE_SYNC_ON_STARTUP:true}
```

In Docker/Kubernetes the files live in the container (`/app/data/nse`) and are re-downloaded on
startup after a restart; mount a volume at that path to keep them.

US symbol directory (no key; see "US Symbols" above):

```yaml
nasdaq:
  nasdaq-listed-url: ${NASDAQ_LISTED_URL:https://www.nasdaqtrader.com/dynamic/SymDir/nasdaqlisted.txt}
  other-listed-url: ${NASDAQ_OTHER_LISTED_URL:https://www.nasdaqtrader.com/dynamic/SymDir/otherlisted.txt}
  storage-directory: ${NASDAQ_STORAGE_DIRECTORY:./data/us}
  timeout-seconds: ${NASDAQ_TIMEOUT_SECONDS:30}
  sync-on-startup: ${NASDAQ_SYNC_ON_STARTUP:true}
  schedule:
    cron-expression: ${NASDAQ_SCHEDULE_CRON_EXPRESSION:0 0 6 * * *}
    timezone: ${NASDAQ_SCHEDULE_TIMEZONE:America/New_York}
```

As with NSE, the container keeps these in `/app/data/us` and re-downloads them after a restart.

### Stock News API Keys

The service supports two news providers. At least one key is required to receive news:

- **Finnhub (recommended for stock-market news):** create a free account at
  [finnhub.io](https://finnhub.io/register), then copy the API key from the dashboard.
  This provider supplies general market news and company news for the configured watchlist.
- **NewsAPI (optional):** create an account at [newsapi.org](https://newsapi.org/register),
  then copy the key from the account page. This provider supplies search-based market news.

Do not paste keys into Git. Configure them as environment variables before starting Spring Boot:

```bash
export FINNHUB_API_KEY="paste-your-finnhub-key-here"
export NEWSAPI_KEY="paste-your-newsapi-key-here" # optional
export ALPHA_VANTAGE_API_KEY="paste-your-alpha-vantage-key-here" # optional
mvn spring-boot:run
```

For local development, you can instead create an untracked `application-secrets.yml` in the project
root. This filename is in `.gitignore` and is imported by the application. Example:

```yaml
app:
  apis:
    finnhub-key: "your-finnhub-key"
    newsapi-key: "your-newsapi-key"
    alpha-vantage-key: "your-alpha-vantage-key"
  notifications:
    telegram:
      bot-token: "your-telegram-bot-token"
      chat-id: "your-telegram-chat-id"
spring:
  datasource:
    username: "your-postgres-user"
    password: "your-postgres-password"
```

Never commit this local file or package it into the application image.

In IntelliJ IDEA, open **Run | Edit Configurations**, select `StockNewsApplication`, and add
`POSTGRES_USER=...`, `POSTGRES_PASSWORD=...`, and any provider variables such as
`FINNHUB_API_KEY=...`, `NEWSAPI_KEY=...`, or `ALPHA_VANTAGE_API_KEY=...` under **Environment variables**.
The placeholders in `src/main/resources/application.yml` read these values automatically.

The default schedule runs once at 09:00 America/Chicago on weekdays; it is not a continuous
real-time stream. Finnhub is the primary source for stock news, while NewsAPI free plans may
have provider-specific delays and usage limits.

## Scheduling

The service runs on a configurable cron expression. Default is **9:00 AM on weekdays (Mon-Fri) in America/Chicago timezone**.

To change the schedule, modify the cron expression in `application.yml`:

```yaml
app:
  schedule:
    cron-expression: "0 0 9 * * MON-FRI"  # Cron format: second, minute, hour, day, month, day-of-week
    timezone: "America/Chicago"
```

The NSE symbol-list download has its own weekly schedule:

```yaml
nse:
  schedule:
    cron-expression: "0 0 6 * * SUN"  # NSE_SCHEDULE_CRON_EXPRESSION
    timezone: "Asia/Kolkata"           # NSE_SCHEDULE_TIMEZONE
```

The mutual fund sync has two schedules (see [Mutual funds](#mutual-funds-apimutual-funds)):

```yaml
mutual-funds:
  schedule:
    list-cron: "0 30 6 * * *"      # MUTUAL_FUNDS_LIST_CRON: the list, daily
    details-cron: "0 0 2 * * SUN"  # MUTUAL_FUNDS_DETAILS_CRON: every fund's details, weekly
    timezone: "Asia/Kolkata"       # MUTUAL_FUNDS_TIMEZONE
```

### Common Cron Examples

- `0 0 9 * * MON-FRI` - 9 AM on weekdays
- `0 0 9,17 * * MON-FRI` - 9 AM and 5 PM on weekdays
- `0 */30 * * * *` - Every 30 minutes (for testing)
- `0 0 8 * * *` - Daily at 8 AM

## Deduplication

The service stores SHA-256 hashes of sent article URLs in PostgreSQL.
Articles sent within the last **3 days** are excluded from future digests.

Old records are automatically cleaned up on application startup. To manually clean up:

Edit `DigestService.java` and adjust:
```java
private static final int DEDUP_DAYS = 3;  // Change to desired number
```

## Database setup

The application reads and writes data through Spring Data JPA repositories in
`model`, using the PostgreSQL datasource. Hibernate creates or updates
the PostgreSQL tables from the JPA entities at startup. H2 is used only for automated tests.

The `folio_pro` database and `folio_pro` role are created by folio-portfolio-api's setup; this
service needs no database of its own. If you are setting up from scratch:

```sql
CREATE USER folio_pro WITH PASSWORD 'set-a-local-password';
CREATE DATABASE folio_pro OWNER folio_pro;
```

The application writes to the database in the effective `POSTGRES_URL`
(including overrides in `application-secrets.yml`); inspect that exact database in pgAdmin or
IntelliJ. Do not put credentials into committed configuration.

Hibernate creates or updates these tables in the shared `public` schema from the corresponding JPA
entities:

| Table | Contents |
| --- | --- |
| `FINNHUB_STOCK_PROFILES` | Finnhub company profile fields, market capitalization, and raw provider JSON |
| `YAHOO_STOCK_PROFILES` | Yahoo company summary, sector, industry, employee count, and raw provider JSON |
| `ALPHA_VANTAGE_OVERVIEWS` | Alpha Vantage description and financial metrics |
| `ALPHA_VANTAGE_API_CALLS` | Persisted quota history for the daily/minute provider limits |
| `FMP_STOCK_PROFILES` | FMP profile fields and complete raw provider records |
| `FMP_API_CALLS` | FMP requests tracked for the rolling daily quota |
| `SENT_ARTICLES` | Article URL hashes used for digest deduplication |

### Browse PostgreSQL data in IntelliJ IDEA or pgAdmin

Add a PostgreSQL data source matching the effective `POSTGRES_URL`, username, and password from the
running application. Refresh its `public` schema (shared with folio-pro's tables), then open the
profile tables or use the SQL console:

```sql
SELECT * FROM finnhub_stock_profiles ORDER BY updated_at DESC;
SELECT * FROM yahoo_stock_profiles ORDER BY updated_at DESC;
SELECT * FROM alpha_vantage_overviews ORDER BY updated_at DESC;
SELECT * FROM fmp_stock_profiles ORDER BY updated_date DESC;
SELECT called_at FROM fmp_api_calls ORDER BY called_at DESC;
SELECT * FROM sent_articles ORDER BY sent_at DESC;
```

## Running Tests

```bash
mvn test
```

### Test Coverage

- **Unit Tests**:
  - `DigestFormatterTest`: Message formatting for each channel
  - `DigestServiceTest`: Deduplication logic
  - `SlackNotifierTest`, `TelegramNotifierTest`, `WhatsAppNotifierTest`: Notifier configuration

- **Integration Tests**:
  - `StockNewsApplicationTest`: Spring context loads successfully
  - `DigestControllerTest`: REST endpoints respond correctly

## Logging

The application writes logs to the console (stdout). Each line has the level, an ID and the logger:

```
2026-11-29 10:15:02.114 WARN  [3f9c1a7b2d10] c.stocknews.logging.LoggingAspect - Failed FmpProfileService.getProfiles(..) after 812 ms: exceptionType=ResponseStatusException origin=FmpProfileClient.java:71
```

| Logged by | What |
|---|---|
| `logging/RequestLoggingFilter` | one line per request with status and duration: INFO, WARN for 4xx, ERROR with the redacted stack trace for 5xx (not `/actuator`) |
| `logging/LoggingAspect` | public methods of controllers, services, clients, notifiers and schedulers: start and completion at DEBUG; failures and calls over 3 s at WARN |
| `logging/OutboundCallLoggingInterceptor` | calls to external providers: DEBUG, WARN on an error status or network failure |

The ID in brackets is the request's `X-Request-ID` (returned in the response headers; a safe incoming value is
kept) or `job-…` for a scheduled run. Search the logs for it to see everything one request did. In
`../folio-pro-ui`, `bash scripts/folio-pro.sh logs k8s errors` follows the warnings and errors of all three apps.

Profile endpoint logs include provider, request
symbol count, and saved/returned record counts; provider failures log the symbol and exception type.
API credentials, authorization data, and full provider payloads must not be logged.

The digest workflow logs events similar to:

```
2024-09-13 09:00:00 - Starting daily digest job
2024-09-13 09:00:01 - Fetching US market news...
2024-09-13 09:00:02 - Fetched 15 US news items
2024-09-13 09:00:02 - Fetching India market news...
2024-09-13 09:00:03 - Fetched 12 India news items
2024-09-13 09:00:03 - After dedup: 10 US items, 8 India items
2024-09-13 09:00:04 - Sending US digest to Telegram
2024-09-13 09:00:04 - Telegram message sent successfully
2024-09-13 09:00:05 - Sending India digest to Telegram
2024-09-13 09:00:05 - Telegram message sent successfully
2024-09-13 09:00:06 - Daily digest job completed
```

Configure log levels in `application.yml`:

```yaml
logging:
  level:
    root: INFO
    com.stocknews: DEBUG  # Change to INFO for less verbose logs
```

## Troubleshooting

### Application won't start
- Check all required environment variables are set
- Verify Java 21 is installed: `java -version`
- Check Maven version: `mvn -version` (3.6+)

### Digests not sending
- Verify webhook URLs and API keys in environment variables
- Check logs for HTTP errors
- Confirm firewall allows outbound HTTPS connections

### No articles found
- Verify Finnhub and NewsAPI keys are valid
- Check API rate limits (free tiers have limits)
- Confirm market symbols in watchlist are correct

### Deduplication not working
- Check that `SentArticleRepository` is saving records to PostgreSQL

### WhatsApp messages not sending
- Confirm WhatsApp is enabled: `app.notifications.whatsapp.enabled=true`
- Verify Twilio credentials are correct
- Check if message template is approved (Twilio Sandbox requirement)
- Ensure both `from-number` and `to-number` are in WhatsApp format: `whatsapp:+1234567890`

## Architecture

```
┌─────────────────────────────────────────────────────────────┐
│                   DigestScheduler (cron)                    │
└─────────────┬───────────────────────────────────────────────┘
              │
              ▼
┌─────────────────────────────────────────────────────────────┐
│                    DigestService                            │
│  (Orchestrates: Fetch → Dedup → Format → Notify)          │
└─────────┬──────────┬────────────────────────────────────────┘
          │          │
    ┌─────▼──┐  ┌────▼────┐
    │Finnhub │  │ NewsAPI │
    │Client  │  │ Client  │
    └────────┘  └─────────┘
          │          │
          └────┬─────┘
                    ▼
          ┌──────────────────┐
          │  NewsItem List   │
          └────────┬─────────┘
                   │
                   ▼
          ┌──────────────────┐
          │ Dedup (SHA-256)  │◄──────┐
          │ vs PostgreSQL    │       │
          └────────┬─────────┘       │
                   │         ┌───────┴────────┐
                   │         │  SentArticle   │
                   │         │  Repository    │
                   ▼         └────────────────┘
          ┌──────────────────┐
          │ DigestFormatter  │
          │ (Markdown/JSON)  │
          └────────┬─────────┘
                   │
         ┌─────────┼─────────┬──────────┐
         ▼         ▼         ▼          ▼
       Slack   Telegram  WhatsApp  REST Response
```

## Contributing

To extend the application:

1. **Add a new news source**: Implement `NewsSourceClient` interface
2. **Add a new notifier**: Implement `Notifier` interface
3. **Change schedule**: Modify cron expression in config
4. **Document changes**: Update the README and directly affected docs, and review all
   `.github/skills/*/SKILL.md` files; update every skill affected by the implementation or shared
   project conventions.

## License

MIT

## Support

For issues and feature requests, open an issue on GitHub.

## IPOs (`/api/ipo`)

| Endpoint | Data |
|---|---|
| `GET /api/ipo/us?from=2026-11-01&to=2027-01-31` | US calendar from Finnhub (`/calendar/ipo`): expected, priced, filed and withdrawn IPOs with date, exchange, price range, shares and offer size. Without dates: 45 days back to 120 days ahead (`ipo.us-days-back`, `ipo.us-days-ahead`); at most 366 days. |
| `GET /api/ipo/us/{symbol}` | Finnhub profile (`/stock/profile2`) and latest quote of the symbol; 204 when Finnhub has neither. |
| `GET /api/ipo/india?status=upcoming&issueType=sme` | Upstox `/v2/ipos`: `status` is upcoming, open, closed or listed (default upcoming), `issueType` regular or sme (both when omitted). Up to `ipo.india-max-pages` pages of 30. Issue sizes are converted from crores to rupees. |
| `GET /api/ipo/india/{id}` | Upstox `/v2/ipos/{id}`: timeline, lot size, face value, cut-off and listing price, documents, registrar; a listed IPO also carries its latest NSE price. |

Both lists and details are reused for `ipo.cache-minutes` (15); provider calls are made one at a time and a failed call is
not cached. Provider errors reach the caller as 429 (rate limit), 503 (key or token missing or refused) or 502. The UI is
`/ipo` in `../folio-pro-ui`.

### AI analysis of an IPO

| Endpoint | Data |
|---|---|
| `GET /api/ipo/{us\|india}/{id}/analysis` | The saved analyses of the IPO (one per provider), what is being written (`pending`), why the last request failed (`failures`) and which providers have a key. Never calls a provider. |
| `POST /api/ipo/{us\|india}/{id}/analysis?provider=AUTO` | Starts a new analysis and answers 202 at once; read the `GET` until `pending` is empty. `AUTO` asks Gemini, then Groq if Gemini gives nothing; `GEMINI` or `GROQ` ask one. 404 when the IPO is not in the provider's current list, 429 for a limit, 503 without a key. |

It works like the sector analyses: the same Gemini and Groq clients, the same daily limit (`research.daily-call-limit`, counted
in `ai_api_calls`), cooldown, pause on a provider's rate limit and single background worker. One request is made per
analysis (no extra sections). The result is saved as JSON in table `ipo_analyses` (market, IPO id, provider), and a new
analysis replaces the provider's saved one. The facts of the issue (price band, size, dates, lot size, latest price,
profile) come from the same providers as the page and are sent with the request; the prompt says to trust them over the
model's memory.

**The editable prompt** is `src/main/resources/research/ipo-analysis-prompt.txt`, with the placeholders `{{company}}`,
`{{symbol}}`, `{{country}}`, `{{currency}}`, `{{date}}` and `{{details}}`. Change its wording freely: the answer's format
comes from `ipo-analysis-schema.json` and the fixed rules in `IpoAnalysisPromptFactory`, which are not in the file. To edit
without rebuilding, point `RESEARCH_IPO_PROMPT_LOCATION` at a `file:` path, which is read for every request. Keep the file
under `GROQ_MAX_PROMPT_CHARACTERS` (2500): Groq's free plan cannot take more, and Groq then answers from the fixed rules
alone. Saved analyses are not rewritten when the prompt changes; use Fetch new.

### AI analysis of a coin or a group of coins

| Endpoint | Data |
|---|---|
| `GET /api/crypto/analysis?kind=COIN&name=Solana&symbol=SOL` | The saved analyses of the coin (found by its ticker) or, with `kind=GROUP&name=DeFi`, of a group of coins (found by name, ignoring case and spacing): one per provider, what is being written (`pending`), why the last request failed (`failures`) and which providers have a key. Never calls a provider. |
| `POST /api/crypto/analysis?provider=AUTO` | Body `{"kind": "COIN", "name": "Solana", "symbol": "SOL", "symbols": []}`; for a group `{"kind": "GROUP", "name": "DeFi", "symbols": ["UNI", "AAVE"]}` (the tickers kept in it, shown to the prompt as data). Starts a new analysis and answers 202 at once; read the `GET` until `pending` is empty. `AUTO` asks Gemini, then Groq if Gemini gives nothing. 429 for a limit, 503 without a key. |

The coins and groups live in folio-portfolio-api (the Crypto page, US only); this service only needs the subject, so the
analysis is saved per subject (`coin:SOL` or `group:defi`) and provider in table `crypto_analyses`, and a new analysis
replaces the provider's saved one. It works like the ETF type analyses (same Gemini and Groq clients, daily limit, cooldown,
pause on a rate limit and single worker) but is written in one request per provider (summary, what it is, figures,
technology, tokenomics, price behaviour, drivers, risks, competitors, regulation, security, developments, verdict). The
editable prompt is `research/crypto-analysis-prompt.txt` (placeholders `{{kind}}`, `{{subject}}`, `{{country}}`,
`{{currency}}`, `{{date}}`, `{{symbols}}`, `{{details}}`; point `RESEARCH_CRYPTO_PROMPT_LOCATION` at a `file:` path to edit it
without rebuilding, and keep it under `GROQ_MAX_PROMPT_CHARACTERS`); the fixed rules and the answer's format
(`crypto-analysis-schema.json`) are not in it. Figures are the model's estimates from its training data.

### AI analysis of a single stock (watchlist AI button)

| Endpoint | Data |
|---|---|
| `GET /api/stocks/{us\|india}/analysis?symbol=AAPL` | The saved analyses of the stock (one per provider, found by market and ticker ignoring case, each with `generatedAt`, when the prompt last ran), what is being written (`pending`), why the last request failed (`failures`) and which providers have a key. Never calls a provider. |
| `POST /api/stocks/{us\|india}/analysis?provider=AUTO` | Body `{"symbol": "RELIANCE", "name": "Reliance Industries Ltd.", "sector": "Energy", "industry": "Oil & Gas Refining"}` (shown to the prompt as data; the country comes from the market). Starts a new analysis and answers 202 at once; read the `GET` until `pending` is empty. `AUTO` asks Gemini, then Groq. 429 for a limit, 503 without a key. |

Saved in table `stock_ai_analyses` (created by Hibernate): one row per market, upper-case ticker and provider, so a stock has
at most one Gemini and one Groq analysis whichever watchlists it is in; a new analysis replaces that provider's row. The UI
reads the saved row first and asks a provider only when there is none (or on Fetch new). Content: summary, the business,
key facts, revenue split, share price performance, strengths and weaknesses, drivers, risks, peers, valuation, outlook and a
verdict (attractiveness, risk, valuation, opportunity), saved as checked JSON (`StockAnalysisContent`). It shares the Gemini
and Groq clients, daily limit, cooldown, rate-limit pause and single worker with the other analyses.

**The editable prompt** is `src/main/resources/research/stock-analysis-prompt.txt` (a starter: paste your own there).
Placeholders: `{{symbol}}`, `{{name}}`, `{{subject}}`, `{{country}}`, `{{exchange}}`, `{{currency}}`, `{{sector}}`,
`{{industry}}`, `{{date}}` and `{{details}}`. Point `RESEARCH_STOCK_PROMPT_LOCATION` at a `file:` path to edit it without
rebuilding, and keep it under `GROQ_MAX_PROMPT_CHARACTERS`. The fixed rules and the answer's format
(`stock-analysis-schema.json`) are not in it.

### AI analysis of a single ETF

| Endpoint | Data |
|---|---|
| `GET /api/etfs/{us\|india}/analysis?symbol=SPY` | The saved analyses of the ETF (one per provider, found by market and ticker ignoring case), what is being written (`pending`), why the last request failed (`failures`) and which providers have a key. Never calls a provider. |
| `POST /api/etfs/{us\|india}/analysis?provider=AUTO` | Body `{"symbol": "NIFTYBEES", "name": "Nippon India ETF Nifty 50 BeES", "types": ["Nifty 50"]}` (the name and the user's ETF types it is in are shown to the prompt as data). Starts a new analysis and answers 202 at once; read the `GET` until `pending` is empty. `AUTO` asks Gemini, then Groq. 429 for a limit, 503 without a key. |

The ETFs live in folio-portfolio-api (the ETF page); the analysis is saved per market, ticker and provider in table
`etf_fund_analyses` (not `etf_*`, which belongs to folio-portfolio-api), and a new analysis replaces the provider's saved one.
It works like the crypto analyses: the same Gemini and Groq clients, daily limit, cooldown, pause on a rate limit and single
worker, one request per provider (summary, what it tracks, key facts, largest holdings, sector split, performance, drivers,
risks, similar ETFs, who it suits, tax, verdict).

**The editable prompt** is `src/main/resources/research/etf-analysis-prompt.txt` (a starter: paste your own there).
Placeholders: `{{symbol}}`, `{{subject}}`, `{{types}}`, `{{country}}`, `{{exchange}}`, `{{currency}}`, `{{date}}` and
`{{details}}`. The answer's format (`etf-analysis-schema.json`) and the fixed rules in `EtfAnalysisPromptFactory` are not in
it. Point `RESEARCH_ETF_PROMPT_LOCATION` at a `file:` path to edit it without rebuilding, and keep it under
`GROQ_MAX_PROMPT_CHARACTERS` (2500). Saved analyses are not rewritten when the prompt changes; use Fetch new.

### Mutual funds (`/api/mutual-funds`)

India's mutual funds for the Folio Pro Mutual Funds page. The catalog is copied from **Groww's internal API** (unofficial,
no key; it can change without notice) into this service's own tables in the shared PostgreSQL `public` schema, so the
read endpoints never call Groww. The source sits behind `MutualFundSource` (`GrowwMutualFundClient` and
`GrowwMutualFundMapper` in `india/groww`), so another provider can replace it.

| Endpoint | Data |
|---|---|
| `GET /api/mutual-funds/groups` | Fund types (Equity, Debt, Hybrid, Commodities, Other) with their categories, fund counts and assets, and `dataAsOf` (latest NAV date). |
| `GET /api/mutual-funds/funds?category=equity-flexi-cap&q=parag&amc=PPFAS&codes=122639,119551&sort=RETURN_3Y&ascending=false&page=0&size=50` | Funds (Direct Growth), filtered, sorted (`AUM` default, `RETURN_1Y`, `RETURN_3Y`, `RETURN_5Y`, `EXPENSE_RATIO`, `NAME`; missing values last) and paged (size up to 500). All filters are optional. |
| `GET /api/mutual-funds/funds/{schemeCode}` | One fund: fund house, category, NAV, size, costs, exit load, minimums, lock-in, benchmark, returns with category averages and ranks, risk ratios, managers, Direct and Regular plans, holdings, and sector and asset allocation added up from the holdings. 404 when unknown. |
| `GET /api/mutual-funds/top-funds?limit=10` | The largest funds by assets. |
| `GET /api/mutual-funds/amcs?limit=100` | Fund houses with funds in the catalog, largest first (`limit=10` for the top ten). |
| `GET /api/mutual-funds/sync` | Whether a sync runs, `pausedUntil` while Groww's 429 pause lasts, a message for the user, counts and the latest run. |
| `POST /api/mutual-funds/sync?details=true&force=false` | Starts a sync in the background and answers 202. 409 while one runs; 429 (with the reason in `detail`) while the pause lasts. |
| `GET /api/mutual-funds/analysis?kind=CATEGORY&key=equity-flexi-cap` | Saved AI analyses of a category (`kind=FUND`, `key`=scheme code for a fund), like the ETF analysis. Never calls a provider. |
| `POST /api/mutual-funds/analysis?kind=FUND&key=122639&provider=AUTO` | Writes a new analysis in the background (202). 404 for an unknown subject, 429 for a limit, 503 without a key. |

**The sync** (`MutualFundSyncService`, one at a time on its own thread) reads Groww's list (`/v1/api/search/v1/derived/scheme`,
100 a page, about 18 pages, Direct Growth plans only), saves each fund with its fund house and category, and marks funds no
longer listed after a complete pass. With details it then reads each fund's page (`/v1/api/data/mf/web/v2/scheme/search/{slug}`)
and its Regular plan's page (an old id answers 308 without a Location header; the body's `search_id` names the current page, which is followed; when only the Regular plan fails the fund still counts as fetched), skipping funds fetched within
`mutual-funds.detail-refresh-days` (7) unless `force=true`. Calls are `groww.request-interval-millis` (1000) apart with a
browser User-Agent and a 30 s timeout; a fund that fails is logged and skipped; a 5xx or network error is tried once more.
**A 429 is never retried**: the run stops at once (status `RATE_LIMITED`), saved data is kept, and every sync, manual or
scheduled, is refused until `pausedUntil` (Groww's `Retry-After`, else `mutual-funds.limit-pause-minutes`, 60). The pause is
saved in `mf_sync_runs`, so a restart keeps it. A full first sync is about 3,500 calls, roughly an hour.

Schedule (`MutualFundSyncScheduler`, Asia/Kolkata): the list daily at 06:30 (`MUTUAL_FUNDS_LIST_CRON`), details on Sundays at
02:00 (`MUTUAL_FUNDS_DETAILS_CRON`), and a full sync at startup while the catalog is empty (`MUTUAL_FUNDS_SYNC_ON_STARTUP`).
Runs cut short by a restart are marked `INTERRUPTED` at startup.

Tables (Hibernate `ddl-auto: update`): `mf_amcs`, `mf_categories` (key such as `equity-flexi-cap`), `mf_funds` (one row per
fund, its Direct Growth plan), `mf_fund_plans` (Direct and Regular), `mf_fund_returns`, `mf_fund_managers`,
`mf_fund_manager_funds`, `mf_holdings`, `mf_fund_raw` (Groww's answer for each plan, without its long expense history),
`mf_sync_runs` and `mf_analyses`. The user's favorites and order are in folio-portfolio-api (`mutual_fund_*`).

**AI analyses** of a category or a fund work like the single ETF analysis (same clients, limits and worker; one table
`mf_analyses` keyed `category:<key>` or `fund:<scheme code>`). The prompt gives the model the catalog's own figures
(returns, costs, risk ratios, allocation, top holdings; for a category the averages and largest funds) as facts. The
editable prompts are `research/mf-category-analysis-prompt.txt` and `research/mf-fund-analysis-prompt.txt` (starters;
`RESEARCH_MF_CATEGORY_PROMPT_LOCATION` and `RESEARCH_MF_FUND_PROMPT_LOCATION` for `file:` paths), with placeholders `{{kind}}`,
`{{subject}}`, `{{group}}`, `{{category}}`, `{{amc}}`, `{{date}}` and `{{facts}}`; the answer's format is
`mf-analysis-schema.json`.

### AI analysis of an ETF type

| Endpoint | Data |
|---|---|
| `GET /api/etf-types/{us\|india}/analysis?name=Nifty 50` | The saved analyses of the ETF type (one per provider), what is being written (`pending`), why the last request failed (`failures`) and which providers have a key. Never calls a provider. |
| `POST /api/etf-types/{us\|india}/analysis?provider=AUTO` | Body `{"name": "Nifty 50", "symbols": ["NIFTYBEES"]}` (the type's name and the tickers kept in it, which the prompt shows as data). Starts a new analysis and answers 202 at once; read the `GET` until `pending` is empty. `AUTO` asks Gemini, then Groq if Gemini gives nothing. 429 for a limit, 503 without a key. |

The ETF types themselves live in folio-portfolio-api; this service only needs the name, so the analysis is saved per
market, type name (ignoring case and spacing) and provider in table `etf_type_analyses`, and a new analysis replaces the
provider's saved one. It works like the sector analyses: the same Gemini and Groq clients, daily limit, cooldown, pause on a
rate limit and single worker. The answer is written in two requests, each counted in `ai_api_calls`: the first (CORE:
summary, what it is used for, figures, composition, top holdings, drivers, risks, ETFs of the type, best picks, verdict) is
written by every provider; the second (EXTRA: life cycle, performance, valuation, costs, worst picks, issuers, tax,
comparisons, fund alternatives, how it works, indices, countries, developments, calendar years, sources) only by Gemini. Groq
writes the first only because of its free plan's 8000 tokens per minute. If the second fails, the first is saved and the page
says so; a saved analysis that already has the second part is kept.

**The editable prompt** is `src/main/resources/research/etf-type-analysis-prompt.txt`: paste the prompt there. Placeholders:
`{{type}}`, `{{country}}`, `{{currency}}`, `{{date}}`, `{{symbols}}` and `{{details}}`; the brackets `[ETF TYPE]`,
`[COUNTRY/REGION]` and `[today's date]` are filled too. The answer's format comes from `etf-type-analysis-schema.json` and
`etf-type-analysis-extra-schema.json` and the fixed rules in `EtfTypeAnalysisPromptFactory`, which are not in the file, so a
prompt with its own output layout (such as a 20-section report) is answered in that format. To edit without rebuilding, point
`RESEARCH_ETF_TYPE_PROMPT_LOCATION` at a `file:` path, which is read for every request. A prompt over
`GROQ_MAX_PROMPT_CHARACTERS` (2500) is not sent to Groq, which then answers from the fixed rules alone; Gemini reads it all.
Saved analyses are not rewritten when the prompt changes; use Fetch new.

## Editable AI prompts

The Admin page of folio-pro-ui edits the eight analysis prompts through this API.

| Endpoint | What it does |
|---|---|
| `GET /api/prompts` | The prompts, with whether each was saved from the UI and when. |
| `GET /api/prompts/{key}` | The text in use, its placeholders, the file's state (`IN_SYNC`, `DIFFERENT`, `UNAVAILABLE`) and Groq's character limit. |
| `PUT /api/prompts/{key}` | Body `{"content": "..."}` (at most 100,000 characters). Creates or replaces the saved prompt. |
| `DELETE /api/prompts/{key}` | Deletes the saved prompt. 404 when none is saved. |

Keys: `sector-analysis`, `ipo-analysis`, `etf-analysis`, `etf-type-analysis`, `stock-analysis`, `crypto-analysis`,
`mf-category-analysis`, `mf-fund-analysis`. A saved prompt is stored in `ai_prompts.prompts` and also written to its file
under `src/main/resources/research` (`RESEARCH_PROMPT_SOURCE_DIRECTORY`) or to its `file:` location; inside a container
there is no file, so only the database is written. The database wins over the file, so after a save, edit the prompt
in the UI, not in the file. The database user needs `CREATE` on the database for the first start. The API has no login.
