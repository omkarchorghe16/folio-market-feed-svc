# Stock News Scheduler Service

A complete Java Spring Boot application that fetches daily stock market news for a configurable watchlist (US and India markets) and sends formatted digests to Slack, Telegram, and WhatsApp on a schedule.

## Documentation

Each topic has its own file; `docs/INDEX.md` says which one answers which question.

| Topic | File |
|---|---|
| Which file answers what | [docs/INDEX.md](docs/INDEX.md) |
| Exact endpoints (generated from the code) | [docs/api-reference.md](docs/api-reference.md) |
| Controller → package → service → tables, schedulers and prompts | [docs/code-map.md](docs/code-map.md) |
| Architecture and main flows | [docs/architecture.md](docs/architecture.md) |
| Features and package layout | [docs/features.md](docs/features.md) |
| Sector and industry research | [docs/sector-research.md](docs/sector-research.md) |
| Run locally, Docker, Kubernetes, API keys, database, tests | [docs/setup-and-run.md](docs/setup-and-run.md) |
| REST endpoints of the market data and digest APIs | [docs/endpoints.md](docs/endpoints.md) |
| AI analyses (IPO, crypto, stock, ETF, mutual funds) and editable prompts | [docs/ai-analyses.md](docs/ai-analyses.md) |
| Configuration properties and schedules | [docs/configuration.md](docs/configuration.md) |
| Logging and troubleshooting | [docs/logging-and-troubleshooting.md](docs/logging-and-troubleshooting.md) |

## Tech Stack

- **Java 21**
- **Spring Boot 3.5.16**
- **Maven**
- **Spring Data JPA + PostgreSQL** (H2 for tests, and a PostgreSQL container through Testcontainers for one schema test)
- **Spring RestClient (6.1+)**
- **Lombok**
- **SLF4J Logging**

## Contributing

To extend the application:

1. **Add a new news source**: Implement `NewsSourceClient` interface
2. **Add a new notifier**: Implement `Notifier` interface
3. **Change schedule**: Modify cron expression in config
4. **Document changes**: Update the README and directly affected docs, and review all
   `.github/skills/*/SKILL.md` files; update every skill affected by the implementation or shared
   project conventions.

## License

MIT

## Support

For issues and feature requests, open an issue on GitHub.
