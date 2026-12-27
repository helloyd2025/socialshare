# Phase 5 안정화

## 구현 전 현황과 계획

2026-12-19 기준 대여·연장·나눔과 Outbox는 구현되어 있으며 일반 97개/실제 DB 통합 45개가 통과했다. 오류는 컨트롤러별 빈 응답과 code/message 응답이 섞여 있고 미인증 필터 오류는 본문이 없다. 필드 바인딩/검증, 미지원 메서드 등의 응답도 공통 형식이 없다. GitHub Actions CI와 통합 API 문서가 없다.

1. 성공 응답과 기존 HTTP 상태를 유지하면서 공통 ApiError 및 전역 예외 처리, Security 필터 오류 JSON을 연결한다. 기존 LOAN_PERIOD_NOT_ACCEPTED, 연장 기한/중복 및 나눔 오류 코드는 유지한다.
2. 입력 검증/바인딩/JSON 오류, 401/403/404/405/409/415/429/500 등을 같은 구조로 반환한다. SQL/예외 원문/입력 비밀번호·토큰을 응답에 노출하지 않는다. 서버 생성 requestId로 오류를 식별한다.
3. Java 25, Gradle Wrapper, Docker Testcontainers 검증을 GitHub Actions에 구성하고 실패해도 테스트 보고서를 남긴다. 자동 배포는 추가하지 않는다.
4. API 요청·응답·오류·권한·호환 변경 및 실행 방법을 문서화한다. 새 외부 런타임 의존성을 추가하지 않는 정적 OpenAPI 문서도 제공한다.
5. 실제 JWT 오류/API 테스트와 PostgreSQL/Redis 전체 회귀 검증을 수행한다. 인증 토큰 생성·암호화 알고리즘은 변경하지 않는다.

## 정책 권장안 및 사용자 확정

Q7 권장안은 승인 후 72시간, now >= 기한이면 확정 거부/계약 EXPIRED/도서 AVAILABLE/양쪽 알림이다. 이미 마감된 신청은 자동 복원하지 않는다. 기존 승인 행이 있으면 적용 시점부터 72시간 유예를 권장한다. 실제 승인 시각을 알 수 없는 기존 행에 임의 승인 시각을 백필하지 않는다.

Q8 권장안은 일반 검색에서 거리 1km 구간만 제공하고 주소·좌표·개인 위치 라벨은 제외하는 것이다. 승인된 진행 중 거래 당사자만 별도 API로 정확 위치를 확인하며 종료·만료 후에는 차단한다. 본인 위치·보유 도서 조회는 유지한다.

사용자는 두 권장안을 모두 선택했다. 아래 구현은 이 결정 이후에 수행했다. 상세 API 및 호환 영향은 [API.md](API.md)와 [OpenAPI](api/openapi.json)에 정리한다.

## 구현 및 DB 변경

- ApiErrors/ApiException/ApiExceptionHandler로 컨트롤러·프레임워크·Security 오류를 통일한다. 기존 로컬 catch의 HTTP 상태와 성공 DTO는 유지하고, 공통 오류를 던져 전역 처리한다. 기존 특수 오류 코드도 보존한다.
- 재발급 경로의 429만 RateLimitErrorFilter로 정규화한다. Retry-After를 보존하고 SSE에는 적용하지 않는다.
- V7__loan_pickup_deadlines.sql은 approved_at/pickup_expires_at과 CHECK/승인 만료 조회 인덱스만 추가한다. 기존 APPROVED에만 마이그레이션 트랜잭션 시각+72시간 유예를 설정한다. 실제 승인 시각이 불명확한 행은 approved_at=null이며 원래 생성 시각도 바꾸지 않는다.
- 새 승인은 승인 시각을 필수로 기록한다. LoanPickupExpiryService/Sweep는 기존 도서 잠금과 Outbox를 사용한다. 예정 만료를 거래 처리에서 발견하면 EXPIRED/AVAILABLE 및 알림을 커밋하고 409를 반환한다. 기존 만료 스케줄 설정(loans.expiry.enabled, scan-delay-ms)을 재사용하며 기본 60초다. 시각 경계는 요청 시에도 검증한다.
- LoanQueryService에 승인/인수 기한 필드를 추가하고 기한 지난 승인 상태를 조회 시 EXPIRED로 표시한다. 조회 자체는 정리하지 않는다.
- BookLocationResponse는 거리 구간/공유 방식/도서 ID를 제공한다. 기존 정확 주소·좌표·개인 라벨·정밀 거리를 제거한다. 공개 도서관 결과도 주소·좌표를 생략하고 이름만 유지한다. 원래 도서관 거리 계산의 위도/경도 순서 및 미터/킬로미터 혼동도 바로잡는다.
- TransactionLocationService/Controller가 승인된 진행 중 거래의 정확 위치 조회를 담당한다. 종료·만료 또는 소유자 변경 뒤에는 이전 거래 ID로 새 소유자 위치를 읽을 수 없다.

