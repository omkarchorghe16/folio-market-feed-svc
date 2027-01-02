# REST Endpoints

## Swagger / OpenAPI

With the application running on its default local port `8082`, browse to
`http://localhost:8082/swagger-ui/index.html` for interactive API documentation. The generated
OpenAPI JSON is available at `http://localhost:8082/v3/api-docs`.

## Stock Profiles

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
A symbol is not retried for 15 minutes. The merge rules are in `marketdata/us/market/UsMarketDataMerger`: price and change from
the more recently saved provider (Finnhub when equal); P/E, EPS, beta and 52-week range from Finnhub (FMP when
missing); market cap and company texts from FMP (Finnhub when missing); volume, sector and description from FMP.

Two reserve providers fill what is still missing after Finnhub and FMP had their turn (`UsReserveService`):

| Reserve | Used for | When | Free limit | Saved in |
|---|---|---|---|---|
| Twelve Data (`TWELVE_DATA_API_KEY`; not used without a key) | price, day's values, volume, 52-week range of stocks and ETFs | none saved, or the price is over 6 hours old (Finnhub does not answer) | 800 symbols a day, 8 a minute | `twelve_data_quotes`, reused 6 hours |
| Alpha Vantage (`ALPHA_VANTAGE_API_KEY`) | market cap, P/E, EPS, beta, sector and texts of companies, never ETFs | market cap or sector is missing | 25 calls a day (`ALPHA_VANTAGE_DAILY_LIMIT`), counted in `alpha_vantage_api_calls` | `alpha_vantage_overviews`, reused 30 days |

After a daily limit answer a reserve is not called again until midnight UTC (Twelve Data) or for 6 hours (Alpha Vantage).

**What US ETFs hold.** `POST /api/market/us/etf-holdings` with `{"symbols": ["CHPX"]}` (up to 50) returns for each ETF the companies
whose shares it holds (`name`, `ids` to match them between ETFs, `weightPercent`, and as far as known `sector` and `marketCap` in US dollars, or `size` for a foreign company) and `asOf`, the day of the report. Source: the
fund's newest Form N-PORT at the SEC, published every quarter about two months late. Saved in `sec_etf_portfolios` and reused
7 days; missing and old ones are read one at a time in the background and listed in `refreshing`. One that fails is retried after an hour.
`status` is `READY`, `NO_COMPANIES` (such as a silver trust), `LOADING`, `UNAVAILABLE` or `NOT_SET_UP` (no `SEC_CONTACT_EMAIL`).
Sector and market value (`CompanyFactsService`): a company is matched by name to the US symbol lists and read from the saved FMP and Finnhub rows; for
the rest Finnhub's company profile is fetched in the background, one call a company, and kept 30 days in `finnhub_stock_profiles` (meanwhile the ETF
stays in `refreshing`). Companies listed only outside the US come from `src/main/resources/foreign-companies.csv`, kept by hand: add one there when the
Portfolio page shows its sector or size as not known.

**Coming dates of stocks.** `POST /api/market/us/dates` and `/api/market/india/dates` with `{"symbols": ["CHIP"]}` (up to 500) return for
each stock its `dates` of the next 120 days, soonest first: `kind` (`RESULTS`, `EX_DIVIDEND`, `BONUS`, `SPLIT`, `MEETING`, `OTHER`), `date`,
`detail` (what the exchange wrote, or null) and `isExpected`. US results come from Finnhub's earnings calendar, one call a stock; Indian
board meetings and corporate actions from two public NSE lists that hold every company. Saved in `stock_dates`, reused 12 hours, read in the
background meanwhile listed in `refreshing`. When no dividend is announced, the next ex-dividend day is worked out from the rhythm of the
earlier ones and marked `isExpected: true`; nothing is expected when the rhythm is irregular or a payment is overdue. `isKnown: false` means
that the announced dates could not be read yet.

**Price history.** `POST /api/market/us/history` and `/api/market/india/history` with `{"symbols": ["CHIP", "INDEX"]}` return weekly closing
prices (`closes`: `date`, `close`) of two years, oldest first. `INDEX` is the S&P 500 or the Nifty 50. Prices are corrected for splits and do not
include dividends. Source: Yahoo Finance's chart data (unofficial, no key), one symbol at a time in the background, saved in
`price_histories` and reused 20 hours; one that fails keeps its saved prices and is tried again after an hour. An Indian company is looked for on NSE, then on BSE.

