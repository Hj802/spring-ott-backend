# OTT API 설계 v1

최초 설계 2026-10-29 · [DB 설계](database.md) · [구현 및 검증 현황](review.md)

**설계 35개 중 21개 구현** · 인증·회원 5개, 일반 사용자 7개, 관리자 작품·장르 관리 9개를 제공한다. 6.2절의 관리자 API 14개는 설계 단계다. HTTP 메서드와 경로를 한 쌍으로 세며 영상 파일 전송은 별도 범위다.

## 1. 접근과 데이터 처리

- 작품 조회부터 로그인이 필요하다. ‘공개’는 회원에게 노출할 작품·영상의 상태를 뜻한다. 관리 기능은 ADMIN으로 제한한다.
- 세션 쿠키로 인증하며 변경 요청에 CSRF 토큰을 요구한다. 조회 인자를 생략하면 기본값을 적용하고 잘못된 값은 400으로 거절한다.
- 작품 상세와 회차 목록은 따로 조회한다. 재생 정보에는 주소와 본인의 이어보기 위치·버전이 포함된다. 위치는 MySQL에 직접 저장한다.
- 관리자가 작품을 등록하면 초안으로 생성된다. 공개·보관 전환과 영상 파일 전송은 후속 설계다. 공개 영화의 파일 교체는 이 설계 범위에서도 제외한다.

## 2. 공통 요청·응답

- 로컬 개발은 HTTP를 사용한다. 동일한 HTTPS 출처에서 화면 `/`, API `/api`, 영상 `/media`를 제공하는 구성은 배포 계획이다.
- API JSON 이름은 camelCase, Content-Type은 application/json이다. JSON 본문이 필요한 요청에 다른 형식을 보내면 415다. 본문 없는 로그아웃/DELETE 요청에는 Content-Type을 요구하지 않는다.
- 알 수 없는 JSON 필드·조회 인자, 같은 조회 인자의 반복, 중복 JSON 속성, 깨진 JSON은 400이다. 내부 필드 userId, role, status, 소속 ID를 임의로 추가할 수 없다.
- API 인증 실패는 HTML 로그인 화면으로 리다이렉트하지 않는다. JSON 본문 1 MiB 초과 시 413을 반환하는 제한은 미구현이다.
- 성공은 응답 객체를 직접 반환한다. 204는 본문이 없다. API 오류는 아래 공통 객체를 사용한다.
- ID는 1 이상의 JSON 정수/경로 십진 정수, version은 0 이상의 정수다. DB BIGINT/Java Long 범위를 넘는 입력은 400이다. 브라우저는 정수 정밀도를 보존해야 하며 Number.MAX_SAFE_INTEGER를 넘는 값은 정밀도 보존 JSON 파서를 사용한다. 기존 목록 부하 실험에서는 브라우저의 큰 정수 처리까지 검증하지 않았다.
- 날짜는 YYYY-MM-DD, 시각은 UTC ISO 8601(`2026-10-29T12:00:00.000000Z`)이다. 시간 길이·위치는 정수 초다.
- 필수 필드 누락/null, 빈 숫자(`size=`), 정수가 아닌 숫자, 범위 초과는 400이다. 선택 필드의 생략과 명시적 null 규칙은 아래에 정의한다.
- 길이는 Unicode 코드 포인트 수로 검사한다. title/name은 앞뒤 공백 제거 후 검사한다. 소개는 내용을 보존하며 공백만 있는 값은 거절한다. 비밀번호는 공백 제거·대소문자 변경·정규화를 하지 않는다.
- API 응답에는 `Cache-Control: no-store`를 설정한다. 서버 내부에서는 `CACHE_TYPE=redis`일 때만 제목 검색어가 없는 `GET /api/works`의 0~4페이지를 캐싱한다. 장르·연도·유형·페이지·크기로 키를 구분하며 목록에 쿠키·CSRF·개인 정보를 담지 않는다. 기본 설정은 `none`, 캐시의 기본 TTL은 60초다.
- posterUrl은 같은 origin의 이미지 주소이며 없으면 기본 포스터 주소를 반환한다. storageKey/posterKey는 관리자 전용이다. kind는 MOVIE/SERIES, status는 DRAFT/PUBLISHED/ARCHIVED이며 정확한 대문자 값을 받는다.

