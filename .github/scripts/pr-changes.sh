#!/usr/bin/env bash
# Classify a pull request's changed files.
#
#   pr-changes.sh code  <base-sha> <head-sha>
#       Prints `code=false` when every changed file is Markdown (*.md),
#       otherwise `code=true`. CI and Lint skip their heavy jobs on code=false;
#       a job skipped by `if:` counts as passed for required status checks.
#
#   pr-changes.sh proposal <base-sha> <head-sha>
#       Exits 1 and lists the offending files unless every changed file is
#       PROMPTS/<name>.md or ROADMAP.md (the only files a phase-proposal PR
#       may touch).
set -euo pipefail

mode="${1:?mode: code | proposal}"
base="${2:?base sha}"
head="${3:?head sha}"

# Files changed on the PR branch since it forked from the base branch.
files="$(git diff --name-only "$base...$head")"

echo "Changed files:"
if [ -n "$files" ]; then printf '  %s\n' $files; else echo "  (none)"; fi

case "$mode" in
  code)
    if [ -n "$files" ] && printf '%s\n' "$files" | grep -qvE '\.md$'; then
      echo "code=true"
    else
      echo "code=false"
    fi
    ;;
  proposal)
    bad="$(printf '%s\n' "$files" | grep -vE '^(PROMPTS/[^/]+\.md|ROADMAP\.md)$' | grep -v '^$' || true)"
    if [ -n "$bad" ]; then
      echo "::error::A phase-proposal PR may only change PROMPTS/*.md and ROADMAP.md. Not allowed:"
      printf '  %s\n' $bad
      exit 1
    fi
    echo "OK: only PROMPTS/*.md and ROADMAP.md changed."
    ;;
  *)
    echo "unknown mode: $mode" >&2
    exit 2
    ;;
esac
