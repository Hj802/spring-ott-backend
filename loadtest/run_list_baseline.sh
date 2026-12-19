#!/usr/bin/env bash
# Usage: CACHES="none redis" loadtest/run_list_baseline.sh "home genre search" "1000 2000" 2
set -euo pipefail
set -f  # Lists below contain words, never filename globs.
cd "$(dirname "${BASH_SOURCE[0]}")/.."
source loadtest/lib/containers.sh

QUERIES=${1-"home genre search"}
RATES=${2-"500 2000"}
REPS=${3-2}
DURATION=${DURATION:-30s}
WARMUP_RATE=${WARMUP_RATE:-200}
WARMUP=${WARMUP:-15s}
CACHES=${CACHES:-none}
DB_POOL_SIZE=${DB_POOL_SIZE:-10}
WORK_LIST_CACHE_TTL=${WORK_LIST_CACHE_TTL:-60s}
JAVA_OPTS=${JAVA_OPTS:-"-Xms1g -Xmx1g"}
USERS=${USERS:-200}
DB_PORT=3308
APP_PORT=8081
REDIS_PORT=6381
REDIS_IMAGE=$(grep '^REDIS_IMAGE=' .env.versions | cut -d= -f2-)
LOAD_PASSWORD=loadtest-password-2026
JAR=build/libs/ott-spring.jar

die() { echo "$*" >&2; exit 1; }

validate_list() {
  local label=$1 word seen=" "
  shift
  [[ $# -gt 0 ]] || die "Empty $label"
  for word in "$@"; do
    case "$label" in
      queries) [[ $word =~ ^(home|genre|search)$ ]] || die "Unknown query: $word" ;;
      rates) [[ $word =~ ^[1-9][0-9]*$ ]] || die "Invalid rate: $word" ;;
      caches) [[ $word =~ ^(none|redis)$ ]] || die "Unknown cache: $word" ;;
    esac
    [[ $seen != *" $word "* ]] || die "Duplicate $label entry: $word"
    seen+="$word "
  done
}

preflight() {
  [[ $1 -le 3 ]] || die "Usage: $0 [queries] [rates] [repetitions]"
  validate_list queries $QUERIES
  validate_list rates $RATES
  validate_list caches $CACHES
  for n in "$REPS" "$WARMUP_RATE" "$DB_POOL_SIZE" "$USERS"; do
    [[ $n =~ ^[1-9][0-9]*$ ]] || die "Expected a positive integer: $n"
  done
  [[ $USERS -le 200 ]] || die "The seed contains only 200 users"
  for t in "$WARMUP" "$DURATION"; do
    [[ $t =~ ^[1-9][0-9]*s$ ]] || die "Use whole seconds, e.g. 30s: $t"
  done
  [[ $WORK_LIST_CACHE_TTL =~ ^[1-9][0-9]*(ms|s|m|h)$ ]] || die "Invalid WORK_LIST_CACHE_TTL"
  for tool in docker java python3 k6 htpasswd curl sha256sum nproc free; do
    command -v "$tool" >/dev/null || die "Missing $tool (see loadtest/README.md)"
  done
  [[ -r /proc/self/stat ]] || die "Requires Linux /proc and a local Docker Engine"
  docker info >/dev/null
  python3 - "$APP_PORT" <<'PY'
import socket, sys
with socket.socket() as sock:
    sock.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
    try:
        sock.bind(("127.0.0.1", int(sys.argv[1])))
    except OSError as error:
        sys.exit(f"Cannot use benchmark port {sys.argv[1]}: {error}")
PY
}

APP_PID=
K6_PID=
stop_process() {
  if [[ -n $1 ]]; then
    kill "$1" 2>/dev/null || true
    wait "$1" 2>/dev/null || true
  fi
}

cleanup() {
  stop_process "$K6_PID"
  stop_process "$APP_PID"
  remove_containers
}

