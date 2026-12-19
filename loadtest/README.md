# 작품 목록 부하 테스트

한 번 빌드한 Spring Boot JAR에서 `CACHE_TYPE`만 바꿔 같은 목록 요청을 비교합니다. 모든 명령은 프로젝트 루트에서 실행합니다. Git 이력이 없는 사본에서도 목록 실험을 실행할 수 있으며 새 실행의 환경 기록에는 커밋이 `unavailable`로 표시됩니다.

[003 기준 측정](../docs/verification/003-list-baseline.md)과 [004 캐시 비교](../docs/verification/004-work-list-cache.md)는 예열 설정을 수정하기 전의 기록입니다. 개선한 스크립트로 기존 WSL2 환경에서 재측정할 예정입니다. 새 결과는 기존 측정 폴더와 분리해 보관합니다.

## 준비

- 기준 환경은 WSL2 Ubuntu 24.04, JDK 21, Python 3.11 이상, 로컬 Docker Engine, k6 2.3.0입니다. CPU 측정에는 앱과 MySQL 컨테이너 프로세스가 같은 Linux `/proc`에서 보여야 합니다.
- Ubuntu에서 `sudo apt-get install apache2-utils`로 `htpasswd`를 설치합니다. 테스트 계정의 BCrypt 해시를 비용 10으로 생성할 때 사용합니다. Python `crypt` 모듈은 필요하지 않습니다.
- 루프백 포트 8081(앱), 3308(MySQL), 6381(Redis 사용 시)을 비워 둡니다. 같은 포트를 쓰는 다른 프로세스가 있으면 해당 프로세스를 종료하지 않고 측정을 중단합니다.

## 실행

```bash
# 짧은 동작 확인
USERS=2 WARMUP_RATE=5 WARMUP=3s DURATION=5s loadtest/run_list_baseline.sh genre 10 1

# README의 장르 목록 시나리오와 같은 목표 요청률로 새로 측정
CACHES="none redis" loadtest/run_list_baseline.sh genre 2000 2

# 전체 비교 및 TTL 만료를 포함한 추가 측정
CACHES="none redis" loadtest/run_list_baseline.sh "home genre search" "1000 2000" 2
CACHES=redis DURATION=150s loadtest/run_list_baseline.sh "home genre" 2000 1

# 별도 MySQL 컨테이너에서 실행 계획 확인
loadtest/explain_list.sh
```

인자는 차례대로 질의 목록, 초당 목표 요청 수 목록, 반복 횟수입니다. 여러 값은 공백으로 구분하고 따옴표로 묶습니다. 인자를 생략하면 `"home genre search" "500 2000" 2`를 사용합니다.

| 설정 | 기본값 | 의미 |
|---|---|---|
| `WARMUP_RATE`, `WARMUP` | `200`, `15s` | 예열 요청률과 시간 |
| `DURATION` | `30s` | 본 측정 시간. 예열과 본 측정은 양의 정수 초 단위 |
| `USERS` | `200` | 로그인할 테스트 계정 수(1~200) |
| `CACHES` | `none` | `none`, `redis` 또는 두 모드를 지정한 순서로 실행 |
| `DB_POOL_SIZE`, `WORK_LIST_CACHE_TTL` | `10`, `60s` | DB 연결 풀 크기와 캐시 유효 시간 |

## 측정 절차

1. JAR을 한 번 빌드하고, 각 회차마다 새 MySQL 컨테이너(1 GiB)와 앱 프로세스를 시작합니다. 캐시를 켜는 회차에는 Redis 컨테이너(256 MiB)도 새로 시작합니다. Docker가 이름과 익명 볼륨을 할당합니다. 정상 종료와 오류 처리 시 이번에 생성한 컨테이너 ID로만 해당 컨테이너와 익명 볼륨을 제거합니다.
2. [고정 시드 생성기](seed/generate_catalog.py)로 장르 20개, 작품 5,000개(공개 4,500개), 테스트 계정 200개를 넣습니다. 로그인과 CSRF 검증은 실제 API를 거칩니다.
3. 예열과 본 측정은 같은 질의로 k6를 각각 실행합니다. 예열에만 `WARMUP_RATE`를 적용합니다. 예열로 채운 캐시를 유지하고, 본 측정 직전과 직후의 Redis 카운터 차이로 적중률을 계산합니다.
4. CPU는 초당 한 번 수집한 프로세스별 누적 CPU 시간으로 계산합니다. k6 종료 직전의 본 측정 시간만큼을 사용해 준비 단계의 로그인 비용을 제외합니다. 1초 단위 표본이어서 구간 경계에 오차가 있습니다.

## 결과 확인과 재집계

실행마다 `loadtest/results/<UTC 시각>-<고유 ID>/`에 기록합니다. **완료된 실행에만 `summary.md`가 생깁니다.**

| 파일 | 확인할 내용 |
|---|---|
| `environment.txt` | Git 커밋과 미커밋 파일 수, 실행 조건, 도구·이미지 버전, CPU와 메모리. Git 정보가 없는 압축본은 커밋을 `unavailable`로 표시 |
| `checksums.sha256` | 실행한 JAR과 측정 스크립트의 SHA-256. 전체 회차 종료 후 변경 여부를 다시 검사 |
| `warmup.txt`, `*.warmup.json` | 예열 목표와 실제 초당 발송·성공 건수, 미발송 수 및 예열 지표. 본 측정 표에서 제외 |
| `*.json`, `*.cpu`, `*.resources` | 본 측정 k6 지표, CPU 표본, 종료 시각과 메모리·Redis 카운터 |

