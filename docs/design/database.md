# OTT 핵심 기능 DB 설계 v1

작성일: 2026-10-29. 대상: MySQL 8.4, InnoDB.

[설계 DDL](schema.sql)과 [적용한 Flyway V1](../../src/main/resources/db/migration/V1__create_core_schema.sql)의 SQL 본문은 같다. [001](../verification/001-bootstrap.md)에서 초기 테이블 생성과 대표 제약을 확인했다. 테이블이 있어도 해당 데이터를 관리하는 API가 모두 구현된 것은 아니다. [API별 구현 범위](api.md)와 [검증 현황](review.md)을 함께 참고한다.

## 1. 기능 범위와 결정

회원 인증, 작품 목록·상세·검색, 회차 및 재생 정보 조회, 이어보기 저장·조회와 관리자 작품·장르 관리를 구현했다. 시즌과 영상은 조회할 수 있다. 관리자 시즌·영상 관리 및 공개·보관 전환은 후속 설계다.

- 계정 하나가 시청 기록의 소유자다. 프로필은 후속 확장이다.
- 영화는 작품 하나에 본편 하나, 드라마는 작품 하나에 여러 시즌과 회차를 둔다.
- 목록의 한 항목은 작품이다. 시청 위치의 대상은 재생 영상이다.
- 목록 검색은 제목, 장르 하나, 공개 연도, 영화/드라마 종류를 지원한다. 여러 조건은 AND로 결합한다.
- 장르는 작품 단위로 지정한다. 시즌·회차는 작품의 장르를 따른다.
- 시청 위치는 회원·영상마다 최신 값 하나를 보관한다. 뒤로 돌리면 작은 값으로도 갱신한다.
- 최근 본 영상은 회차별로 나온다. 드라마별로 한 장만 합치는 기능은 첫 범위에 포함하지 않는다.
- 시청시간 통계, 출연진 검색, 프로필, 찜, 평점, 예고편, 여러 화질·자막은 후속 범위다.
- Redis는 선택적 작품 목록 캐시로 사용한다. 로그인 세션은 서버 메모리에 두고 이어보기 위치는 MySQL에 직접 저장한다. Redis 세션 및 지연 쓰기(write-back)는 미구현이다.

## 2. 전체 관계

```mermaid
erDiagram
    users ||--o{ watch_progress : watches
    works ||--o{ videos : contains
    works ||--o{ seasons : groups
    seasons o|--o{ videos : groups_episodes
    videos ||--o{ watch_progress : resumes
    works ||--o{ work_genres : categorized
    genres ||--o{ work_genres : assigned
```

| 이름 | 한 행의 의미 | 별도 테이블이 필요한 이유 |
|---|---|---|
| users | 회원 한 명 | 인증 및 시청 기록의 소유자 |
| works | 영화 또는 드라마 작품 하나 | 목록·소개·포스터 등 공통 정보를 한 곳에서 관리 |
| seasons | 드라마의 시즌 하나 | 시즌별 번호·이름·소개와 회차 묶음을 관리 |
| videos | 실제 재생할 영화 본편 또는 회차 하나 | 파일·길이·이어보기의 대상 |
| genres | 관리자가 정의한 장르 하나 | 여러 작품이 공유하는 분류 |
| work_genres | 작품 하나에 장르 하나를 붙인 관계 | 장르 개수만큼 연결 행을 추가 |
| watch_progress | 회원 한 명의 영상 하나에 대한 현재 위치 | 매번 새 이력을 쌓지 않고 최신 상태를 관리 |

영화는 season_id와 episode_number가 NULL이다. 이는 영화에는 시즌·회차가 없다는 뜻이다. 모든 영상은 work_id를 가지므로 작품 소속은 항상 알 수 있다. 드라마 회차는 시즌과 작품 모두를 가리킨다. 두 소속이 다른 작품으로 어긋나지 않도록 복합 외래 키를 둔다.

