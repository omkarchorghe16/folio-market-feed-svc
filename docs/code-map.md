# Code map

Where to look for each endpoint. Java paths are under `src/main/java/com/stocknews/`. The UI that calls these is
`../folio-pro-ui` (`docs/code-map.md` there lists the screens); the watchlist and favorites tables belong to
`../folio-portfolio-api`. Keep this file in step with the code: when a controller, scheduler or table is added, moved or
removed, change it here in the same commit (`scripts/check-docs.sh` checks the controllers).

## Controllers

| Controller | Base path | Purpose | Tables |
|---|---|---|---|
| `crypto/CryptoAnalysisController` | `/api/crypto/analysis` | AI analysis of a coin or group | crypto_analyses |
| `screener/ScreenerController` | `/api/screener` | AI stock screen: stocks that fit chosen filters | screener_results |
| `auth/SignedInFilter` | every `/api/**` call | 401 without a valid access token of folio-accounts-api (any role); `GET /api/digest/health` is open | — |
| `digest/DigestController` | `/api/digest` | daily news digest on demand (`POST /run` is admin only, `auth/AdminOnlyFilter`) | sent_articles |
| `job/JobController` | `/api/jobs` | the on and off switch of every scheduled job, its last run by the schedule and its last run by hand (admin only); every job is off until switched on (`JobSwitchService`) | job_switch |
| `etf/EtfSplitController` | `/api/etfs/{market}/splits`, `/splits/analysis` | size and sector split of ETFs without a public report: the saved estimate, or else worked out from the saved ETF analysis; POST asks the AI (`ai/AiRequestRunner`) | etf_splits, etf_fund_analyses |
| `etf/EtfAnalysisController` | `/api/etfs/{market}/analysis` | AI analysis of one ETF | etf_fund_analyses |
| `etf/EtfTypeAnalysisController` | `/api/etf-types/{market}/analysis` | AI analysis of an ETF type | etf_type_analyses |
| `ipo/IpoController` | `/api/ipo` | US (Finnhub) and India (Upstox) IPO lists and details | none |
| `ipo/IpoAnalysisController` | `/api/ipo/{market}/{id}/analysis` | AI analysis of an IPO | ipo_analyses |
| `marketdata/india/market/IndiaMarketDataController` | `/api/market/india` | merged India market data | tapetide_*, upstox_*, nse_daily_stats |
| `marketdata/india/nse/NseSymbolController` | `/api/india/nse` | India symbol search, NSE and BSE (synced by NseSymbolSyncScheduler) | listed_symbols (`marketdata/symbols`) |
| `marketdata/india/tapetide/TapetideStockController` | `/api/india/tapetide` | Tapetide profiles and status | tapetide_stock_datasets, tapetide_stock_quotes |
| `marketdata/india/upstox/UpstoxMarketDataController` | `/api/india/upstox` | Upstox quotes, candles, fundamentals | upstox_stock_* |
| `marketdata/us/UsStockProfileController` | `/api/stocks (profiles)` | US profiles from Finnhub, Yahoo, Alpha Vantage | finnhub_stock_profiles, yahoo_stock_profiles, alpha_vantage_* |
| `marketdata/us/finnhub/FinnhubMarketDataController` | `/api/us/finnhub` | Finnhub quotes | finnhub_market_data |
| `marketdata/us/fmp/FmpProfileController` | `/api/fmp` | FMP profiles | fmp_stock_profiles, fmp_api_calls |
| `marketdata/us/market/UsMarketDataController` | `/api/market/us` | merged US market data | finnhub_*, fmp_*, twelve_data_quotes, alpha_vantage_* |
| `marketdata/us/nasdaq/NasdaqSymbolController` | `/api/us/nasdaq` | US symbol search (synced by NasdaqSymbolSyncScheduler) | listed_symbols (`marketdata/symbols`) |
| `marketdata/us/sec/EtfHoldingsController` | `/api/market/us/etf-holdings` | the companies US ETFs hold, from SEC EDGAR Form N-PORT (`SecEdgarClient`, `SecFundReportParser`), with sector and market value of each (`CompanyFactsService`, `foreign-companies.csv`) | sec_etf_portfolios, finnhub_stock_profiles, finnhub_market_data, fmp_stock_profiles, listed_symbols |
| `marketdata/dates/StockDatesController` | `/api/market/{us,india}/dates` | the next 120 days of results, dividends, bonus shares, splits and board meetings of stocks: Finnhub's earnings calendar (`FinnhubEarningsClient`), NSE's two lists (`NseDatesClient`), and the next dividend by rhythm (`DividendForecast`) | stock_dates, price_histories |
| `marketdata/history/PriceHistoryController` | `/api/market/{us,india}/history` | weekly prices of two years of stocks, ETFs and the main index (`INDEX`), with the dividends used for the dates, from Yahoo (`YahooChartClient`) | price_histories |
| `marketdata/prices/SavedPriceController` | `/api/market/{us,india}/saved-prices` | the last saved price, day change and trading day of up to 500 symbols; never asks a provider | finnhub_market_data, nse_daily_stats |
| `latest/LatestAnalysisController` | `/api/analyses/latest` | the newest saved AI analyses of a page (ETFs, crypto, IPOs, sectors) in short, for its default view; never calls an AI | the tables of the saved ETF, ETF type, crypto, IPO, sector and industry analyses |
| `mutualfund/MutualFundController` | `/api/mutual-funds` | catalog copied from Groww, sync status; SIP instalments (`MutualFundInstalmentService`) from past NAVs (`mutualfund/nav`, mfapi.in); the size of each company held (`marketdata/india/market/CompanyMarketCapService`, by name) | mf_*, listed_symbols, nse_daily_stats |
| `mutualfund/MutualFundAnalysisController` | `/api/mutual-funds/analysis` | AI analysis of a category or fund | mf_analyses |
| `prompt/PromptController` | `/api/prompts` | list, save and delete the editable AI prompts (Admin page; every call is admin only, `auth/AdminOnlyFilter`) | ai_prompts |
| `ai/AiProvidersController` | `/api/ai/providers` (any signed-in caller: which providers are on offer to me), `/api/ai/providers/switches` (admin only: each provider on or off) and `/api/ai/providers/claude` (admin only: switch and model; `ai/AiProviderAccessFilter` refuses Claude for non-admins on the analysis calls) | AI providers | ai_setting |
| `ai/AiUsageController` | `/api/ai/providers/usage` (admin only via `auth/AdminOnlyFilter`): requests per model today and the daily limits, from `ai/AiUsageService`; every AI request is counted by `ai/AiUsageInterceptor` on `aiRestClient` | AI providers | ai_model_usage, ai_api_calls |
| `holdingsfile/HoldingsFileController` | `/api/ai/holdings-files/{us,india}`, `/types` (switches; PUT admin only) | reads the holdings out of a broker's file with AI and saves nothing: `HoldingsFileType` (kind, by content), `HoldingsFileReader` (PDFBox, POI, `DelimitedText`), `PersonalDetails` (taken out of the text), `HoldingsFilePromptFactory`, `HoldingsFileParser` (finds each holding in `listed_symbols`) | ai_setting (switches), ai_api_calls (count), listed_symbols |
| `ai/RawAnswersController` | `/api/ai/raw` (admin only via `auth/AdminOnlyFilter`): the provider's own text behind a saved analysis, kept by `ai/RawAnswers` | AI providers | ai_raw_answers |
| `research/ResearchSectorController` | `/api/research/sectors` (POST and `DELETE /{id}` are admin only: `auth/AdminOnlyFilter`, `auth/AccessTokenVerifier`; a removed built-in sector is kept in `removed_research_sectors` so the seeder skips it) | research sectors | us_/india_research_sectors, removed_research_sectors |
| `research/ResearchIndustryController` | `/api/research/sectors/{sectorId}/industries` | research industries | us_/india_research_industries |
| `research/SectorAnalysisController` | `/api/research/sectors/{sectorId}/analyses` | AI analysis of a sector | us_/india_sector_analyses |
| `research/IndustryAnalysisController` | `/api/research/sectors/{sectorId}/industries/{industryId}/analyses` | AI analysis of an industry | us_/india_industry_analyses |
| `sector/SectorController` | `/api/sectors` | sector records (lists cached in Caffeine, `sectors`, 10 minutes, dropped by every write) | sectors |
| `sector/StockController` | `/api/stocks` | stock records (lists of all stocks and of one sector cached, `stockSymbols`, 10 minutes, dropped by every write) | stocks |
| `sector/StockSymbolController` | `/api/stock-symbols` | stock symbols | stocks |
| `stock/StockAnalysisController` | `/api/stocks/{market}/analysis` | AI analysis of one stock (watchlist AI button, stock page) | stock_ai_analyses |

