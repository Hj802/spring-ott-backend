#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/.."

if [[ ! -f .env ]]; then
  echo '먼저 cp .env.example .env 를 실행하세요.' >&2
  exit 1
fi

if [[ $# -eq 0 ]]; then
  set -- up -d --wait mysql
fi

exec docker compose --env-file .env.versions --env-file .env "$@"
