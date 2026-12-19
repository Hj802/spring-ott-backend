# DB·API 흐름 검토

2026-10-29. 대상: [api.md](api.md), [database.md](database.md), [schema.sql](schema.sql).

1~3절은 최초 설계 흐름이며, 실제로 실행한 테스트는 4절의 근거 문서에서 확인할 수 있다. [현재 구현 범위](../README.md)와 대조해 미구현 단계에 표시를 붙였다.

## 1. 일반 사용자 흐름

1. GET /api/auth/csrf → 익명 세션과 토큰 준비.
2. POST /api/users → username/password를 검증하고 USER 생성, 201. 자동 로그인하지 않음.
3. POST /api/auth/login → CSRF·비밀번호 검증, 세션 ID 변경, 200 User.
4. GET /api/auth/csrf → 로그인 후 새 토큰 준비.
5. GET /api/works?page=0&size=20&genreId=1&year=2026&kind=SERIES&q=달 → 공개 작품 AND 검색, WorkCard 목록. size+1로 hasNext 판단.
6. GET /api/works/1 → 작품 소개·장르·공개 회차가 있는 시즌 목록. 회차 전체는 없음.
7. GET /api/seasons/10/videos → 공개 회차 목록, episodeNumber 순.
8. GET /api/videos/201/playback → 미디어 주소·현재 위치·버전. 기록 생성/갱신 없음.
9. **미구현** · GET /media/videos/201 + Range → 권한 재확인 후 Nginx가 206 전송. Spring은 파일 바이트를 보내지 않음.
10. PUT /api/me/watch-progress/201 + CSRF, expectedVersion=null → 첫 INSERT version=0. 이후 저장할 때마다 버전이 1씩 증가한다. 5초 보고 주기는 클라이언트 설계다.
11. 뒤로 탐색한 위치도 작은 값으로 저장. 영상 길이 초과는 400.
12. GET /api/me/watch-progress → 공개된 최근 20개. 실제 재생 시 playback으로 최신 상태 확인.
13. POST /api/auth/logout + CSRF → 현재 세션 무효화/쿠키 제거. 이후 보호된 API는 401이다. 미디어 요청 차단은 후속 설계다. 다른 기기 세션은 유지.

영화 경로는 6번 상세의 movieVideo.id를 이용해 8번으로 이동하며 시즌/회차 번호는 null이다.

## 2. 관리자 흐름

1. 운영 절차로 ADMIN 계정을 준비. 공개 회원가입의 role 입력은 400.
2. CSRF·로그인·토큰 갱신 후 POST /api/admin/genres로 장르 생성.
3. POST /api/admin/works로 SERIES 초안과 장르 연결을 한 트랜잭션에 저장.
4. **후속 설계** · POST /api/admin/works/{workId}/seasons로 시즌 생성. MOVIE에는 409.
5. **후속 설계** · POST /api/admin/seasons/{seasonId}/videos로 회차 초안 생성. 경로의 시즌에서 work_id를 결정하며 DB 복합 FK로 교차 작품 연결도 방지.
6. **후속 설계** · 파일 준비 후 영상 publish → 파일 존재·길이 검증, 영상 PUBLISHED. 작품 DRAFT라 일반 조회는 여전히 404.
7. **후속 설계** · 작품 publish → 공개 회차 존재 검사, 작품 PUBLISHED. 이제 일반 사용자에게 노출.
8. **후속 설계** · 추가 시즌·회차는 DRAFT로 준비. 공개 회차 없는 시즌은 일반 작품 상세에 표시하지 않음.
9. PUT 작품 genres로 전체 연결 교체. 기존 장르만 사용하고 중복/없는 ID는 400. 사용 중 장르 삭제는 409.
10. **후속 설계** · 마지막 공개 회차 archive → 영상과 작품을 같은 트랜잭션에서 ARCHIVED. 기존 이어보기 행 유지.
11. **후속 설계** · 영상 재공개 후 작품도 별도로 재공개. 작품 archive는 영상 상태를 변경하지 않으므로 그대로 재공개 조건 검사 가능.
12. 시즌·영상이 없는 초안 작품을 삭제하면 장르 연결도 제거된다. 공개·보관 작품의 DELETE는 409다. 초안 영상과 빈 시즌의 삭제는 후속 설계다.

영화 본편 등록도 후속 설계다. 작품 경로로 본편을 하나 등록한다. 동시 본편 생성은 같은 작품 행 잠금으로 하나만 허용한다. 공개 후 본편 파일 교체는 첫 범위에 없다.

## 3. 이번 검토에서 보완한 사항

