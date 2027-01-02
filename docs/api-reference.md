# API reference

Generated from `docs/openapi.json` by `scripts/openapi-to-md.py`. Do not edit by hand.

**Stock News Scheduler API** (1.0.0). 96 endpoints. `*` marks a required parameter.

## AI prompts

| Method | Path | Summary | Parameters | Body | Responses |
|---|---|---|---|---|---|
| GET | `/api/prompts` | List the editable prompts |  |  | 200 |
| GET | `/api/prompts/{key}` | Get the prompt in use | key* (path) |  | 200 |
| PUT | `/api/prompts/{key}` | Create or replace the saved prompt | key* (path) | SaveRequest | 200 |
| DELETE | `/api/prompts/{key}` | Delete the saved prompt and go back to the built-in text | key* (path) |  | 200 |

## AI providers

| Method | Path | Summary | Parameters | Body | Responses |
|---|---|---|---|---|---|
| GET | `/api/ai/providers` | Which AI providers the caller may use |  |  | 200 |
| GET | `/api/ai/providers/claude` | Claude's switch, key state and model choice |  |  | 200 |
| PUT | `/api/ai/providers/claude` | Switch Claude on or off and choose its model |  | ClaudeUpdate | 200 |
| GET | `/api/ai/providers/switches` | Every provider's on and off switch |  |  | 200 |
| PUT | `/api/ai/providers/switches/{provider}` | Switch one provider on or off | provider* (path) | SwitchUpdate | 200 |
| GET | `/api/ai/providers/usage` | Requests sent to each AI provider and its daily limit |  |  | 200 |
| GET | `/api/ai/raw` | What the provider returned for one saved analysis | kind* (query), provider* (query), generatedAt* (query) |  | 200 |

## Crypto

| Method | Path | Summary | Parameters | Body | Responses |
|---|---|---|---|---|---|
| GET | `/api/crypto/analysis` | Get a coin's or group's saved analyses | kind* (query), name* (query), symbol (query) |  | 200 |
| POST | `/api/crypto/analysis` | Ask an AI provider for a new crypto analysis | provider (query) | CryptoAnalysisRequest | 200 |

## Digest

| Method | Path | Summary | Parameters | Body | Responses |
|---|---|---|---|---|---|
| GET | `/api/digest/health` | Check the digest service |  |  | 200 |
| POST | `/api/digest/run` | Run the daily digest |  |  | 200 |

## ETF types

| Method | Path | Summary | Parameters | Body | Responses |
|---|---|---|---|---|---|
| GET | `/api/etf-types/{market}/analysis` | Get an ETF type's saved analyses | market* (path), name* (query) |  | 200 |
| POST | `/api/etf-types/{market}/analysis` | Ask an AI provider for a new ETF type analysis | market* (path), provider (query) | EtfTypeAnalysisRequest | 200 |

## ETFs

| Method | Path | Summary | Parameters | Body | Responses |
|---|---|---|---|---|---|
| GET | `/api/etfs/{market}/analysis` | Get an ETF's saved analyses | market* (path), symbol* (query) |  | 200 |
| POST | `/api/etfs/{market}/analysis` | Ask an AI provider for a new ETF analysis | market* (path), provider (query) | EtfAnalysisRequest | 200 |
| GET | `/api/etfs/{market}/splits` | Get the saved size and sector split of ETFs | market* (path), symbols* (query) |  | 200 |
| POST | `/api/etfs/{market}/splits/analysis` | Ask an AI provider for the size and sector split of ETFs | market* (path), provider (query) | EtfSplitRequest | 200 |

## FMP Profiles

| Method | Path | Summary | Parameters | Body | Responses |
|---|---|---|---|---|---|
| GET | `/api/fmp/profiles` | Get FMP stock profiles | symbols* (query) |  | 200, 400, 404, 502, 503 |
| POST | `/api/fmp/profiles` | Get FMP stock profiles (symbols in a JSON body) |  | StockSymbolsRequest | 200, 400, 404, 502, 503 |

## Holdings files

