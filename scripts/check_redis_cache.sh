#!/usr/bin/env bash
# Run the normal and outage tests in a fresh test JVM on each pass.
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/.."

runs=${1:-1}
if [[ $# -gt 1 || ! $runs =~ ^[1-9][0-9]*$ ]]; then
  echo "Usage: $0 [positive repetition count]" >&2
  exit 2
fi
if ! docker info >/dev/null 2>&1; then
  echo "Redis 통합 테스트에 필요한 Docker Engine 연결을 확인하세요." >&2
  exit 1
fi

mkdir -p build/redis-check
out=$(mktemp -d "build/redis-check/$(date -u +%Y%m%dT%H%M%SZ)-XXXXXX")
echo "결과 폴더: $out"
failed=0
for ((i = 1; i <= runs; i++)); do
  dir="$out/$i"
  mkdir "$dir"
  touch "$dir/started"
  echo "Redis 통합 테스트 $i/$runs"
  status=0
  ./gradlew --console=plain integrationTest --rerun \
    --tests 'com.hj802.ott.catalog.WorkListCache*IntegrationTest' \
    > "$dir/gradle.log" 2>&1 || status=$?
  python3 - "$dir" <<'PY' || status=1
import shutil
import sys
from pathlib import Path
from xml.etree import ElementTree

out = Path(sys.argv[1])
started = (out / "started").stat().st_mtime_ns
failed = False
for name in ("WorkListCacheIntegrationTest", "WorkListCacheFallbackIntegrationTest"):
    path = Path("build/test-results/integrationTest") / f"TEST-com.hj802.ott.catalog.{name}.xml"
    if not path.is_file() or path.stat().st_mtime_ns <= started:
        print(f"{name}: 새 결과 XML 없음", file=sys.stderr)
        failed = True
        continue
    shutil.copyfile(path, out / path.name)
    suite = ElementTree.parse(path).getroot()
    if not suite.findall("testcase") or any(
        int(suite.get(key, 0)) for key in ("failures", "errors", "skipped")
    ):
        print(f"{name}: 실패·오류·건너뛴 테스트 또는 빈 결과", file=sys.stderr)
        failed = True
sys.exit(int(failed))
PY
  if ((status == 0)); then
    echo "$i PASS" | tee -a "$out/summary.txt"
  else
    echo "$i FAIL ($dir/gradle.log)" | tee -a "$out/summary.txt"
    failed=$((failed + 1))
  fi
done
echo "총 ${runs}회, 실패 ${failed}회" | tee -a "$out/summary.txt"
((failed == 0))
