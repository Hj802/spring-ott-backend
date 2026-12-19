# Spring OTT 문서 안내

[프로젝트 소개와 핵심 성과](../README.md) · [개발 환경과 실행 방법](development.md) · [API 설계](design/api.md) · [DB 설계](design/database.md)

## 현재 구현 범위

HTTP 메서드와 경로를 한 쌍으로 세면 설계한 API 35개 중 21개가 컨트롤러에 구현되어 있습니다. 표의 수는 구현한 경로 기준입니다. 세부 규칙의 검증 범위는 [기능별 검증 현황](design/review.md)에서 확인할 수 있습니다.

| 영역 | 구현 / 설계 | 현재 할 수 있는 일 |
|---|---:|---|
| 인증·회원 | 5 / 5 | CSRF 토큰 발급, 회원가입, 로그인·로그아웃, 내 정보 조회 |
| 회원용 조회·이어보기 | 7 / 7 | 장르·작품·회차 조회, 재생 정보 조회, 이어보기 저장·최근 기록 조회 |
| 관리자 | 9 / 23 | 작품 초안 등록, 작품 조회·수정·제한적 삭제, 장르 관리와 연결 교체 |

관리자 시즌·영상 관리와 작품·영상 공개 및 보관 전환은 설계 단계입니다. 재생 정보 API는 영상 주소와 이어보기 위치를 반환합니다. 영상 파일 전송은 위 API 수에 포함되지 않으며 아직 구현하지 않았습니다.

로그인 세션은 서버 메모리에 보관하고 이어보기 위치는 MySQL에 직접 저장합니다. Redis는 선택적으로 켜는 작품 목록 캐시입니다. Redis 세션 공유와 이어보기 지연 쓰기(write-back)는 향후 검토 대상입니다.

## 검증 기록

아래 기록은 각 기능을 개발한 시점의 결과입니다. 문서와 측정 환경 파일에 남긴 커밋 해시는 당시 비공개 개발 이력을 식별하는 값입니다. 이 사본에는 원본 이력이 없으므로 코드와 실험 근거는 아래 상대 경로로 확인할 수 있습니다.

[첫 CI 실행](https://github.com/Hj802/spring-ott-backend/actions/runs/50513836308)에서 Redis 관련 7개를 포함한 통합 테스트 170개가 모두 통과했습니다. [Redis 반복 검사](development.md#redis-통합-테스트-반복-실행)와 [성능 재측정](../loadtest/README.md)은 기존 WSL2 환경에서 진행할 예정입니다.

| 기록 | 확인한 내용 |
|---|---|
| [001 · 개발 기반](verification/001-bootstrap.md) | Flyway 스키마 생성, 대표 DB 제약, 빌드와 CI |
| [002 · 인증과 목록](verification/002-auth-and-catalog-list.md) | 세션·CSRF, 검색·필터·페이지 경계와 SQL 수 |
| [003 · 캐시 없는 기준 측정](verification/003-list-baseline.md) | 쿼리 실행 계획, 요청률과 연결 풀 크기에 따른 차이 |
| [004 · Redis 목록 캐시](verification/004-work-list-cache.md) | 캐시 켬·끔 비교, TTL을 넘긴 추가 측정, 장애 시 조회 |
| [005 · 상세와 재생 정보](verification/005-detail-and-playback.md) | 작품·회차 공개 범위, 재생 주소와 시작 위치 |
| [006 · 이어보기 동시 저장](verification/006-watch-progress.md) | 조건부 갱신과 격리 수준별 충돌 응답 |
| [007 · 관리자 작품·장르 관리](verification/007-admin-works-genres.md) | 변경 경합, 삭제 제한, 커밋 후 캐시 무효화 |

### 측정 자료 확인

- [장르 목록 캐시 비교](verification/004-work-list-cache/20261030T102740Z/summary.md)에서 `list_genre_r2000`으로 시작하는 네 행이 README의 근거입니다. 캐시 설정별 두 회차의 p95를 산술평균했습니다.
- [TTL을 넘긴 150초 측정](verification/004-work-list-cache/20261030T110920Z/summary.md)은 만료 영향을 살펴본 별도 실험입니다.
- [측정 스크립트와 재집계 방법](../loadtest/README.md#결과-확인과-재집계)에는 기존 결과를 서버 없이 확인하는 명령과 새로 측정하는 절차가 있습니다.

## 설계와 변경 기록

- [초기 DDL](design/schema.sql)은 검토용입니다. 실제 스키마 변경은 [Flyway 마이그레이션](../src/main/resources/db/migration/)에서 관리합니다.
- [기술 선택 기록](decisions/001-project-foundation.md)은 개발 기반을 구성하던 당시의 결정과 근거를 설명합니다.
- [개발 규칙](../CONTRIBUTING.md)에 따라 설계 변경은 `design/`, 선택 이유는 `decisions/`, 실행 결과는 `verification/`에 기록합니다. 결정과 검증 문서는 `001-짧은-이름.md` 형식을 사용합니다. 같은 주제의 보완은 기존 문서에 시점을 구분해 추가하고, 새 측정 자료는 별도 실행 폴더에 보관합니다.
