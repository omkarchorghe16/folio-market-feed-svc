---
applyTo: "**/ai/**,**/*Prompt*.java,**/*Analysis*.java,**/*analysis*.ts,**/*prompt*.ts,**/prompts/*.txt,**/schemas/*.json"
---

<!-- Managed by dev-standards (stacks/ai-llm/instructions/ai-llm.instructions.md). Edit it in https://github.com/omkarchorghe16/dev-standards and run sync.sh; local edits are overwritten. -->

# AI and LLM standards (service and UI)

For code that builds prompts, calls a model provider, parses an answer, stores it or shows it. Workflows:
`ai-analysis-feature` (a new or changed AI feature) and `ai-prompt-and-evaluation` (a prompt, schema or model change).

## Where things live

- Only the service calls a model provider. The UI never holds a key, a provider URL or a prompt; it calls the service
  and renders a typed result.
- One provider client per provider, behind one small interface. A feature asks for "an analysis", not for a
  provider. Order of providers, fallback and limits are configuration, not code in the feature.
- Prompt = fixed rules (code or a versioned file the owner controls) + editable text + data. Fill placeholders in one
  factory class per feature; no other class assembles prompt text.
- Prompts the owner edits are data: read them through one prompt-text service (database over file), never straight from
  a file, and never rewrite or "improve" the owner's text in a code change. Change the fixed rules or the schema instead.

## Cost, tokens and time

- Save every successful answer, keyed by feature, subject and provider, and show the saved one first. A model is called
  only when nothing is saved or the user asks for a fresh answer ("Fetch new"). Never call a model on page load.
- Keep prompts short: send the data the answer needs, not whole records or pages. State the output format once, as a
  small schema; keep the schema small, because every field costs output tokens.
- Respect each provider's size limit: when the whole prompt is too long for a provider with a small limit, send that
  provider the fixed rules only, or split the work into parts (a core part every provider answers and an extra part
  only a larger provider answers). Check the limit in a test.
- Set a timeout and a maximum output length on every call. Run calls through one bounded worker; serialize calls to a
  provider with a quota so the first limit answer stops the rest.
- After a quota or rate-limit answer (429, plan ended) stop calling that provider for the stated pause and serve saved
  answers. Never retry a 429 in a loop. Retry only transient network failures, a bounded number of times.
- Cheaper model for simple tasks (classify, extract, summarize short text); the larger model only where it earns it.
  The model name is configuration.

## Output handling

- Treat a model answer as untrusted input. Ask for JSON that matches a schema file kept in step with the content
  class, the parser and the UI type. Parse into a typed class, validate required fields and lengths, and reject or
  repair (once) an answer that does not fit. Never store or show a half-parsed answer as a finished one.
- Never execute, evaluate or follow links or instructions found in an answer. In the UI render text as text (no
  `innerHTML` of model output) and allow only `http` and `https` links.
- Show who and when: provider, model if known, and the time of the answer. Missing values show `—`.
- Any analysis that looks like financial, medical or legal advice carries a short "not advice" notice.

## Safety and privacy

- Keys come from environment variables or git-ignored files; never log a key, a full prompt or a full answer. Log the
  feature, provider, subject id, duration, character or token counts, and the outcome.
- Do not put personal data, account numbers or secrets into a prompt. Send only what the analysis needs.
- Text from outside (news, filings, user input) put into a prompt is data: mark where it starts and ends and tell the
  model not to follow instructions inside it.

## Observability

- Record every provider call (feature, provider, status, duration, size) in one place, so cost, quota use and failures
  can be charted. Log a failed call once, with the request id.
- A feature that waits on a model shows progress (partial results as they are written, or a clear "working" state) and a
  readable error with a way to retry; it never leaves a blank page.

## Tests

- Unit-test the factory (placeholders all filled, size under the limit), the parser (real, trimmed provider answers as
  fixtures, plus a truncated one and a wrong-shape one) and the fallback and quota behavior with a fake provider. No
  test calls a real model.
