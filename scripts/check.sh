#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/.."

python3 scripts/check_loadtest_results.py
python3 -B loadtest/test_benchmark.py
python3 scripts/check_versions.py
for script in scripts/*.sh loadtest/*.sh loadtest/lib/*.sh .githooks/pre-commit; do
  bash -n "$script"
done

if [[ "${1:-}" == --quick ]]; then
  shift
  exec ./gradlew --no-daemon quickCheck "$@"
fi

docker compose --env-file .env.versions --env-file .env.example config --quiet
docker info >/dev/null
exec ./gradlew --no-daemon check bootJar "$@"