| 발견한 빈틈 | 결정 |
|---|---|
| 오류·입력 제한이 여러 곳에 흩어짐 | api.md에 35개 API 동작과 공통 규칙 통합 |
| 장르 선택·관리 수정 화면의 읽기 API 누락 | 공통 장르 목록, 관리자 시즌/영상 상세 추가 |
| 공개 회차 없는 시즌의 노출 기준 없음 | 일반 작품 상세에는 제외, 공개 부모의 직접 회차 조회는 빈 목록 |
| 마지막 공개 영상 보관 시 작품이 빈 채 공개될 수 있음 | 같은 트랜잭션에서 작품도 ARCHIVED |
| 영화 본편 하나 규칙과 수정본 새 영상 등록 설명 충돌 | 첫 버전의 공개 본편 교체 제외, 후속 미디어 판본 관리로 이동 |
| 상태를 초안으로 되돌리면 공개 이력을 잃을 수 있음 | DRAFT로 되돌리는 전이 없음. 공개/보관 파일은 불변 |
| PATCH의 null/생략 의미 불분명 | 생략은 유지, nullable 필드만 null로 제거, 빈 객체 거절 |
| 로그인 실패/만료와 CSRF 오류 응답 우선순위 불명확 | 보호 경로 인증·관리 권한 우선 계약 및 보안 핸들러 검증 명시 |
| 재생 주소만 발급하면 직접 파일 접근이 우회될 수 있음 | media GET/HEAD마다 확인, Nginx internal 경로로 전송 |
| 세션 종료와 이미 전송 중인 영상의 관계 모호 | 새 요청만 차단, 이미 전송된 바이트 회수는 보장하지 않음 |
| DB 시청 기록의 조합 유일성만으로 덮어쓰기 순서는 보장 안 됨 | expectedVersion 조건부 쓰기와 409, 응답 유실 시 재조회 |
| API 카드에는 장르가 없는데 DB 문서는 장르 일괄 조회를 강제 | 현재 카드 목록은 작품 조회 1개를 기준으로 정정 |

## 4. 기능별 검증 현황

‘확인’은 연결된 기록을 작성한 당시의 결과다. 한 행에 여러 조건이 있으면 검증한 사례와 남은 과제를 나누어 적었다.

| 영역 | 기록에서 확인한 내용 | 남은 과제 |
|---|---|---|
| [DB 기반](../verification/001-bootstrap.md) | Flyway V1 생성, 대표 FK·CHECK·UNIQUE 위반 | 설계의 모든 제약 위반 조합 검증 |
| [인증·입력](../verification/002-auth-and-catalog-list.md) | 회원가입, 비밀번호 경계, 로그인 시 세션 ID 변경, CSRF 재발급, 로그아웃, 401·403 | 실제 30분 만료, 브라우저 여러 탭·기기, 1 MiB 본문 제한 구현 |
| [목록·검색](../verification/002-auth-and-catalog-list.md) | 인자 누락·중복·범위, 정렬·검색, 250개 페이지 이동, SQL 수 | 브라우저의 큰 정수 처리 검증 |
| [기준 측정](../verification/003-list-baseline.md) | EXPLAIN ANALYZE와 연결 풀 크기별 처리량·지연 | 연결 풀 대기 시간 직접 수집 |
| [목록 캐시](../verification/004-work-list-cache.md) | 캐시 켬·끔 비교, TTL을 넘긴 측정, Redis 장애 시 DB 조회 | 기존 WSL2에서 변경한 [Redis 테스트 반복 실행](../development.md#redis-통합-테스트-반복-실행)과 [성능 재측정](../../loadtest/README.md) |
| [상세·재생 정보](../verification/005-detail-and-playback.md) | 영화·드라마 응답, 비공개 데이터 제외, 재생 URL과 위치 | 파일 전송 구현 후 직접 접근, HEAD·Range·206·416 검증 |
| [이어보기](../verification/006-watch-progress.md) | 첫 저장과 갱신 경쟁, 이전 버전 재전송, 뒤로 이동, 위치 경계 | 응답 유실·재로그인 등 플레이어 흐름, 주기적 저장 부하 |
| [관리자](../verification/007-admin-works-genres.md) | 작품·장르 변경 경합, 삭제 제한, 상태 필터, 캐시 무효화 | 교착 상태 재현, 시즌·영상 관리 및 공개·보관 구현 후 경합 검증 |

Redis 세션 공유는 아직 구현하지 않았다. 서버 재시작과 다중 서버에서의 로그인 유지, 로그아웃 전파는 세션 저장소를 도입한 뒤 검증한다.

## 5. 구현 범위 밖으로 명시한 것

회원 탈퇴/비밀번호 재설정/remember-me/MFA, 공개 영화 파일 교체, 관리자 편집 유실 감지, 미디어 업로드·변환, 시청 통계, 프로필·찜·평점·출연진, CDN/S3 배포는 후속이다. 외부 공개 배포 전 인증 시도 제한·운영 복구 설정은 추가 검증한다. 이어보기 write-back은 MySQL 직접 저장의 부하를 측정한 뒤 도입 여부를 판단한다.
