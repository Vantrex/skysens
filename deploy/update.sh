#!/bin/sh
# Pulls the configured backend image and restarts the stack if it changed. Run as the user that owns the stack
# (deploy/systemd/skysens-update.timer does, every few minutes). The image is built by .github/workflows/backend-image.yml
# on every backend change pushed to development. Flyway migrates the database at startup.
# Only useful with a registry image; a locally built SKYSENS_IMAGE cannot be pulled. See docs/hosting.md.
set -eu

here=$(cd "$(dirname "$0")" && pwd)
docker compose -f "$here/compose.yaml" pull --quiet backend
docker compose -f "$here/compose.yaml" up -d --remove-orphans
docker image prune -f > /dev/null
