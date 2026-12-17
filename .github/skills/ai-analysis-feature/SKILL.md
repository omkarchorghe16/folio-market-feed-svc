---
name: ai-analysis-feature
description: Add or change an AI analysis feature that spans a service (prompt, providers, schema, storage, endpoint) and a UI (typed model, service, component), keeping every layer in step and token use low.
---

<!-- Managed by dev-standards (stacks/ai-llm/skills/ai-analysis-feature/SKILL.md). Edit it in https://github.com/omkarchorghe16/dev-standards and run sync.sh; local edits are overwritten. -->

# AI analysis feature workflow

Read `.github/instructions/ai-llm.instructions.md` first. Copy the closest existing analysis; do not start from a blank
file.

## Steps

1. **Decide what is sent and what comes back.** List the data fields the prompt needs (nothing more) and write the
   answer as a small JSON schema. Prefer a core part plus an optional extra part over one big answer.
2. **Service**
   - Add the prompt key and a starter prompt file (`*-prompt.txt`) so the owner can edit it; the owner's text wins.
   - Add a prompt factory that fills the placeholders and appends the fixed rules; test size against each provider's
     limit.
   - Add the schema file, the content class and the parser; keep the three in step.
   - Add the entity and migration or schema change, saving one answer per feature, subject and provider.
   - Add the service (saved first, models only on request, fallback order and quota behavior from configuration) and a
     controller with validated input and OpenAPI annotations.
3. **UI**
   - Add the typed model in step with the content class, and a service method (no URLs in components).
   - Add the component: shows the saved analysis at once, a button to fetch a new one, progress, the provider and time,
     and a readable error; renders text as text; no model call on open.
   - Add the dev proxy and nginx path if the service path is new.
4. **Tests.** Factory, parser (real fixtures), service (fake provider: fallback, quota stop, saved answer reused),
   controller, and the component states (loading, saved, failed, empty).
5. **Docs.** Update the code map and the analysis docs of both repositories, the Admin prompt groups if a new prompt key
   was added, and the Postman collection. Run each repository's docs check.

## Done when

- [ ] No model is called on page open or in any test.
- [ ] Schema, content class, parser and UI type agree (field names, optional fields, limits).
- [ ] Prompt, schema and answer stay under every provider's limit; a test proves it.
- [ ] Provider calls are recorded; a failure shows a message and a retry.
- [ ] The owner's prompt text was not rewritten.

## Observability

Follow `observability.instructions.md`: decide how this would fail, and add or update the metric and dashboard panel that
shows it, or state why none is needed.