V1~V6 SQL 및 기존 데이터를 삭제하지 않는다. V7 이후 구버전 서버가 기한 없이 APPROVED를 만들면 CHECK와 충돌하며 구버전 enum은 EXPIRED를 인식하지 못한다. 따라서 구·신 서버를 섞어 운용하지 않는 배포/점검 절차가 필요하고, 자동 down migration은 제공하지 않는다. 운영 적용 전 백업하고 전진 마이그레이션으로 복구한다. 이번 작업에서 운영 DB 적용이나 배포는 하지 않는다.

## CI 및 문서 검증

.github/workflows/ci.yml은 push/pull_request/workflow_dispatch에서 Java 25, Gradle Wrapper, Docker로 test/build/integrationTest를 실행한다. GitHub 토큰은 contents:read이고 checkout 자격증명을 저장하지 않는다. 운영 비밀값 없이 테스트용 설정/컨테이너를 사용한다. 성공·실패 시 JUnit XML 및 HTML 보고서를 7일 보관하고 자동 배포는 수행하지 않는다.

액션 사용법과 버전은 [checkout 공식 문서](https://github.com/actions/checkout), [setup-java 공식 문서](https://github.com/actions/setup-java), [upload-artifact 공식 문서](https://github.com/actions/upload-artifact)를 확인했다. CI 작업을 로컬에 작성한 것이며 push 또는 GitHub 원격 실행 성공을 의미하지 않는다.

ApiDocumentationTest는 정적 OpenAPI JSON의 파싱, 전체 컨트롤러 경로/메서드 일치, 고유 operationId, 경로 변수 및 로컬 참조, 오류 필드 스키마를 검증한다. 외부 OpenAPI 스키마 검증기나 실제 GitHub runner 검증을 대체하지 않는다.

CI 워크플로 YAML은 SnakeYAML로 파싱하고 push/PR/수동 트리거, contents:read, Java 25, Docker 및 일반/통합 테스트 명령, 보고서 보존을 검사한다. OpenAPI JSON과 워크플로를 Gradle test 입력으로 등록하여 이 두 파일만 수정해도 검증을 다시 수행한다.

## 변경 파일

- controller/error/ApiErrors.java, ApiException.java, ApiExceptionHandler.java, RateLimitErrorFilter.java 및 기존 API Controller — 오류 계약
- config/SecurityConfig.java — Security 진입 오류 JSON, 토큰 로직 유지
- domain/LoanHistory.java, repository/LoanHistoryRepository.java, service/impl/LoanHistoryServiceImpl.java, LoanQueryService.java — 승인/인수 기한과 조회
- service/LoanPickupExpiryService.java, LoanPickupExpirySweep.java, LoanPickupExpiredException.java, config/LoanExpiryScheduling.java — 만료 정리/알림
- db/migration/V7__loan_pickup_deadlines.sql — 데이터 보존 유예 마이그레이션
- dto/response/BookLocationResponse.java, repository/BookRepository.java, service/impl/BookServiceImpl.java — 검색 위치 최소 공개
- service/TransactionLocationService.java, controller/api/TransactionLocationController.java — 거래별 정확 위치 권한
- build.gradle, .github/workflows/ci.yml, docs/API.md, docs/api/openapi.json 및 개발 문서/README — CI와 문서, 테스트 입력 추적
- controller/ApiErrorTest.java, ApiDocumentationTest.java, LoginContractTest.java, domain/LoanPickupTest.java, service/BookLocationPrivacyTest.java, UserBookApiTest.java, InfrastructureIntegrationTest.java 및 기존 계약 fixture — 회귀와 신규 경계 검증

## 검증 결과 — 2026-12-19

실행 명령은 `$env:GRADLE_USER_HOME = Join-Path (Get-Location) '.gradle-user-home'; .\gradlew.bat test build integrationTest --no-daemon --offline`이다. Windows/Java 25와 Docker Linux 엔진의 실제 PostgreSQL/PostGIS 17-3.7 및 Redis 7.4를 사용했다.

| 검증 | 최종 결과 |
|---|---|
| 일반·도메인·JWT API·문서·CI 설정 테스트 | 117개, 실패/오류/건너뜀 0 |
| 실제 DB/Redis 통합 테스트 | 52개, 실패/오류/건너뜀 0 |
| 전체 빌드 | BUILD SUCCESSFUL |
| OpenAPI | 실제 35개 API 작업의 경로·메서드·참조·오류 필드 일치 |
| 워크플로 | YAML 파싱 및 필수 트리거/권한/검증 작업 확인 |
| 최종 Git diff 공백 검사 | 통과 |

일반 20개/통합 7개를 추가했다. 첫 실행에서 숫자가 아닌 경로 ID가 500으로 매핑되는 문제를 발견해 TypeMismatchException을 400으로 분류했고 재실행에서 통과했다. 실제 통합 52개는 애플리케이션 최종 코드로 실행했다. 이후 CI 입력 추적/문서 검사만 추가한 마지막 실행에서는 일반 테스트 117개를 다시 수행하고 변경 없는 통합 결과는 Gradle UP-TO-DATE로 재사용했다.

검증 내용은 다음과 같다.

- 오류 400/401/403/404/405/409/415/429/500의 공통 형식, 요청 ID, Allow/Retry-After 보존, JSON/필드/타입 오류 및 민감한 예외·입력 값 미노출
- 실제 JWT 미인증 및 SSE 구독 권한 실패 JSON, 기존 로그인 성공 응답/HttpOnly·Secure 쿠키 유지, 로그인 실패와 누락 쿠키 오류
- 승인 시각 필수, 도메인 나노초 경계와 실제 PostgreSQL 마이크로초 직전/동일/직후 인수 확정·만료
- 만료 409 이후 EXPIRED/AVAILABLE 및 양쪽 Outbox가 커밋되는지, 만료와 확정/두 작업자 경쟁에서 늦은 확정·중복 알림 방지
- 만료 상태·도서·Outbox의 롤백/재실행, 다른 마감 신청 자동 복원 없음
- V6→V7의 기존 계약/연장/Outbox 보존, 기존 승인 72시간 유예와 원래 생성 시각/알 수 없는 승인 시각 보존, 반복 적용 0건
- 일반 검색의 실제 PostGIS 구간 응답, 주소/좌표/개인 라벨/정밀 거리 미노출, 구간 기준 highlight, 도서관 거리의 단위·위경도 순서
- 거래 승인 전/진행 중/만료/반납/나눔 완료 시 정확 위치 권한, 제3자 거부 및 본인 위치 조회 유지
- 기존 등록/공유 정책/대여/연장/나눔/소유권 이전/Outbox/Redis 회귀 검증

보고서는 `build/reports/tests/test/index.html`, `build/reports/tests/integrationTest/index.html`에 있다. GitHub 원격 CI 실행, 운영 DB 적용, 배포는 수행하지 않았다.

## 미해결 사항과 다음 작업

Q7/Q8은 사용자 답변으로 확정되어 구현했다. 실제 레거시 미분류 데이터가 발견될 경우 Q6의 별도 백필 확인과 기존 V3 보호 조건은 유지한다. 전달 후 오류 정정 운영자 기능, 오프라인 알림 보관/읽음 확인 등은 기존 범위 밖이다.

권장 다음 작업은 변경 사항 검토·커밋 후 GitHub에서 첫 CI 실행을 확인하고, 별도 검증 환경에서 V7 적용 및 장애 시 전진 복구 리허설을 진행하는 것이다. 검색 응답을 사용하는 클라이언트는 거리 구간과 거래별 정확 위치 API로 전환해야 한다.
