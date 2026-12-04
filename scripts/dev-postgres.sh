#!/usr/bin/env bash
# PostgreSQL for local development, in Docker (Git Bash, Linux or macOS). Same major version as production.
#
#   scripts/dev-postgres.sh [start]   create or start the container and wait until it accepts connections
#   scripts/dev-postgres.sh stop      stop the container (the data stays in its volume)
#   scripts/dev-postgres.sh status    show whether it runs
#   scripts/dev-postgres.sh psql      open psql in the container
#   scripts/dev-postgres.sh reset     delete the container AND its data volume (asks first)
#
# Defaults match the backend's local profile (application-local.yml): localhost:5432, database, user and password
# "skysens". Environment: SKYSENS_DEV_DB_PORT (5432), SKYSENS_DEV_DB_CONTAINER (skysens-dev-postgres), the data volume
# is "<container>-data". scripts/local-backend.sh uses its own container on port 5433.
set -u

PORT="${SKYSENS_DEV_DB_PORT:-5432}"
NAME="${SKYSENS_DEV_DB_CONTAINER:-skysens-dev-postgres}"
VOLUME="$NAME-data"
IMAGE="postgres:17"
# Git Bash would turn the container path into a Windows path.
export MSYS_NO_PATHCONV=1

command -v docker >/dev/null 2>&1 || { echo "docker not found: install Docker Desktop (or Docker Engine) first" >&2; exit 1; }

exists() { docker container inspect "$NAME" >/dev/null 2>&1; }
running() { [ "$(docker container inspect -f '{{.State.Running}}' "$NAME" 2>/dev/null)" = "true" ]; }

wait_ready() {
  for _ in $(seq 1 60); do
    docker exec "$NAME" pg_isready -q -U skysens -d skysens 2>/dev/null && return 0
    sleep 1
  done
  echo "PostgreSQL in $NAME did not become ready, see: docker logs $NAME" >&2
  return 1
}

case "${1:-start}" in
  start)
    # Docker Desktop may still be starting (e.g. right after login): wait up to two minutes for the daemon.
    for _ in $(seq 1 60); do docker info >/dev/null 2>&1 && break; sleep 2; done
    docker info >/dev/null 2>&1 || { echo "the Docker daemon is not running" >&2; exit 1; }
    if running; then
      :
    elif exists; then
      docker start "$NAME" >/dev/null || exit 1
    else
      docker run -d --name "$NAME" --restart unless-stopped \
        -e POSTGRES_DB=skysens -e POSTGRES_USER=skysens -e POSTGRES_PASSWORD=skysens \
        -p "127.0.0.1:$PORT:5432" -v "$VOLUME:/var/lib/postgresql/data" "$IMAGE" >/dev/null || exit 1
    fi
    wait_ready && echo "PostgreSQL ready: jdbc:postgresql://localhost:$PORT/skysens (container $NAME)" ;;
  stop)
    if running; then docker stop "$NAME" >/dev/null && echo "stopped $NAME"; else echo "$NAME is not running"; fi ;;
  status)
    if running; then echo "$NAME: running on port $PORT"; elif exists; then echo "$NAME: stopped"; else echo "$NAME: not created"; fi ;;
  psql)
    exec docker exec -it "$NAME" psql -U skysens -d skysens ;;
  reset)
    printf 'Delete container %s and ALL its data (volume %s)? [y/N] ' "$NAME" "$VOLUME"
    read -r answer
    [ "$answer" = "y" ] || { echo "nothing deleted"; exit 0; }
    docker rm -f "$NAME" >/dev/null 2>&1
    docker volume rm "$VOLUME" >/dev/null 2>&1
    echo "deleted $NAME and $VOLUME" ;;
  *)
    echo "usage: $0 [start|stop|status|psql|reset]" >&2; exit 2 ;;
esac
