# PostgreSQL/PostGIS 및 Redis 통합 테스트

## 2026-12-20 V9 검증

WSL 서비스 중지 대기 문제를 복구하고 실제 PostgreSQL/PostGIS·Redis에서 `test build integrationTest`가 통과했다. 일반 테스트 128개, 통합 테스트 55개이며 skip은 없다. 영구 로컬 DB에 V9를 적용하고 실제 계정·위치 재사용·재로그인·웹 앱 재실행도 검증했다. [환경·재현·실기기 미검증 범위](LOCAL_LOCATION_VERIFICATION.md)를 참고한다. 아래 내용은 이전 단계의 기록이다.

## 2026-12-19 재개 결과

Windows 재시작 후 Docker Linux 엔진을 확인했다. Flyway V1/V2 마이그레이션 기반으로 통합 테스트를 확장했고 일반 테스트 35개·실제 PostGIS/Redis 통합 테스트 7개와 build가 모두 통과했다. 아래 12월 13일 기록은 당시의 미실행 상태이며 현재는 해소됐다. 최신 DB 변경과 한계는 PHASE_1_DATABASE_FOUNDATION.md에 정리했다. 통합 테스트는 이제 Hibernate create-drop 대신 Flyway 적용 후 validate를 사용한다.

2026-12-13에 일반 회귀 테스트와 분리된 `integrationTest` Gradle 작업을 추가했다. 실제 Spring 애플리케이션을 Testcontainers의 일회용 PostgreSQL/PostGIS 및 Redis에 연결한다. 운영 DB 주소나 로컬 Redis를 사용하지 않고 컨테이너의 임의 포트를 주입한다.

## 실행

Java 25와 실행 중인 Docker 호환 엔진이 필요하다. Testcontainers가 `postgis/postgis:17-3.7`, `redis:7.4-alpine` 이미지를 받아 컨테이너를 시작하고 종료 후 정리한다. 버전 태그를 명시했지만 이미지 digest까지 고정한 구성은 아니다.

```powershell
$env:GRADLE_USER_HOME = Join-Path (Get-Location) '.gradle-user-home'
.\gradlew.bat integrationTest --no-daemon
```

일반 회귀/패키징은 기존처럼 test/build로 실행한다. integrationTest를 build에 자동 포함하지 않았으므로 CI에서 실서비스 검증을 수행하려면 두 작업을 명시적으로 실행해야 한다.

```powershell
.\gradlew.bat test build integrationTest --no-daemon
```

Docker 부재를 자동 skip하지 않는다. 통합 작업을 실행했다면 엔진이 없을 때 실패 결과를 보고한다. 일반 test 성공을 PostgreSQL/PostGIS·Redis 검증 성공으로 해석하지 않는다.

## 검증 대상

- PostGIS 확장 버전 확인과 PostgreSQL 트랜잭션 DDL rollback.
- Entity를 실제 PostgreSQL에 저장하고 기존 주변 도서 네이티브 SQL 실행. Book FK로 ISBN을 조회하고 대여 승인 후 공개 검색에서 제외되는지 확인.
- 실제 RedissonClient로 문자열 저장·조회, TTL 존재 및 다른 스레드의 잠금 획득 차단 확인.

테스트 전용 DB만 create-drop을 사용한다. 운영 DB 마이그레이션 검증은 아직 추가하지 않았다. 컨테이너 DB의 스키마 자동 생성 성공은 Flyway 마이그레이션 성공을 의미하지 않는다. 기존 schema.sql은 이 테스트에서 실행하지 않는다.

## 구현 중 확인한 기존 SQL 문제

BookRepository의 위치 검색은 존재하지 않는 user_books.isbn13와 user_books.loaner_id를 참조하고 있었다. books와 book_id로 join한 뒤 b.isbn13를 조회하도록 수정했다. AVAILABLE 상태가 검색 조건이므로 없는 loaner_id 조건은 제거했다. API 형식은 변경하지 않았다. 실제 PostGIS 실행 결과는 통합 테스트가 통과한 경우에만 검증 완료로 간주한다.

