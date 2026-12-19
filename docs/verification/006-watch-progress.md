# 이어보기 저장·최근 목록 검증 기록

2026-10-30. [API 설계](../design/api.md) 5절 "이어보기 저장"과 최근 시청 목록을 구현하고 실제 MySQL 통합 테스트로 확인한 기록이다. 저장은 MySQL에 직접 커밋한 뒤 응답한다. 이어보기 쓰기 부하 측정과 write-back 도입 검토는 후속이다. [기존 부하 실험](004-work-list-cache.md)은 작품 목록 조회만 측정했다.

## 구현한 API

| API | 동작 |
|---|---|
| `PUT /api/me/watch-progress/{videoId}` | `{positionSeconds, expectedVersion}`. 첫 저장(`null`)은 INSERT로 version 0, 이후는 조건부 UPDATE로 version+1. 성공은 200 `{videoId, positionSeconds, version}` |
| `GET /api/me/watch-progress` | 본인의 공개 작품·영상 기록을 `last_watched_at DESC, video_id DESC`로 최대 20개 |

- 소유자는 로그인 세션에서만 정한다. 요청에 회원 ID를 받지 않는다(`userId` 필드는 400).
- 충돌은 409 `PROGRESS_CONFLICT`이며 `current`에 최신 기록을 담는다. 기대 버전이 있는데 기록이 없으면 `current=null`이다.
- 없는·비공개 영상은 404, 영상 길이를 넘는 위치는 400이다. 뒤로 돌린 작은 위치도 저장한다. 영상 끝(길이와 같은 위치)도 허용한다.
- 변경 요청이므로 로그인과 CSRF 헤더가 필요하다.

## 동시성 설계

- **첫 저장**: 미리 조회하지 않고 INSERT한다. 두 요청이 동시에 첫 저장을 하면 기본키가 하나를 거절(MySQL 1062)하고, 그 요청은 새 트랜잭션에서 최신 기록을 읽어 409로 응답한다.
- **이후 저장**: `UPDATE ... SET version = version + 1 WHERE user_id=? AND video_id=? AND version=?` 한 문장이다. 영향 행이 0이면 409. 조회 후 무조건 UPDATE하지 않으므로, 같은 버전의 요청 중 먼저 커밋된 하나만 반영된다.
- **격리 수준**: 저장 트랜잭션은 READ COMMITTED다. 조건부 UPDATE가 실패한 뒤 같은 트랜잭션에서 읽는 최신 기록은 승자가 커밋한 값이어야 하기 때문이다.

### 격리 수준 실험

동시성 테스트에 "충돌 응답 9건이 모두 승자의 version 1을 담는다"는 검사를 넣고, READ COMMITTED 설정을 임시로 지워 MySQL 기본(REPEATABLE READ)으로 같은 테스트를 3회씩 실행했다.

| 격리 수준 | 같은 버전 동시 저장 10건 | 동시 첫 저장 10건 |
|---|---|---|
| READ COMMITTED | 3/3 통과: 성공 1, 충돌 9, 충돌의 `current.version`=1 | 3/3 통과 |
| REPEATABLE READ | **3/3 실패**: 충돌 응답의 `current.version`이 1이 아닌 **0** | 3/3 통과 |

REPEATABLE READ에서는 트랜잭션의 첫 읽기(영상 공개 확인) 시점 스냅샷이 유지돼, UPDATE가 실패한 뒤의 조회도 승자가 커밋하기 전 값(version 0)을 돌려줬다. 저장 자체는 두 경우 모두 하나만 반영돼 데이터는 맞았지만, 클라이언트가 받은 `current`가 틀려 다음 저장도 충돌하게 된다. 첫 저장 경로는 실패한 INSERT가 롤백된 뒤 새 트랜잭션에서 읽으므로 격리 수준과 관계없이 통과했다. 실험 후 설정을 되돌리고 전체 검사를 다시 통과시켰다.

## 테스트

`WatchProgressIntegrationTest` 24개. 전체 통합 테스트 96개 통과(`./scripts/check.sh`).

- 첫 저장 version 0 → 1 → 2, 뒤로 돌린 위치 저장, 영상 길이와 같은 위치 허용.
- 오래된 버전 409와 `current`, DB 값 불변. 성공 후 같은 요청 재전송도 409로 중복 반영 없음.
- 기록이 있는데 `null`로 다시 첫 저장 → 409. 기록 없이 버전 지정 → 409 `current=null`.
- 동시 저장 10건(같은 버전)과 동시 첫 저장 10건: 각각 성공 1, 충돌 9, 충돌의 `current`가 최신 값.
- 다른 회원의 같은 영상 기록은 영향을 받지 않음.
- 초안 회차·보관 작품 영상·없는 영상 404, 길이 초과 400, 이때 기록이 생기지 않음.
- 잘못된 본문 14가지: 필드 누락, `positionSeconds`의 null·문자열·소수·음수·int 초과, `expectedVersion`의 음수·문자열·Long 초과, 알 수 없는 필드, 중복 키, 배열, 깨진 JSON → 400이며 기록이 생기지 않음. `text/plain` 415, CSRF 없음 403, 비로그인 401, 잘못된 경로 ID 400.
- 최근 목록: 같은 시각은 큰 영상 ID가 먼저, 더 최근이지만 비공개인 기록이 자리를 차지하지 않음, 다른 회원 기록 제외, 완료한 영상 포함, 영화의 시즌·회차 번호 null, 25개 중 최근 20개, SQL 1개, 조회 후 기록 불변, 조회 인자 400.

생성된 최근 목록 SQL은 `watch_progress`에서 `videos`·`works`를 조인하고 `seasons`를 LEFT JOIN한 뒤 공개 조건을 걸고 정렬·LIMIT 20을 적용한다. 실행 계획(`ix_watch_progress_recent` 사용 여부)은 측정하지 않았다.

## 테스트 중 고친 것

처음 실행에서 정상 저장이 모두 400이었다. Spring Security 테스트 도구의 `csrf()`가 토큰을 `_csrf` 조회 인자로 넣었고, 계약대로 모르는 조회 인자를 거절했기 때문이다. 실제 클라이언트는 `X-CSRF-TOKEN` 헤더를 쓰므로 테스트를 `csrf().asHeader()`로 바꿨다. 폼 방식으로 `_csrf`를 보내는 클라이언트는 이 API에서 400이 된다.

## 한계·후속

- 5초 간격 위치 보고의 DB 쓰기 부담은 측정하지 않았다. C의 동시 시청자 시나리오(목록 + 위치 저장)를 Spring 계약(CSRF 헤더, expectedVersion)에 맞춘 k6 어댑터로 옮겨 직접 저장 기준을 측정한 뒤 write-back 필요성을 판단한다.
- 저장 시각은 서버가 요청을 수락한 시각(UTC, 마이크로초)이며 실제 시청 이벤트 시각이 아니다.
- 영상 공개 확인과 UPDATE 사이에 영상이 보관되는 경쟁은 막지 않는다. 기록은 FK로 유효하며 최근 목록에서 공개 조건으로 숨겨진다.
