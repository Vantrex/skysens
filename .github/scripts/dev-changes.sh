#!/usr/bin/env bash
# Writes the recent changes of development as a JSON array to stdout, newest first. Used for the `changes` list in
# the dev build's version.json, which the in-game dev auto-updater shows as "What's new since your build".
#
# Walks the first-parent history of the given commit (default HEAD):
# - "Merge pull request #N from <owner>/<branch>": the PR title (first non-blank line of the body, as in
#   changelog.sh) with the kind from the branch prefix (feature/ -> feature, fix/ and bugfix/ -> fix, else other)
# - direct commits: their subject, kind other
# - promotion merges (development, beta, master) and "Merge branch ..." / "Merge remote-tracking branch ..."
#   commits are not shown, but still listed without a title, so a dev build made from such a commit finds itself
#
# Entry: {"commit": "<full sha>", "kind": "feature|fix|other", "title": "..."}; hidden entries have no "title".
# The client only uses the commit ids to find the entries newer than the installed build; they are never shown.
#
# Usage: dev-changes.sh [commit] [max shown entries, default 50]
# Needs: git history (fetch-depth: 0), jq.
set -euo pipefail

REF="${1:-HEAD}"
MAX="${2:-50}"
# hidden entries don't count towards MAX, this bounds the walk if there are many of them
MAX_COMMITS=$((MAX * 4))
TAB=$'\t'

# one line per commit: <sha> TAB <kind> TAB <title or empty>
list_changes() {
  local shown=0 hash subject kind title branch
  while IFS= read -r -d '' hash; do
    subject=$(git log -1 --format=%s "$hash" | tr -d '\r')
    kind="other"
    title="$subject"
    if [[ "$subject" =~ ^Merge\ pull\ request\ \#[0-9]+\ from\ [^/]+/(.+)$ ]]; then
      branch="${BASH_REMATCH[1]}"
      title=$(git log -1 --format=%b "$hash" | tr -d '\r' | sed '/^[[:space:]]*$/d' | head -n1)
      [ -n "$title" ] || title="$branch"
      case "$branch" in
        development | beta | master) title="" ;;
        feature/*) kind="feature" ;;
        fix/* | bugfix/*) kind="fix" ;;
      esac
    elif [[ "$subject" =~ ^Merge\ (branch|remote-tracking\ branch)\  ]]; then
      title=""
    fi
    printf '%s\n' "$hash$TAB$kind$TAB${title//$TAB/ }"
    if [ -n "$title" ]; then
      shown=$((shown + 1))
      [ "$shown" -lt "$MAX" ] || break
    fi
  done < <(git log --first-parent -n "$MAX_COMMITS" --format='%H%x00' "$REF" | tr -d '\n')
}

list_changes | jq -Rnc '[inputs | split("\t")
  | {commit: .[0], kind: .[1]} + (if (.[2] // "") == "" then {} else {title: .[2]} end)]'
