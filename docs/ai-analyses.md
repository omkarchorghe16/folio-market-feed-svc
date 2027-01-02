# IPOs (`/api/ipo`)

Every subject (and each screen of the screener) keeps **one** saved analysis: after a new one is saved, the other
providers' rows of the same subject are deleted. A subject saved earlier by two providers keeps both until it is next
fetched.

| Endpoint | Data |
|---|---|
| `GET /api/ipo/us?from=2026-11-01&to=2027-01-31` | US calendar from Finnhub (`/calendar/ipo`): expected, priced, filed and withdrawn IPOs with date, exchange, price range, shares and offer size. Without dates: 45 days back to 120 days ahead (`ipo.us-days-back`, `ipo.us-days-ahead`); at most 366 days. |
| `GET /api/ipo/us/{symbol}` | Finnhub profile (`/stock/profile2`) and latest quote of the symbol; 204 when Finnhub has neither. |
| `GET /api/ipo/india?status=upcoming&issueType=sme` | Upstox `/v2/ipos`: `status` is upcoming, open, closed or listed (default upcoming), `issueType` regular or sme (both when omitted). Up to `ipo.india-max-pages` pages of 30. Issue sizes are converted from crores to rupees. |
| `GET /api/ipo/india/{id}` | Upstox `/v2/ipos/{id}`: timeline, lot size, face value, cut-off and listing price, documents, registrar; a listed IPO also carries its latest NSE price. |

Both lists and details are reused for `ipo.cache-minutes` (15); provider calls are made one at a time and a failed call is
not cached. Provider errors reach the caller as 429 (rate limit), 503 (key or token missing or refused) or 502. The UI is
`/ipo` in `../folio-pro-ui`.

## AI analysis of an IPO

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

**The editable prompt** is `src/main/resources/research/prompts/ipo-analysis-prompt.txt`, with the placeholders `{{company}}`,
`{{symbol}}`, `{{country}}`, `{{currency}}`, `{{date}}` and `{{details}}`. Change its wording freely: the answer's format
comes from `ipo-analysis-schema.json` and the fixed rules in `IpoAnalysisPromptFactory`, which are not in the file. To edit
without rebuilding, point `RESEARCH_IPO_PROMPT_LOCATION` at a `file:` path, which is read for every request. Keep the file
under `GROQ_MAX_PROMPT_CHARACTERS` (2500): Groq's free plan cannot take more, and Groq then answers from the fixed rules
alone. Saved analyses are not rewritten when the prompt changes; use Fetch new.

## AI analysis of a coin or a group of coins

| Endpoint | Data |
|---|---|
| `GET /api/crypto/analysis?kind=COIN&name=Solana&symbol=SOL` | The saved analyses of the coin (found by its ticker) or, with `kind=GROUP&name=DeFi`, of a group of coins (found by name, ignoring case and spacing): one per provider, what is being written (`pending`), why the last request failed (`failures`) and which providers have a key. Never calls a provider. |
| `POST /api/crypto/analysis?provider=AUTO` | Body `{"kind": "COIN", "name": "Solana", "symbol": "SOL", "symbols": []}`; for a group `{"kind": "GROUP", "name": "DeFi", "symbols": ["UNI", "AAVE"]}` (the tickers kept in it, shown to the prompt as data). Starts a new analysis and answers 202 at once; read the `GET` until `pending` is empty. `AUTO` asks Gemini, then Groq if Gemini gives nothing. 429 for a limit, 503 without a key. |

The coins and groups live in folio-portfolio-api (the Crypto page, US only); this service only needs the subject, so the
analysis is saved per subject (`coin:SOL` or `group:defi`) and provider in table `crypto_analyses`, and a new analysis
replaces the provider's saved one. It works like the ETF type analyses (same Gemini and Groq clients, daily limit, cooldown,
pause on a rate limit) but is written in one request per provider (summary, what it is, figures,
technology, tokenomics, price behaviour, drivers, risks, competitors, regulation, security, developments, verdict). The
editable prompt is `research/prompts/crypto-analysis-prompt.txt` (placeholders `{{kind}}`, `{{subject}}`, `{{country}}`,
`{{currency}}`, `{{date}}`, `{{symbols}}`, `{{details}}`; point `RESEARCH_CRYPTO_PROMPT_LOCATION` at a `file:` path to edit it
without rebuilding, and keep it under `GROQ_MAX_PROMPT_CHARACTERS`); the fixed rules and the answer's format
(`crypto-analysis-schema.json`) are not in it. Figures are the model's estimates from its training data.

