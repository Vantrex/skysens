#!/usr/bin/env bash
# Prints the next release version (same rules as release.yml): the latest v<major>.<minor>.<patch> tag with
# its patch number bumped, or mod_version from gradle.properties when that is higher.
# Needs: git history with tags (fetch-depth: 0).
set -euo pipefail

BASE=$(grep '^mod_version=' gradle.properties | cut -d= -f2 | tr -d '[:space:]')
LATEST=$(git tag -l 'v[0-9]*.[0-9]*.[0-9]*' --sort=-v:refname | grep -E '^v[0-9]+\.[0-9]+\.[0-9]+$' | head -n1 | sed 's/^v//' || true)
if [ -z "$LATEST" ] || [ "$(printf '%s\n%s\n' "$LATEST" "$BASE" | sort -V | tail -n1)" != "$LATEST" ]; then
  echo "$BASE"
else
  IFS=. read -r MAJOR MINOR PATCH <<< "$LATEST"
  echo "$MAJOR.$MINOR.$((PATCH + 1))"
fi
