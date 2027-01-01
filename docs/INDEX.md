# Documentation index

Open the one file that answers your question; do not read the whole README.

| Question | File |
|---|---|
| Which class serves an endpoint, which tables does it use, where is a scheduler or prompt? | `docs/code-map.md` |
| What are the exact paths, parameters, bodies and status codes? (generated, one table per tag) | `docs/api-reference.md` (from `docs/openapi.json`) |
| What are the market data, symbol search and digest endpoints? | `docs/endpoints.md` |
| How do the AI analyses (IPO, crypto, stock, ETF, mutual funds) and the editable prompts work? | `docs/ai-analyses.md` |
| How do sectors and industries get researched? | `docs/sector-research.md` |
| Which settings, API keys and schedules exist? | `docs/configuration.md` |
| How do I run it locally, in Docker or Kubernetes, set up the database, run the tests? | `docs/setup-and-run.md` |
| I am new: what does it talk to, how do prices, AI analyses and the digest flow, why is it built so? | `docs/architecture.md` (Mermaid diagrams) |
| What are the features and the package layout? | `docs/features.md` |
| Where are the logs, and why is there no data? | `docs/logging-and-troubleshooting.md` |
| What rules must code follow? | `.github/instructions/*.instructions.md` and `.github/skills/*/SKILL.md` |

## Keeping them current

| Change | Update |
|---|---|
| Controller, endpoint, DTO | `docs/openapi.json` and `docs/api-reference.md` (regenerate), `docs/code-map.md`, `docs/endpoints.md` or `docs/ai-analyses.md`, the Postman collection, and `../folio-pro-ui` (its `proxy.conf.json` and `docs/code-map.md`) if the contract changed |
| New or changed AI prompt | `docs/ai-analyses.md`, `prompt/PromptKey`, and the UI's Admin page groups (`admin-prompts.component.ts`) |
| Table or entity | `docs/code-map.md` |
| Setting, key or schedule | `docs/configuration.md`, `application-secrets.example.yml` |
| Provider, main flow, technology or design decision | `docs/architecture.md`; a feature or package also `docs/features.md` |
| Run, Docker, Kubernetes or CI step | `docs/setup-and-run.md` |

Every endpoint, parameter and request field needs a description in Swagger: `@Operation(description = ...)` for the endpoint, and an annotation or
`src/main/resources/openapi/descriptions.properties` (read by `common/config/OpenApiDescriptions`) for the others. `OpenApiSnapshotTest` names what is
missing.

After changing an endpoint run `mvn test -Dtest=OpenApiSnapshotTest -Dopenapi.update=true` and
`python3 scripts/openapi-to-md.py`, and commit `docs/openapi.json` and `docs/api-reference.md`; the unit test and the docs
check fail when they are stale.

`bash scripts/check-docs.sh` (also run by the pipeline) fails when a controller is missing from `docs/code-map.md`, when a
docs link is broken, and, on a pull request, when a controller changed without `docs/code-map.md`.
