#!/usr/bin/env bash
# Starts omega server and omega agent with the policies in e2e/policies, then runs the
# end-to-end tests (mvn -Pe2e verify) against them.
#
#   OMEGA_BIN    omega binary to use. Unset: build dyokto/omega at OMEGA_REF with Go.
#   OMEGA_REF    omega commit to build (default: the v0.17.0 tag's commit).
#   OMEGA_PORT   HTTP port for omega server (default 18473).
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
OMEGA_REF="${OMEGA_REF:-ac1860165a1a0c34bceb332eaf684b38e445173f}"
PORT="${OMEGA_PORT:-18473}"
WORK="$(mktemp -d "${TMPDIR:-/tmp}/omega-e2e.XXXXXX")"
SOCKET="${WORK}/agent.sock"
APP_ID="spiffe://omega.local/java/app"

PIDS=()
cleanup() {
  rc=$?
  for pid in "${PIDS[@]}"; do
    kill "$pid" 2>/dev/null || true
    wait "$pid" 2>/dev/null || true
  done
  if [[ $rc -ne 0 ]]; then
    for log in "$WORK"/*.log; do
      echo "--- $log"
      cat "$log"
    done
  fi
  rm -rf "$WORK"
  exit "$rc"
}
trap cleanup EXIT INT TERM

if [[ -z "${OMEGA_BIN:-}" ]]; then
  SRC="${ROOT}/.omega-e2e/src"
  if [[ ! -d "$SRC/.git" ]]; then
    git clone --quiet https://github.com/dyokto/omega "$SRC"
  fi
  git -C "$SRC" fetch --quiet origin "$OMEGA_REF" || true
  git -C "$SRC" checkout --quiet --detach "$OMEGA_REF"
  OMEGA_BIN="${ROOT}/.omega-e2e/omega"
  echo "[e2e] building omega at ${OMEGA_REF}"
  (cd "$SRC" && CGO_ENABLED=0 go build -o "$OMEGA_BIN" ./cmd/omega)
fi

wait_for() {
  local what="$1" tries=100
  shift
  while ((tries-- > 0)); do
    if "$@" >/dev/null 2>&1; then
      return 0
    fi
    sleep 0.1
  done
  echo "[e2e] timed out waiting for ${what}" >&2
  return 1
}

echo "[e2e] starting omega server on 127.0.0.1:${PORT}"
"$OMEGA_BIN" server \
  --http-addr "127.0.0.1:${PORT}" \
  --data-dir "${WORK}/data" \
  --policy-dir "${ROOT}/e2e/policies" \
  --authzen-search-entity-store \
  --issuer-url https://omega.test \
  >"${WORK}/server.log" 2>&1 &
PIDS+=($!)
wait_for "omega server" curl -sf "http://127.0.0.1:${PORT}/healthz"
kill -0 "${PIDS[0]}"

echo "[e2e] starting omega agent (uid $(id -u) -> ${APP_ID})"
"$OMEGA_BIN" agent \
  --socket "$SOCKET" \
  --server "http://127.0.0.1:${PORT}" \
  --map "uid=$(id -u),id=${APP_ID}" \
  >"${WORK}/agent.log" 2>&1 &
PIDS+=($!)
wait_for "omega agent socket" test -S "$SOCKET"

echo "[e2e] running mvn -Pe2e verify"
cd "$ROOT"
OMEGA_URL="http://127.0.0.1:${PORT}" OMEGA_AGENT_SOCKET="$SOCKET" \
  mvn --batch-mode --no-transfer-progress -Pe2e verify "$@"
