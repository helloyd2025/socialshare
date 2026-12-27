# Phase 1 DB 기반 작업

2026-12-19에 Docker Linux 엔진을 확인하고 이전 통합 테스트를 재개했다. DB 대여 신청 저장과 UTC Instant 기준은 2026-12-13 사용자 결정에 따른다.

## 이번 변경

- Flyway starter와 PostgreSQL 모듈을 추가했다. main 설정의 Hibernate ddl-auto를 update에서 validate로 변경하고 SQL 초기화를 비활성화했다. Flyway가 스키마를 변경하고 Hibernate는 매핑을 검증한다.
- V1__initial_schema.sql은 기존 6개 엔티티의 테이블, FK, 공간/문자 검색 인덱스 기준선이다. 기존 LoanHistory의 ordinal 상태와 LocalDateTime 컬럼은 보존했다. 없는 user_books.isbn13 인덱스 대신 실제 book_id 인덱스를 사용한다.
- V2__persist_loan_applications.sql은 DB 신청 테이블만 추가한다. 신규 신청의 requested_at/expires_at/processed_at은 timestamptz이며 엔티티는 Instant다. 만료는 요청 시각부터 정확히 72시간이다.
- LoanApplication은 REQUESTED/APPROVED/REJECTED/CANCELED/EXPIRED와 처리 시각, 낙관적 잠금 version을 보존한다. Repository는 수정용 비관적 잠금 조회와 만료 후보 조회를 제공한다.
- 동일 사용자·도서의 REQUESTED 중복은 부분 유니크 인덱스로 차단한다. 만료 후보 인덱스와 DB 값 제약을 추가했다.
- 만료 시각 직전 승인과 정확한 만료 시각 승인 거부, 만료 반복 처리, 취소·거절 후 재처리를 단위 테스트한다. 시각은 호출자가 주입한 Clock에서 얻어 전달하도록 도메인 API에 명시했다.

## 데이터 보존과 적용 절차

스키마 삭제나 데이터 재생성 SQL은 없다. clean-disabled=true, baseline-on-migrate=false다. 빈 DB에는 V1부터 적용된다. 이미 테이블이 있지만 Flyway 이력이 없는 DB는 자동 채택하지 않고 기동을 중단한다. 기존 DB가 발견되면 백업 및 실제 구조 비교 후 V1 기준선과 일치하는 경우에만 명시적 baseline을 수행해야 한다. 이 작업에서는 운영 DB에 접속하거나 baseline/clean을 실행하지 않았다.

기존 데이터를 RENT나 14일로 자동 분류하지 않았다. 기존 대여일·반납일도 시간대 추정으로 변환하지 않았다. UserBook 공유 정책 필드, 기존 계약의 UTC 전환, 연장·나눔 엔티티는 후속 마이그레이션으로 이어간다.

V1/V2는 Flyway 이력으로 한 번 적용되고 재시작 시 checksum과 버전을 검증한다. 이미 적용된 SQL은 수정하지 않고 후속 버전을 추가한다. 배포 후 데이터가 추가된 테이블을 삭제하는 rollback 대신 백업 복구 또는 순방향 보정을 사용한다.

## API 및 서비스 영향

API URL·요청·응답은 이번 단계에서 변경하지 않았다. 기존 대여 서비스는 아직 Redis 신청을 사용한다. 새 LoanApplication 테이블이 추가됐다는 사실만으로 신청 저장소 전환 완료로 취급하지 않는다. 후속 단계에서 신청 서비스·만료 작업·승인 및 취소 권한을 연결해야 한다.

신청 도메인의 request는 저장 모델을 만들며, 소유자 본인 신청 금지·Principal 권한·도서 공유 방식 확인은 서비스 연결 단계에서 검증한다. 시간 경계는 now < expiresAt이다. 신청 기간은 기존 명세의 3일을 72시간으로 명시했으며 날짜의 자정 기준으로 단축하지 않았다.

## 검증 방식

일반 테스트는 Flyway를 비활성화한 H2를 사용한다. 통합 테스트는 실제 PostGIS/Redis 컨테이너를 사용하고 Flyway 적용 후 Hibernate validate를 실행한다. 컨테이너 DB를 Hibernate create-drop으로 만들지 않는다.

통합 테스트에 마이그레이션 반복 적용 후 기존 행 보존, 미관리 스키마 자동 채택 거부 및 데이터 보존, DB 신청의 UTC 시각 왕복·만료 조회, 중복 대기 신청의 SQLSTATE 23505 검증을 추가했다. 기존 공간 검색·Redis TTL/잠금·PostGIS 확인 테스트도 유지했다.

## 검증 결과

```powershell
$env:GRADLE_USER_HOME = Join-Path (Get-Location) '.gradle-user-home'
.\gradlew.bat test build integrationTest --no-daemon
```

2026-12-19 최종 실행은 4분 13초 후 BUILD SUCCESSFUL로 종료했다. 일반 테스트 35개와 PostgreSQL/PostGIS·Redis 통합 테스트 7개가 모두 통과했고 실패/skip은 0개다. Flyway V1/V2 적용 후 Hibernate validate, 반복 마이그레이션의 데이터 보존, 미관리 스키마 보호, 신청 시각 왕복·만료·중복 제약, 공간 검색, Redis TTL/잠금을 검증했다. bootJar/jar/build와 git diff --check도 통과했다.

최초 재개 실행은 기존 create-drop 테스트에서 컨테이너 종료 후 Spring 종료 시 DB 연결 경고가 발생했다. 최종 구성은 Flyway/validate 및 DirtiesContext로 정비했고 전체 검증이 통과했다. 테스트용 컨테이너 외의 운영 DB에는 마이그레이션을 적용하지 않았다.

### 이어서 구현할 범위

UserBook의 SharingPolicy 연결, 등록·수정 DTO 검증과 계약 dueDate/extensionCount/당시 소유자 필드를 후속 마이그레이션으로 추가한다. 이후 DB 신청 서비스를 기존 API에 연결하고 3일 만료 처리를 구현한다. 반납 요청 주체와 나눔 승인 이후 취소 등 OPEN_QUESTIONS의 다른 미확정 항목은 유지한다.

Flyway 연동은 [Spring Boot DB 초기화 문서](https://docs.spring.io/spring-boot/how-to/data-initialization.html)를 참고했다.