**Saved prices.** `POST /api/market/us/saved-prices` and `/api/market/india/saved-prices` with `{"symbols": ["SPY", "QQQ"]}` (1 to 500) return the last
saved `price`, `changePercentage` (left out when not known) and `priceDate`, the trading day of the price. Nothing is refreshed and no provider is asked, so a
price can be days old: show its day. India comes from NSE's daily file (`nse_daily_stats`), the US from the saved Finnhub quotes
(`finnhub_market_data`, day in New York). A symbol without a saved price is left out.

**Size and sector split of ETFs.** `GET /api/etfs/{us|india}/splits?symbols=ONE,TWO` returns for each ETF with an estimate its `sizes` (`LARGE`, `MID`, `SMALL`) and
`sectors` in percent that add up to 100, `source` and `generatedAt`. It never calls an AI provider: `SPLIT` is saved in `etf_splits`, `ANALYSIS` is worked out from the
ETF's saved analysis when its stocks cover at least 60% of the fund. `POST /api/etfs/{us|india}/splits/analysis` with `{"etfs": [{"symbol": "ONE", "name": "Sample One ETF"}]}`
(up to 20) asks the AI once for all of them, waits, saves the estimates for every user and returns them; an ETF the AI does not know is left out. 429 for a limit, 503 without an answer.

**Holdings from a broker's file.** `POST /api/ai/holdings-files/us` and `/api/ai/holdings-files/india`, multipart: `file` (CSV, Excel, PDF,
PNG, WebP or JPEG, up to 5 MB), `ownName` (repeatable: the person's own full names) and `provider`. Answers `holdings` (`symbol`, `name`,
`assetType`, `quantity`, `averageCost`, `listed`), `notes`, `picture` and `shortened`. Nothing is saved or logged but the count of the AI
request. Before the text goes to the AI, `PersonalDetails` drops what stands above the table and columns about the account, and takes out
labelled details, email addresses, PAN, phone and account numbers and the names in `ownName`; a name without a label in a PDF can stay. A
picture, or a PDF without text (a scan), goes as it is, and only to Gemini or Claude; Groq gets texts up to 4,000 characters. Each row is looked
up in our symbol list by ISIN, ticker or full name; `listed: false` needs a look by the person. 415 for a type that is switched off,
400 for a file that cannot be read or has a password. `GET /api/ai/holdings-files/types` lists the types with their switch, and `PUT
/api/ai/holdings-files/types/{CSV|EXCEL|PDF|SCREENSHOT|PHOTO}` with `{"enabled": false}` changes one (admin only; all are on at first). PNG and
WebP count as screenshots, JPEG as photos.

**Combined India market data.** `POST /api/market/india` with `{"symbols": ["RELIANCE", "M&M"], "details": false}`
works the same way with Upstox and Tapetide. Quotes older than 50 seconds are refreshed (up to 500 symbols in one
Upstox call), and with `details` Tapetide profiles older than a day and, for those, Upstox ratios. `company` holds the
other Tapetide figures (growth, analysts, pros and cons), in rupees. The merge rules are in
`marketdata/india/market/IndiaMarketDataMerger`: price and the day's values from the newer of the Upstox quote and the Tapetide
price; P/E, P/B, ROE, ROA and ROCE from Upstox when saved after the Tapetide profile (either fills the other's gaps);
name, industry and description from Tapetide, else Upstox; everything else from Tapetide.

**NSE's daily files are the reserve for India** (`marketdata/india/nse/NseDailyStatsService`, table `nse_daily_stats`, no key and
no quota). Four files that NSE publishes after each trading day hold the closing price, day's range and volume, P/E, market
cap and adjusted 52-week range of every NSE stock, and price and 52-week range of every NSE ETF. The first request after 19:00
India time downloads them once for all symbols (tried again after an hour when they are not out yet). They fill `marketCap`,
`week52High`, `week52Low` and `peRatio` when the other providers have none or theirs is over a week older, and give the
price when it is newer than both (Upstox is down). Not covered: companies only on BSE, and P/B, ROE, ROA and ROCE.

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
Alpha Vantage allows 25 requests per day. Its use as a reserve is counted in PostgreSQL; this endpoint is not. Each symbol consumes one call.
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

## India Stocks (Tapetide + Upstox)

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

## India NSE Symbols (stock + ETF ticker search)

Type-ahead data for an India stock/ETF dropdown. `NseSymbolSyncScheduler` downloads five free lists once a week
(default **Sunday 06:00 Asia/Kolkata**, when the job is switched on in Admin) — no API key needed:

