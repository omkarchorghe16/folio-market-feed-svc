---
name: ai-prompt-and-evaluation
description: Change a prompt, answer schema or model setting safely - measure its size, compare answers on a fixed set of inputs, and record the change.
---

<!-- Managed by dev-standards (stacks/ai-llm/skills/ai-prompt-and-evaluation/SKILL.md). Edit it in https://github.com/omkarchorghe16/dev-standards and run sync.sh; local edits are overwritten. -->

# Prompt, schema and model changes

Read `.github/instructions/ai-llm.instructions.md` first.

## Prompt text

- The owner's prompt file is theirs. Do not edit its wording. If a change is needed, propose the new text in the reply and
  let the owner save it (on this project, from the Admin page).
- Changes you may make: fixed rules in the factory, placeholders, the schema, limits.
- Count the characters of the filled prompt for each provider and compare with its limit before and after.

## Evaluation set

Keep a small fixed set (5 to 10) of subjects per feature in `src/test/resources/ai-eval/<feature>/`:

- the input data (as sent), and a short `expect.md` of properties an acceptable answer has (all schema fields present,
  sections in order, no invented numbers outside the given data, the notice present, a length range);
- real, trimmed provider answers saved as fixtures for parser tests.

To check a prompt or model change, run the set once by hand through the service, save each answer next to the old one,
and compare against `expect.md`. Report: sizes before and after, pass or fail per subject, any answer that parsed with
repair. A change that makes a previously passing subject fail is not done.

## Model and provider settings

- A model name, temperature, maximum output and timeout are configuration with a documented default. A change names the
  reason (cost, quality, limit) in the commit message.
- After changing a limit or a model, rerun the factory size tests and one live analysis per provider by hand.

## Record

Note the change in the feature's analysis doc (what changed, why, sizes) so the next person does not repeat the
experiment.
