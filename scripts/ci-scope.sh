#!/usr/bin/env bash
# For the pipeline: writes "code=true" or "code=false" to $GITHUB_OUTPUT. False means that only documentation and rules
# for the coding assistants changed, so the build, tests, image and deploy can be skipped.
# On main it compares with the last commit whose pipeline passed, not with the last push: a failed or cancelled run
# before a documentation push is still tested and deployed. Any doubt counts as code, and so does a data file
# in docs/, such as openapi.json, which a test reads.
set -uo pipefail
cd "$(dirname "$0")/.."

answer() {
  echo "code=$1 ($2)"
  echo "code=$1" >> "${GITHUB_OUTPUT:-/dev/null}"
  exit 0
}

[ "${GITHUB_EVENT_NAME:-}" != workflow_dispatch ] || answer true 'started by hand'
if [ "${GITHUB_REF:-}" = refs/heads/main ]; then
  base="$(gh api "repos/${GITHUB_REPOSITORY:-}/actions/workflows/ci-cd.yml/runs?branch=main&status=success&per_page=1" \
    --jq '.workflow_runs[0].head_sha // empty' 2>/dev/null)"
else
  base="$(git merge-base origin/main HEAD 2>/dev/null)"
fi
[ -n "$base" ] && git merge-base --is-ancestor "$base" HEAD 2>/dev/null || answer true 'nothing to compare with'
files="$(git diff --name-only --no-renames "$base" HEAD)" || answer true 'the changes could not be read'
[ -n "$files" ] || answer true 'no changed files since the last good run'
code="$(grep -vE '^(docs/.*\.(md|png|svg|drawio)$|\.claude/|\.github/(instructions|skills)/|[^/]+\.md$|\.github/copilot-instructions\.md$)' <<< "$files" | head -1)"
[ -z "$code" ] || answer true "changed: $code"
answer false "only documentation since $base"
