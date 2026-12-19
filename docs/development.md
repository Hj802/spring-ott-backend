# 개발 안내

## 환경 준비

기준은 Windows 11 + WSL2 Ubuntu 24.04입니다. PowerShell에서 `wsl -d Ubuntu-24.04`로 들어가 프로젝트 루트에서 Java·Gradle·Docker 명령을 실행합니다. Windows와 Ubuntu에 소스를 따로 복사하지 않습니다.

```bash
sudo apt-get update
sudo apt-get install -y --no-install-recommends \
  git openjdk-21-jdk-headless python3 docker.io docker-compose-v2 unzip
sudo systemctl enable --now docker
sudo usermod -aG docker "$USER"
```

Docker 그룹 변경은 새 로그인에서 적용됩니다. 이 그룹은 WSL에서 관리자 수준의 컨테이너 권한을 가지므로 개인 개발 계정에만 설정합니다.

Java 21 **JDK**, Python 3.11 이상, Docker와 Compose v2를 사용합니다. 전역 Gradle과 Spring CLI는 필요하지 않습니다. 설치 후 `java -version`, `javac -version`, `docker info`, `docker compose version`, `./gradlew --version`을 확인합니다.

## 최초 설정

프로젝트를 받은 방법에 따라 한 가지 절차만 선택합니다. 두 방법 모두 기존 `.env`를 유지하며 이 단계에서 DB를 실행하지 않습니다.

### 폴더 또는 ZIP으로 받은 경우

압축을 푼 프로젝트 루트에서 개발용 환경 파일을 준비합니다. Git 이력이 없으므로 `setup.sh`는 생략합니다.

```bash
[ -f .env ] || cp .env.example .env
```

압축 해제 과정에서 실행 권한이 사라졌다면 WSL에서 `chmod +x gradlew scripts/*.sh loadtest/*.sh .githooks/pre-commit`을 실행합니다.

### Git으로 복제한 경우

```bash
./scripts/setup.sh
```

[설정 스크립트](../scripts/setup.sh)는 필수 도구와 JDK 버전을 확인하고 `.env`가 없으면 예시 파일을 복사합니다. 복제한 저장소에만 `.githooks`를 연결합니다. 기존 검사 설정과 충돌하면 덮어쓰지 않고 중단합니다.

`.env`의 비밀번호는 로컬 개발 예시입니다. 기본 포트는 앱 8080, MySQL 3307, 선택 Redis 6380이며 이 파일에서 조정합니다. 실제 비밀정보를 커밋하지 않습니다.

## 개발 서버와 인프라

```bash
./scripts/dev.sh
curl -i http://127.0.0.1:8080/actuator/health
```

MySQL 준비 후 `local` 프로필로 실행하고 Flyway로 스키마를 적용합니다. 기본 MySQL 계정·DB는 `ott`이며 서버는 Ctrl+C로 종료합니다. 빈 DB에서 시작하면 관리자 계정이나 샘플 작품은 자동 생성되지 않습니다. 회원가입으로는 일반 회원만 생성되며, 공개 작품이 없으면 로그인 후 목록도 비어 있습니다. 부하 테스트용 데이터는 별도 컨테이너에 생성합니다.

```bash
./scripts/infra.sh                        # MySQL만 실행·준비 대기
./scripts/infra.sh ps
./scripts/infra.sh logs --tail=100 mysql
./scripts/infra.sh --profile cache down   # 종료, 데이터 보존

# 작품 목록 캐시를 켤 때만 실행(.env의 CACHE_TYPE=redis). 세션은 아직 서버 메모리
./scripts/infra.sh --profile cache up -d --wait
./scripts/infra.sh exec redis redis-cli ping
```

Compose는 `.env.versions`와 `.env`를 함께 읽습니다. 직접 실행할 때도 `docker compose --env-file .env.versions --env-file .env ...`로 명시합니다. `down -v`는 데이터를 삭제하므로 기본 종료 방법에 넣지 않습니다.

`.env`의 계정·비밀번호를 바꿔도 기존 MySQL 볼륨의 계정은 바뀌지 않습니다. 기존 데이터가 있다면 DB 내부의 계정 변경을 별도로 진행합니다. 초기 개발 환경은 같은 계정으로 마이그레이션과 앱 쿼리를 실행하며 운영 배포 시 권한을 분리합니다.

공개 경로는 health, CSRF 토큰, 회원가입·로그인뿐이며 나머지 `/api`는 로그인, `/api/admin`은 ADMIN이 필요하고 그 밖의 경로는 차단합니다. `local`은 localhost에 바인딩하며 HTTP 개발을 위해 Secure 쿠키만 해제합니다. 공통 프로필은 Secure=true이며 `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`를 외부에서 받습니다. 세션은 서버 메모리에 보관합니다. Redis는 작품 목록에만 사용하며 기본값은 `CACHE_TYPE=none`입니다. 캐시 설정을 바꾼 뒤 앱을 재시작합니다.

