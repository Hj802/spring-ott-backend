#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/.."

for tool in git java python3 docker; do
  if ! command -v "$tool" >/dev/null; then
    echo "필수 도구를 찾지 못했습니다: $tool (docs/development.md 참고)" >&2
    exit 1
  fi
done

python3 scripts/check_versions.py
java_major=$(java -XshowSettings:properties -version 2>&1 | sed -n 's/^[[:space:]]*java.specification.version = //p')
expected_java=$(tr -d '\r\n' < .java-version)
if [[ "$java_major" != "$expected_java" ]]; then
  echo "Java $expected_java JDK를 사용하세요. 현재 Java: $java_major" >&2
  exit 1
fi
if ! command -v javac >/dev/null; then
  echo "JRE 대신 Java $expected_java JDK가 필요합니다." >&2
  exit 1
fi
docker compose version >/dev/null

hooks_path=$(git config --get core.hooksPath || true)
if [[ -n "$hooks_path" && "$hooks_path" != .githooks ]]; then
  echo "기존 hooksPath($hooks_path)를 유지했습니다. 연결 방법은 docs/development.md를 참고하세요." >&2
  exit 1
fi
if [[ -z "$hooks_path" && -f "$(git rev-parse --git-path hooks/pre-commit)" ]]; then
  echo '기존 pre-commit hook이 있습니다. 덮어쓰지 않았습니다. docs/development.md를 참고하세요.' >&2
  exit 1
fi

if [[ ! -e .env ]]; then
  cp .env.example .env
  echo '.env.example에서 .env를 만들었습니다.'
else
  echo '기존 .env를 유지했습니다.'
fi

chmod +x gradlew scripts/*.sh .githooks/pre-commit
git config --local core.hooksPath .githooks
echo '준비 완료: 프로젝트 커밋 전 검사를 연결했습니다.'
echo '개발 서버: ./scripts/dev.sh'