## Phase 1 준비 및 확정 정책

사용자가 DB 신청 저장 및 명시적인 3일 만료 처리를 확정했다. 날짜 방식은 권고안 선택을 위임받아 UTC Instant 저장·Asia/Seoul 표시·Clock 주입으로 정했다. TimeConfig에 UTC Clock을 추가했으며 기존 LoanHistory 날짜 필드는 아직 변환하지 않았다.

ShareType과 SharingPolicy 값 객체를 추가하고 RENT 1~30일 필수, GIVEAWAY 기간 null, 공유 방식 명시 필수를 단위 테스트한다. 이 값 객체는 아직 UserBook/등록 DTO에 연결하지 않았다. API와 DB까지 정책이 적용된 상태로 보고하지 않는다.

다음 마이그레이션은 기존 구조 V1 → 공유 방식·기간 및 계약 시각/당시 소유자 V2 → DB 대여 신청/연장/나눔 이력 순으로 작은 단위로 나눈다. 아직 데이터를 삭제하거나 마이그레이션을 적용하지 않았다. 날짜가 있는 기존 행을 발견하면 원래 시간대 확인 전 일괄 변환하지 않는다. 기존 UserBook의 공유 방식·기간 백필도 임의 값으로 정하지 않는다.

## 2026-12-13 실행 결과

`gradlew.bat test build integrationTest --no-daemon`를 실행했다. 일반 테스트 28개가 모두 통과했고 build/bootJar/jar도 성공했다. integrationTest 소스 컴파일은 성공했다.

통합 테스트는 DockerClientProviderStrategy에서 유효한 Docker 환경을 찾지 못해 initializationError로 실패했다. 의도한 3개 검증 본문은 실행되지 않았다. 전체 명령의 종료 코드는 1이며 통합 테스트 통과로 보고하지 않는다. Docker/podman 명령과 Docker Desktop 기본 경로도 확인되지 않았다. 시스템 설치가 필요한 상황을 사용자에게 알리고 Docker Desktop 설치 또는 기존/원격 엔진 연결 선택을 요청했다.

DB 마이그레이션 파일 및 적용은 아직 진행하지 않았다. SharingPolicy는 순수 도메인 값 객체 단계이며 UserBook/DTO 연결과 DB 제약은 후속 작업이다. UTC Clock 도입도 기존 날짜 컬럼의 전환 완료를 의미하지 않는다.

## Docker Desktop 설치 결과

사용자가 설치를 승인하여 공식 winget Docker.DockerDesktop 4.102.0을 설치했다. 사용자별 설치는 VirtualMachinePlatform 미활성화로 종료 코드 6이 발생했고, 관리자 전체 사용자 설치로 전환해 성공했다. WSL 및 VirtualMachinePlatform이 활성화되었으며 설치 로그가 Windows 재시작 필요를 명시했다. 시스템의 RebootPending도 확인했다.

Docker CLI 29.10.1 실행은 확인했다. Docker 서비스는 아직 중지 상태이며 엔진·컨테이너 검증은 하지 못했다. Windows를 자동 재부팅하지 않았다. 다음 단계는 사용자가 작업을 저장하고 Windows를 재시작한 뒤 Docker Desktop을 시작하는 것이다. 최초 실행의 약관 동의 등 사용자 절차가 나오면 사용자가 완료해야 한다. 그 후 integrationTest를 재실행하고 나서 마이그레이션 적용 검증을 이어간다.

## 참고 자료

[Testcontainers PostgreSQL 모듈](https://java.testcontainers.org/modules/databases/postgres/)과 [공식 PostGIS 이미지](https://github.com/postgis/docker-postgis)를 확인해 모듈과 이미지를 선택했다. Docker Desktop 설치와 Windows 필수 기능 활성화는 사용자 승인 후 진행했다.
