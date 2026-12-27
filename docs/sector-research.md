# Sector research

Used by the Folio Pro **Sectors** page. US and India are separate: their own sector lists and saved analyses.

| Method | Path | Does |
|---|---|---|
| GET | `/api/research/sectors?market=US\|INDIA` | Sectors A to Z, with the providers that have a saved analysis and when the newest one was written (`lastGeneratedAt`) |
| POST | `/api/research/sectors` | Add a missing sector: `{"market":"US","name":"…","description":"…"}`. **Admin only** (`Authorization: Bearer` token of an admin: 401 without a valid one, 403 for anyone else). 201; 409 if the name exists. No update or delete |
| GET | `/api/research/sectors/{id}/analyses?market=` | Saved analyses, running requests and failures. Never calls AI |
| POST | `/api/research/sectors/{id}/analyses?market=&provider=AUTO\|GEMINI\|GROQ` | 202; writes in the background. `AUTO` tries Gemini, then Groq, skipping one that is switched off; it never asks Claude. `CLAUDE` is refused (403) for anyone but an admin |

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
/api/research/sectors/{id}/industries?market=` lists or adds them (no update or delete; adding is admin only, like adding a sector), and
`…/industries/{industryId}/analyses` reads or requests an industry report like a sector's. An industry report has the
core sections and, from Gemini, competition and the stock table (three requests, no outlook). A sector analysis is asked to name its
industries as in the list. Tables: `*_research_industries`, `*_industry_analyses`.

**Sections.** Groq writes the core sections. Gemini makes four requests per analysis: core, competition (global
landscape, Five Forces, competitors, typical profitability, costs) and outlook (life cycle, demand, regulation,
opportunities, risk map, cycle position, verdict) and stocks (up to 10 large, mid and small cap stocks each, with
their weight in the sector and fundamentals). The single ETF analysis has the same table in Gemini's one request, with
weights in the ETF, and Gemini's ETF type analysis in a third request. All of it is estimated from training data. Without the core nothing is saved. If an extra request fails, a saved
analysis with extra sections is kept; otherwise the rest is saved and the gap reported. Groq asks once more, after
`GROQ_RETRY_DELAY_SECONDS` (60), when its answer does not fit the format (`json_validate_failed`), and thinks less the second time (`low` instead of `GROQ_REASONING_EFFORT`, `medium` by default; thinking counts against the answer's tokens). ETF and fund
holdings, returns and valuations are not asked for, as they need real data.

**Parallel, and shown while written.** Every analysis, of any kind, is written on its own thread, so one does not wait for
another. Gemini gets at most 4 requests at once (`gemini.parallel-calls`) and Groq 1 (`groq.parallel-calls`, because of its
free tokens a minute); more wait their turn. Gemini's answer is streamed, and `GET` returns what is complete so far in
place of the saved analysis, with model `still writing`, no `generatedAt` and the provider still in
`pending`. Nothing is saved
until the answer is whole; if it fails, the saved analysis is shown again. Groq cannot stream structured answers, so its
analysis appears when complete. The free plans have per-minute limits: many analyses started together can be rate limited,
and Gemini then uses its other models.

**Prompt.** Edit `src/main/resources/research/prompts/sector-analysis-prompt.txt`; one file serves both markets. It can use
`{{sector}}`, `{{description}}`, `{{country}}`, `{{currency}}` and `{{date}}` (also `[SECTOR]`, `[COUNTRY/REGION]` and
`[today's date]`). It is added after fixed rules in `SectorAnalysisPromptFactory` (JSON only, section sizes, no advice,
no claimed sources), which win in a conflict. The file chooses what to focus on; it cannot add sections, because the
answer must match the schemas in `research/schemas`. Gemini gets the whole file. Groq gets it only up to
`GROQ_MAX_PROMPT_CHARACTERS` (2,500), because its free plan counts the prompt in 8,000 tokens a minute; a longer file
is left out for Groq, which then answers from the fixed rules. The file is built into the jar, so rebuild and restart
after a change, or point `RESEARCH_PROMPT_LOCATION` at a `file:` path, which is read for every request. Saved analyses
change only after **Fetch new**. This repository is public.

