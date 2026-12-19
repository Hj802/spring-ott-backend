# Spring OTT Backend

**1인 개발 · 2026.10 ~ 진행 중**

Java 21 · Spring Boot 4 · Spring Security · JPA · Querydsl · MySQL · Redis · Testcontainers · k6

네트워크 수업에서 만든 C 스트리밍 서버를 바탕으로 회원 인증, 작품 조회, 이어보기를 Spring Boot API로 재설계했습니다. 여러 사용자가 같은 목록을 조회할 때의 지연과 한 사용자가 여러 기기에서 시청 위치를 저장할 때의 충돌을 중점적으로 다뤘습니다.

| 해결한 문제 | 검증 결과 | 근거 |
|---|---|---|
| 같은 장르의 첫 페이지에 요청이 몰릴 때 처리량 부족 | Redis 적용 후 성공 응답 p95 **2,523 ms → 1.30 ms** | [k6 회차별 결과](docs/verification/004-work-list-cache/20261030T102740Z/summary.md) |
| 캐시 적중 시 불필요한 DB 접근 | 반복 조회에서 **SQL 실행 0회, DB 연결 획득 0회** | [Hibernate 통계 검증](src/integrationTest/java/com/hj802/ott/catalog/WorkListCacheIntegrationTest.java) |
| 같은 시청 기록을 여러 기기에서 동시에 수정 | 같은 버전으로 10건을 보내 **1건 저장, 9건에 최신 기록과 HTTP 409 반환** | [동시 저장 테스트](src/integrationTest/java/com/hj802/ott/progress/WatchProgressIntegrationTest.java) |

> **측정 조건** — 한 PC에서 동일한 Spring 빌드의 Redis 캐시를 끄고 켜며 초당 2,000건을 목표로 같은 목록을 조회했습니다. 캐시를 켠 두 회차의 적중률은 모두 100%였습니다. 표에는 성공 응답시간의 95번째 백분위수(p95)를 회차별로 구해 두 값의 산술평균을 표시했습니다.