record_environment() {
  local commit=unavailable changes=unknown
  if [[ -e .git ]]; then
    commit=$(git rev-parse HEAD)
    changes=$(git status --porcelain | wc -l)
  fi
  {
    echo "commit: $commit (uncommitted files: $changes)"
    echo "date: $(date -u +%FT%TZ)"
    echo "queries: $QUERIES | rates: $RATES | repetitions: $REPS | duration: $DURATION"
    echo "warm-up: $WARMUP_RATE/s for $WARMUP | sessions: $USERS"
    echo "DB_POOL_SIZE: $DB_POOL_SIZE"
    echo "cache modes: $CACHES | WORK_LIST_CACHE_TTL: $WORK_LIST_CACHE_TTL"
    echo "redis image: $REDIS_IMAGE (mem 256m)"
    echo "mysql image: $MYSQL_IMAGE (mem 1g)"
    echo "cpu: $(nproc) logical cores, $(grep -m1 'model name' /proc/cpuinfo | cut -d: -f2)"
    echo "memory: $(free -h | awk '/Mem:/ {print $2}')"
    echo "kernel: $(uname -r)"
    echo "JVM heap options: $(printf '%s\n' $JAVA_OPTS | sed -nE '/^-Xm[sx][0-9]+[gGmMkK]?$/p' | xargs)"
    java -version 2>&1 | sed -n '1,2p'
    python3 --version
    k6 version
    docker version --format 'docker: {{.Server.Version}}'
    echo "server and k6 run on the same machine"
    echo "SHA-256: checksums.sha256"
  } > "$OUT/environment.txt"
  sha256sum "$JAR" loadtest/run_list_baseline.sh loadtest/work_list.js \
    loadtest/lib/containers.sh loadtest/lib/session.js \
    loadtest/seed/generate_catalog.py loadtest/summarize.py > "$OUT/checksums.sha256"
}

redis_stat() {
  docker exec "$REDIS_CONTAINER" redis-cli INFO stats | tr -d '\r' |
    awk -F: -v k="$1" '$1 == k && $2 ~ /^[0-9]+$/ {print $2; found=1} END {exit !found}'
}

start_app() {
  env -i PATH="$PATH" HOME="$HOME" LANG=C.UTF-8 \
    DB_URL="jdbc:mysql://127.0.0.1:$DB_PORT/ott_bench?connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true&sslMode=DISABLED&allowPublicKeyRetrieval=true" \
    DB_USERNAME=ott_bench DB_PASSWORD="$DB_PASSWORD" SERVER_PORT=$APP_PORT \
    SERVER_ADDRESS=127.0.0.1 CACHE_TYPE="$2" REDIS_HOST=127.0.0.1 REDIS_PORT=$REDIS_PORT \
    DB_POOL_SIZE="$DB_POOL_SIZE" WORK_LIST_CACHE_TTL="$WORK_LIST_CACHE_TTL" \
    java $JAVA_OPTS -jar "$JAR" > "$1" 2>&1 &
  APP_PID=$!
  for _ in $(seq 1 60); do
    kill -0 "$APP_PID" 2>/dev/null || die "App exited; see $1"
    if curl --max-time 2 -fs "http://127.0.0.1:$APP_PORT/actuator/health" >/dev/null; then
      return
    fi
    sleep 1
  done
  die "App did not start; see $1"
}

cpu_seconds() {
  awk -v hz="$CLOCK_HZ" '{print ($14 + $15) / hz}' "/proc/$1/stat"
}

start_k6() {
  local prefix=$1 query=$2 rate=$3 duration=$4
  env -i PATH="$PATH" HOME="$HOME" k6 run -q --no-usage-report --address= \
    --include-system-env-vars=false -e BASE="http://127.0.0.1:$APP_PORT" \
    -e USERS="$USERS" -e LOAD_PASSWORD="$LOAD_PASSWORD" -e QUERY="$query" \
    -e RATE="$rate" -e DURATION="$duration" -e SUMMARY="$prefix.json" \
    loadtest/work_list.js > "$prefix.log" 2>&1 &
  K6_PID=$!
}

finish_k6() {
  local status=0
  wait "$K6_PID" || status=$?
  K6_PID=
  if (( status != 0 )); then
    echo "k6 exited $status; see $1.log" >&2
    exit "$status"
  fi
  [[ -s "$1.json" ]] || die "Missing k6 result: $1.json"
}