### 공통 오류 응답

```json
{
  "code": "INVALID_REQUEST",
  "message": "요청 값을 확인해 주세요.",
  "errors": [],
  "current": null,
  "traceId": "서버가-생성한-추적-ID"
}
```

errors는 필드 오류가 없으면 빈 배열이다. 원문 비밀번호·토큰·쿠키·SQL·스택 추적은 응답/로그에 노출하지 않는다. current는 이어보기 충돌에서만 현재 기록을 담고 그 외 null이다.

| HTTP | code | 사용 상황 |
|---|---|---|
| 400 | INVALID_REQUEST | 형식·범위·알 수 없는 필드, 본문 참조 ID 오류 |
| 401 | AUTHENTICATION_REQUIRED | 보호된 경로에 유효한 로그인 없음 |
| 401 | INVALID_CREDENTIALS | 로그인 이름 또는 비밀번호 불일치, 메시지 통일 |
| 403 | FORBIDDEN | 로그인했지만 관리자 권한 없음 |
| 403 | CSRF_INVALID | CSRF 보호 대상 요청의 토큰 누락·오류 |
| 404 | NOT_FOUND | 경로의 자원 없음, 일반 사용자에게 숨겨진 자원 |
| 405 | METHOD_NOT_ALLOWED | 해당 경로에 허용되지 않는 메서드 |
| 409 | USERNAME_TAKEN / GENRE_NAME_TAKEN | 정규화·DB 비교 규칙에 따른 중복 |
| 409 | INVALID_STATE / RESOURCE_IN_USE | 관리 변경·삭제 조건 불충족 또는 잠금 충돌 |
| 409 | PROGRESS_CONFLICT | 이어보기 버전 충돌, current에 최신 기록 |
| 409 | ALREADY_AUTHENTICATED | 로그인한 세션으로 다시 회원가입/로그인 요청 |
| 415 | UNSUPPORTED_MEDIA_TYPE | JSON 본문의 Content-Type 오류 |
| 500 | INTERNAL_ERROR | 예상하지 못한 서버 오류 |
| 503 | DEPENDENCY_UNAVAILABLE | DB 연결 등 필수 데이터 접근 실패 |

**미구현 오류 계약** · 시즌·회차 번호 중복 및 본편 중복에 대한 409(`SEASON_NUMBER_TAKEN`, `EPISODE_NUMBER_TAKEN`, `MOVIE_VIDEO_EXISTS`)와 본문 용량 초과에 대한 413(`PAYLOAD_TOO_LARGE`)은 후속 설계다. [현재 오류 코드](../../src/main/java/com/hj802/ott/global/exception/ErrorCode.java)와 구분한다.

보호된 경로는 로그인 없음→401, 로그인했으나 ADMIN 부족→403을 입력 검증보다 우선한다. 권한을 통과한 상태 변경 요청은 CSRF 검사 후 입력·자원·업무 규칙을 검사한다. 비로그인 허용 POST(회원가입/로그인)도 CSRF가 없으면 403이다. Spring 필터 순서상 CSRF가 먼저 실패할 수 있으므로 공통 AccessDeniedHandler에서 인증·관리 권한 상태를 판별해 위 응답 우선순위를 적용한다. [인증 검증 기록](../verification/002-auth-and-catalog-list.md)에서 사례를 확인할 수 있다.

## 3. 로그인·쿠키·CSRF 계약

현재 Tomcat 메모리에 로그인 세션을 보관하므로 서버 재시작 후 로그인 유지와 여러 서버의 세션 공유를 지원하지 않는다. Redis는 작품 목록 캐시에만 쓴다. Spring Session과 Redis를 이용한 세션 공유는 확장 계획이다. 서버에서 로그아웃을 처리하기 위해 세션을 선택했으며 JWT와의 성능 비교는 하지 않았다.