| Method | Path | Summary | Parameters | Body | Responses |
|---|---|---|---|---|---|
| GET | `/api/ai/holdings-files/types` | The file types an import accepts |  |  | 200 |
| PUT | `/api/ai/holdings-files/types/{type}` | Accept a file type or not | type* (path) | SwitchUpdate | 200 |
| POST | `/api/ai/holdings-files/{market}` | Read the holdings in a broker's file | market* (path), ownName (query), provider (query) | object | 200 |

## IPOs

| Method | Path | Summary | Parameters | Body | Responses |
|---|---|---|---|---|---|
| GET | `/api/ipo/india` | India IPOs of one status from Upstox | status (query), issueType (query) |  | 200 |
| GET | `/api/ipo/india/{id}` | One India IPO with its timeline, lot size, documents and registrar | id* (path) |  | 200 |
| GET | `/api/ipo/us` | US IPO calendar from Finnhub | from (query), to (query) |  | 200 |
| GET | `/api/ipo/us/{symbol}` | Company profile and latest quote of a US IPO's symbol (Finnhub) | symbol* (path) |  | 200, 204 |
| GET | `/api/ipo/{market}/{id}/analysis` | Get an IPO's saved analyses | market* (path), id* (path) |  | 200 |
| POST | `/api/ipo/{market}/{id}/analysis` | Ask an AI provider for a new IPO analysis | market* (path), id* (path), provider (query) |  | 200 |

## India NSE Symbols

| Method | Path | Summary | Parameters | Body | Responses |
|---|---|---|---|---|---|
| GET | `/api/india/nse/symbols` | List or search India stock and ETF symbols | query (query), type (query), limit (query) |  | 200, 400, 503 |
| POST | `/api/india/nse/sync` | Download the India symbol lists now (the scheduler does this weekly) |  |  | 200, 502 |

## India Stocks (Tapetide)

| Method | Path | Summary | Parameters | Body | Responses |
|---|---|---|---|---|---|
| GET | `/api/india/tapetide/financials/{symbol}` | Quarterly P&L and annual P&L, balance sheet, cash flow, ratios | symbol* (path), section (query), periods (query) |  | 200 |
| GET | `/api/india/tapetide/forecasts/{symbol}` | Analyst estimates vs actuals: EPS, revenue, EBITDA, net income, ROA, ROE and price target | symbol* (path) |  | 200 |
| GET | `/api/india/tapetide/history/{symbol}` | Daily or weekly OHLCV with delivery % (days up to 2000; interval daily or weekly) | symbol* (path), days (query), interval (query) |  | 200 |
| GET | `/api/india/tapetide/profile/{symbol}` | Company overview with fundamentals, growth, pros/cons | symbol* (path), include (query) |  | 200 |
| GET | `/api/india/tapetide/quote/{symbol}` | Tapetide quote: price, P/E (TTM), P/B, 52-week high/low | symbol* (path) |  | 200, 204 |
| GET | `/api/india/tapetide/quotes` | Tapetide quotes for many symbols (1 call per 20 symbols to refresh); bad symbols are skipped | symbols (query) |  | 200 |
| GET | `/api/india/tapetide/search` | Find an NSE/BSE symbol by company name, symbol, BSE code or ISIN (1 Tapetide call; not saved) | query (query), limit (query) |  | 200 |
| GET | `/api/india/tapetide/shareholding/{symbol}` | Promoter, FII, DII and public holdings by period (type: quarterly or annual) | symbol* (path), type (query) |  | 200 |
| GET | `/api/india/tapetide/status` | Whether Tapetide calls are being made |  |  | 200 |

## India Stocks (Upstox)

| Method | Path | Summary | Parameters | Body | Responses |
|---|---|---|---|---|---|
| GET | `/api/india/upstox/candles/{symbol}` | Upstox historical candles, saved to PostgreSQL | symbol* (path), exchange (query), unit (query), interval (query), from (query), to (query) |  | 200 |
| GET | `/api/india/upstox/fundamentals/{symbol}` | Upstox company profile and key ratios, saved to PostgreSQL | symbol* (path) |  | 200, 204 |
| GET | `/api/india/upstox/quotes` | Upstox live quotes, saved to PostgreSQL; unknown symbols are logged and skipped | symbols (query), exchange (query) |  | 200 |