예: 영화 작품 10 → 영상 100(시즌 없음). 드라마 작품 20 → 시즌 200(시즌 1) → 영상 201(1화), 202(2화). 시즌 2의 1화는 다른 season_id를 가지므로 허용한다.

## 3. 공통 저장 기준

- BIGINT ID는 Java Long과 대응한다. 독립 대상의 ID는 DB가 자동 발급하고 변경하지 않는다.
- 관계만 나타내는 work_genres와 watch_progress는 ID 두 개의 조합을 기본키로 사용한다.
- 필수는 NOT NULL이다. 선택 값만 NULL을 허용한다. 빈 문자열과 NULL은 다르다.
- 문자 인코딩은 utf8mb4, 일반 문자열 비교는 utf8mb4_0900_ai_ci로 정한다. 사용자명은 ASCII 대소문자 무시 비교로 중복을 막는다.
- 날짜만 필요한 공개일은 DATE, 시각은 DATETIME(6)이다. 모든 연결과 애플리케이션은 UTC를 사용하고 화면에서 한국 시간으로 변환한다.
- 길이와 위치 단위는 정수 초다. 파일은 DB에 넣지 않고 저장소 내 상대 키를 보관한다. 재생 정보 API는 영상 ID로 상대 경로를 만든다. Nginx를 통한 파일 전송은 후속 설계다.
- SQL strict mode와 외래 키 검사를 유지한다. Flyway로 스키마를 관리하고 JPA는 `validate`로 매핑을 검사한다.

## 4. 열 정의

### users — 회원

| 열 | 자료형 | 필수/기본값 | 의미 |
|---|---|---|---|
| id | BIGINT | 자동 발급 | 회원 식별 번호 |
| username | VARCHAR(50) | 필수·중복 금지 | 로그인 이름 |
| password_hash | VARCHAR(255) | 필수 | BCrypt로 만든 비밀번호 해시 |
| role | VARCHAR(10) | USER | USER 또는 ADMIN |
| created_at | DATETIME(6) | 현재 시각 | 가입 시각 |

서버는 사용자명을 소문자로 정규화하고 영문 소문자·숫자·밑줄 3~50자로 제한한다. 회원가입에서 role 입력은 받지 않는다. 최초 관리자 지정은 운영 절차로 수행한다. 해시는 API에 반환하지 않는다. 로그인 세션을 이 테이블에 넣지 않는다.

### works — 작품

| 열 | 자료형 | 필수/기본값 | 의미 |
|---|---|---|---|
| id | BIGINT | 자동 발급 | 작품 번호 |
| kind | VARCHAR(10) | 필수 | MOVIE 또는 SERIES |
| title | VARCHAR(200) | 필수 | 작품 제목, 동명 작품 허용 |
| synopsis | TEXT | 필수 | 작품 소개 |
| poster_key | VARCHAR(512) | 선택 | 포스터 상대 경로, 없으면 기본 이미지 |
| release_date | DATE | 필수 | 영화 개봉일 또는 시리즈 첫 공개일 |
| status | VARCHAR(12) | DRAFT | DRAFT / PUBLISHED / ARCHIVED |
| created_at | DATETIME(6) | 현재 시각 | 등록 시각 |
| updated_at | DATETIME(6) | 변경 시각 | 최근 수정 시각 |

공개 연도는 release_date에서 판단하므로 별도 연도 열을 중복 저장하지 않는다. 첫 버전은 공개일이 정해진 작품을 등록한다. 미정 공개일 지원이 필요해지면 별도로 설계한다.

### seasons — 시즌

| 열 | 자료형 | 필수/기본값 | 의미 |
|---|---|---|---|
| id | BIGINT | 자동 발급 | 시즌 번호(ID) |
| work_id | BIGINT | 필수 | 소속 작품 |
| season_number | SMALLINT | 필수·1 이상 | 화면에 보이는 시즌 순서 |
| title | VARCHAR(200) | 필수 | 시즌 이름, 예: 시즌 1 |
| synopsis | TEXT | 선택 | 시즌 소개 |
| release_date | DATE | 선택 | 시즌 첫 공개일 |