| 항목 | 설정 |
|---|---|
| 이름 | `session_id` |
| 속성 | HttpOnly, SameSite=Lax, Path=/, Secure 기본 활성화(HTTP 개발용 local 프로필에서 해제) |
| Domain | 생략: 발급 호스트 한정 |
| Max-Age / Expires | 로그인 쿠키에 지정하지 않음. 브라우저 종료만으로 로그아웃이 보장된다고 설명하지 않음 |
| 서버 만료 | 세션에 접근한 요청 이후 유휴 30분. 절대 수명/동시 기기 제한은 첫 범위에서 두지 않음 |
| 로그인 성공 | 세션 ID 변경, SecurityContext 저장, 이전 CSRF 토큰 제거 |
| 로그아웃 성공 | 현재 세션 무효화, 같은 이름·경로의 쿠키 Max-Age=0, 화면의 토큰/회원 정보 폐기 |
| 로그인 유지 | remember-me 및 JWT access/refresh 토큰을 추가하지 않음 |

실제 유효 시간은 서버가 판단한다. 같은 쿠키를 공유하는 브라우저 탭에는 한 탭의 로그아웃이 함께 적용된다. 다른 세션은 유지된다. 공통 설정에서 Secure 쿠키를 사용하며 HTTPS 종단과 배포 환경에서의 동작은 별도로 검증해야 한다.

CSRF는 HttpSessionCsrfTokenRepository 기반으로 Spring Security에 맡긴다. JSON 로그인 컨트롤러에서 세션 고정 방지 전략과 SecurityContext 저장을 명시적으로 연결한다. 토큰 검증·세션 ID 생성을 직접 구현하지 않는다.

```text
GET /api/auth/csrf → 익명 세션 쿠키와 CSRF 토큰
POST /api/users + CSRF → 가입(자동 로그인 안 함)
POST /api/auth/login + 같은 세션의 CSRF → 로그인, 세션 ID 변경
GET /api/auth/csrf → 새 토큰
GET 목록/상세/재생 정보 → 세션 쿠키
PUT 위치 / 관리자 변경 / POST 로그아웃 → 세션 쿠키 + X-CSRF-TOKEN
```

CSRF 응답은 `{ "headerName": "X-CSRF-TOKEN", "token": "불투명한 값" }`이다. 화면은 token을 메모리에 보관하고 변경 요청의 헤더에 넣는다. HttpOnly 쿠키를 JavaScript로 읽지 않는다. 새로고침·로그인 성공·로그아웃 후 다음 로그인 전에 토큰을 다시 받는다. 유효한 세션의 단순 CSRF 오류는 다시 토큰을 받은 뒤 사용자의 동작을 재시도할 수 있으나 저장 요청을 자동으로 무한 재시도하지 않는다. 세션 만료 401이면 로그인 화면으로 이동하며 옛 위치 보고를 재로그인 후 자동 재전송하지 않는다.

인증 API:

| 메서드·주소 | 입력 | 성공 | 접근 |
|---|---|---|---|
| GET /api/auth/csrf | 없음 | 200 CsrfToken | 익명 허용 |
| POST /api/users | Credentials | 201 User, 로그인 안 됨 | 익명+CSRF |
| POST /api/auth/login | Credentials | 200 User + 세션 쿠키 | 익명+CSRF |
| POST /api/auth/logout | 본문 없음 | 204 | 로그인+CSRF |
| GET /api/me | 없음 | 200 User | 로그인 |

Credentials는 username/password를 모두 요구한다. username은 trim→ASCII 소문자 변환 후 `[a-z0-9_]{3,50}`로 검사한다. password는 15 코드 포인트 이상·UTF-8 72바이트 이하·NUL 없음이며 임의 절단하지 않는다. 숫자·특수문자 조합을 강제하지 않는다. 로그인에도 같은 형식 제한을 적용한다. User는 `{id, username, role}`만 반환한다. 가입 시 role은 서버가 USER로 지정한다. BCrypt 비용은 기본값을 성능 목표로 확정하지 않고 구현 환경에서 로그인 비용을 측정해 결정한다. 공개 서비스 배포 전 로그인 시도 제한 정책을 별도로 검증하며 부하 테스트에는 정책에 맞는 사전 준비 계정을 사용한다.