작품 상세·회차·재생 정보 조회, 이어보기 저장·조회, 관리자 작품·장르 관리를 지원합니다. 영상 파일 전송, 시즌·영상 관리, 공개·보관 전환과 운영 배포는 후속 범위입니다. [현재 구현 범위와 검증 기록](README.md)을 참고하세요.

## IDE

**VS Code:** Remote WSL 창으로 저장소를 열고 Java 확장을 사용합니다. `.vscode/extensions.json`에 추천 확장, `tasks.json`에 공유 명령이 있습니다. `작업 실행(Run Task)`에서 개발 서버·포맷 정리·빠른 검사·전체 검사·빌드를 선택합니다. 공유 명령은 WSL 창 기준입니다.

**IntelliJ IDEA:** Project SDK·language level·Gradle JVM을 21로 맞추고 WSL JDK를 연결합니다. 빌드·테스트를 Gradle에 위임하고 annotation processing을 활성화합니다. 현재 JDK 경로는 `/usr/lib/jvm/java-21-openjdk-amd64`입니다.

포맷 기준은 `./gradlew format`입니다. VS Code의 Java 저장 시 자동 포맷은 끄고 공유 작업으로 같은 포맷터를 실행합니다. 개인 설정·로컬 JDK 경로는 커밋하지 않습니다. Q 클래스는 `build/generated/sources/annotationProcessor/` 아래에 자동 생성됩니다.

## 검사와 빌드

```bash
./gradlew format                # Java·공유 설정 포맷
./scripts/check.sh --quick      # Docker 없이 빠른 검사
./scripts/check.sh              # CI와 같은 전체 검사·JAR 생성
```

[빠른 검사와 전체 검사](../scripts/check.sh)는 저장된 부하 테스트 자료, 측정 도구의 Python 테스트, 버전·셸 구문, 포맷과 Checkstyle을 확인합니다. Gradle 단위 테스트는 현재 소스가 없어 `NO-SOURCE`로 표시됩니다. 빠른 검사에는 Docker가 필요하지 않습니다.

전체 검사는 Compose 설정과 Docker 연결을 확인하고 MySQL·Redis 통합 테스트와 JAR 빌드를 수행합니다. Testcontainers가 테스트용 컨테이너를 준비하므로 개발용 Compose를 미리 실행할 필요가 없습니다. 결과는 `build/reports/tests/integrationTest/index.html`과 `build/reports/checkstyle/`에서 확인합니다. k6 부하 테스트는 자동으로 실행되지 않습니다.

```bash
./gradlew test
./gradlew integrationTest
./gradlew bootJar
java -jar build/libs/ott-spring.jar --spring.profiles.active=local
```

## Redis 통합 테스트 반복 실행

현재 [일반 캐시 테스트 6개](../src/integrationTest/java/com/hj802/ott/catalog/WorkListCacheIntegrationTest.java)와 [장애·복구 테스트 1개](../src/integrationTest/java/com/hj802/ott/catalog/WorkListCacheFallbackIntegrationTest.java)는 서로 다른 Redis 컨테이너를 사용합니다. 첫 조회가 끝나면 [공통 검증 코드](../src/integrationTest/java/com/hj802/ott/catalog/WorkListCacheTestSupport.java)가 Redis 키 생성을 기다린 뒤 재조회 시 SQL 실행과 DB 연결 획득이 모두 0회인지 확인합니다. 장애 테스트는 Redis 응답 중단 중 MySQL 조회와 재개 후 새 키의 캐시 적중을 검사합니다.