같은 작품의 season_number는 중복할 수 없다. 시즌 번호는 ID와 다르다. 특집 시즌 0은 첫 버전에 지원하지 않는다.

### videos — 재생 영상

| 열 | 자료형 | 필수/기본값 | 의미 |
|---|---|---|---|
| id | BIGINT | 자동 발급 | 영상 번호 |
| work_id | BIGINT | 필수 | 소속 작품 |
| season_id | BIGINT | 영화 NULL, 회차 필수 | 소속 시즌 |
| episode_number | SMALLINT | 영화 NULL, 회차 1 이상 | 시즌 내 회차 순서 |
| title | VARCHAR(200) | 필수 | 본편 또는 회차 제목 |
| duration_seconds | INT | 필수·양수 | 실제 미디어 길이 |
| storage_key | VARCHAR(512) | 필수 | 영상 파일의 상대 키 |
| status | VARCHAR(12) | DRAFT | DRAFT / PUBLISHED / ARCHIVED |
| created_at | DATETIME(6) | 현재 시각 | 등록 시각 |
| updated_at | DATETIME(6) | 변경 시각 | 최근 수정 시각 |

같은 시즌의 episode_number는 중복할 수 없다. 회차 정렬은 episode_number로 한다. ID 순서에 의존하지 않는다. 영상 상태를 따로 두어 공개된 드라마에 새 회차를 준비 상태로 추가할 수 있다.

### genres / work_genres — 장르와 연결

| 테이블.열 | 자료형 | 규칙 |
|---|---|---|
| genres.id | BIGINT | 자동 발급·기본키 |
| genres.name | VARCHAR(50) | 필수·중복 금지·공백만 있는 이름 금지 |
| work_genres.work_id | BIGINT | 필수·실제 작품 참조 |
| work_genres.genre_id | BIGINT | 필수·실제 장르 참조 |

연결 테이블의 기본키는 (work_id, genre_id)다. 장르 이름은 앞뒤 공백을 제거해서 저장한다. 관리 기능은 기존 장르 ID를 선택해서 연결하며 작품 저장 때 새 장르 이름을 자동 생성하지 않는다.

### watch_progress — 이어보기

| 열 | 자료형 | 필수/기본값 | 의미 |
|---|---|---|---|
| user_id | BIGINT | 필수 | 소유 회원 |
| video_id | BIGINT | 필수 | 재생한 영상 |
| position_seconds | INT | 필수·0 이상 | 재생 위치 |
| last_watched_at | DATETIME(6) | 필수 | 서버가 갱신을 수락한 시각 |
| version | BIGINT | 0 | 같은 기록의 동시 변경 충돌 감지 |

기본키는 (user_id, video_id)다. version은 누적 시청시간이 아니며 갱신 성공마다 1 증가한다. 화면에는 최근 20개만 보여도 나머지 행을 보관한다. 완료율은 위치/영상 길이로 계산하며 완료 여부 열은 저장하지 않는다.

## 5. DB와 서버가 지킬 규칙

| 규칙 | 보장 위치 |
|---|---|
| 사용자명·장르 이름 중복 금지 | DB UNIQUE |
| 같은 작품의 시즌 번호, 같은 시즌의 회차 번호 중복 금지 | DB UNIQUE |
| 작품·장르 및 회원·영상 조합 중복 금지 | DB 복합 기본키 |
| 연결 대상 존재 | DB 외래 키 |
| 회차의 작품과 시즌의 작품 일치 | DB (season_id, work_id) 복합 외래 키 |
| 시즌과 회차 번호가 둘 다 있거나 둘 다 없음 | DB CHECK |
| 위치 0 이상, 재생시간 양수, 허용된 상태 값 | DB CHECK |
| 시즌은 SERIES 작품에만 생성 | 서버 트랜잭션으로 검사 예정 |
| MOVIE는 시즌 없는 본편 최대 하나, SERIES 영상은 반드시 시즌 소속 | 서버 트랜잭션으로 검사 예정 |
| 위치가 실제 영상 길이 이하 | 서버 검증 |
| 공개된 작품과 영상만 회원에게 노출 | 조회·재생 정보 API에서 검사. 파일 접근 검사는 미구현 |