## 4. 조회 인자·검색·페이지

모든 페이지 목록은 `{items: [], page: 0, size: 20, hasNext: false}` 형식이다. size는 실제 행 수가 아닌 요청한 최대 개수다. 전체 개수는 반환하지 않는다. size+1개로 hasNext를 판단한다. 페이지 번호가 결과 범위를 넘어가도 200 빈 목록이다.

| 인자 | 생략 | 유효 범위·의미 |
|---|---|---|
| page | 0 | 0~2,147,483,647 정수, OFFSET 계산은 long 사용 |
| size | 20 | 1~100 정수 |
| q | 제목 조건 없음 | trim 후 1~200자. 제목의 문자 그대로 부분 일치, %, _는 LIKE 와일드카드로 해석하지 않음 |
| genreId | 장르 조건 없음 | 양의 ID. 형식이 맞지만 존재하지 않으면 200 빈 작품 목록 |
| year | 연도 조건 없음 | 1000~9999 정수. 작품 release_date가 해당 연도 1/1~12/31에 포함 |
| kind | 종류 조건 없음 | MOVIE 또는 SERIES |
| status | 관리자 목록에서 전체 상태 | DRAFT/PUBLISHED/ARCHIVED. 일반 목록에서 보내면 400 |

page/size는 모든 페이지 목록에 적용한다. q/genreId/year/kind는 작품 목록에만, status는 현재 관리자 작품 목록에서만 받는다. 관리자 영상 목록은 설계 단계다. 다른 인자는 400이다. 장르 목록은 이름순·동률 ID순, 회차 목록은 episodeNumber 오름차순이다. 작품 목록은 releaseDate DESC, id DESC이며 필터는 AND다. 날짜가 미래여도 status=PUBLISHED이면 노출된다. 예약 공개 기능은 없다. 공개일과 시스템 등록일을 혼동하지 않는다.

## 5. 일반 사용자 조회·재생 정보·이어보기

모두 로그인 필요. 401은 비로그인, 404는 경로 자원 없음/비공개다.

| 메서드·주소 | 인자/입력 | 200 응답 |
|---|---|---|
| GET /api/works | page,size,q,genreId,year,kind | `Page<WorkCard>`, 공개 작품만 |
| GET /api/works/{workId} | 없음 | WorkDetail |
| GET /api/seasons/{seasonId}/videos | page,size | `Page<VideoItem>`, 공개 작품의 공개 회차만 |
| GET /api/genres | page,size | `Page<Genre>`, 연결 작품이 없는 장르도 포함 |
| GET /api/videos/{videoId}/playback | 없음 | Playback, 작품과 영상 모두 공개 |
| GET /api/me/watch-progress | 인자 없음 | `{items: RecentItem[]}`, 최대 20개 |
| PUT /api/me/watch-progress/{videoId} | SaveProgress | Progress, 아래 계약 |

### 응답 객체

| 객체 | 필드 |
|---|---|
| Genre | id, name |
| WorkCard | id, title, posterUrl, kind |
| SeasonSummary | id, seasonNumber, title |
| WorkDetail | id, title, kind, synopsis, posterUrl, releaseDate, genres: Genre[], seasons: SeasonSummary[], movieVideo: {id,durationSeconds} 또는 null |
| VideoItem | id, episodeNumber, title, durationSeconds |
| Playback | videoId, durationSeconds, playbackUrl, resume: {positionSeconds,version} |
| Progress | videoId, positionSeconds, version |
| RecentItem | videoId, workId, workTitle, posterUrl, videoTitle, seasonNumber, episodeNumber, positionSeconds, durationSeconds |

