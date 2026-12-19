# 인증·작품 목록 검증 기록

2026-10-30. 회원가입·로그인·로그아웃과 작품·장르 목록 조회를 구현한 뒤 실제로 실행한 결과다. 성능 측정이 아니며 작품 상세·재생·이어보기·관리자 API는 포함하지 않는다.

## 환경과 명령

- 원본 개발 이력의 `f8837fc`에서 검증했다. [인증 처리](../../src/main/java/com/hj802/ott/user/controller/AuthController.java)와 [작품 목록 조회](../../src/main/java/com/hj802/ott/catalog/repository/WorkQueryRepository.java)는 현재 사본에서 확인할 수 있다.
- Windows 11 + WSL2 Ubuntu 24.04, OpenJDK 21.0.12.1(Ubuntu), Docker 29.1.3, MySQL 8.4.13(Testcontainers, `.env.versions` 고정 이미지).
- Spring Boot 4.1.2, Spring Security 7.1.2, Hibernate 7.4.13, Jackson 3.1.7, Querydsl 7.7.

```bash
./gradlew format
./scripts/check.sh          # 포맷·Checkstyle·통합 테스트·bootJar
```

결과: 통합 테스트 53개 통과(인증 흐름 21, 목록 26, 기반 6), 실패·건너뜀 0. 단위 테스트는 아직 없어 `test`는 NO-SOURCE다.

## 구현한 API

| API | 확인 내용 |
|---|---|
| `GET /api/auth/csrf` | 익명 세션 생성, `{headerName: X-CSRF-TOKEN, token}` 반환 |
| `POST /api/users` | 201 `{id, username, role}`, 자동 로그인 없음, 중복 409 |
| `POST /api/auth/login` | 200 User, 세션 ID 변경, 로그인 전 CSRF 토큰 폐기 |
| `POST /api/auth/logout` | 204, 세션 무효화, 쿠키 삭제, 비로그인 401 |
| `GET /api/me` | 로그인한 회원 정보 |
| `GET /api/works` | 공개 작품 목록, page·size·q·genreId·year·kind |
| `GET /api/genres` | 이름순·ID순 장르 목록, 연결 작품 없는 장르 포함 |

## 확인 범위

**인증 흐름(실제 Tomcat, `RANDOM_PORT`)**

- 세션 쿠키 이름 `session_id`, `Path=/; Secure; HttpOnly; SameSite=Lax`, Max-Age/Expires 없음. API 응답 `Cache-Control`에 `no-store` 포함.
- 가입 후에도 `/api/me`는 401. 로그인하면 세션 ID가 바뀌고, 로그인 전 세션 쿠키로는 401, 로그인 전 CSRF 토큰으로는 403 `CSRF_INVALID`.
- 로그인한 상태의 가입·로그인 요청은 409 `ALREADY_AUTHENTICATED`. 로그아웃 후 이전 쿠키로는 401.
- 틀린 비밀번호·없는 사용자는 같은 401 `INVALID_CREDENTIALS`와 같은 메시지. 비밀번호 앞뒤 공백을 제거하지 않음.
- 사용자명 trim·ASCII 소문자 정규화, 대소문자만 다른 중복 409 `USERNAME_TAKEN`. 켈빈 기호(U+212A)는 ASCII `k`로 바뀌지 않고 400.
- 비밀번호 경계: 한글 15자(45바이트)·한글 24자(72바이트)·이모지 15자(UTF-16 30단위) 허용. 14자, 한글 25자(75바이트), NUL, null은 400.
- 모르는 필드(`role`), 중복 JSON 키, 문자열 자리의 숫자, 뒤따르는 내용, 깨진 JSON, 빈 본문은 400이며 회원이 생성되지 않음. `text/plain`은 415.
- 응답 우선순위: 비로그인 보호 경로는 CSRF가 없어도 401, USER의 관리자 경로는 CSRF 유무와 관계없이 403 `FORBIDDEN`, 없는 경로 404, 허용되지 않은 메서드 405.

**목록(실제 MySQL, MockMvc + DB에서 읽은 로그인 사용자)**

- DRAFT·ARCHIVED 제외, `release_date DESC, id DESC`. 같은 공개일은 큰 ID가 먼저.
- size+1 조회로 hasNext 판단. 마지막 페이지·정확히 맞는 크기·범위 밖 페이지(999, 2147483647)는 hasNext=false, 범위 밖은 200 빈 목록.
- 제목 부분 검색과 trim, `%`·`_`의 리터럴 검색(`a_b`가 `axb`와 일치하지 않음), 두 장르를 가진 작품의 중복 없음, 없는 장르 200 빈 목록, 12/31·1/1 연도 경계, 종류, 네 조건 AND.
- 잘못된 인자 18가지(크기 0/101/빈 값/소수, 음수·문자·int 초과 페이지, 소문자 kind, 연도 범위, genreId 0·Long 초과, 빈·공백·201자 q, 일반 목록의 status, 모르는 인자, 반복 인자)는 400과 해당 field.
- 공개 작품 250개 + 초안 1개: size=100으로 3페이지를 읽어 250개가 순서대로 빠짐·중복 없이 반환되고 hasNext가 true, true, false. 기존 C 서버의 16KB 고정 버퍼로 약 200개부터 잘리던 문제에 대응하는 동작 확인이며, C와의 성능 비교는 아니다.
- Hibernate 통계로 목록 요청마다 준비된 SQL이 1개임을 확인(기본·전체 조건·페이지 이동·250개 각 페이지). 데이터가 작은 기능 테스트의 관찰이며 지연 시간은 측정하지 않았다.