## AI stock screener (`/api/screener`)

| Request | What it does |
|---|---|
| `POST /api/screener/saved` | Body is the filters (below). The saved lists of these filters, one per provider; never calls a provider. |
| `POST /api/screener?provider=AUTO` | Same body. Asks Gemini, then Groq if Gemini gives nothing, and waits for the answer (up to about two minutes). 429 for a limit or the cooldown, 502 for an unusable answer, 503 without a key. |

Body: `{"market": "US" or "INDIA", "sector", "industry", "marketCap", "peRatio", "roe", "debtToEquity", "dividendYield",
"revenueGrowth", "profitMargin", "idea"}`; every text is optional (blank means any), at most 60 characters (`idea`: 150)
and is shown to the prompt as data. The answer is up to 15 stocks (ticker, name, sector, industry, market cap, P/E, ROE,
debt to equity, dividend yield, why it fits), best fit first, with a short summary of how the filters were read and a
note that the figures are estimates. It is saved per market and chosen filters (`screenKey`, lower case) and provider in
table `screener_results`; a new request replaces the provider's saved list. Limits, cooldown and the pause after a 429 are
shared with the other analyses. The editable prompt is `research/prompts/screener-prompt.txt` (placeholders `{{market}}`,
`{{country}}`, `{{currency}}`, `{{date}}`, `{{filters}}`; `RESEARCH_SCREENER_PROMPT_LOCATION` points at a `file:` path);
the fixed rules and the format (`screener-schema.json`) are not in it. The model has no live data, so tickers and
figures are its estimates: the UI shows them with a notice.

## AI analysis of a single stock (watchlist AI button)

| Endpoint | Data |
|---|---|
| `GET /api/stocks/{us\|india}/analysis?symbol=AAPL` | The saved analyses of the stock (one per provider, found by market and ticker ignoring case, each with `generatedAt`, when the prompt last ran), what is being written (`pending`), why the last request failed (`failures`) and which providers have a key. Never calls a provider. |
| `POST /api/stocks/{us\|india}/analysis?provider=AUTO` | Body `{"symbol": "RELIANCE", "name": "Reliance Industries Ltd.", "sector": "Energy", "industry": "Oil & Gas Refining", "watchlists": "Oil & Gas"}` (`watchlists`: optional names of the lists holding it, a hint of its niche; shown to the prompt as data; the country comes from the market). Starts a new analysis and answers 202 at once; read the `GET` until `pending` is empty. `AUTO` asks Gemini, then Groq. 429 for a limit, 503 without a key. |