영화 상세는 seasons=[]이며 공개 본편을 movieVideo로 반환한다. 공개 본편이 없으면 null이다. 드라마 상세는 movieVideo=null이고 현재 공개 회차가 하나 이상 있는 시즌만 번호순으로 반환한다. 시즌 공개 상태를 별도로 만들지 않는다. 부모 작품이 공개라면 공개 회차가 없는 시즌의 직접 조회도 200 빈 목록이며 미공개 회차 정보를 노출하지 않는다. 시즌 자체가 없거나 부모 작품이 비공개면 404다.

RecentItem의 seasonNumber/episodeNumber는 영화에서 null이다. 최근 목록은 공개 여부를 필터링한 후 last_watched_at DESC, video_id DESC 순서로 20개를 가져온다. 완료한 영상도 포함하고 드라마의 다른 회차를 별도 항목으로 표시한다. 마지막 시청 시각은 정렬에만 사용하고 첫 응답에는 넣지 않는다. 진행 막대는 positionSeconds/durationSeconds로 계산한다. GET 요청은 진행 위치·마지막 시청 시각을 변경하지 않는다.

### 이어보기 저장

SaveProgress는 `{ "positionSeconds": 725, "expectedVersion": 3 }`이다. 두 필드 모두 필수다. positionSeconds는 0~영상 길이, expectedVersion은 최초 생성에만 null이며 이후 0 이상이다. 존재하지 않거나 비공개 영상은 404, 위치 길이 초과는 400이다.

- 최초 null: INSERT, 성공 version=0. 이미 기록이 있으면 409.
- 기존 버전: `WHERE user_id=? AND video_id=? AND version=?` 조건부 UPDATE, version+1. 영향 행 0이면 409. 별도 조회 후 무조건 UPDATE하지 않는다.
- 성공은 생성·갱신 모두 200 Progress다. 보호된 다른 회원의 ID를 입력받지 않는다.
- 충돌 응답 code=PROGRESS_CONFLICT, current={videoId,positionSeconds,version}. 기대 버전이 있는데 기록이 없으면 current=null이다. 플레이어는 현재 상태를 다시 읽고 사용자 동작에 맞춰 판단하며 자동으로 과거 위치를 덮어쓰지 않는다.
- 응답 유실 후 같은 버전으로 재전송하면 이미 성공한 요청도 409일 수 있다. 무조건 증가시키지 않으므로 같은 보고가 중복 적용되지 않는다. 재조회 후 새 보고를 준비한다.
- **클라이언트 설계** · 보고 주기는 서버에서 강제하지 않는다. 플레이어는 영상당 위치 저장 요청을 하나씩, 재생 중 5초 간격으로 보낸다. 일시정지 중에는 주기 보고를 멈추고 일시정지/탐색 완료 시 현재 위치를 한 번 보고한다. 종료 시 전송은 최선 노력이며 마지막 수 초는 남지 않을 수 있다.
- MySQL 커밋 후에만 성공을 반환한다. write-back은 수락·유실·동시성 계약을 다시 검토하는 후속 단계다.

Playback 예시:

```json
{
  "videoId": 201,
  "durationSeconds": 3000,
  "playbackUrl": "/media/videos/201",
  "resume": {"positionSeconds": 720, "version": 3}
}
```

기록이 없으면 resume={positionSeconds:0,version:null}이다. 최근 목록의 위치를 그대로 확정하지 않고 재생 시작 때 이 최신 응답을 사용한다.

현재 [재생 정보 서비스](../../src/main/java/com/hj802/ott/playback/service/PlaybackService.java)가 반환하는 `playbackUrl`은 예정된 미디어 경로다. 이 저장소만으로 영상 바이트를 내려받을 수 없다.

### 미디어 전송 설계 (미구현)

재생 URL을 받았다는 사실 자체를 접근 권한으로 간주하지 않는다. `/media/videos/{videoId}`의 GET/HEAD마다 로그인 및 작품·영상 공개 상태를 확인한다. 같은 origin 쿠키를 사용하므로 일반 video 요소의 Range 요청에도 인증을 적용할 수 있다.