k6가 실패하거나 결과 JSON·필수 지표·예정된 회차가 빠지면 오류를 반환합니다. 예열에서 HTTP 오류나 불완전한 응답이 발생해도 중단합니다. 본 측정에서 발생한 미발송과 HTTP 오류는 따로 집계합니다. 성공 표본이 하나도 없으면 성공 지연을 계산할 수 없어 중단합니다. 실패한 실행은 해당 폴더의 로그로 확인하고 새 폴더에서 다시 측정합니다.

```bash
# 저장된 기존 자료로 표만 다시 계산합니다. 서버를 실행하지 않습니다.
python3 loadtest/summarize.py docs/verification/004-work-list-cache/20261030T102740Z

# 집계와 컨테이너 정리 규칙을 모의 데이터로 확인합니다.
python3 -B loadtest/test_benchmark.py
```

> **기존 003·004 자료의 예열 조건** — 당시 실행 스크립트는 예열 명령에 요청률을 두 번 전달했습니다. 기록된 200건/초는 설정값이며, 당시 실제 예열 요청률은 보관된 자료로 확정할 수 없습니다. 기존 측정값을 그대로 보존하고 새 실험은 별도로 기록합니다.

## 기록하는 값

[summarize.py](summarize.py)가 각 실행을 한 줄로 정리합니다.

| 값 | 의미 |
|---|---|
| sent/s | 시나리오 구간에 실제로 보낸 요청 수 ÷ 시나리오 시간 |
| success/s | 200이고 본문이 완전한(항목 20개, hasNext=true) 응답 수 ÷ 시나리오 시간 |
| error % | 목록 시나리오에서 k6가 실패로 분류한 HTTP 요청 비율(`http_req_failed`) |
| success p50/p95/p99/max | k6가 정상으로 분류한 목록 요청의 지연(ms, `expected_response:true`) |
| error p95 | 응답 상태가 200이 아닌 경우에 별도 기록한 지연의 p95(ms) |
| dropped | 예정된 시점에 시작하지 못한 반복 수(반복당 목록 요청 1건) |
| incomplete % | 200이지만 항목 수·hasNext가 기대와 다른 비율 |

[목록 시나리오](work_list.js)는 성공 처리량을 계산할 때 본문까지 검사합니다. 지연 백분위수는 본문 검증 실패를 별도로 제외하지 않으므로 `incomplete %`도 함께 확인합니다. 기존 003·004 측정 JSON 56개에서 HTTP 오류율과 불완전 응답률은 모두 0%였습니다.

Redis 적중률은 본 측정 구간의 적중 수를 적중과 미스의 합으로 나눕니다. 제목 검색처럼 두 카운터가 모두 0이면 집계표에 `0`으로 표시되지만 적중률 계산 대상에서 제외합니다.

응답 본문은 실행 중 메모리에서만 검증합니다. 예열과 본 측정의 k6 결과 JSON에는 집계 지표(`metrics`)만 저장합니다. 로그인 세션이 포함된 `setup_data`와 요청·응답 헤더, 본문은 저장하지 않습니다. 지표 이름과 태그에도 인증 정보를 넣지 않습니다.

기존 003·004 측정 JSON에서는 `setup_data`만 제거했습니다. 측정값과 당시 실행 설정은 유지했습니다. 결과를 `docs/verification/`에 복사한 뒤 `python3 scripts/check_loadtest_results.py`로 확인합니다.

서버와 k6가 같은 PC에서 실행되므로 k6의 CPU 사용이 서버 결과에 영향을 줄 수 있습니다.

## C 스크립트에서 바꾼 점

네트워크 수업에서 만든 C 스트리밍 서버의 목록 부하 실험을 [Spring 목록 시나리오](work_list.js)로 옮겼습니다. 초당 500·2,000건, 30초 실행, 로그인 세션 200개와 응답 완전성 검사라는 초기 조건은 유지했습니다. 아래 표처럼 요청과 데이터 구성이 달라 두 서버의 처리 성능은 직접 비교하지 않았습니다. README의 수치는 같은 Spring 빌드에서 목록 캐시만 끄고 켜며 측정했습니다.

| 항목 | C | Spring 어댑터 |
|---|---|---|
| 로그인 | `POST /login` 폼, CSRF 없음 | `GET /api/auth/csrf` 후 JSON 로그인 + `X-CSRF-TOKEN` |
| 계정 준비 | 측정 전 가입 API로 3,000명 생성 | 고정 데이터로 200명 삽입(BCrypt 해시) |
| 목록 | `GET /api/videos`, 전체 배열 | `GET /api/works`, 20개 페이지 + hasNext |
| 완전성 | 배열 길이 = 전체 영상 수 | 항목 20개이고 hasNext=true |
| 질의 | 전체 목록 하나 | 첫 화면, 장르 필터(`genreId=7`), 제목 검색(`q=달`) |
| 데이터 | 영상 2개 또는 200개 | 작품 5,000개(공개 4,500) |
| 서버 재시작 | 묶음마다 서버·SQLite 초기화 | 실행마다 MySQL 컨테이너·볼륨과 앱 재시작 |
| CPU | `ps %cpu`(프로세스 수명 평균) | `/proc` 누적 시간 차이로 측정 구간 평균 |

k6는 로그인마다 새 쿠키 저장소를 사용합니다. 하나의 저장소를 쓰면 앞 계정의 세션이 자동으로 실려 다음 계정의 CSRF 요청에서 새 익명 세션이 만들어지지 않습니다. 측정용 앱은 Secure 쿠키 설정을 유지합니다. [세션 처리 코드](lib/session.js)는 목록 요청마다 해당 세션 ID를 `Cookie` 헤더에 명시합니다.
