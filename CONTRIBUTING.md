# 개발 규칙

## 변경 제안

- 실행 환경은 [개발 안내](docs/development.md)에서 확인합니다. 새 작업은 최신 `main`에서 시작하고 브랜치에는 `feat/`, `fix/`, `chore/`, `docs/` 중 목적에 맞는 접두어를 씁니다.
- 코드·설정과 문서·측정 자료는 구분해서 커밋합니다. 동작이나 API 계약이 바뀌면 관련 테스트와 설계 문서를 함께 갱신합니다.
- PR에는 해결한 문제, 변경 후 동작, 검증 명령과 결과를 적습니다. 실행하지 못한 검사는 사유를 남깁니다. [PR 양식](.github/pull_request_template.md)을 참고하세요.

## 코드 배치

기능별 패키지를 사용합니다. 한 기능의 HTTP 처리·업무 로직·DB 접근·응답 형식은 같은 기능 폴더 안에 둡니다.

```text
com.hj802.ott/
  user/
    controller/   # HTTP 요청·응답 연결
    service/      # 업무 규칙·트랜잭션
    repository/   # DB 접근·Querydsl 조회
    entity/       # JPA 엔티티
    dto/          # 요청·응답 객체
  catalog/        # 같은 구분으로 작품·시즌·영상·장르 구현
  playback/       # controller·service·dto; 자체 저장 모델은 아직 없음
  progress/       # 같은 구분으로 이어보기 구현
  global/
    config/       # 공통 설정
    exception/    # 공통 오류 처리
```

필요한 폴더만 준비하고 빈 구현 클래스·인터페이스는 만들지 않습니다. 구현 파일이 생긴 폴더에서는 `.gitkeep`을 제거합니다. 기능 전용 코드를 먼저 `global`에 넣지 않고 실제 공통 책임이 생기면 옮깁니다.

단위 테스트는 `src/test/java`의 같은 기능 패키지, 실제 DB·트랜잭션·HTTP 경계 검증은 `src/integrationTest/java`에 둡니다. Q 클래스는 `build/` 아래 자동 생성하며 직접 수정하거나 커밋하지 않습니다.

## 코드 작성

- Java 21, UTF-8, LF, google-java-format 2칸 들여쓰기를 사용합니다. 포맷 기준은 `./gradlew format`입니다.
- 클래스는 PascalCase, 필드·메서드는 camelCase, 상수는 UPPER_SNAKE_CASE를 사용합니다.
- 주입은 생성자 주입을 사용합니다. 테스트에서는 필드 주입을 허용합니다.
- 컨트롤러는 요청을 서비스에 전달하고 DTO를 반환합니다. 엔티티를 직접 응답하지 않습니다.
- 트랜잭션 경계는 서비스에 둡니다. 조회와 변경을 구분하며 JPA 연관관계는 기본 LAZY, OSIV는 false입니다.
- 엔티티 전체에 자동 equals/hashCode/toString을 만들지 않습니다. N+1은 쿼리 수를 확인해 해결합니다.
- 입력·오류·권한은 [API 계약](docs/design/api.md), 관계·제약은 [DB 설계](docs/design/database.md)를 따릅니다.
- 스키마 변경은 Flyway 신규 버전으로 남깁니다. 적용된 파일 수정·DB 재생성으로 문제를 숨기지 않습니다.
- 비밀번호·세션·CSRF·SQL 원문·요청 본문을 임의로 로깅하지 않습니다. 인증·CSRF 검사를 편의로 끄지 않습니다.

## 검사

`./scripts/setup.sh` 이후 [커밋 훅](.githooks/pre-commit)이 지정한 소스·설정 파일을 변경하면 `./scripts/check.sh --quick`을 실행합니다. 저장한 측정 자료와 부하 테스트 도구, 버전·셸 구문, 포맷·코드 규칙과 단위 테스트를 확인하며 DB는 실행하지 않습니다. `loadtest/`만 변경할 때는 훅이 동작하지 않으므로 빠른 검사를 직접 실행합니다. 파일을 자동 수정하거나 추가 stage하지 않습니다. 일부만 stage한 파일은 커밋할 내용도 직접 확인합니다.

일반 문서만 수정하면 훅은 빠른 검사를 생략합니다. `docs/verification/`의 JSON을 추가하거나 수정하면 [측정 자료 검사](scripts/check_loadtest_results.py)가 Git에 스테이징된 내용을 검사합니다. 인증 정보나 잘못된 k6 형식이 발견되면 커밋을 중단합니다. PR에서는 변경 종류와 관계없이 `./scripts/check.sh`로 MySQL·Redis 통합 테스트와 빌드까지 실행합니다. [Redis 반복 검사](docs/development.md#redis-통합-테스트-반복-실행)와 [k6 측정](loadtest/README.md)은 별도로 실행합니다. 실패 원인을 고친 뒤 다시 실행하고, 미실행 항목은 PR에 명시합니다. 설정 방법과 Windows Git·WSL 동작은 [개발 안내](docs/development.md#커밋-전-검사)에 있습니다.

의미 있는 업무 규칙·경계를 테스트합니다. 구현을 되풀이하는 테스트와 커버리지 숫자만을 위한 테스트는 만들지 않습니다.

## 의존성과 공통 파일

- Gradle Wrapper만 사용합니다. 라이브러리·도구는 버전 카탈로그와 Boot BOM, 실제 버전은 잠금 파일로 관리합니다.
- 의존성 변경 시 잠금 파일도 검토합니다. 갱신 방법은 [개발 안내](docs/development.md#버전과-의존성)에 있습니다.
- 환경 변수 이름과 예시는 `.env.example`, 실제 값은 `.env`, Docker 이미지 버전은 `.env.versions`에 둡니다.
- 공통 설정·의존성·전체 포맷 변경은 기능 구현과 구분해 검토합니다.
- 개인 IDE 설정은 제외하고 `.vscode`의 공유 설정·추천 확장·작업 명령만 커밋합니다.
- Git 전역 설정을 바꾸지 않습니다. 작성자 이름과 이메일은 각자 공개할 수 있는 값으로 설정하고 개인 설정은 저장소에 기록하지 않습니다.

## 성능과 문서

기준 커밋·환경·데이터·요청률·설정·원본·재현 명령을 함께 남깁니다. 서버를 새로 띄우고 같은 조건에서 최소 2회 반복하며 성공 지연·오류 지연·오류율·dropped iterations를 구분합니다. 풀 크기·BCrypt 비용·TTL의 시작값을 최적값으로 주장하지 않습니다. Redis 개선에는 켬/끔 비교와 실패 정책을 함께 둡니다.

틀린 가설과 측정 한계를 기록합니다. 설계는 `docs/design`, 선택 이유는 `docs/decisions`, 실행·측정 결과는 `docs/verification`에 둡니다. README와 여러 문서에 같은 규칙을 복사하지 않고 기준 문서를 링크합니다.