**Accuracy.** The free tiers used here have no live web search, so figures come from the model's training data and can be
outdated or wrong. Free-tier Gemini requests may be used by Google to improve its products; only sector names and
descriptions are sent.

**Gemini models, then Groq.** Every Gemini model has its own free quota (20 requests a day for `gemini-3.6-flash`), so all of
them are asked before Groq: `GEMINI_MODEL`, then `GEMINI_FALLBACK_MODELS` in order (`gemini-3-flash-preview`,
`gemini-3.5-flash-lite`, `gemini-3.1-flash-lite`). The next one is asked when a model is busy, fails with a server error,
takes too long, is retired (404) or reaches its rate limit; the saved analysis names the model that wrote it. A model that
failed is left out for the wait the rate limit names, else `GEMINI_BUSY_MINUTES`. Gemini as a whole is paused only when the
last model reports a rate limit too. The circuit breaker is per model, so busy models do not block the others. Before
adding a model, check that it is free on https://ai.google.dev/gemini-api/docs/pricing and that it answers: on 2026-12-26
`gemini-3.8-flash` was free but did not answer within a minute. Further attempts are not counted separately in this app's
daily limit.

**Limits.** 50 requests per provider in 24 hours (`research.daily-call-limit`), 200 for Gemini (`research.gemini-daily-call-limit`; a Gemini analysis uses 3), 60 seconds between fetches of the same
analysis, one request at a time, and a pause after a provider's rate limit. Models are `GEMINI_MODEL`
(`gemini-3.6-flash`) and `GROQ_MODEL` (`openai/gpt-oss-120b`, 8,000 tokens a minute on the free plan). Running and
failed requests are kept in memory, so a restart forgets them.

## Claude (paid, administrators only)

Claude is the third provider. It costs money for every request, so:

- It is off until an administrator turns it on (`PUT /api/ai/providers/claude`, `{"enabled": true, "model": "claude-sonnet-5-5"}`; Admin > AI providers on the web). The model is Sonnet 5.5 (best quality) or Haiku 5.5 (faster, cheaper).
- Only an administrator may use it. `AiProviderAccessFilter` refuses `provider=CLAUDE` from anyone else with 403 on every call that starts an analysis, so a direct API call cannot get round the web page. `AUTO` (or no `provider`) is Gemini, then Groq, for everyone: Claude is asked only by name.
- `GET /api/ai/providers` lists the providers on offer to the caller (`providers`) and says whether Claude is one (`claude.available`).
- Gemini and Groq have the same kind of switch, on until turned off: `GET /api/ai/providers/switches` and `PUT /api/ai/providers/switches/{GEMINI|GROQ|CLAUDE}` with `{"enabled": false}` (admin only). A provider that is off is skipped by every new analysis; saved analyses are kept.
- `GET /api/ai/providers/usage` (admin only) says how much of each daily limit is used, without calling a provider. `ai_model_usage` has one row per model, written over from the first request of a new day, so it does not grow: requests sent that day, requests refused (429) and the provider's own limit. Groq sends its requests a day and what is left with every answer (`x-ratelimit-*-requests`); Gemini sends no such headers and names the limit only when it refuses a request over it, so it is unknown until then. A refusal for a daily limit is saved as `limit_reached_at` until the provider answers again or a new day starts; a 429 that names no daily limit only counts as refused. The day is Pacific time, when Gemini starts again. This app's own limit (`research.daily-call-limit`) counts analyses' calls in `ai_api_calls` over any 24 hours.
- The key is a Developer API key from the Claude Console (https://platform.claude.com/keys); a claude.ai subscription is not an API credential. Put it in the ignored `application-secrets.yml` (`claude.api-key`) or `CLAUDE_API_KEY`, never in the repository, and restart. `CLAUDE_MODEL` (default `claude-sonnet-5-5`), `CLAUDE_MAX_TOKENS` (16000) and `CLAUDE_PARALLEL_CALLS` (2) tune it.
- The client streams (so drafts show while it writes), asks for JSON that follows the analysis schema, and asks once more with the schema in the instructions if the API refuses the schema. Metrics carry `provider="CLAUDE"` like the other two.
- The `provider` columns of an existing PostgreSQL database have a check of the two older values; `AiProviderSchemaFix` widens them at start (tested in `AiProviderSchemaFixPostgresTest`).