목표 구현은 Nginx가 이 경로의 권한 확인을 Spring에 위임하고, 허용 시 Spring이 검증된 storage_key로 `X-Accel-Redirect`를 반환해 Nginx의 `internal` 미디어 경로에서 파일을 전송하는 구성이다. 파일 바이트는 Spring이 전송하지 않는다. 내부 경로의 외부 직접 접근을 막고 Range/206, 잘못된 Range/416, HEAD를 통합 검증한다. 미로그인 401, 비공개/없는 영상 404이며 302 로그인 리다이렉트는 없다. Nginx 자체 오류 본문에는 API JSON 형식을 강제하지 않는다.

로그아웃/보관 이후의 새 미디어 요청은 차단한다. 이미 내려받았거나 전송 중인 영상 바이트까지 회수할 수 있다고 설명하지 않는다. 영상 URL은 응답/브라우저 메모리에 둘 수 있지만 세션 없는 영구 공개 링크를 만들지 않는다.

## 6. 관리자 API

모든 경로는 ADMIN 권한이 필요하고 변경 요청에는 CSRF 토큰이 필요하다. 경로에 지정한 자원이 없으면 404, 본문에 존재하지 않는 장르 ID가 있으면 400이다.

### 6.1 구현한 작품·장르 관리 API 9개

| 메서드·주소 | 입력 | 성공 응답 |
|---|---|---|
| POST /api/admin/works | CreateWork | 201 {id,status}, Location: /api/admin/works/{id} |
| GET /api/admin/works | page,size,q,genreId,year,kind,status | 200 `Page<AdminWorkCard>` |
| GET /api/admin/works/{workId} | 없음 | 200 AdminWorkDetail |
| PATCH /api/admin/works/{workId} | UpdateWork | 200 AdminWorkDetail |
| DELETE /api/admin/works/{workId} | 없음 | 204 |
| POST /api/admin/genres | {name} | 201 Genre |
| PATCH /api/admin/genres/{genreId} | {name} | 200 Genre |
| DELETE /api/admin/genres/{genreId} | 없음 | 204 |
| PUT /api/admin/works/{workId}/genres | {genreIds} | 204 |

| 객체 | 필수 필드 | 선택 필드 |
|---|---|---|
| CreateWork | title, kind, synopsis, releaseDate | posterKey(null 기본), genreIds([] 기본) |
| UpdateWork | 최소 한 필드 | title, synopsis, releaseDate, posterKey만 허용 |

- 제목 1~200자, 소개 1~10,000자, 장르 이름 1~50자다. releaseDate는 1000-01-01~9999-12-31의 실제 날짜다.
- posterKey는 1~512자의 상대 키다. ASCII 영숫자로 시작하고 영숫자·밑줄·하이픈·점·슬래시만 허용한다. 빈 경로 조각, `.`과 `..` 조각, 백슬래시와 URL 인코딩은 거절한다.
- genreIds는 최대 50개의 서로 다른 양의 ID 배열이다. null/중복/존재하지 않는 ID는 400. 빈 배열은 연결 없음이다. 장르 생성 없이 기존 ID만 연결한다.
- PATCH는 생략한 필드를 유지한다. posterKey는 null로 제거할 수 있다. 필수 열의 null, 빈 객체, kind·status·genreIds 등 허용하지 않은 필드는 400이다. 보관 작품의 제목과 소개도 수정할 수 있다.
- 작품과 장르 연결은 하나의 트랜잭션에서 등록한다. 이후에는 PUT으로 장르 연결 전체를 교체한다.
- 시즌·영상이 없는 DRAFT 작품만 삭제할 수 있다. 장르 연결은 함께 제거한다. 장르는 연결된 작품이 없을 때만 삭제한다. 삭제 조건 위반은 409, 이미 삭제한 자원을 다시 요청하면 404다.
- 작품 변경 시 작품 행을 먼저 잠그고 연결할 장르 행은 ID 순으로 잠근다. 관리 변경에는 READ COMMITTED를 사용한다. 교착 상태나 잠금 대기 시간 초과는 409 INVALID_STATE로 처리한다. 관리자 편집에 별도 버전 검사는 없으므로 같은 필드의 나중 수정이 먼저 저장한 값을 덮어쓸 수 있다.
- 공개 작품의 정보 수정이나 장르 연결 교체가 커밋되면 목록 캐시 전체를 비운다. 캐시 무효화 실패 또는 이전 조회의 늦은 캐시 저장으로 오래된 값이 TTL까지 남을 수 있다. [관리자 변경 검증](../verification/007-admin-works-genres.md)

