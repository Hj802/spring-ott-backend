# 개발 기반의 기술 결정

2026-10-29. 이 문서는 개발 기반을 구성하던 당시의 선택을 기록한다. 아래의 ‘현재’는 최초 구성 시점을 가리킨다.

> 이후 [인증과 권한 검사](../verification/002-auth-and-catalog-list.md), [Redis 목록 캐시](../verification/004-work-list-cache.md)를 구현했다. 최신 기능과 검증 범위는 [문서 안내](../README.md)에서 확인할 수 있다.

## Java 21 + Spring Boot 4.1.2 + Gradle Wrapper

Java 21로 개발·IDE·CI의 언어/컴파일 기준을 맞춘다. Spring Initializr가 제공하는 정식 Boot 4.1.2를 사용하며 RC/SNAPSHOT 프레임워크는 넣지 않는다. Gradle 9.8.2는 Wrapper와 배포 ZIP SHA-256으로 고정한다. Java 패치는 보안 업데이트를 허용하고 성능 측정 시 공급자와 전체 버전을 기록한다.

- [Boot 시스템 요구사항](https://docs.spring.io/spring-boot/system-requirements.html)
- [Gradle Wrapper](https://docs.gradle.org/current/userguide/gradle_wrapper.html)
- [공식 Spring Initializr](https://start.spring.io)

## 라이브러리의 이유

| 라이브러리 | 필요한 이유 |
|---|---|
| Web MVC | 영상 바이트 전송을 제외한 HTTP JSON 요청 처리 |
| Validation | API 계약의 필수값·범위 검증 기반. 복잡한 업무 검증은 별도 구현 |
| JPA / Hibernate / HikariCP | 관계형 모델·트랜잭션·연결 풀. 기본 풀 크기 10은 측정 전 시작값 |
| Querydsl | 장르·연도·종류·제목의 동적 조건. 문자열 JPQL 누적을 피함 |
| Security | 세션·CSRF·권한·BCrypt 구현 기반. 현재는 기본 차단만 구성 |
| Flyway + MySQL 모듈 | 스키마 변경 이력과 적용 검증. Hibernate 자동 생성은 사용하지 않음 |
| MySQL JDBC | 실제 MySQL 8.4에 연결 |
| Actuator / Prometheus | 상태 확인과 후속 지표 수집 기반. 지표 접근은 현재 차단 |
| JUnit / AssertJ / Security Test | 동작과 보안 경계 검증 |
| Testcontainers | H2 대신 동일 MySQL 이미지에서 DDL·쿼리·기동 검증 |

Redis는 기능·실패 정책을 정하고 켬/끔 비교를 시작할 때 애플리케이션 의존성을 추가한다. 지금 Spring Session Redis를 무조건 추가해 앱 시작부터 Redis에 의존하게 만들지 않는다. Redis Compose는 선택 실행만 제공한다. Lombok·OpenAPI·MapStruct·Spring Cloud·ES 등은 현재 기반 구성에 필요한 이유가 없어 넣지 않았다.

## Querydsl 판본

Boot 4의 Jakarta/Hibernate 환경에 맞는 `io.github.openfeign.querydsl` 유지보수판 7.7을 사용한다. `com.querydsl`과 섞지 않는다. 패키지명은 여전히 `com.querydsl`이다. APT가 Q 클래스를 생성하며, 통합 테스트의 테스트 전용 엔티티로 생성과 실제 MySQL 조회를 검증한다. `GenreProbe`는 기능 구현용 엔티티가 아니다.

- [OpenFeign Querydsl](https://github.com/OpenFeign/querydsl)
- [작품 목록의 검색 조건과 페이지 조회 구현](../../src/main/java/com/hj802/ott/catalog/repository/WorkQueryRepository.java)

## 버전 관리

- Gradle 카탈로그: Boot·Querydsl·검사 도구 버전.
- Boot BOM: Hibernate·Flyway·JDBC·JUnit·Testcontainers 등 서로 관련된 버전.
- `gradle.lockfile`: 현재 해결된 직접·전이 라이브러리 버전.
- `.env.versions`: Compose와 통합 테스트가 함께 사용하는 MySQL 이미지, 선택 Redis 이미지.
- CI Actions: 태그 설명과 실제 커밋 SHA를 함께 기록. Dependabot 갱신도 PR로 검토.

JDK 메이저는 버전 확인 스크립트로 두 설정 파일의 불일치를 막는다. 도구 자체는 Java 21에서 실행해 검증한다. 새로운 버전이라는 이유만으로 무조건 채택하지 않는다.

## 포맷과 검사

Spotless는 google-java-format으로 Java 들여쓰기·개행·import를 자동 정렬한다. Checkstyle은 wildcard import·중괄호 누락·빈 문장·한 줄 다중 문장·equals/hashCode 불일치·Throwable/Error 포착을 검사한다. 컴파일러의 경고는 오류로 처리한다. 거대한 규칙 세트를 복사해 형식 작업이 기능 구현보다 커지지 않도록 한다.

첫 구성에서 google-java-format 1.37.0을 Spotless 8.10.4와 실행했을 때 `JavaFormatterOptions.Style.valueOf(String)`의 `NoSuchMethodError`가 발생했다. 포맷터 단독 실행은 성공했으므로 Java 21 자체의 실패로 단정하지 않았다. 현재는 Spotless가 지원하는 1.36.1로 고정하고 전체 검사를 다시 수행한다. 갱신 시 같은 경로를 검증한다.

## 폴더와 설계 원본

단일 Gradle 모듈을 기능별 패키지로 나눈다. 기능 내부는 `controller/service/repository/entity/dto`로 통일한다. 서비스가 업무 규칙·트랜잭션을, repository가 JPA/Querydsl 조회를 담당한다. 실제 구현 없이 빈 클래스·인터페이스는 만들지 않는다. 세부 배치와 규칙은 [CONTRIBUTING](../../CONTRIBUTING.md)을 따른다.

최초 설계는 `docs/design/`에 모았다. 초기 마이그레이션은 검토한 DDL의 설명 머리말만 바꿔 가져왔다. V1 주석의 `design/schema.sql`과 `DB_DESIGN.md`는 작성 당시 경로·이름이다. 이미 적용된 마이그레이션은 경로 설명 때문에 고치지 않으며 체크섬을 유지한다. 실제 확인 범위는 [기반 검증 기록](../verification/001-bootstrap.md)에 남긴다.

## 개발 흐름 정리

[README](../../README.md)에는 해결한 문제와 실행 방법을, [개발 규칙](../../CONTRIBUTING.md)에는 코드 작성과 검증 절차를 정리했다. 설계와 선택 근거, 당시 실행 결과는 [문서 안내](../README.md)에서 찾아볼 수 있다.

커밋 전 빠른 검사는 DB를 시작하지 않는다. Windows Git의 훅은 검사를 WSL로 전달하며 파일이나 스테이징 영역을 자동으로 변경하지 않는다. [현재 CI 구성](../../.github/workflows/ci.yml)은 MySQL·Redis 통합 테스트와 빌드를 포함한다.

- [Git hook 실행 규칙](https://git-scm.com/docs/githooks)
