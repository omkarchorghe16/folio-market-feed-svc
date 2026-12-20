# Features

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
- **Rate limit**: the calls that start an AI analysis or screen are limited per person (valid access token, 6 a minute) and per client address (20 a minute) with Bucket4j; past a limit the answer is `429` with `Retry-After` (see the project rules, "Rate limit"). Reading saved analyses is not limited
- **Provider resilience**: every outbound call passes one circuit breaker per provider host (Resilience4j; a provider that keeps failing is refused at once for 30 seconds instead of making each request wait for its timeout) and a GET is tried once more after a failed connection or HTTP 502/503/504; 429s are never retried and keep their own pauses (see the project rules, "Resilience")
- **Browser access (CORS)**: `/api/**` accepts calls from the Folio Pro Angular app (`http://localhost:4200` by default)
- **Sector and Stock Management**: CRUD endpoints for sectors and sector-associated stock tickers, including bulk stock creation
- **Sector Research**: US and India sector lists with AI-written analyses (Gemini or Groq, free tiers) under `/api/research/sectors`
- **API Documentation**: Interactive Swagger UI and generated OpenAPI specification
- **Database**: PostgreSQL for application data; the tests use H2, plus `PostgresSchemaIntegrationTest` on a throwaway PostgreSQL 16 in Docker (Testcontainers)
- **Local Development**: Docker Compose starts the Spring Boot service with local PostgreSQL
- **Development Standards**: Repository-specific Copilot instructions and reusable backend skills for architecture, REST APIs, JPA, provider integrations, scheduling/notifications, and testing
- **Configurable Everything**: @ConfigurationProperties binds all settings from environment variables

# Project Structure

One package per feature. Each holds its controllers, services, entities, repositories and DTOs; tests mirror the
same packages.

```
com/stocknews/
├── StockNewsApplication.java
├── stock/  etf/  crypto/  ipo/  mutualfund/   # AI analyses (and the IPO and mutual fund data) per asset
├── research/              # sector and industry research: /api/research/sectors
├── sector/                # sector and stock records
├── prompt/                # the Admin page's prompt editor: /api/prompts
├── ai/                    # Gemini and Groq clients, shared analysis types, research.* settings
├── marketdata/
│   ├── us/                # finnhub/ fmp/ yahoo/ alphavantage/ nasdaq/ market/
│   └── india/             # tapetide/ upstox/ nse/ groww/ market/
├── digest/                # daily news digest, its scheduler, news/ clients and notification/
└── common/                # config/ exception/ logging/ model/

src/main/resources/research/
├── prompts/               # editable prompt text files
├── schemas/               # the JSON format each answer must follow
└── catalog/               # starter sectors and industries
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

# Architecture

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
