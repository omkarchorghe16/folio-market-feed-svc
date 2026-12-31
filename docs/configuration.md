# Configuration

All configuration is managed through `application.yml` and environment variables. Edit `src/main/resources/application.yml` to override defaults.

## Key Configuration Properties

CORS for browser clients (the Folio Pro Angular dev server):

The admin calls need the access token of an admin (401 without a valid one, 403 for a person): adding or removing a sector or adding an industry (`POST /api/research/sectors`, `DELETE /api/research/sectors/{id}` and `POST …/{id}/industries`), every call under `/api/prompts`, and the job starts `POST /api/digest/run`, `/api/india/nse/sync`, `/api/us/nasdaq/sync` and `/api/mutual-funds/sync`. They are
checked in `auth/AdminOnlyFilter` with the public keys of folio-accounts-api. Every other call under `/api` needs a valid token of any role (`auth/SignedInFilter`, 401 without one; `auth.require-sign-in`, on unless a test turns it off). Only `GET /api/digest/health`, which the deploy scripts read, and the CORS preflight are open; `/actuator` is not under `/api` and is kept inside the cluster.

```yaml
auth:
  jwks-url: ${ACCOUNTS_JWKS_URL:http://localhost:8083/api/v1/auth/jwks}   # k8s: http://folio-accounts-api.dev.svc.cluster.local/api/v1/auth/jwks
  issuer: ${ACCOUNTS_ISSUER:folio-accounts-api}
  refresh-seconds: 30
```

```yaml
cors:
  # Comma-separated origins allowed to call /api/** (configured in common/config/WebConfig.java).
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
    twelve-data-key: ${TWELVE_DATA_API_KEY:}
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
  sme-list-url: ${NSE_SME_LIST_URL:https://nsearchives.nseindia.com/emerge/corporates/content/SME_EQUITY_L.csv}
  etf-list-url: ${NSE_ETF_LIST_URL:https://nsearchives.nseindia.com/content/equities/eq_etfseclist.csv}
  timeout-seconds: ${NSE_TIMEOUT_SECONDS:30}
  sync-on-startup: ${NSE_SYNC_ON_STARTUP:true}
```

The lists are in the table `listed_symbols`, so restarts and deploys keep them.

US symbol directory (no key; see "US Symbols" above):

```yaml
nasdaq:
  nasdaq-listed-url: ${NASDAQ_LISTED_URL:https://www.nasdaqtrader.com/dynamic/SymDir/nasdaqlisted.txt}
  other-listed-url: ${NASDAQ_OTHER_LISTED_URL:https://www.nasdaqtrader.com/dynamic/SymDir/otherlisted.txt}
  timeout-seconds: ${NASDAQ_TIMEOUT_SECONDS:30}
  sync-on-startup: ${NASDAQ_SYNC_ON_STARTUP:true}
  schedule:
    cron-expression: ${NASDAQ_SCHEDULE_CRON_EXPRESSION:0 0 6 * * *}
    timezone: ${NASDAQ_SCHEDULE_TIMEZONE:America/New_York}
```

As with NSE, these are in the table `listed_symbols`.

What US ETFs hold, from their public reports at the SEC (no key, but the SEC refuses callers that name no contact address):

```yaml
sec:
  base-url: ${SEC_BASE_URL:https://www.sec.gov}
  contact-email: ${SEC_CONTACT_EMAIL:}   # sent to sec.gov in the User-Agent; while empty the SEC is never called
  timeout-seconds: ${SEC_TIMEOUT_SECONDS:30}
  refresh-days: ${SEC_REFRESH_DAYS:7}
```

Set the address as `sec.contact-email` in the git-ignored `application-secrets.yml` (Kubernetes gets the same file) or as
`SEC_CONTACT_EMAIL` (Docker: `.env`), then restart. Without it `POST /api/market/us/etf-holdings` answers `NOT_SET_UP`.

## Stock News API Keys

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
export TWELVE_DATA_API_KEY="paste-your-twelve-data-key-here" # optional, reserve for US quotes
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
    twelve-data-key: "your-twelve-data-key"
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

# Scheduling

Every scheduled job is **off until an admin switches it on** (Admin > Scheduled jobs, `PUT /api/jobs/{job}`, table
`job_switch`). The times below only matter while its job is on. The first download at startup when a list is missing and the
manual sync calls work either way.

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

Past mutual fund NAVs come from mfapi.in without a key: `MFAPI_BASE_URL` (`https://api.mfapi.in`) and `MFAPI_TIMEOUT_SECONDS` (15).

The mutual fund sync has two schedules (see [Mutual funds](ai-analyses.md#mutual-funds-apimutual-funds)):

```yaml
mutual-funds:
  schedule:
    list-cron: "0 30 6 * * *"      # MUTUAL_FUNDS_LIST_CRON: the list, daily
    details-cron: "0 0 2 * * SUN"  # MUTUAL_FUNDS_DETAILS_CRON: every fund's details, weekly
    timezone: "Asia/Kolkata"       # MUTUAL_FUNDS_TIMEZONE
```

## Common Cron Examples

- `0 0 9 * * MON-FRI` - 9 AM on weekdays
- `0 0 9,17 * * MON-FRI` - 9 AM and 5 PM on weekdays
- `0 */30 * * * *` - Every 30 minutes (for testing)
- `0 0 8 * * *` - Daily at 8 AM

# Deduplication

The service stores SHA-256 hashes of sent article URLs in PostgreSQL.
Articles sent within the last **3 days** are excluded from future digests.

Old records are automatically cleaned up on application startup. To manually clean up:

Edit `DigestService.java` and adjust:
```java
private static final int DEDUP_DAYS = 3;  // Change to desired number
```