[구현 API와 설계 범위](docs/design/api.md) · [개발 단계별 검증 기록](docs/README.md) · [로컬 실행](#로컬-실행)

## 구현 범위와 요청 흐름

- **회원**은 세션 쿠키로 로그인하고 작품을 검색하거나 상세 정보와 회차를 조회합니다. 재생 정보에는 영상 주소와 본인의 이어보기 위치가 포함됩니다. 최근 시청 기록은 최대 20개까지 조회합니다.
- **관리자**는 작품 초안을 등록하고 작품 정보와 장르를 관리합니다. 시즌·영상이 없는 초안 작품과 사용하지 않는 장르만 삭제할 수 있습니다. 변경 요청에는 CSRF 토큰이 필요합니다.
- **미구현 기능**은 영상 파일 전송, 시즌·영상 관리, 공개·보관 상태 변경입니다.

```mermaid
flowchart LR
    api["Spring Security · MVC"] --> works["작품 목록"]
    works -->|캐시 대상| cache["Redis 조회"]
    cache -->|적중| result["목록 응답"]
    cache -->|미스 또는 장애| db[("MySQL")]
    works -->|캐시 제외| db
    db -->|조회 결과| result
    api --> save["이어보기 저장"]
    save -->|등록 또는 조건부 갱신| db
```

로그인 세션은 서버 메모리에 보관하고 이어보기 위치는 MySQL에 직접 저장합니다. Redis 캐시를 켜면 개인 정보가 없는 공개 작품 목록만 캐싱합니다.

## 1. 반복 조회에서 DB 연결까지 줄이기

[기준 측정](docs/verification/003-list-baseline.md)에서 특정 장르의 작품 목록은 초당 2,000건이라는 목표 처리량에 미치지 못했습니다. 같은 결과를 만들기 위해 매번 DB에서 작품을 조회하고 정렬하는 작업을 줄이기로 했습니다.

**어떤 요청을 캐시할까?** 제목 검색어는 종류가 많고 같은 검색어가 반복될지 예측하기 어렵습니다. 제목 검색을 제외하고 첫 다섯 페이지에만 캐시를 적용했습니다. 장르·연도·작품 유형·페이지 번호·페이지 크기를 키에 넣어 조회 조건별 결과를 구분합니다.

**캐시가 적중해도 DB 연결을 빌릴까?** 읽기 트랜잭션을 시작하기 전에 캐시를 확인하도록 실행 순서를 지정했습니다. 첫 조회에서는 SQL 한 문장이 실행됐고, 같은 페이지를 다시 조회했을 때는 SQL 실행과 DB 연결 획득이 모두 0회였습니다.

[캐시 적용 조건](src/main/java/com/hj802/ott/catalog/service/WorkService.java) · [실행 순서와 장애 처리](src/main/java/com/hj802/ott/global/config/CacheConfiguration.java) · [통합 테스트](src/integrationTest/java/com/hj802/ott/catalog/WorkListCacheIntegrationTest.java)

### 부하 테스트 결과

작품 5,000개와 로그인 세션 200개를 준비하고 `GET /api/works?genreId=7`을 회차당 30초 동안 호출했습니다. HTTP 200 응답에 작품 20개와 `hasNext=true`가 모두 있어야 성공 처리량에 포함했습니다. 네 회차 모두 본문 검증 실패는 없었습니다.

| Redis 캐시 | 회차 | 성공 처리량(건/초) | 성공 응답 p95(ms) | 미발송(건) |
|---|---:|---:|---:|---:|
| 끔 | 1 | 1,820 | 2,428.62 | 5,392 |
| 끔 | 2 | 1,831 | 2,616.91 | 5,074 |
| 켬 | 1 | 2,000 | 1.57 | 0 |
| 켬 | 2 | 2,000 | 1.03 | 0 |

네 회차 모두 HTTP 오류율은 0%였습니다. 하지만 캐시를 끈 두 회차에는 k6가 예정된 시점에 보내지 못한 요청이 각각 5천 건을 넘었습니다. 캐시를 켠 두 회차에는 미발송 없이 목표 처리량에 도달했습니다.

- **해석 범위** — 앱·MySQL·Redis·k6를 한 PC에서 실행했습니다. 같은 페이지를 반복한 결과이므로 여러 장르와 검색어가 섞인 서비스의 응답시간을 예측하기는 어렵습니다. 캐시 대상에서 제외한 제목 검색의 지연 차이도 개선 효과에 포함하지 않았습니다.
- **만료와 장애** — 캐시 유효 시간(TTL) 60초를 넘겨 [150초간 추가 측정](docs/verification/004-work-list-cache/20261030T110920Z/summary.md)한 결과, 장르 목록의 적중률은 99.98%였고 미스는 57건이었습니다. 당시 Redis 응답을 중단한 통합 테스트에서는 MySQL 조회로 응답했습니다.
- **변경 직후의 정합성** — [공개 작품을 수정하면](src/main/java/com/hj802/ott/catalog/service/AdminWorkService.java) DB 커밋 후 목록 캐시를 비웁니다. 그 전에 이전 데이터를 읽은 요청이 뒤늦게 캐시를 채우면 해당 항목의 TTL(기본 60초) 동안 이전 정보가 남을 수 있습니다.

[실험 설계와 전체 결과](docs/verification/004-work-list-cache.md) · [측정 환경](docs/verification/004-work-list-cache/20261030T102740Z/environment.txt) · [k6 시나리오](loadtest/work_list.js) · [관리자 변경 검증](docs/verification/007-admin-works-genres.md)

## 2. 이어보기 충돌 시 최신 시청 위치 반환하기

휴대폰과 TV가 같은 시청 기록을 읽은 뒤 휴대폰에서 먼저 위치를 저장했다고 가정합니다. TV가 뒤늦게 이전 기록을 기준으로 저장하면 휴대폰에서 저장한 위치를 덮어쓸 수 있습니다.

1. **조회** — 각 기기는 시청 위치와 함께 마지막 저장 상태를 나타내는 번호(`version`)를 받습니다.
2. **저장** — 기기는 마지막으로 읽은 번호를 `expectedVersion`으로 보냅니다. DB에 있는 번호와 일치할 때만 조건부 `UPDATE` 한 번으로 위치를 바꾸고 번호를 1 올립니다.
3. **충돌** — 휴대폰이 먼저 저장하면 TV가 보낸 번호와 DB의 번호가 달라집니다. 서버는 휴대폰이 저장한 위치를 유지하고 TV에 `409 PROGRESS_CONFLICT`와 최신 위치·버전을 반환합니다.

아직 기록이 없으면 두 기기 모두 `expectedVersion`에 `null`을 보냅니다. 이때는 회원과 영상의 조합을 기본 키로 사용해 첫 기록이 하나만 생성되도록 했습니다.

### 저장에 실패한 기기가 이전 기록을 다시 받는 문제

같은 버전으로 10건을 동시에 저장하자 두 격리 수준 모두 한 건만 반영했습니다. 차이는 **충돌한 9건에 어떤 기록을 돌려줬는지**에서 나타났습니다.

| 저장 트랜잭션 격리 수준 | 충돌 후 다시 조회한 값 | 최신 버전 반환 검사 |
|---|---|---:|
| `REPEATABLE READ` | 트랜잭션이 처음 읽은 시점의 이전 기록 | 3회 중 0회 통과 |
| `READ COMMITTED` | 다른 요청이 커밋한 최신 기록 | 3회 중 3회 통과 |

이전 버전을 돌려주면 기기가 그 번호로 다시 저장할 때 충돌이 반복됩니다. 이 결과를 바탕으로 이어보기 저장 트랜잭션에 `READ COMMITTED`를 적용했습니다.

[저장 서비스](src/main/java/com/hj802/ott/progress/service/WatchProgressService.java) · [조건부 갱신 쿼리](src/main/java/com/hj802/ott/progress/repository/WatchProgressQueryRepository.java) · [동시성 테스트](src/integrationTest/java/com/hj802/ott/progress/WatchProgressIntegrationTest.java) · [격리 수준 비교 기록](docs/verification/006-watch-progress.md)

## 테스트와 CI

비공개로 개발한 프로젝트에서 개인 환경 정보와 측정 파일의 로그인 세션을 제거해 공개용으로 정리했습니다. 원본 Git 이력은 포함하지 않았습니다. [검증 기록](docs/README.md)에는 각 실험의 조건과 결과를 남겼습니다.

[첫 GitHub Actions 실행](https://github.com/Hj802/spring-ott-backend/actions/runs/50513836308)에서 통합 테스트 **170개가 모두 통과**했습니다. 실패·오류·건너뜀은 0건입니다. Testcontainers로 MySQL과 Redis를 실행했으며, 목록 캐시 테스트 6개와 분리한 [장애·복구 테스트](src/integrationTest/java/com/hj802/ott/catalog/WorkListCacheFallbackIntegrationTest.java) 1개가 포함됩니다.

**추가 검증 예정** — 기존 WSL2 환경에서 [Redis 테스트 20회 반복](docs/development.md#redis-통합-테스트-반복-실행)과 [예열 설정 수정 후 성능 재측정](loadtest/README.md)을 진행할 예정입니다. 위 성능 수치는 기존 측정값입니다. 당시 예열 설정은 초당 200건이었으나 실제 예열 요청률은 확인할 수 없습니다.

[GitHub Actions 워크플로](.github/workflows/ci.yml)는 PR과 `main` 푸시 시 포맷·정적 검사, 통합 테스트, 애플리케이션 빌드를 수행하도록 구성했습니다. k6 부하 테스트는 별도로 실행합니다.

```bash
./gradlew integrationTest    # 전체 통합 테스트
./scripts/check.sh           # CI와 동일한 전체 검사 및 빌드

# 기존 측정 파일에서 캐시 비교표 다시 계산
python3 loadtest/summarize.py docs/verification/004-work-list-cache/20261030T102740Z
```

## 로컬 실행

WSL2 Ubuntu 24.04에서 JDK 21, Python 3.11 이상, Docker Engine과 Compose v2를 준비합니다. Docker를 시작하고 프로젝트 루트에서 실행합니다.

```bash
# 폴더 또는 ZIP으로 받은 경우
[ -f .env ] || cp .env.example .env
./scripts/dev.sh
```

Git으로 복제한 경우에는 첫 줄의 환경 파일 복사 대신 `./scripts/setup.sh`를 실행하면 커밋 전 검사도 연결됩니다. [설치와 실행 권한 안내](docs/development.md#최초-설정)

[상태 확인](http://localhost:8080/actuator/health)에서 `status`가 `UP`이면 실행된 상태입니다. 기본 포트는 앱 `8080`, MySQL `3307`, Redis `6380`입니다. 빈 DB에서는 샘플 작품과 관리자 계정이 자동으로 생성되지 않습니다.

- **캐시 사용** — 기본값은 `CACHE_TYPE=none`입니다. 캐시를 켜려면 `.env`에서 `CACHE_TYPE=redis`로 변경하고 `./scripts/infra.sh --profile cache up -d --wait` 실행 후 앱을 다시 시작합니다.
- **종료** — 앱은 `Ctrl+C`로 종료합니다. `./scripts/infra.sh --profile cache down`으로 DB 데이터를 유지하면서 컨테이너를 내립니다.

[개발 환경과 문제 해결](docs/development.md) · [부하 테스트 실행 안내](loadtest/README.md) · [개발 규칙](CONTRIBUTING.md)

## 관련 문서

[API 설계](docs/design/api.md) · [DB 설계](docs/design/database.md) · [기술 선택 근거](docs/decisions/001-project-foundation.md) · [인증과 목록 검증](docs/verification/002-auth-and-catalog-list.md) · [상세·회차·재생 정보 검증](docs/verification/005-detail-and-playback.md) · [전체 문서](docs/README.md)
