#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/.."

./scripts/infra.sh
exec ./gradlew bootRun --args='--spring.profiles.active=local'