**관리자 응답** · 작품 상세에는 시즌과 영화 본편 정보가 포함될 수 있다. 시즌·영상 자체를 수정하는 API는 6.2절의 설계에 해당한다.

- AdminWorkCard = WorkCard + status, releaseDate.
- AdminWorkDetail = id, kind, title, synopsis, posterKey(nullable), posterUrl, releaseDate, status, genres: Genre[], seasons: AdminSeason[], movieVideo: AdminVideo 또는 null, createdAt, updatedAt. 모든 상태의 자식을 포함하며 회차 전체는 포함하지 않는다.
- AdminSeason = id, workId, seasonNumber, title, synopsis(nullable), releaseDate(nullable). seasons 배열은 번호순이다.
- AdminVideo = id, workId, seasonId(nullable), episodeNumber(nullable), title, durationSeconds, storageKey, status, createdAt, updatedAt.

### 6.2 설계 단계의 관리자 API 14개 (미구현)

아래 경로와 입력 제한, 상태 전이, 영상 파일 검증 및 삭제 규칙은 후속 구현 기준이다.

| 메서드·주소 | 입력 | 성공 응답 |
|---|---|---|
| POST /api/admin/works/{workId}/publish | 없음 | 204 |
| POST /api/admin/works/{workId}/archive | 없음 | 204 |
| POST /api/admin/works/{workId}/seasons | CreateSeason | 201 {id,seasonNumber}, Location: /api/admin/seasons/{id} |
| GET /api/admin/seasons/{seasonId} | 없음 | 200 AdminSeason |
| PATCH /api/admin/seasons/{seasonId} | UpdateSeason | 200 AdminSeason |
| DELETE /api/admin/seasons/{seasonId} | 없음 | 204 |
| GET /api/admin/seasons/{seasonId}/videos | page,size,status | 200 `Page<AdminVideo>` |
| POST /api/admin/seasons/{seasonId}/videos | CreateEpisode | 201 {id,status}, Location: /api/admin/videos/{id} |
| POST /api/admin/works/{workId}/videos | CreateMovieVideo | 201 {id,status}, Location: /api/admin/videos/{id} |
| GET /api/admin/videos/{videoId} | 없음 | 200 AdminVideo |
| PATCH /api/admin/videos/{videoId} | UpdateVideo | 200 AdminVideo |
| DELETE /api/admin/videos/{videoId} | 없음 | 204 |
| POST /api/admin/videos/{videoId}/publish | 없음 | 204 |
| POST /api/admin/videos/{videoId}/archive | 없음 | 204 |

| 객체 | 필수 필드 | 선택 필드 |
|---|---|---|
| CreateSeason | seasonNumber, title | synopsis(null 기본), releaseDate(null 기본) |
| UpdateSeason | 최소 한 필드 | seasonNumber, title, synopsis, releaseDate만 허용 |
| CreateMovieVideo | title, durationSeconds, storageKey | 없음 |
| CreateEpisode | episodeNumber, title, durationSeconds, storageKey | 없음 |
| UpdateVideo | 최소 한 필드 | title, episodeNumber(회차만), durationSeconds, storageKey만 허용 |