warm_up() {
  local prefix=$1 query=$2
  start_k6 "$prefix.warmup" "$query" "$WARMUP_RATE" "$WARMUP"
  finish_k6 "$prefix.warmup"
  python3 loadtest/summarize.py "$prefix.warmup.json" --warmup "$WARMUP_RATE" "$WARMUP" \
    | tee -a "$OUT/warmup.txt"
}

measure() {
  local prefix=$1 cache=$2 query=$3 rate=$4 mysqld hits misses app_cpu db_cpu
  warm_up "$prefix" "$query"
  mysqld=$(docker inspect -f '{{.State.Pid}}' "$DB_CONTAINER")
  [[ -r /proc/$mysqld/stat ]] || die "MySQL PID is not visible on this host"

  if [[ $cache == redis ]]; then
    hits=$(redis_stat keyspace_hits)
    misses=$(redis_stat keyspace_misses)
  fi
  start_k6 "$prefix" "$query" "$rate" "$DURATION"
  while kill -0 "$K6_PID" 2>/dev/null; do
    app_cpu=$(cpu_seconds "$APP_PID")
    db_cpu=$(cpu_seconds "$mysqld")
    echo "$(date +%s.%N) $app_cpu $db_cpu $(cpu_seconds "$K6_PID" 2>/dev/null || echo NaN)"
    sleep 1
  done > "$prefix.cpu"
  finish_k6 "$prefix"
  {
    echo "k6_end=$(date +%s.%N)"
    awk '/VmRSS/ {print "app_rss_kb=" $2}' "/proc/$APP_PID/status"
    if [[ $cache == redis ]]; then
      local end_hits end_misses
      end_hits=$(redis_stat keyspace_hits)
      end_misses=$(redis_stat keyspace_misses)
      echo "redis_hits=$((end_hits - hits))"
      echo "redis_misses=$((end_misses - misses))"
    fi
  } > "$prefix.resources"
  python3 loadtest/summarize.py "$prefix.json" --check "$DURATION"
}

# Tests source the phase functions without building the application or starting containers.
[[ ${BASH_SOURCE[0]} == "$0" ]] || return 0
preflight "$#"
CLOCK_HZ=$(getconf CLK_TCK)
# apache2-utils reads the test-only password from stdin. Cost 10 matches BCryptPasswordEncoder.
entry=$(printf '%s\n' "$LOAD_PASSWORD" | htpasswd -niB -C 10 load)
PASSWORD_HASH=${entry#load:}
[[ $PASSWORD_HASH =~ ^\$2[aby]\$10\$[./a-zA-Z0-9]{53}$ ]] || die "BCrypt generation failed"
./gradlew --no-daemon -q bootJar
mkdir -p loadtest/results
OUT=$(mktemp -d "loadtest/results/$(date -u +%Y%m%dT%H%M%SZ)-XXXXXX")
echo "Run directory: $OUT"
trap cleanup EXIT
trap 'exit 130' INT
trap 'exit 143' TERM
record_environment

for rep in $(seq 1 "$REPS"); do
  for query in $QUERIES; do
    for rate in $RATES; do
      for cache in $CACHES; do
        name="list_${query}_r${rate}_${cache}_${rep}"
        echo "== $name"
        start_database -p "127.0.0.1:$DB_PORT:3306"
        if [[ $cache == redis ]]; then start_redis; fi
        start_app "$OUT/$name.app.log" "$cache"
        python3 loadtest/seed/generate_catalog.py "$PASSWORD_HASH" | sql >/dev/null
        measure "$OUT/$name" "$cache" "$query" "$rate"
        stop_process "$APP_PID"
        APP_PID=
        remove_containers
      done
    done
  done
done
sha256sum --check "$OUT/checksums.sha256"
python3 loadtest/summarize.py "$OUT" > "$OUT/summary.tmp"
mv "$OUT/summary.tmp" "$OUT/summary.md"
cat "$OUT/summary.md"
echo "results: $OUT"
