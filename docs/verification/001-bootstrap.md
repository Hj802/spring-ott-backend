# 기반 구성 검증 기록

2026-10-29에 개발 환경과 초기 스키마를 검증한 기록이다. 이후 구현한 기능과 성능 실험은 [단계별 검증 기록](../README.md)에서 확인할 수 있다.

## 환경

- Windows 11, AMD Ryzen 5 5600, WSL2 Ubuntu 24.04, WSL 메모리 약 7.7 GiB.
- WSL의 프로젝트 루트에서 실행했다.
- Java 21, Gradle 9.8.2, MySQL 8.4.13. 구체적인 실행 버전과 검사 결과는 아래 완료 기록에 남긴다.

## 초기 구성 당시 실행 명령

아래 명령에는 처음 의존성 잠금 파일을 생성하는 단계가 포함돼 있다. 현재 사본을 확인할 때는 [검사와 빌드](../development.md#검사와-빌드)의 명령을 사용한다.

```bash
java -version
docker version
docker compose version
python3 scripts/check_versions.py
docker compose --env-file .env.versions --env-file .env.example config --quiet
for script in scripts/*.sh; do bash -n "$script"; done
./gradlew --no-daemon spotlessApply check bootJar --write-locks
./scripts/check.sh
```

## 확인 범위

- 실제 MySQL에서 Flyway V1 적용·검증·테이블 생성·UTC 세션 확인.
- UNIQUE/CHECK/FK의 대표적인 거절 사례 확인. 모든 DB 설계 음성 사례를 완료했다고 주장하지 않는다.
- 테스트 전용 JPA 엔티티의 Q 클래스 생성과 Querydsl 실제 조회.
- health만 공개, 기타 경로/Prometheus 차단, CSRF 검사 유지.
- 로컬 Compose 기동과 패키징한 JAR의 health 확인.

## 초기 실패와 수정

1. Spring Initializr 요청에 메타데이터의 `4.1.2.RELEASE` 식별자를 그대로 쓰면 서버 오류가 나서 다운로드용 `4.1.2`로 수정했다.
2. google-java-format 1.37.0과 Spotless 8.10.4 사이에 `Style.valueOf(String)` 메서드 연동 오류가 있어 포맷터를 1.36.1로 고정했다. 포맷터 단독 실행은 성공했으므로 JDK 비호환이라고 단정하지 않았다.
3. Querydsl의 기본 APT JAR만으로는 JPA Q 클래스가 생성되지 않았다. 공식 JPA 안내에 따라 `jpa` classifier를 지정하고 annotation processing을 명시했다. Q 클래스를 참조하는 통합 테스트 컴파일로 누락을 발견했다.
4. Testcontainers의 MySQL 이름 검사가 태그+digest 형식의 공식 이미지를 거절했다. digest 고정을 유지하고 `DockerImageName`에 MySQL 호환 이미지를 명시했다. 이후 실제 컨테이너 기동과 DB 버전을 확인했다.
5. MySQL은 CHECK 위반을 정상 거절했지만 JDBC가 이를 `UncategorizedSQLException`으로 전달해 테스트의 Spring 예외 타입 가정이 실패했다. 제약을 느슨하게 바꾸지 않고 MySQL 오류 코드(UNIQUE 1062 / CHECK 3819 / FK 1452)를 각각 검증하도록 수정했다.

## 로컬 완료 기록

| 확인 항목 | 결과 |
|---|---|
| JDK | Ubuntu OpenJDK 21.0.12.1+1-1~24.04.4 |
| Docker / Compose | 29.1.3 / 2.40.3 |
| Wrapper JAR SHA-256 | 공식 9.8.2 체크섬 `3b8a25775a69158b5ad2b1d17a80a88dc7b40a352a73eb27d06c612a7ce68e98`와 일치 |
| 버전 파일·Compose·셸 구문 | 통과 |
| Spotless / Checkstyle / 경고를 오류로 처리하는 컴파일 | 통과 |
| MySQL 통합 테스트 | 6개 성공, 실패/오류/건너뜀 0 |
| `check bootJar --write-locks` | 성공, 잠금 파일 생성 |
| `./scripts/check.sh` | 잠금 갱신 없이 성공, 1분 8초(이 실행의 경과 시간이며 성능 지표 아님) |
| 개발 Compose의 MySQL | `SELECT VERSION()` → 8.4.13, 성공한 Flyway 이력 1개 |
| 패키징한 JAR의 local 기동 | 127.0.0.1:18080에서 health 200/UP, DB 상세 미노출 |
| 같은 JAR의 보호 경로 | `/api/works` → 401 |
| 선택 Redis 컨테이너 | 8.2.11 기동·health·`PING` → `PONG` 확인 |
| JAR 내용 | 테스트 엔티티·통합 테스트·JUnit/Testcontainers JAR·`.env` 미포함 |
| 종료 | 검증용 JVM과 개발 컨테이너 종료, DB/Redis 볼륨 보존 |

JAR 검증에서는 기본 앱 포트와의 충돌을 피하려고 `--server.port=18080`을 사용했고 완료 후 해당 JVM만 종료했다. health에는 liveness/readiness 그룹 이름이 추가될 수 있어 필수 상태와 DB 상세 미노출을 검증했다. 개발 DB 볼륨은 삭제하지 않는다.

통합 테스트가 확인한 여섯 항목은 스키마/UTC, Querydsl 조회, 사용자 이름 대소문자 중복, 역할 CHECK, 이어보기 FK, health/CSRF/접근 차단이다. 이 단계에서는 테스트용 엔티티를 사용했다. 회원 인증과 작품 목록의 검증은 [002 기록](002-auth-and-catalog-list.md)에 있다.

## 초기 CI 검증

당시 비공개 개발 저장소의 커밋 `d6d062e`에서 Ubuntu 24.04와 Temurin 21로 `./scripts/check.sh` 실행 및 보고서 업로드에 성공했다. 소요 시간은 2분 28초였다. 현재 사본에 포함된 [워크플로](../../.github/workflows/ci.yml)와 [검사 스크립트](../../scripts/check.sh)는 이후 Redis 테스트와 부하 테스트 자료 검사를 추가한 구성이다.

## 개발 흐름과 문서 정리 검증

같은 날 원본 개발 이력의 `4b91225`에서 추가로 검증했다. README·문서 배치·기능별 폴더와 커밋 전 검사를 정리했다. 라이브러리 버전·업무 로직·적용된 Flyway 파일은 변경하지 않았다.

| 확인 항목 | 결과 |
|---|---|
| 최초 설정 재실행 | 기존 `.env` SHA-256 동일, 저장소 hook 연결 유지 |
| Docker 없는 빠른 검사 | 접근 불가능한 `DOCKER_HOST` 조건에서도 성공, 통합 테스트 미실행 |
| Windows Git → WSL hook | 실제 Windows Git 코드 커밋에서 빠른 검사 성공 |
| hook 오류 차단 | 임시 Java 포맷 오류를 exit 1로 거절, 파일 원복 확인 |
| 공유 VS Code 설정 | JSON 3개 파싱 성공, 개인 JDK 절대 경로 없음 |
| 문서 링크 | 로컬 링크 40개 대상 존재 확인 |
| 초기 설계 SQL | 안내 주석을 제외한 SQL 동일 |
| Flyway V1 | 이전 커밋과 파일 동일, 체크섬 변경 없음 |
| 전체 검사·빌드 | `./scripts/check.sh` 성공, 잠금 파일 변경 없음 |

로컬 전체 검사에서는 코드·통합 테스트 입력이 바뀌지 않아 MySQL 통합 테스트가 Gradle의 UP-TO-DATE 결과를 재사용했다. 새 checkout에서 실행하는 PR CI와 구분한다. 당시 단위 테스트는 NO-SOURCE였으며 이를 새 테스트 성공으로 계산하지 않는다. 커밋 hook은 작업 폴더를 검사하고 파일 수정·추가 stage를 수행하지 않는다.