MySQL CHECK에서 다른 테이블의 값을 직접 검사할 수 없으므로 작품 종류와 자식 행 수 등은 서버 책임으로 명시한다. DDL만 실행하면 모든 업무 규칙이 보장된다고 주장하지 않는다.

### 현재 관리자 변경 처리

기존 작품을 수정하거나 삭제할 때는 작품 행을 `SELECT ... FOR UPDATE`로 잠근 뒤 상태를 확인한다. 연결할 장르 행은 ID 순서로 공유 잠금을 얻는다. 장르 삭제 시 해당 장르 행을 잠그고 연결 여부를 확인한다. [007](../verification/007-admin-works-genres.md)에 동시 요청 실험과 공개 작품 변경 후 목록 캐시를 비우는 동작을 기록했다.

### 시즌·영상 변경과 공개 조건 (미구현)

시즌·영상 생성·변경·삭제와 공개 상태 변경도 READ COMMITTED 트랜잭션에서 부모 작품 행을 먼저 잠근 뒤 검증할 계획이다. 영화 본편이 이미 있는지 같은 잠금 안에서 확인한다. 영상과 시즌의 소속은 고정하고 공개 이력이 있는 영상의 파일과 길이는 변경하지 않는다. 판본 교체는 후속 검토 대상이다.

영화는 공개 본편 정확히 하나, 드라마는 공개 회차 최소 하나가 있을 때 작품을 PUBLISHED로 전환한다. 공개 작품의 마지막 공개 영상을 보관하면 같은 트랜잭션에서 작품도 ARCHIVED로 전환한다. 공개 이력이 있는 영상은 물리 삭제하지 않는다. 신규 회차는 DRAFT로 추가할 수 있다. DRAFT→PUBLISHED→ARCHIVED→PUBLISHED 전이만 지원하며 DRAFT로 되돌리지 않는다. 관리자는 영상 준비를 위해 부모 작품이 DRAFT일 때도 영상을 먼저 PUBLISHED로 만들 수 있으나 부모까지 공개되어야 일반 사용자에게 노출된다.

## 6. 시청 위치 갱신 계약

- 회원 ID는 로그인 세션에서 가져온다. 요청 본문의 다른 회원 ID를 신뢰하지 않는다.
- 읽을 때 position_seconds와 version을 함께 반환한다. 기록이 없으면 위치 0, version은 null이다.
- 첫 저장은 INSERT로 version 0을 만든다. 동시 INSERT의 기본키 충돌은 기존 값을 반환하는 409로 처리한다.
- 이후 저장은 요청의 expectedVersion과 DB version이 같은 경우에만 위치·시각을 갱신하고 version을 1 증가시킨다.
- 두 기기가 같은 version으로 저장하면 먼저 성공한 요청 하나만 반영한다. 나머지는 409와 현재 상태를 받는다. 오래된 요청을 새 버전으로 무조건 재전송하지 않는다.
- 클라이언트 설계상 플레이어는 영상별로 저장 요청을 한 개씩 보내고 성공한 새 version을 다음 요청에 사용한다. 네트워크 타임아웃 시 최신 상태를 다시 읽어 다음 보고를 준비한다.
- 위치가 작아져도 허용한다. 최대 재생 위치를 보존하는 방식은 사용하지 않는다.
- last_watched_at은 서버 수락 시각이며 실제 시청 이벤트 시각과 동일하다고 가정하지 않는다. 일별 시청 통계에 사용하지 않는다.
- 저장 트랜잭션에는 READ COMMITTED를 사용한다. 조건부 UPDATE 실패 후 다른 요청이 커밋한 최신 기록을 읽어 반환하기 위한 선택이다. [격리 수준 비교와 동시 저장 실험](../verification/006-watch-progress.md)에서 두 격리 수준의 차이를 확인했다.
- MySQL 저장이 성공해야 성공 응답을 보낸다. write-back 도입 시 응답·충돌·유실 정책을 별도 설계하고 이 계약을 검증한다.