- 시즌·회차 번호는 1~32,767, 영상 길이는 1~2,147,483,647초다. 제목·소개·날짜의 범위는 작품과 같으며 시즌 소개와 공개일은 null을 허용한다. storageKey는 posterKey와 같은 상대 키 규칙을 따른다.
- 소속 작품·시즌은 변경할 수 없다. 공개 이력이 있는 영상의 storageKey·durationSeconds 변경은 409다.
- 영화 본편 생성은 MOVIE 작품에서만 가능하며, 보관 상태를 포함한 기존 본편이 있으면 MOVIE_VIDEO_EXISTS다. 영화 본편 교체/판본 관리는 후속 기능이다. SERIES에는 시즌 경로로 회차를 생성한다. 경로는 존재하지만 종류가 잘못되면 INVALID_STATE 409다.
- 영상 등록 API는 미디어 메타데이터만 받는다. 실제 파일 준비는 운영자가 사전 수행한다. 영상 공개 시 검증된 저장소에서 파일 존재·읽기 가능·길이 일치를 확인한다. 파일 누락/불일치는 INVALID_STATE 409, 확인 서비스 장애는 503이며 공개하지 않는다.

#### 공개·보관 상태 전이 계획

```text
DRAFT --publish--> PUBLISHED --archive--> ARCHIVED
                        ^                   |
                        +------publish------+
```

- 생성 상태는 DRAFT. DRAFT로 되돌리는 API는 없다. DRAFT의 archive는 409다.
- 이미 PUBLISHED인 자원 publish, 이미 ARCHIVED인 자원 archive는 204로 처리한다. 최초 성공 후 응답 유실에 따른 같은 동작 재시도가 가능하다. 다른 상태 변경이 사이에 발생하면 현재 상태 기준으로 재검사한다.
- 영상 공개는 파일 검증을 거친다. 부모 작품이 DRAFT/ARCHIVED여도 영상 준비를 위해 PUBLISHED로 만들 수 있다. 부모까지 PUBLISHED인 경우에만 일반 노출한다.
- 작품 공개는 영화 본편 정확히 하나가 PUBLISHED, 드라마 회차 최소 하나가 PUBLISHED일 때 가능하다. 장르/포스터는 공개 필수 조건이 아니다. 기본 포스터를 허용한다.
- 작품 archive는 하위 영상 상태를 일괄 변경하지 않고 부모의 노출만 막는다.
- 공개 작품의 마지막 공개 영상 archive 시 같은 트랜잭션에서 부모 작품도 ARCHIVED로 전환한다. 상태 응답이 없는 204 계약을 유지하며 관리 화면은 작업 후 작품 상세를 재조회한다. 영상만 재공개해도 작품이 자동 공개되지는 않는다.
- 시즌·영상 변경과 상태 전이도 부모 작품 행을 잠근 뒤 같은 트랜잭션에서 검증할 계획이다.

#### 영상과 시즌 삭제 계획

시청 기록이 없는 초안 영상과 영상이 없는 시즌만 삭제하도록 제한한다. 공개·보관 영상의 물리 삭제와 하위 데이터의 연쇄 삭제는 허용하지 않는다.

## 7. 검증 범위

인증·보안 필터, 조회, 이어보기 충돌, 관리자 작품·장르 변경과 목록 성능은 [검증 기록](../README.md)에 단계별로 정리했다. [검증 현황](review.md)에서 실험으로 확인한 범위와 미구현 기능을 구분한다. 변경된 Redis 통합 테스트와 성능 측정 스크립트는 기존 WSL2 환경에서 다시 검증할 예정이다.

## 8. 참고

- [Spring Security CSRF](https://docs.spring.io/spring-security/reference/servlet/exploits/csrf.html): 세션 기반 토큰, SPA의 로그인/로그아웃 후 토큰 갱신.
- [Spring Security 비밀번호 저장](https://docs.spring.io/spring-security/reference/features/authentication/password-storage.html): PasswordEncoder 및 비용 조정.
- [OWASP 인증](https://cheatsheetseries.owasp.org/cheatsheets/Authentication_Cheat_Sheet.html): 비밀번호 길이와 인증 오류 처리.
- [OWASP 비밀번호 저장](https://cheatsheetseries.owasp.org/cheatsheets/Password_Storage_Cheat_Sheet.html): BCrypt 72바이트 제한.
- [Nginx proxy 문서](https://nginx.org/en/docs/http/ngx_http_proxy_module.html#proxy_ignore_headers): X-Accel-Redirect를 통한 내부 경로 전환.
