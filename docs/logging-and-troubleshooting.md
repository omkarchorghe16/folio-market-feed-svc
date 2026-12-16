# Logging

The application writes logs to the console (stdout). Each line has the level, an ID and the logger:

```
2026-11-29 10:15:02.114 WARN  [3f9c1a7b2d10] c.stocknews.logging.LoggingAspect - Failed FmpProfileService.getProfiles(..) after 812 ms: exceptionType=ResponseStatusException origin=FmpProfileClient.java:71
```

| Logged by | What |
|---|---|
| `common/logging/RequestLoggingFilter` | one line per request with status and duration: INFO, WARN for 4xx, ERROR with the redacted stack trace for 5xx (not `/actuator`) |
| `common/logging/LoggingAspect` | public methods of controllers, services, clients, notifiers and schedulers: start and completion at DEBUG; failures and calls over 3 s at WARN |
| `common/logging/OutboundCallLoggingInterceptor` | calls to external providers: DEBUG, WARN on an error status or network failure |

The ID in brackets is the request's `X-Request-ID` (returned in the response headers; a safe incoming value is
kept) or `job-…` for a scheduled run. Search the logs for it to see everything one request did. In
`../folio-pro-ui`, `bash scripts/folio-pro.sh logs k8s errors` follows the warnings and errors of all three apps.

Profile endpoint logs include provider, request
symbol count, and saved/returned record counts; provider failures log the symbol and exception type.
API credentials, authorization data, and full provider payloads must not be logged.

The digest workflow logs events similar to:

```
2024-09-13 09:00:00 - Starting daily digest job
2024-09-13 09:00:01 - Fetching US market news...
2024-09-13 09:00:02 - Fetched 15 US news items
2024-09-13 09:00:02 - Fetching India market news...
2024-09-13 09:00:03 - Fetched 12 India news items
2024-09-13 09:00:03 - After dedup: 10 US items, 8 India items
2024-09-13 09:00:04 - Sending US digest to Telegram
2024-09-13 09:00:04 - Telegram message sent successfully
2024-09-13 09:00:05 - Sending India digest to Telegram
2024-09-13 09:00:05 - Telegram message sent successfully
2024-09-13 09:00:06 - Daily digest job completed
```

Configure log levels in `application.yml`:

```yaml
logging:
  level:
    root: INFO
    com.stocknews: DEBUG  # Change to INFO for less verbose logs
```

# Troubleshooting

## Application won't start
- Check all required environment variables are set
- Verify Java 21 is installed: `java -version`
- Check Maven version: `mvn -version` (3.6+)

## Digests not sending
- Verify webhook URLs and API keys in environment variables
- Check logs for HTTP errors
- Confirm firewall allows outbound HTTPS connections

## No articles found
- Verify Finnhub and NewsAPI keys are valid
- Check API rate limits (free tiers have limits)
- Confirm market symbols in watchlist are correct

## Deduplication not working
- Check that `SentArticleRepository` is saving records to PostgreSQL

## WhatsApp messages not sending
- Confirm WhatsApp is enabled: `app.notifications.whatsapp.enabled=true`
- Verify Twilio credentials are correct
- Check if message template is approved (Twilio Sandbox requirement)
- Ensure both `from-number` and `to-number` are in WhatsApp format: `whatsapp:+1234567890`
