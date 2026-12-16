# Documentation index

Open the one file that answers your question; do not read the whole README.

| Question | File |
|---|---|
| Which class serves an endpoint, which tables does it use, where is a scheduler or prompt? | `docs/code-map.md` |
| What are the market data, symbol search and digest endpoints? | `docs/endpoints.md` |
| How do the AI analyses (IPO, crypto, stock, ETF, mutual funds) and the editable prompts work? | `docs/ai-analyses.md` |
| How do sectors and industries get researched? | `docs/sector-research.md` |
| Which settings, API keys and schedules exist? | `docs/configuration.md` |
| How do I run it locally, in Docker or Kubernetes, set up the database, run the tests? | `docs/setup-and-run.md` |
| What are the features, package layout and architecture? | `docs/architecture.md` |
| Where are the logs, and why is there no data? | `docs/logging-and-troubleshooting.md` |
| What rules must code follow? | `.github/instructions/*.instructions.md` and `.github/skills/*/SKILL.md` |

## Keeping them current

| Change | Update |
|---|---|
| Controller, endpoint, DTO | `docs/code-map.md`, `docs/endpoints.md` or `docs/ai-analyses.md`, the Postman collection, and `../folio-pro-ui` (its `proxy.conf.json` and `docs/code-map.md`) if the contract changed |
| New or changed AI prompt | `docs/ai-analyses.md`, `prompt/PromptKey`, and the UI's Admin page groups (`admin-prompts.component.ts`) |
| Table or entity | `docs/code-map.md` |
| Setting, key or schedule | `docs/configuration.md`, `application-secrets.example.yml` |
| Run, Docker, Kubernetes or CI step | `docs/setup-and-run.md` |

`bash scripts/check-docs.sh` (also run by the pipeline) fails when a controller is missing from `docs/code-map.md`, when a
docs link is broken, and, on a pull request, when a controller changed without `docs/code-map.md`.
