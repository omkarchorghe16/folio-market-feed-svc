# folio-market-feed-svc — guide for Claude Code

Spring Boot (Java 21, Maven) service on port **8082**. It fetches market data and news from external
providers (Finnhub, FMP, Yahoo, Alpha Vantage for US; Tapetide and Upstox for India), stores it in the
shared `folio_pro` PostgreSQL database, and sends scheduled news digests (Slack, Telegram, WhatsApp).
The Folio Pro Angular app (`../folio-pro-ui`) calls its `/api/market/*`, `/api/us/*`, `/api/fmp/*`,
`/api/india/*`, `/api/digest/*`, `/api/sectors`, `/api/stocks` and `/api/research` endpoints; `../folio-portfolio-api` (port 8081) owns the watchlist tables.

## Database

Local and dev (Docker, and Kubernetes namespace `dev`) use one database: `folio_pro` on the Mac's PostgreSQL.
Never create another one in Docker or Kubernetes (no database service, StatefulSet or volume). Tests keep their
throwaway databases.

## Rules

Before any code change, use the `java-coding-standards` skill (`.claude/skills/java-coding-standards/SKILL.md`).
It loads the project rules, which live in `.github/` and apply to Claude Code as well:

- `.github/copilot-instructions.md` — repository overview and the list of rule files.
- `.github/instructions/project.instructions.md` — rules for this repository only (packages, shared
  database, providers, secrets files, final checks).
- `.github/instructions/*.instructions.md` (the rest) — shared change-hygiene, coding standards,
  naming and readability, architecture, Spring Boot and logging rules.
- `.github/skills/*/SKILL.md` — workflows for REST APIs, JPA, providers, logging, tests, and the
  repository-only `spring-boot-scheduling-notifications`.

### Where to change a rule

- Rules for this repository only: edit `project.instructions.md`, `copilot-instructions.md` or
  `spring-boot-scheduling-notifications` here.
- Shared rules and skills: every file that starts with a `Managed by dev-standards` comment, plus
  `.claude/skills/java-coding-standards`, is copied from
  https://github.com/omkarchorghe16/dev-standards (cloned at `../dev-standards`) and listed in
  `.github/dev-standards.lock`. Do not edit those copies here. Change them in `../dev-standards`, then
  run `./sync.sh --all` there and commit the result in each repository.
- `../dev-standards/sync.sh --check .` (run from this repository) reports drift.

## Commands

```bash
mvn test -Dtest='Digest*Test' # the tests of what changed; enough before a push, the pipeline runs all
mvn test                      # unit + web-layer tests; never call live providers (the Postgres Testcontainers test needs Docker, is skipped without it, and -DexcludedGroups=postgres leaves it out)
mvn spring-boot:run           # default profile "local"; reads optional ./application-secrets.yml
docker compose up --build -d  # app container only; uses the host PostgreSQL via .env
```

## Things to know

- Read `docs/INDEX.md` to find the one doc that answers a question (`docs/code-map.md` maps each controller to its
  package, tables, schedulers and prompts); do not read the whole README. For an exact endpoint contract read `docs/api-reference.md`
  (generated from the code), not the Java controllers. `bash scripts/check-docs.sh` checks the docs.
- Dev environment: a push to `main` deploys to Docker Desktop Kubernetes (`dev`). Logs:
  http://localhost:3000/d/folio-logs; start everything from `../folio-pro-ui` (its README has the command table; `docs/INDEX.md` there says which doc to read).
- Provider order: US prices and ratios from Finnhub, company details from FMP; India from Tapetide with Upstox as the
  fallback. A provider that reports a limit is paused; do not add retries around that.
- Secrets come from environment variables, the git-ignored `application-secrets.yml`, or the
  git-ignored `.env` (copy `.env.example`). Never commit real values or log them.
- Hibernate `ddl-auto: update` manages this service's tables. Table names must not collide with the
  Flyway-managed tables of `folio-portfolio-api` in the same database.
- CORS for `/api/**` is configured in `common/config/WebConfig.java` via `cors.allowed-origins`
  (`CORS_ALLOWED_ORIGINS`, default `http://localhost:4200`).
- Config changes (CORS, properties) only take effect after restarting the service.