Each package also holds its services, entities, repositories and DTOs. Errors go through
`common/exception/GlobalExceptionHandler`; request logging, CORS and the `X-Request-ID` filter are in `common/`.

## Other entry points

| What | Where |
|---|---|
| Daily digest schedule | `digest/DigestScheduler` |
| Mutual fund sync (two schedules) | `mutualfund/MutualFundSyncScheduler` |
| NSE and Nasdaq symbol lists | `marketdata/india/nse/NseSymbolSyncScheduler`, `marketdata/us/nasdaq/NasdaqSymbolSyncScheduler` |
| Gemini, Groq and Claude clients, call log (`ai_api_calls`), Claude switch and model (`ai_setting`) | `ai/` (`gemini/`, `groq/`, `claude/`) |
| Prompt factories (fill a prompt's placeholders) | `*AnalysisPromptFactory` in `stock/`, `etf/`, `crypto/`, `ipo/`, `mutualfund/`, `ai/` (sector), `ScreenerPromptFactory` in `screener/` |
| Editable prompt keys and files | `prompt/PromptKey`; files in `src/main/resources/research/prompts/`, schemas in `research/schemas/` |
| Provider settings and keys | `application.yml`; secrets in `application-secrets.yml` (git-ignored) |

## Common tasks

| Task | Start here |
|---|---|
| New endpoint | the feature's controller, service and DTOs; then `docs/endpoints.md` or `docs/ai-analyses.md`, the Postman collection and this file |
| New AI analysis | copy `etf/` (controller, service, prompt factory), add a `PromptKey`, a prompt file and a schema; the UI shows it on the Admin page |
| New provider | `marketdata/<market>/<provider>/` client, entity and service; see `.github/skills/spring-boot-provider-integration` |