이 계약은 기존 C 테스트의 요청 본문과 다르다. 이후 비교용 k6 어댑터에서 인증, 영상 ID, expectedVersion을 맞추고 차이를 명시한다. 같은 시청자 수·보고 간격을 유지해도 요청 계약이 완전히 같다고 표현하지 않는다.

## 7. 조회와 인덱스

| 조회 | 기준 | 인덱스/처리 |
|---|---|---|
| 로그인 | username 일치 | users(username) UNIQUE |
| 작품 목록 | PUBLISHED, 공개일 최신순, 동률이면 ID 내림차순 | works(status, release_date DESC, id DESC) |
| 장르별 작품 | 장르 ID → 작품 ID | work_genres(genre_id, work_id) |
| 작품의 장르 | 작품 ID → 장르 ID | work_genres 기본키 |
| 작품의 시즌 | 작품 ID, 시즌 번호순 | seasons(work_id, season_number) UNIQUE |
| 시즌의 회차 | 시즌 ID, 회차 번호순 | videos(season_id, episode_number) UNIQUE |
| 영화 본편 | 작품 ID | videos(work_id) |
| 특정 영상 이어보기 | 회원 ID + 영상 ID | watch_progress 기본키 |
| 최근 시청 목록 | 회원 ID, 시각 내림차순, 동률이면 영상 ID 내림차순 | watch_progress(user_id, last_watched_at DESC, video_id DESC) |

DB가 외래 키 검사를 위해 필요한 인덱스도 DDL에 명시했다. 제목 부분 일치 검색은 처음에는 LIKE로 구현한다. 일반 인덱스만으로 부분 검색이 빨라진다고 가정하지 않는다. 검색 규모와 실행 계획을 보고 검색 방식 변경을 판단한다.

작품 목록은 page 0부터, size 기본 20·최대 100으로 제한한다. 정렬은 release_date DESC, id DESC로 고정한다. 첫 버전은 OFFSET 방식이며 깊은 페이지 성능과 조회 중 데이터 변경에 따른 중복/누락 가능성을 기록한다. 큰 데이터에서 커서 방식 전환을 비교한다.

목록은 장르 필터에 EXISTS를 사용해 작품 중복을 피한다. 전체 개수 조회 없이 size+1개로 hasNext를 계산한다. [목록 검증](../verification/002-auth-and-catalog-list.md)에서 DB 조회 시 SQL 1개, [캐시 검증](../verification/004-work-list-cache.md)에서 적중 시 SQL 실행과 DB 연결 획득이 모두 0회였다.

`CACHE_TYPE=redis`일 때 제목 검색어가 없는 공개 작품 목록의 0~4페이지를 캐싱한다. 공개 작품 정보나 장르 연결 변경이 커밋되면 목록 캐시를 비운다. 무효화 실패나 변경 전 조회 결과의 늦은 저장으로 이전 값이 해당 항목의 TTL(기본 60초) 동안 남을 수 있다.

최근 시청은 공개된 작품/영상으로 제한한 후 정렬·LIMIT 20을 적용한다. 먼저 20개를 가져온 뒤 비공개 항목을 제거해서 결과가 불필요하게 줄어들지 않게 한다. [최근 시청 목록](../verification/006-watch-progress.md)의 SQL 수는 확인했다. [실행 계획과 부하 측정](../verification/003-list-baseline.md)은 작품 목록을 대상으로 했다.

## 8. 삭제·상태 정책