## Latest analyses

| Method | Path | Summary | Parameters | Body | Responses |
|---|---|---|---|---|---|
| GET | `/api/analyses/latest` | The newest saved analyses of a page | area* (query), market (query), limit (query) |  | 200 |

## Market data

| Method | Path | Summary | Parameters | Body | Responses |
|---|---|---|---|---|---|
| POST | `/api/market/india` | Combined India (NSE) market data |  | IndiaMarketRequest | 200 |
| POST | `/api/market/us` | Combined US market data |  | UsMarketRequest | 200 |
| POST | `/api/market/us/etf-holdings` | The companies US ETFs hold |  | EtfHoldingsRequest | 200 |
| POST | `/api/market/{market}/dates` | Coming results, dividends and other dates of stocks | market* (path) | SymbolsRequest | 200 |
| POST | `/api/market/{market}/history` | Weekly prices of two years | market* (path) | SymbolsRequest | 200 |
| POST | `/api/market/{market}/saved-prices` | Last saved prices of many symbols | market* (path) | SymbolsRequest | 200 |

## Mutual funds

| Method | Path | Summary | Parameters | Body | Responses |
|---|---|---|---|---|---|
| GET | `/api/mutual-funds/amcs` | Fund houses, the largest first | limit (query) |  | 200 |
| GET | `/api/mutual-funds/analysis` | Get a category's or fund's saved analyses | kind* (query), key* (query) |  | 200 |
| POST | `/api/mutual-funds/analysis` | Ask an AI provider for a new analysis | kind* (query), key* (query), provider (query) |  | 200 |
| GET | `/api/mutual-funds/funds` | Funds, filtered, sorted and in pages | category (query), q (query), amc (query), codes (query), sort (query), ascending (query), page (query), size (query) |  | 200 |
| GET | `/api/mutual-funds/funds/{schemeCode}` | A fund's details | schemeCode* (path) |  | 200 |
| GET | `/api/mutual-funds/funds/{schemeCode}/instalments` | What a SIP bought: the NAV and units of every monthly instalment | schemeCode* (path), planType (query), amount* (query), startDate* (query), endDate (query) |  | 200 |
| GET | `/api/mutual-funds/groups` | Fund groups and their categories, with fund counts |  |  | 200 |
| GET | `/api/mutual-funds/sync` | Whether the sync is running or paused, and how the latest run went |  |  | 200 |
| POST | `/api/mutual-funds/sync` | Start a sync from Groww | details (query), force (query) |  | 200 |
| GET | `/api/mutual-funds/top-funds` | The largest funds by assets | limit (query) |  | 200 |

## Scheduled jobs

| Method | Path | Summary | Parameters | Body | Responses |
|---|---|---|---|---|---|
| GET | `/api/jobs` | Every scheduled job, its switch and its last scheduled run |  |  | 200 |
| PUT | `/api/jobs/{job}` | Switch one scheduled job on or off | job* (path) | JobUpdate | 200 |

## Screener

| Method | Path | Summary | Parameters | Body | Responses |
|---|---|---|---|---|---|
| POST | `/api/screener` | Ask an AI provider for stocks that fit the filters | provider (query) | ScreenerRequest | 200 |
| POST | `/api/screener/saved` | Get the saved screens of these filters |  | ScreenerRequest | 200 |

## Sector research