Saved in table `stock_ai_analyses` (created by Hibernate): one row per market, upper-case ticker and provider, so a stock has
one analysis whichever watchlists it is in; a new analysis replaces it, whichever provider wrote it. The UI
reads the saved row first and asks a provider only when there is none (or on Fetch new). Content: summary, the business,
key facts, **fundamentals** (the numbers in five groups: Growth, Profitability, Balance sheet, Cash flow and Valuation, each rated
STRONG, AVERAGE or WEAK against peers and the company's own history, with an overall assessment), revenue split, share price
performance, strengths and weaknesses, drivers, risks, **peers** (up to 8 whose own main business is the same narrow `niche`, never generic sector names, each with its `peRatio` and marked LARGE, MID or SMALL with its market value;
a small company gets mostly small and mid peers, a large one at most two large peers, and the small and mid ones come first so the
reader sees ideas beyond the giants), valuation, outlook and a verdict (attractiveness, risk, valuation, opportunity), saved as
checked JSON (`StockAnalysisContent`). An analysis saved before fundamentals existed has none and shows without that section. It shares the Gemini
and Groq clients, daily limit, cooldown, rate-limit pause with the other analyses.

**A sector or industry name is checked before it is saved.** `ResearchNameChecker` asks Gemini, then Groq, one tiny question (a schema of `valid` and `reason`). Not real: `422` with the reason, nothing saved, so no analysis prompt is ever run for it. No provider could answer: `503`, nothing saved. It costs one call of the day's provider quota per name added; built-in sectors and the seeder are not checked.

**Peers are from the home market only.** The stock, sector, ETF type, ETF and IPO prompts each carry a "HOME MARKET ONLY" rule: every peer, competitor and valuation comparison must be listed in the same country as the subject ({{country}}); companies of other countries appear only in the labelled global-context sections. A prompt saved in the database replaces its file, so after this change paste the new rule into the saved prompts from the Admin page too.

**The editable prompt** is `src/main/resources/research/prompts/stock-analysis-prompt.txt` (the full research prompt, kept in step with the one saved in the database from the Admin page: a saved prompt replaces the file, so a change must be made in both; section 9A is the fundamental scorecard and PEER SELECTION in section 12 sets the niche and the size mix, 5A asks for the inputs or prerequisites of any kind, 12A for the stocks that gain if the theme fails, 13 for large investor deals).
Placeholders: `{{symbol}}`, `{{name}}`, `{{subject}}`, `{{country}}`, `{{exchange}}`, `{{currency}}`, `{{sector}}`,
`{{industry}}`, `{{date}}` and `{{details}}`. Point `RESEARCH_STOCK_PROMPT_LOCATION` at a `file:` path to edit it without
rebuilding, and keep it under `GROQ_MAX_PROMPT_CHARACTERS`. The fixed rules and the answer's format
(`stock-analysis-schema.json`) are not in it.

## AI analysis of a single ETF

| Endpoint | Data |
|---|---|
| `GET /api/etfs/{us\|india}/analysis?symbol=SPY` | The saved analyses of the ETF (one per provider, found by market and ticker ignoring case), what is being written (`pending`), why the last request failed (`failures`) and which providers have a key. Never calls a provider. |
| `POST /api/etfs/{us\|india}/analysis?provider=AUTO` | Body `{"symbol": "NIFTYBEES", "name": "Nippon India ETF Nifty 50 BeES", "types": ["Nifty 50"]}` (the name and the user's ETF types it is in are shown to the prompt as data). Starts a new analysis and answers 202 at once; read the `GET` until `pending` is empty. `AUTO` asks Gemini, then Groq. 429 for a limit, 503 without a key. |

The ETFs live in folio-portfolio-api (the ETF page); the analysis is saved per market, ticker and provider in table
`etf_fund_analyses` (not `etf_*`, which belongs to folio-portfolio-api), and a new analysis replaces the provider's saved one.
It works like the crypto analyses: the same Gemini and Groq clients, daily limit, cooldown, pause on a rate limit and single
worker, one request per provider (summary, what it tracks, key facts, largest holdings, sector split, performance, drivers,
risks, similar ETFs, who it suits, tax, verdict). It also has **fundamentals** (the weighted-average numbers of what the fund holds in up to four groups: Valuation, Growth, Quality and Income, each rated STRONG, AVERAGE or WEAK, with an assessment; bond and commodity funds give their own equivalents or leave it empty) and the similar ETFs (**alternatives**, 5 to 6) are marked LARGE, MID or SMALL by assets under management with their size, small and mid ones first, so the reader sees ideas beyond the biggest funds.

**The editable prompt** is `src/main/resources/research/prompts/etf-analysis-prompt.txt` (the full research prompt, kept in step with the one saved in the database; section 12 is the fundamentals scorecard and section 15 the size-mixed alternatives).
Placeholders: `{{symbol}}`, `{{subject}}`, `{{types}}`, `{{country}}`, `{{exchange}}`, `{{currency}}`, `{{date}}` and
`{{details}}`. The answer's format (`etf-analysis-schema.json`) and the fixed rules in `EtfAnalysisPromptFactory` are not in
it. Point `RESEARCH_ETF_PROMPT_LOCATION` at a `file:` path to edit it without rebuilding, and keep it under
`GROQ_MAX_PROMPT_CHARACTERS` (2500). Saved analyses are not rewritten when the prompt changes; use Fetch new.

## Mutual funds (`/api/mutual-funds`)

India's mutual funds for the Folio Pro Mutual Funds page. The catalog is copied from **Groww's internal API** (unofficial,
no key; it can change without notice) into this service's own tables in the shared PostgreSQL `public` schema, so the
read endpoints never call Groww. The source sits behind `MutualFundSource` (`GrowwMutualFundClient` and
`GrowwMutualFundMapper` in `marketdata/india/groww`), so another provider can replace it.

| Endpoint | Data |
|---|---|
| `GET /api/mutual-funds/groups` | Fund types (Equity, Debt, Hybrid, Commodities, Other) with their categories, fund counts and assets, and `dataAsOf` (latest NAV date). |
| `GET /api/mutual-funds/funds?category=equity-flexi-cap&q=parag&amc=PPFAS&codes=122639,119551&sort=RETURN_3Y&ascending=false&page=0&size=50` | Funds (Direct Growth), filtered, sorted (`AUM` default, `RETURN_1Y`, `RETURN_3Y`, `RETURN_5Y`, `EXPENSE_RATIO`, `NAME`; missing values last) and paged (size up to 500). All filters are optional. |
| `GET /api/mutual-funds/funds/{schemeCode}` | One fund: fund house, category, NAV, size, costs, exit load, minimums, lock-in, benchmark, returns with category averages and ranks, risk ratios, managers, Direct and Regular plans, holdings (each share with `companyMarketCapCrore`, the value of the whole company from NSE's daily file, found by its name; null when not known), and sector and asset allocation added up from the holdings. 404 when unknown. |
| `GET /api/mutual-funds/funds/{schemeCode}/instalments?planType=DIRECT&amount=5000&startDate=2024-01-05&endDate=2026-12-05` | What a monthly SIP bought: due date, NAV, NAV date and units of each instalment (`endDate` is today when left out). The day's NAV, or the next working day's; months before the launch or without a NAV yet are left out. `startDate` = `endDate` gives one purchase. 404 for a plan without an AMFI code, 503 when past NAVs cannot be read. |
| `GET /api/mutual-funds/top-funds?limit=10` | The largest funds by assets. |
| `GET /api/mutual-funds/amcs?limit=100` | Fund houses with funds in the catalog, largest first (`limit=10` for the top ten). |
| `GET /api/mutual-funds/sync` | Whether a sync runs, `pausedUntil` while Groww's 429 pause lasts, a message for the user, counts and the latest run. |
| `POST /api/mutual-funds/sync?details=true&force=false` | Starts a sync in the background and answers 202. 409 while one runs; 429 (with the reason in `detail`) while the pause lasts. |
| `GET /api/mutual-funds/analysis?kind=CATEGORY&key=equity-flexi-cap` | Saved AI analyses of a category (`kind=FUND`, `key`=scheme code for a fund), like the ETF analysis. Never calls a provider. |
| `POST /api/mutual-funds/analysis?kind=FUND&key=122639&provider=AUTO` | Writes a new analysis in the background (202). 404 for an unknown subject, 429 for a limit, 503 without a key. |

**Past NAVs** come from mfapi.in (free, no key; it republishes AMFI's daily NAVs under the same scheme codes) through
`NavHistorySource` (`mutualfund/nav`). `NavHistoryService` keeps a plan's history in memory for 6 hours (cache `navHistory`);
nothing is saved. Units are an estimate, as stamp duty (0.005%) is not taken off.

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
editable prompts are `research/prompts/mf-category-analysis-prompt.txt` and `research/prompts/mf-fund-analysis-prompt.txt` (starters;
`RESEARCH_MF_CATEGORY_PROMPT_LOCATION` and `RESEARCH_MF_FUND_PROMPT_LOCATION` for `file:` paths), with placeholders `{{kind}}`,
`{{subject}}`, `{{group}}`, `{{category}}`, `{{amc}}`, `{{date}}` and `{{facts}}`; the answer's format is
`mf-analysis-schema.json`.

## AI analysis of an ETF type

| Endpoint | Data |
|---|---|
| `GET /api/etf-types/{us\|india}/analysis?name=Nifty 50` | The saved analyses of the ETF type (one per provider), what is being written (`pending`), why the last request failed (`failures`) and which providers have a key. Never calls a provider. |
| `POST /api/etf-types/{us\|india}/analysis?provider=AUTO` | Body `{"name": "Nifty 50", "symbols": ["NIFTYBEES"]}` (the type's name and the tickers kept in it, which the prompt shows as data). Starts a new analysis and answers 202 at once; read the `GET` until `pending` is empty. `AUTO` asks Gemini, then Groq if Gemini gives nothing. 429 for a limit, 503 without a key. |

The ETF types themselves live in folio-portfolio-api; this service only needs the name, so the analysis is saved per
market, type name (ignoring case and spacing) and provider in table `etf_type_analyses`, and a new analysis replaces the
provider's saved one. It works like the sector analyses: the same Gemini and Groq clients, daily limit, cooldown, pause on a
rate limit. The answer is written in three requests, each counted in `ai_api_calls`: the first (CORE:
summary, what it is used for, figures, composition, top holdings, drivers, risks, ETFs of the type, best picks, verdict) is
written by every provider; the second (EXTRA: life cycle, performance, valuation, costs, worst picks, issuers, tax,
comparisons, fund alternatives, how it works, indices, countries, developments, calendar years, sources) and the third
(STOCKS: the stocks these ETFs hold, by large, mid and small cap) only by Gemini. Groq writes the first only because of its
free plan's 8000 tokens per minute. If a later request fails, what was written is saved and the page says so; a saved
analysis that already has extra sections is kept.

**The editable prompt** is `src/main/resources/research/prompts/etf-type-analysis-prompt.txt`: paste the prompt there. Placeholders:
`{{type}}`, `{{country}}`, `{{currency}}`, `{{date}}`, `{{symbols}}` and `{{details}}`; the brackets `[ETF TYPE]`,
`[COUNTRY/REGION]` and `[today's date]` are filled too. The answer's format comes from `etf-type-analysis-schema.json` and
`etf-type-analysis-extra-schema.json` and the fixed rules in `EtfTypeAnalysisPromptFactory`, which are not in the file, so a
prompt with its own output layout (such as a 20-section report) is answered in that format. To edit without rebuilding, point
`RESEARCH_ETF_TYPE_PROMPT_LOCATION` at a `file:` path, which is read for every request. A prompt over
`GROQ_MAX_PROMPT_CHARACTERS` (2500) is not sent to Groq, which then answers from the fixed rules alone; Gemini reads it all.
Saved analyses are not rewritten when the prompt changes; use Fetch new.

## The newest analyses of a page

`GET /api/analyses/latest?area=ETFS|CRYPTO|IPOS|SECTORS&market=US|INDIA&limit=6` (1 to 20) lists the newest saved analyses of a page, newest first and
each subject once, for the default view of the page in the UI. Each has `kind`, `key` (the ticker, the name of an ETF type or group, the IPO id, or the sector
or industry id), `name`, `generatedAt`, `summary` and, when the analysis has a verdict, `attractiveness` and `riskLevel`; an industry also has its
`sectorId` and `sectorName`. It only reads what is saved and never calls a provider (package `latest`).

# Editable AI prompts

The Admin page of folio-pro-ui edits the eight analysis prompts through this API.

| Endpoint | What it does |
|---|---|
| `GET /api/prompts` | The prompts, with whether each was saved from the UI and when. |
| `GET /api/prompts/{key}` | The text in use, its placeholders, the file's state (`IN_SYNC`, `DIFFERENT`, `UNAVAILABLE`) and Groq's character limit. |
| `PUT /api/prompts/{key}` | Body `{"content": "..."}` (at most 100,000 characters). Creates or replaces the saved prompt. |
| `DELETE /api/prompts/{key}` | Deletes the saved prompt. 404 when none is saved. |

Keys: `sector-analysis`, `ipo-analysis`, `etf-analysis`, `etf-type-analysis`, `stock-analysis`, `crypto-analysis`,
`screener`, `mf-category-analysis`, `mf-fund-analysis`. The database is the one reference for a prompt: a saved prompt is stored in `ai_prompts.prompts` and is the text in use. The files under
`src/main/resources/research/prompts` are only the built-in defaults, used until a prompt is saved and after Delete; the app never
writes them. Edit a prompt in the Admin page, not in the file (a change to a default file only reaches prompts that were never saved). The database user needs `CREATE` on the database for the first start. The API has no login.