실제 생성 SQL(전체 조건):

```sql
select w1_0.id, w1_0.title, w1_0.poster_key, w1_0.kind
from works w1_0
where w1_0.status=? and w1_0.title like ? escape '!'
  and exists(select 1 from work_genres wg1_0
             where wg1_0.work_id=w1_0.id and wg1_0.genre_id=?)
  and w1_0.release_date between ? and ? and w1_0.kind=?
order by w1_0.release_date desc, w1_0.id desc
limit ?, ?
```

## 실패와 수정

1. Q 타입의 경로 메서드를 메인 코드에서 쓰자 javac가 `org.jetbrains.annotations.Range`를 찾지 못한다는 경고를 냈고 `-Werror`로 실패했다. Querydsl 7.7 POM이 이 애너테이션을 provided(26.1.0)로 선언한 것이 원인이다. 경고를 끄지 않고 같은 버전을 `compileOnly`로 추가했다. 통합 테스트는 Testcontainers를 통해 이미 17.0.0이 있어 기존에도 컴파일됐다.
2. Jackson은 기본적으로 `{"username": 12345}`를 문자열 `"12345"`로 받아 201이 됐다. `allow-coercion-of-scalars: false`만으로는 막히지 않아 문자열 대상의 정수·실수·불리언 변환을 Fail로 지정했다.
3. 로그아웃 테스트가 `Max-Age=0`을 기대했으나 Tomcat은 `Expires=Thu, 01 Jan 1970 ...`으로 삭제 쿠키를 보냈다. 브라우저의 쿠키 삭제 효과는 같다고 판단해 테스트가 둘 중 하나를 확인하도록 바꿨다. HTTP 테스트에서 삭제 쿠키는 `Path=/; SameSite=Lax`만 갖고 HttpOnly·Secure는 붙지 않았다.

## 구현 중 정한 사항

- 로그아웃은 Spring Security 기본 LogoutFilter 대신 로그인이 필요한 컨트롤러로 구현했다. 기본 필터는 비로그인 요청에도 204를 반환해 계약(로그인+CSRF)과 다르다.
- 사용자명 중복은 사전 SELECT 없이 DB UNIQUE 위반(`uq_users_username`)을 409로 바꾼다. 동시 가입 경쟁도 같은 경로로 처리되지만 경쟁 상황 자체는 테스트하지 않았다.
- CSRF 실패를 판정할 때 공개 경로가 아니고 비로그인이면 401, 관리자 경로에서 ADMIN이 아니면 403 `FORBIDDEN`으로 바꾼다. 공개 경로 목록은 보안 설정과 이 판정이 같은 상수를 사용한다.
- posterUrl은 `/media/posters/{posterKey}`, 키가 없으면 `/images/default-poster.jpg`다. 실제 이미지 전달은 미디어 단계에서 구성한다.
- 목록 검색의 연도는 `YEAR(release_date)` 대신 날짜 범위로 비교한다. 인덱스 사용 여부는 실행 계획으로 아직 확인하지 않았다.
- `utf8mb4_0900_ai_ci` 때문에 제목 검색은 대소문자·악센트를 구분하지 않는다. 계약의 "문자 그대로"는 LIKE 기호를 와일드카드로 해석하지 않는다는 의미로 구현했다.

## 당시 미구현·미검증 범위

- 요청 본문 1 MiB 초과 413은 아직 구현하지 않았다.
- 입력 검사에 Bean Validation을 쓰지 않고 서비스·조회 인자 검사에서 직접 처리한다.
- BCrypt 비용은 기본값(10)이며 로그인 비용 측정 전이다. 로그인 시도 제한, ADMIN 계정 준비 절차, 세션 만료 30분의 실제 경과 테스트는 하지 않았다.
- 세션은 현재 Tomcat 메모리에 있다. Redis 세션·재시작 유지·서버 두 대 검증은 후속이다.
- 브라우저 화면, 개발 서버(`./scripts/dev.sh`)에서의 수동 확인, 개발용 테스트 데이터 준비는 하지 않았다.
- 이후 [003 기준 측정](003-list-baseline.md)에서 EXPLAIN ANALYZE, 깊은 OFFSET 비용, 캐시 없는 목록의 지연·처리량을 확인했다. 상세 조회와 이어보기 등 다음 단계의 결과는 [검증 기록 목록](../README.md)에서 확인할 수 있다.