[첫 CI 실행](https://github.com/Hj802/spring-ott-backend/actions/runs/50513836308)에서는 목록 캐시 테스트 6개와 장애·복구 테스트 1개가 모두 통과했습니다. 20회 반복 검증은 **기존 WSL2 환경에서 진행 예정**입니다. Docker를 실행하고 JDK 21과 Python 3.11 이상을 준비한 뒤 프로젝트 루트에서 실행합니다.

```bash
./scripts/check_redis_cache.sh      # 1회
./scripts/check_redis_cache.sh 20   # 회차마다 테스트 JVM을 새로 시작
```

[반복 실행 스크립트](../scripts/check_redis_cache.sh)는 `build/redis-check/<실행 폴더>/summary.txt`에 회차별 결과를, 각 번호 폴더에 Gradle 로그와 테스트 XML을 남깁니다. 실패·오류·건너뜀 또는 새 결과 누락은 실패로 집계합니다. 일반 CI는 전체 검사에서 두 테스트 클래스를 실행하며, 20회 반복은 별도 절차입니다.

[성능 재측정](../loadtest/README.md)도 같은 WSL2 환경에서 별도로 진행할 예정입니다. 반복 검사와 부하 측정은 서로 겹치지 않게 실행하고 이전 측정 폴더를 보존합니다.

## 커밋 전 검사

`setup.sh` 이후 [훅](../.githooks/pre-commit)에 지정된 소스·설정 파일이 포함된 커밋에는 빠른 검사가 연결됩니다. Windows Git은 WSL Ubuntu 24.04로 전달하고 WSL Git은 Linux에서 바로 실행합니다. Windows JDK는 필요하지 않습니다. 배포판 이름이 다르면 Windows 환경 변수 `OTT_WSL_DISTRO`로 지정합니다.

빠른 검사는 작업 폴더를 기준으로 하며 파일이나 스테이징 영역을 자동 수정하지 않습니다. 포맷 실패 시 `./gradlew format` 후 변경을 확인하고 다시 스테이징합니다. 일반 문서만 바뀌면 빠른 검사를 생략합니다. PR에서는 전체 검사를 실행합니다.

`docs/verification/`의 측정 JSON은 문서만 변경한 경우에도 커밋 직전에 별도 검사합니다. `python3 scripts/check_loadtest_results.py --staged`는 추가하거나 수정한 JSON의 스테이징된 내용을 읽습니다. Git 이력이 없는 폴더나 ZIP에서는 `--staged` 없이 전체 측정 자료를 검사할 수 있습니다. 실패하면 인증 필드나 JSON 형식을 바로잡은 뒤 다시 스테이징합니다. 오류 메시지에는 파일 경로만 표시하며 원문 값을 출력하지 않습니다.

기존 개인 hook이 있다면 `setup.sh`가 중단합니다. 기존 설정을 유지하려면 그 hook에서 프로젝트의 `.githooks/pre-commit`을 호출하도록 직접 연결합니다. 프로젝트 hook으로 교체할 때는 기존 경로를 먼저 확인합니다. hook 설정은 clone마다 필요하며 CI와 독립적입니다.

## 버전과 의존성

| 관리 대상 | 기준 파일 |
|---|---|
| Java 메이저 | `.java-version` + 버전 카탈로그, 불일치 검사 |
| Boot·Querydsl·포맷·검사 도구 | `gradle/libs.versions.toml` |
| Hibernate·Flyway·JDBC·테스트 등 | Boot BOM + 잠금 파일 |
| Gradle | Wrapper + ZIP SHA-256 |
| MySQL·Redis | `.env.versions`의 태그 + digest |
| GitHub Actions | workflow의 커밋 SHA |

Spring 관리 라이브러리는 개별 버전을 덧붙이지 않습니다. 의존성을 바꾸는 PR에서만 잠금을 갱신하고 diff를 검토합니다. 평소 검사·CI는 잠금 파일을 변경하지 않습니다.

```bash
./scripts/check.sh --write-locks
git diff -- gradle.lockfile settings-gradle.lockfile
```

Java 패치·공급자는 보안 갱신에 따라 달라질 수 있습니다. CI는 Temurin 21, WSL은 Ubuntu OpenJDK 21이며 성능 측정 시 전체 버전을 기록합니다. Docker 이미지 갱신은 태그·digest를 함께 바꾸고 MySQL·Redis 통합 테스트를 실행합니다. Dependabot은 Gradle·Actions 갱신 PR만 만들고 자동 병합하지 않습니다.

## 문제 해결

- Java 실행 실패: WSL인지, JRE가 아닌 Java 21 JDK인지 확인합니다.
- Docker 오류: `id`로 그룹, `docker info`로 daemon을 확인합니다. 필요하면 `sudo systemctl start docker`를 실행합니다.
- 포트 충돌: `.env`의 `SERVER_PORT`, `DB_PORT`, `REDIS_PORT`를 조정합니다.
- DB 접속 실패: Compose 상태·로그, `.env`와 기존 DB 계정의 일치를 확인합니다.
- Flyway 체크섬 불일치: 적용된 파일 수정 여부를 확인합니다. `repair`·DB 삭제로 덮지 않습니다.
- 실행 권한 오류가 나면 [최초 설정](#최초-설정)의 권한 복구 명령을 확인합니다.
- Windows hook의 WSL 실패: `wsl -l -v`로 배포판 이름을 확인합니다. 폴더 경로는 인자를 분리해 전달합니다.
- 파일 접근·빌드 충돌: 같은 폴더에서 Windows 빌드와 WSL 빌드를 동시에 실행하지 않습니다.