| Method | Path | Summary | Parameters | Body | Responses |
|---|---|---|---|---|---|
| GET | `/api/research/sectors` | List the research sectors of one market, A to Z | market* (query) |  | 200 |
| POST | `/api/research/sectors` | Add a missing sector to one market |  | ResearchSectorRequest | 200 |
| DELETE | `/api/research/sectors/{sectorId}` | Remove a sector of one market | sectorId* (path), market* (query) |  | 200 |
| GET | `/api/research/sectors/{sectorId}/analyses` | Get a sector's saved analyses | sectorId* (path), market* (query) |  | 200 |
| POST | `/api/research/sectors/{sectorId}/analyses` | Ask an AI provider for a new analysis | sectorId* (path), market* (query), provider (query) |  | 200 |
| GET | `/api/research/sectors/{sectorId}/industries` | List the industries of a sector, A to Z | sectorId* (path), market* (query) |  | 200 |
| POST | `/api/research/sectors/{sectorId}/industries` | Add a missing industry to a sector | sectorId* (path) | ResearchIndustryRequest | 200 |
| GET | `/api/research/sectors/{sectorId}/industries/{industryId}/analyses` | Get an industry's saved analyses | sectorId* (path), industryId* (path), market* (query) |  | 200 |
| POST | `/api/research/sectors/{sectorId}/industries/{industryId}/analyses` | Ask an AI provider for a new industry analysis | sectorId* (path), industryId* (path), market* (query), provider (query) |  | 200 |

## Sectors

| Method | Path | Summary | Parameters | Body | Responses |
|---|---|---|---|---|---|
| GET | `/api/sectors` | List the sectors of one market, A to Z | market* (query) |  | 200 |
| POST | `/api/sectors` | Create a sector |  | SectorRequest | 200 |
| GET | `/api/sectors/{id}` | Get a sector by ID | id* (path) |  | 200 |
| PUT | `/api/sectors/{id}` | Update a sector | id* (path) | SectorRequest | 200 |
| DELETE | `/api/sectors/{id}` | Delete a sector | id* (path) |  | 200 |

## Stock Profiles

| Method | Path | Summary | Parameters | Body | Responses |
|---|---|---|---|---|---|
| POST | `/api/stocks/alphavantage/overview` | Fetch Alpha Vantage company overviews |  | StockSymbolsRequest | 200, 400, 429, 502, 503 |
| POST | `/api/stocks/finnhub/profiles` | Fetch Finnhub company profiles |  | StockSymbolsRequest | 200, 400, 502, 503 |
| POST | `/api/stocks/yahoo/profiles` | Fetch Yahoo Finance company profiles |  | StockSymbolsRequest | 200 |

## Stock Symbols

| Method | Path | Summary | Parameters | Body | Responses |
|---|---|---|---|---|---|
| POST | `/api/stock-symbols` | Add multiple stock symbols to a sector |  | BulkStockRequest | 201, 400, 404 |

## Stocks

| Method | Path | Summary | Parameters | Body | Responses |
|---|---|---|---|---|---|
| GET | `/api/stocks` | List stocks, optionally filtered by sector or ticker | sectorId (query), ticker (query) |  | 200 |
| POST | `/api/stocks` | Create a stock |  | StockRequest | 200 |
| POST | `/api/stocks/bulk` | Create stocks in bulk |  | BulkStockRequest | 200 |
| GET | `/api/stocks/{id}` | Get a stock by ID | id* (path) |  | 200 |
| PUT | `/api/stocks/{id}` | Update a stock | id* (path) | StockRequest | 200 |
| DELETE | `/api/stocks/{id}` | Delete a stock | id* (path) |  | 200 |
| GET | `/api/stocks/{market}/analysis` | Get a stock's saved analyses | market* (path), symbol* (query) |  | 200 |
| POST | `/api/stocks/{market}/analysis` | Ask an AI provider for a new stock analysis | market* (path), provider (query) | StockAnalysisRequest | 200 |

## US Stocks (Finnhub)

| Method | Path | Summary | Parameters | Body | Responses |
|---|---|---|---|---|---|
| GET | `/api/us/finnhub/market-data/{symbol}` | Finnhub price of one US symbol, optionally with company details and ratios | symbol* (path), details (query) |  | 200, 204 |

## US Symbols (Nasdaq Trader)

| Method | Path | Summary | Parameters | Body | Responses |
|---|---|---|---|---|---|
| GET | `/api/us/nasdaq/symbols` | List or search US stock and ETF symbols | query (query), type (query), limit (query) |  | 200, 400, 503 |
| POST | `/api/us/nasdaq/sync` | Download the Nasdaq Trader US symbol lists now (the scheduler does this daily) |  |  | 200, 502 |
