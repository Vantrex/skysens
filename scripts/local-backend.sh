#!/usr/bin/env bash
# Local backend runner (Git Bash). Keeps a backend running that follows origin/development.
#
#   scripts/local-backend.sh [start]   run in the foreground; Ctrl+C stops the backend it started
#   scripts/local-backend.sh stop      stop a runner that runs elsewhere (by PID file)
#
# Everything lives in a gitignored directory (default <repo>/local-backend/):
#   worktree/   its own detached git worktree of origin/development (your checkout is never touched)
#   config/     persistent Spring Boot config (application-local.yml, see backend/config.example/)
#   data/       persistent H2 database and data/jwt-secret
#   backend.jar the jar currently running
#   runner.log, backend.log, runner.pid, backend.pid
#
# Environment: JAVA_HOME (JDK 25), SKYSENS_LOCAL_DIR (default <repo>/local-backend), SKYSENS_LOCAL_PORT (8080),
# SKYSENS_LOCAL_POLL_SECONDS (120), SKYSENS_LOCAL_REF (origin/development).
set -u

REPO="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
DIR="${SKYSENS_LOCAL_DIR:-$REPO/local-backend}"
PORT="${SKYSENS_LOCAL_PORT:-8080}"
POLL="${SKYSENS_LOCAL_POLL_SECONDS:-120}"
REF="${SKYSENS_LOCAL_REF:-origin/development}"
WT="$DIR/worktree"
LOG="$DIR/runner.log"

log() { printf '%s %s\n' "$(date '+%Y-%m-%d %H:%M:%S')" "$*" | tee -a "$LOG"; }

alive() { [ -n "${1:-}" ] && kill -0 "$1" 2>/dev/null; }

stop_pid_file() {
  local f="$1" pid
  [ -f "$f" ] || return 1
  pid="$(cat "$f")"
  if alive "$pid"; then
    kill "$pid" 2>/dev/null
    for _ in 1 2 3 4 5 6 7 8 9 10; do alive "$pid" || break; sleep 1; done
    alive "$pid" && { echo "pid $pid did not exit, run: taskkill //PID $pid //F" >&2; return 1; }
  fi
  rm -f "$f"
}

if [ "${1:-start}" = "stop" ]; then
  stop_pid_file "$DIR/runner.pid" && echo "runner stopped" || echo "no running runner found in $DIR"
  exit 0
fi

# --- preconditions -----------------------------------------------------------------------------------------------
if [ -z "${JAVA_HOME:-}" ] || { [ ! -x "$JAVA_HOME/bin/java" ] && [ ! -x "$JAVA_HOME/bin/java.exe" ]; }; then
  echo "JAVA_HOME must point to a JDK 25 (e.g. ~/.jdks/corretto-25.x), it is '${JAVA_HOME:-unset}'." >&2
  exit 1
fi
JAVA="$JAVA_HOME/bin/java"
[ -x "$JAVA" ] || JAVA="$JAVA_HOME/bin/java.exe"
export JAVA_HOME

mkdir -p "$DIR/config" "$DIR/data"
if [ -f "$DIR/runner.pid" ] && alive "$(cat "$DIR/runner.pid")"; then
  echo "A runner is already running in $DIR (pid $(cat "$DIR/runner.pid")). Stop it first: $0 stop" >&2
  exit 1
fi
echo $$ > "$DIR/runner.pid"

BACKEND_PID=""
cleanup() {
  trap - INT TERM EXIT
  if alive "$BACKEND_PID"; then
    log "stopping backend (pid $BACKEND_PID)"
    kill "$BACKEND_PID" 2>/dev/null
    for _ in 1 2 3 4 5 6 7 8 9 10; do alive "$BACKEND_PID" || break; sleep 1; done
  fi
  rm -f "$DIR/backend.pid" "$DIR/runner.pid"
  exit 0
}
trap cleanup INT TERM EXIT

# --- worktree ----------------------------------------------------------------------------------------------------
# Only fetch and our own worktree: the main checkout's files and branches are never touched.
git -C "$REPO" fetch origin --quiet || log "git fetch failed, using what is there"
if [ ! -e "$WT/.git" ]; then
  git -C "$REPO" worktree prune
  git -C "$REPO" worktree add --detach "$WT" "$REF" >>"$LOG" 2>&1 || { log "could not create the worktree"; exit 1; }
fi

BUILT_SHA=""   # commit the running jar was built from
[ -f "$DIR/built.sha" ] && BUILT_SHA="$(cat "$DIR/built.sha")"

start_backend() {
  log "starting backend on port $PORT (jar built from ${BUILT_SHA:0:9})"
  (
    cd "$DIR" || exit 1
    exec "$JAVA" -jar backend.jar --spring.profiles.active=local --server.port="$PORT" \
      --skysens.auth.public-origin="${SKYSENS_LOCAL_ORIGIN:-http://localhost:$PORT}" >>"$DIR/backend.log" 2>&1
  ) &
  BACKEND_PID=$!
  echo "$BACKEND_PID" > "$DIR/backend.pid"
}

stop_backend() {
  if alive "$BACKEND_PID"; then
    kill "$BACKEND_PID" 2>/dev/null
    for _ in 1 2 3 4 5 6 7 8 9 10 11 12 13 14 15; do alive "$BACKEND_PID" || break; sleep 1; done
    alive "$BACKEND_PID" && { log "backend pid $BACKEND_PID did not exit"; return 1; }
  fi
  return 0
}

BUILT_FAILED_SHA=""
# Fetch, and if the ref moved: build in the worktree and swap the jar. A failed build keeps the old backend.
update() {
  git -C "$REPO" fetch origin --quiet || { log "git fetch failed, keeping the current backend"; return; }
  local target
  target="$(git -C "$REPO" rev-parse "$REF")" || { log "cannot resolve $REF"; return; }
  if [ "$target" = "$BUILT_SHA" ]; then
    alive "$BACKEND_PID" || { log "backend is not running, restarting it"; start_backend; }
    return
  fi
  [ "$target" = "$BUILT_FAILED_SHA" ] && return   # already failed, wait for a newer commit
  log "new commit ${target:0:9}, building"
  git -C "$WT" checkout --detach --quiet "$target" || { log "checkout of $target failed"; return; }
  if ! (cd "$WT" && sh ./gradlew :backend:bootJar --console=plain -q) >"$DIR/build.log" 2>&1; then
    log "build of ${target:0:9} FAILED, keeping the old backend (see $DIR/build.log)"
    BUILT_FAILED_SHA="$target"
    return
  fi
  local jar
  jar="$(ls -t "$WT"/backend/build/libs/*.jar 2>/dev/null | grep -v -- '-plain' | head -1)"
  [ -n "$jar" ] || { log "no jar found after the build"; return; }
  stop_backend || return
  cp "$jar" "$DIR/backend.jar"
  echo "$target" > "$DIR/built.sha"
  BUILT_SHA="$target"
  BUILT_FAILED_SHA=""
  start_backend
}

if [ -f "$DIR/backend.jar" ] && [ -n "$BUILT_SHA" ]; then
  start_backend   # the previous jar first, so a restart of the runner is fast
fi
update
log "runner ready: port $PORT, polling $REF every ${POLL}s. Ctrl+C to stop."
while true; do
  sleep "$POLL" &
  wait $!
  update
done
