# Prerequisites

## Required API Keys & Credentials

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

# Setup & Running Locally

## Keeping API keys and credentials out of Git

`application.yml` reads secrets from environment variables (for example, `FINNHUB_API_KEY`). The
`.env` file is git-ignored; copy the committed template with `cp .env.example .env` and fill in
local development values before running.

### Shared `folio_pro` database

This service shares one PostgreSQL database, `folio_pro`, with
[folio-portfolio-api](https://github.com/omkarchorghe16/folio-portfolio-api) (folio-pro).
Both applications keep their tables together in the `public` schema:

| Tables | Owner application | Managed by |
| --- | --- | --- |
| `portfolios`, `holdings`, `watchlists_*`, `watchlist_items_*`, `user_preferences`, `flyway_schema_history` | folio-portfolio-api | Flyway migrations (`ddl-auto: validate`) |
| `sectors`, `stocks`, `sent_articles`, `*_research_sectors`, `*_sector_analyses`, `*_research_industries`, `*_industry_analyses`, `ai_api_calls`, `ai_model_usage`, `fmp_*`, `finnhub_*`, `yahoo_*`, `alpha_vantage_*` | this service | Hibernate `ddl-auto: update` |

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

## Run Spring Boot in Docker for development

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

The image builds the jar itself (multi-stage `Dockerfile`), so no local JDK or Maven is needed. The
symbol lists are in PostgreSQL (`listed_symbols`) and are downloaded at startup only when one is missing.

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

## CI image build and Kubernetes deployment

`.github/workflows/ci-cd.yml` runs on every push, pull request and manual run:

| Job | Runs on | Does |
|---|---|---|
| Tests and coverage gate | every run | docs check, then `mvn verify` in two test processes, without SpotBugs (all tests and the JaCoCo coverage gate); uploads the Surefire and JaCoCo reports |
| Bug scan (SpotBugs) | every run, side by side with the tests | `mvn compile spotbugs:check` |
| Docker image | other branches and pull requests | `docker build`, to prove the image still builds |
| Publish image to GHCR | pushes to `main`, manual runs | pushes `ghcr.io/omkarchorghe16/folio-market-feed-svc:<sha>` and `:latest` to the GitHub Container Registry |
| Deploy to dev (Docker Desktop Kubernetes) | pushes to `main` and manual runs on `main`, once enabled | on the self-hosted runner on the Mac: builds the image, updates the `news-scheduler-secrets` Secret from the repository secret `APP_SECRETS_YAML` (the contents of `application-secrets.yml`) when set, otherwise keeps the one `scripts/deploy-local-k8s.sh` created, applies `k8s/` to namespace `dev` and waits for the rollout |

Publish and deploy run side by side once the tests and the scan pass. A push with only documentation or assistant rules runs the docs
check and skips the rest (`scripts/ci-scope.sh`); `docs/openapi.json` counts as code, because a test reads it.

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

## Deploy to Docker Desktop Kubernetes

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

   The multi-stage `Dockerfile` runs the Maven build inside Docker. The symbol lists are in
   PostgreSQL (`listed_symbols`): downloaded at startup only when one is missing, and then on their daily (US) and weekly
   (India) schedules while those jobs are switched on. The old claim `folio-market-feed-symbols` is no longer used.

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
       twelve-data-key: "your-twelve-data-key"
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

## 1. Clone the Repository

```bash
git clone https://github.com/omkarchorghe16/folio-market-feed-svc.git
cd folio-market-feed-svc
```

## 2. Set Up Environment Variables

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

## 3. Build the Project

```bash
mvn clean install
```

## 4. Run Locally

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

## 5. Verify the Application

Check health endpoint:
```bash
curl http://localhost:8082/api/digest/health
```

Expected response:
```
Stock News Scheduler Service is running
```

# Database setup

The application reads and writes data through Spring Data JPA repositories in
each feature package, using the PostgreSQL datasource. Hibernate creates or updates
the PostgreSQL tables from the JPA entities at startup. Automated tests use H2, and `PostgresSchemaIntegrationTest` lets Hibernate create every table on a throwaway PostgreSQL 16 in Docker (Testcontainers; skipped when Docker is not running, left out with `mvn verify -DexcludedGroups=postgres`, or by setting the `excludedGroups` property in `pom.xml` to `postgres`).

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

## Browse PostgreSQL data in IntelliJ IDEA or pgAdmin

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

# Running Tests

```bash
mvn test
```

## Test Coverage

`mvn verify` runs the tests and a JaCoCo line-coverage gate (minimum in `pom.xml`, `coverage-gate`; the report is
`target/site/jacoco/index.html`). The pipeline runs it. Raise the minimum when coverage rises; never lower it to pass.

- **Unit Tests**:
  - `DigestFormatterTest`: Message formatting for each channel
  - `DigestServiceTest`: Deduplication logic
  - `SlackNotifierTest`, `TelegramNotifierTest`, `WhatsAppNotifierTest`: Notifier configuration

- **Integration Tests**:
  - `StockNewsApplicationTest`: Spring context loads successfully
  - `DigestControllerTest`: REST endpoints respond correctly
