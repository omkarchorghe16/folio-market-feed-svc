# Architecture of folio-market-feed-svc

What is the same for everyone: prices, fundamentals, symbol lists, IPOs, mutual funds, sectors, AI analyses and the daily news
digest. It is the only service that talks to outside providers. The whole system:
`../folio-pro-ui/docs/architecture.md`. The feature list and package layout: [features.md](features.md).

## Where it sits

```mermaid
flowchart LR
    apps[Web and iPhone apps] --> nginx[nginx of folio-pro-ui]
    nginx -->|every /api path outside /api/v1| api[folio-market-feed-svc<br/>8082]
    api --> db[(PostgreSQL folio_pro)]
    api -->|public keys, cached| accounts[folio-accounts-api]
    api --> us[Finnhub, FMP, Yahoo<br/>Alpha Vantage, Twelve Data<br/>Nasdaq Trader, SEC EDGAR]
    api --> india[Tapetide, Upstox<br/>NSE, Groww, mfapi.in]
    api --> ai[Gemini, Groq<br/>Claude, off by default]
    api --> news[Finnhub news, NewsAPI]
    api --> out[Slack, Telegram, WhatsApp]
```

## Technologies

Java 21, Spring Boot 4.2, Spring Data JPA (tables by Hibernate `update`), `RestClient`, Resilience4j, Caffeine, Bucket4j,
virtual threads for AI work, Micrometer. Checked by JUnit 5, MockMvc, Testcontainers, ArchUnit, SpotBugs, JaCoCo and an OpenAPI
snapshot.

## A request

```mermaid
flowchart LR
    req[Request] --> log[RequestLoggingFilter<br/>X-Request-ID]
    log --> ctl[ControlCharacterFilter]
    ctl --> who[SignedInFilter, AdminOnlyFilter]
    who --> limit[AiRateLimitFilter<br/>AI calls only]
    limit --> access[AiProviderAccessFilter<br/>paid provider: admins]
    access --> controller[Controller] --> service[Service]
    service --> repo[Repository]
    service --> client[Provider client]
    client --> guard[Circuit breaker per host<br/>(per model for Gemini),<br/>one retry for a GET]
    guard --> provider[Provider]
```

## Main flows

### Prices: answer first, refresh after

```mermaid
sequenceDiagram
    participant C as App
    participant M as Market data service
    participant D as Database
    participant B as BackgroundRefresher
    participant P as Providers
    C->>M: POST /api/market/us (symbols)
    M->>D: saved values
    M->>B: queue stale symbols
    M-->>C: values with source and time, what is refreshing
    B->>P: a few symbols at a time
    P-->>B: values, or a limit
    B->>D: save
    Note over B,P: after a limit the provider is paused, saved values keep serving
```

### An AI analysis

```mermaid
flowchart TB
    post[POST analysis, provider=AUTO] --> check{Limit, cooldown,<br/>key, switch}
    check -->|refused| no[429 or 503 with the reason]
    check -->|accepted| ok[202 at once]
    ok --> job[Virtual thread:<br/>saved prompt + data]
    job --> gemini[Gemini]
    gemini -->|limit or failure| groq[Groq]
    gemini --> parse[Parser: types, ranges,<br/>required parts]
    groq --> parse
    parse -->|valid| save[(Analysis + raw answer)]
    parse -->|invalid| failed[Failure reason;<br/>the saved analysis stays]
    save --> get[GET until pending is empty]
```

### The daily digest

```mermaid
flowchart LR
    cron[DigestScheduler<br/>9:00 on weekdays, while switched on] --> fetch[Finnhub and NewsAPI]
    manual[POST /api/digest/run, admin] --> fetch
    fetch --> dedup[Drop articles already<br/>marked as sent, SHA-256 of the URL]
    dedup --> format[DigestFormatter]
    format --> send[Slack, Telegram, WhatsApp]
    send -->|a channel accepted it| mark[(Mark as sent for 3 days:<br/>sent_articles)]
```

## Decisions

| Decision | Why |
|---|---|
| Answer from the database, refresh in the background | A page never waits for a provider, and free quotas last |
| One analysis per subject, shared by everybody | AI quota is spent once; so no personal data may enter a prompt |
| Prompts are in the database, defaults in files | The owner edits them on the Admin page without a deploy |
| An answer is JSON checked by a parser, never HTML | The app draws it; a bad answer cannot break or attack a page |
| A 429 is never retried | A second call spends quota for nothing; the pause is shown with its end |
| Paths are `/api/<area>`, without a version | They came before the `/api/v1` rule; the web app and iOS both use them |

## Known limits

- Hibernate changes the tables. There is no reviewed or repeatable migration; a Flyway baseline is postponed by the owner.
- Schedules, refresh queues, limits and caches live in one process. A second instance would run every job twice. Every job is off until an admin switches it on (`job/JobSwitchService`).
- A restart loses the refresh queue and the analyses being written; the person asks again.
- News counts as sent when one channel accepted it; a channel that failed that day does not get it later.
- Groww's API is internal to Groww and can change without notice; only `MutualFundSource` depends on it.
- Past NAVs come from mfapi.in, a volunteer service without a guarantee; only `NavHistorySource` depends on it, and AMFI's own
  files could replace it. While it is down, a SIP's units cannot be worked out.