- 모든 외래 키는 기본 RESTRICT/NO ACTION을 사용한다. 부모 삭제로 시청 기록이 조용히 연쇄 삭제되지 않게 한다.
- 작품 삭제는 시즌과 영상이 없는 초안에 한해 허용한다. 작품과 장르 연결을 같은 트랜잭션에서 제거한다. 작품에 연결된 장르는 삭제할 수 없다.
- 후속 설계에서는 공개 이력이 있는 작품·영상을 ARCHIVED로 숨기고 시청 기록을 보관한다. 시청 기록이 없는 초안 영상과 빈 시즌만 삭제할 수 있도록 제한한다.

- 회원 탈퇴 API는 첫 범위에서 보류한다. 향후 구현 시 시청 기록 삭제와 세션 폐기를 포함한 별도 트랜잭션·개인정보 처리 정책을 마련한다.

## 9. 확장 경로

- 프로필: profiles(user_id, ...) 추가 → 기존 회원마다 기본 프로필 생성 → 이어보기의 user_id를 profile_id로 이전. 기존 데이터의 소유권 이동이 필요하므로 단순 열 추가라고 설명하지 않는다.
- 출연진: people 및 work_cast(work_id, person_id, role_name 등) 추가. 장르와 같은 다대다 관계지만 배역 정보는 연결에 저장한다.
- 찜·평점: 사용자/프로필과 작품의 조합을 유일하게 두는 별도 관계로 확장한다.
- 여러 화질·자막: 재생 영상 ID는 유지하고 media_assets를 분리한다. 이어보기는 논리 영상에 계속 연결한다.
- 일별 통계: 재생 위치와 별도로 시청시간 수집·중복 방지·날짜별 집계를 설계한다. 과거 시청시간을 현재 위치로 복원하지 않는다.
- 큰 시청 기록: 사용자별 접근·보관 정책·인덱스 크기를 먼저 측정한다. 현재 FK 구조에 곧바로 파티셔닝만 추가할 수 있다고 가정하지 않는다.

## 10. 설계 당시 검증 목록

아래는 최초 설계에서 정한 검증 범위다. 항목별로 일부만 확인한 경우를 포함해 [검증 현황과 남은 과제](review.md)에 결과를 구분했다.

1. 영화 본편 등록, 드라마 두 시즌 등록, 각 시즌 1화 등록이 성공한다.
2. 없는 장르 연결, 중복 작품·장르 연결, 중복 시즌/회차 번호가 DB에서 거절된다.
3. 다른 작품의 시즌에 영상을 연결하면 복합 FK가 거절한다.
4. 시즌 없이 회차 번호만 넣거나 음수 위치·0초 길이를 넣으면 CHECK가 거절한다.
5. 영화 본편 동시 생성, 영화에 시즌 생성, 드라마에 시즌 없는 영상 생성은 서비스가 막는다.
6. 같은 version의 위치 저장을 동시에 보내면 하나만 성공하고 나머지는 409가 된다.
7. 뒤로 돌리기, 재전송, 응답 유실, 영상 끝 위치, 길이 초과 요청의 결과를 확인한다.
8. 공개 전/보관 후 영상이 일반 조회·재생에서 제외되며 시청 기록은 보존된다.
9. 작품 200개 이상에서 목록이 잘리지 않고 페이지 크기·정렬·hasNext·검색 조합이 맞는다.
10. 실제 MySQL에서 DDL 전체 실행, EXPLAIN ANALYZE, 쿼리 수, 쓰기 비용을 확인한다.

## 11. 참고 문서

- [MySQL 8.4 외래 키](https://dev.mysql.com/doc/refman/8.4/en/create-table-foreign-keys.html): 참조 키·자료형·인덱스·삭제 규칙.
- [MySQL 8.4 CHECK](https://dev.mysql.com/doc/refman/8.4/en/create-table-check-constraints.html): 같은 행의 조건과 다른 테이블 참조 제한.
- [MySQL 8.4 복합 인덱스](https://dev.mysql.com/doc/refman/8.4/en/multiple-column-indexes.html): 열 순서와 선두 열을 이용한 조회.