| List (`source`) | From | What |
|---|---|---|
| `NSE_EQUITY` | `https://nsearchives.nseindia.com/content/equities/EQUITY_L.csv` | main board companies |
| `NSE_ETF` | `https://nsearchives.nseindia.com/content/equities/eq_etfseclist.csv` | ETFs |
| `NSE_SME` | `https://nsearchives.nseindia.com/emerge/corporates/content/SME_EQUITY_L.csv` | small companies on NSE Emerge (TAC) |
| `NSE_OTHER` | Upstox's public NSE instrument file | what NSE's lists leave out: REITs, infrastructure trusts |
| `BSE_EQUITY` | Upstox's public BSE instrument file | companies on BSE |

They are saved in the table `listed_symbols` (`marketdata/symbols`) and kept in memory (`listedSymbols` cache). Reading merges
them by symbol and ISIN, so a company on both exchanges appears once, with its NSE symbol; `exchange` is `BSE` only for a
company that is not on NSE. A BSE-only company whose symbol another NSE company uses is left out (7 of about 2,500), as a symbol
is the key everywhere. When NSE's main or ETF list fails nothing is replaced; when another list fails its stored rows stay. When a
list is missing at startup, all are downloaded once immediately (`nse.sync-on-startup`).

| Method | Path | Purpose |
|---|---|---|
| GET | `/api/india/nse/symbols?query=reli&type=EQUITY&limit=20` | Search by ticker or name, best matches first (exact ticker, ticker prefix, name prefix, word prefix, contains, then a match that ignores spaces and punctuation: `e-mudhra` finds EMUDHRA). `type` is `EQUITY` or `ETF` (omit for both); `limit` 1–20000 (omit for all). Omit `query` for the full list. **503** until the lists have been downloaded once |
| POST | `/api/india/nse/sync` | Download the lists now; returns `{equities, etfs, syncedAt}`. **502** if NSE fails (previous lists kept) |

```bash
curl 'http://localhost:8082/api/india/nse/symbols?query=nifty&type=ETF&limit=10'
```

```json
[{"symbol":"NIFTYBEES","name":"Nippon India ETF Nifty 50 BeES","type":"ETF","series":null,"isin":"INF204KB14I2","exchange":"NSE"}]
```

Symbols are bare tickers (`RELIANCE`), the same format the Tapetide and Upstox endpoints take.
For a dropdown, debounce typing (~250 ms) and call with `limit=20`. Postman requests are in the
"India NSE Symbols" folder.

## US Symbols (stock + ETF ticker search, Nasdaq Trader)

Type-ahead data for a US stock/ETF dropdown, built the same way as the NSE search above.
`NasdaqSymbolSyncScheduler` downloads Nasdaq Trader's free, official symbol directory every day
(default **06:00 America/New_York**); no API key needed:

- NASDAQ: `https://www.nasdaqtrader.com/dynamic/SymDir/nasdaqlisted.txt`
- NYSE, NYSE American, NYSE Arca, Cboe, IEX: `https://www.nasdaqtrader.com/dynamic/SymDir/otherlisted.txt`

The files are pipe-delimited; each row's `ETF` column (Y/N) sets `type`, and test issues are skipped
(about 13,000 symbols in total). They are saved in the table
`listed_symbols` and kept in memory. A download is accepted only when it
parses and ends with Nasdaq Trader's `File Creation Time` line, and both lists are replaced only after
both downloads pass, so a failed or truncated download keeps the previous lists. Missing lists are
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

## Sectors by market

`GET /api/sectors?market=US|INDIA` lists one market's sectors A to Z (`GET /api/sectors` lists both), and
`POST /api/sectors` takes an optional `market` (default `US`). A name is stored once and can be offered for both markets
(`is_us`, `is_india`). `scripts/seed-sectors.sql` adds the names already in `folio_pro`: sectors of saved FMP profiles for
the US; India watchlist names and sectors of saved Tapetide profiles for India. It can be run again at any time:

```bash
psql -h localhost -U folio_pro -d folio_pro -v ON_ERROR_STOP=1 -f scripts/seed-sectors.sql
```

## Adding Stock Symbols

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

## On-Demand Triggers

### Trigger Daily Digest
```bash
curl -X POST http://localhost:8082/api/digest/run
```

Response:
```json
{
  "message": "Daily digest executed successfully"
}
```

### Health Check
```bash
curl http://localhost:8082/api/digest/health
```

Response:
```
Stock News Scheduler Service is running
```
