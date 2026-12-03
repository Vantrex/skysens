#!/bin/sh
# Dumps the production database to a file and deletes dumps older than SKYSENS_BACKUP_KEEP_DAYS (default 14).
# Run as the user that owns the stack (deploy/systemd/skysens-backup.timer does, nightly). See docs/hosting.md.
# Restore: docker compose exec -T db pg_restore -U skysens -d skysens --clean --if-exists < <file>
set -eu

here=$(cd "$(dirname "$0")" && pwd)
dir=${SKYSENS_BACKUP_DIR:-$HOME/backups}
keep=${SKYSENS_BACKUP_KEEP_DAYS:-14}

umask 077
mkdir -p "$dir"
file="$dir/skysens-$(date +%Y%m%d-%H%M%S).dump"

docker compose -f "$here/compose.yaml" exec -T db pg_dump -U skysens -Fc skysens > "$file.tmp"
# An empty or truncated dump must never replace nothing silently: pg_restore --list reads the archive's table of contents.
docker compose -f "$here/compose.yaml" exec -T db pg_restore --list < "$file.tmp" > /dev/null
mv "$file.tmp" "$file"

find "$dir" -name 'skysens-*.dump' -mtime +"$keep" -delete
find "$dir" -name 'skysens-*.dump.tmp' -mtime +1 -delete
echo "backup written: $file ($(wc -c < "$file") bytes)"
