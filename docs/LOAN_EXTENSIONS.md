# Phase 3 대여 연장

## 구현 전 현황과 계획

- 기준 명세서 3.3~3.5, 4.3, 6.3, 8, 10.3을 적용한다. 기존 LoanHistory에는 UTC dueDate와 extensionCount가 있지만 연장 이력, 서비스, API는 없다.
- 기존 대여/반납 서비스가 UserBook 행을 먼저 잠근다. 연장도 도서 → 계약 → 연장 순서로 잠가 반납과 동일한 직렬화 기준을 사용한다. 도서 ID는 스칼라 조회로 얻어 잠금 전에 오래된 엔티티가 영속성 컨텍스트에 남지 않게 한다.
- V5에서 이력 테이블만 추가한다. 기존 계약/신청/데이터는 수정하지 않는다. REQUESTED 및 APPROVED 각각 계약당 한 건인 PostgreSQL 부분 유니크 인덱스로 중복을 방어한다.
- 대여자만 1~14일을 신청/취소하고 현재 소유자만 승인/거절한다. 신청은 LOANED 및 now < dueDate, 승인 횟수 0, 진행 중 신청 없음이 조건이다. 승인에는 현재 시각의 기한 제한을 다시 적용하지 않는다. PENDING_RETURN 및 종료 계약에서는 승인을 막는다.
- 거절과 취소는 REQUESTED에서만 가능하다. 반납 중/완료 상태에서도 남아 있는 신청을 명시적으로 거절/취소할 수 있다. 반납 시 임의 자동 취소 정책은 추가하지 않는다.
- 승인 시 기존 dueDate에 일수를 더하고 최초 loanDays는 보존한다. 이력 변경, 횟수 변경, Outbox 저장은 같은 트랜잭션에서 커밋한다.
- 위험 요소는 중복 신청/처리, 승인과 반납의 경쟁, UTC 경계 및 DB 정밀도, 알림 저장 실패 시 부분 반영이다. 실제 PostgreSQL 병렬 테스트와 롤백/재시도 검증으로 확인한다.
- 미확정 나눔 정책과 기존 계약 인수 기한은 이번 범위에서 결정하지 않는다.

## 검증 계획

도메인 일수/상태 검증, Principal 권한 및 잘못된 입력 API 테스트, 실제 DB 시간 경계와 재신청/중복 승인/취소/반납 경쟁 테스트, V4→V5 보존 마이그레이션, Outbox 알림과 롤백/재시도를 검증한다.

## API

모든 API는 Bearer JWT 인증을 요구하며 행위자는 Principal에서만 읽는다. DB 역할 USER만 거래할 수 있다. `owner_id`, `loaner_id` 등 클라이언트 ID는 권한의 근거가 아니다.

| Method | Endpoint | 권한과 응답 |
|---|---|---|
| POST | `/api/v1/loans/{loanHistoryId}/extensions` | 계약 대여자, 201 및 View |
| POST | `/api/v1/loans/{loanHistoryId}/extensions/{extensionId}/approve` | 현재 도서 소유자, 200 및 View |
| POST | `/api/v1/loans/{loanHistoryId}/extensions/{extensionId}/reject` | 현재 도서 소유자, 200 및 View |
| POST | `/api/v1/loans/{loanHistoryId}/extensions/{extensionId}/cancel` | 계약 대여자, 200 및 View |
| GET | `/api/v1/loans/{loanHistoryId}/extensions?page=0&size=20` | 계약 당시 소유자 또는 대여자, ID 내림차순 PageResult |

신청 본문은 `{"requestedDays":7,"comment":"일주일 연장 희망"}`이다. requestedDays는 필수 1~14 정수, comment는 선택이며 최대 1000자다. 처리 API는 본문이 필요 없다. View는 id, loanHistoryId, requestedDays, status, requestedAt, processedAt, comment를 반환한다. 시각은 ISO UTC Instant이고, 최초 신청의 comment를 이력에 보존한다. 목록은 기존 조회 API와 같은 items/page/size/totalElements/totalPages 형식이며 size는 1~100이다.

400은 입력/페이지/액션 오류, 401은 미인증, 403은 권한 오류, 404는 없는 계약 또는 해당 계약에 속하지 않는 신청이다. 409는 상태 충돌이며 `code`와 `message`를 반환한다. 신청 기한 경계는 `LOAN_EXTENSION_DEADLINE_PASSED`, 중복 요청은 `LOAN_EXTENSION_PENDING`, 처리 완료/반납 중/승인 횟수 소진 등은 `LOAN_EXTENSION_STATE_CONFLICT`다.

## DB 및 동시성

V5__loan_extensions.sql은 loan_extensions와 FK/체크/부분 유니크/조회 인덱스를 추가한다. 기존 테이블 및 행은 변경하지 않는다. 요청·처리 시각은 timestamptz이며 @Version도 저장한다. 주된 직렬화는 기존 반납과 공유하는 UserBook PESSIMISTIC_WRITE 잠금이다. 이후 계약과 이력 순으로 잠근다. 신청 기한은 잠금 획득 후 Clock.instant()를 읽어 판정한다.

승인 직후 반납 요청이 순서대로 성공할 수 있다. 반납 요청이 먼저 처리되면 PENDING_RETURN이므로 승인은 409이고, 승인이 먼저라면 연장된 계약에 반납 요청이 접수된다. 반납 확인과 동시 처리하면 이미 PENDING_RETURN이므로 승인할 수 없다. 이는 유효한 직렬 실행 결과이며 승인과 반납 상태가 섞여 부분 반영되지 않는다.

V5 되돌리기는 자동 down migration을 제공하지 않는다. 구버전 서비스로 돌아가더라도 승인된 dueDate/extensionCount 및 이력을 보존해야 한다. 운영 적용 전 백업하고 후속 전진 마이그레이션을 사용한다. 이미 적용한 V1~V4 SQL은 수정하지 않았다. 기존 V3의 미분류 레거시 데이터 보호 중단 조건도 유지한다.

## Outbox

EXTENSION:REQUEST와 EXTENSION:CANCEL은 현재 소유자, EXTENSION:APPROVE와 EXTENSION:REJECT는 대여자가 수신한다. 내용에는 title, sender, senderId, userBookId, loanHistoryId, extensionId, days, dueDate가 포함된다. 승인 알림의 dueDate는 승인 후 값이다. 취소 알림도 상대방에게 전달한다.

기존 재시도/지수 백오프/이벤트 ID를 재사용한다. DB 상태와 Outbox는 함께 롤백된다. Redis 전송 실패는 이미 커밋된 연장을 되돌리지 않는다. 기존과 같이 적어도 한 번 발행이며, Redis PubSub/SSE는 오프라인 수신 보관이나 읽음 확인을 제공하지 않는다.

## 변경 파일

- domain/LoanExtension.java, LoanHistory.java — 별도 이력 및 기간 연장 규칙
- repository/LoanExtensionRepository.java, LoanHistoryRepository.java — 이력 조회와 잠금
- service/LoanExtensionService.java — Principal 행위자 검증, 트랜잭션, Outbox
- controller/api/LoanExtensionController.java — 신청/승인/거절/취소/목록
- db/migration/V5__loan_extensions.sql — 데이터 보존 추가 마이그레이션
- domain/LoanExtensionTest.java, UserBookApiTest.java, InfrastructureIntegrationTest.java — 도메인/API/실제 DB 검증
- 본 문서, IMPLEMENTATION_PLAN.md, 루트 README.md — 계획, 정책, API 및 실행 안내

## 남은 사항

연장에 필요한 확정 정책은 구현 범위에 포함했다. Q3/Q4 나눔 승인 후 취소와 타 신청 마감 상태, Q7 인수 기한, Q8 위치 공개 범위, 실제 레거시 데이터 발견 시 Q6 백필은 기존 OPEN_QUESTIONS.md에서 별도로 유지한다. 다음 단계는 Q3/Q4를 확정한 뒤 Phase 4 나눔과 소유권 이전을 구현하는 것이다.

## 검증 결과 — 2026-12-19

실행 명령은 `$env:GRADLE_USER_HOME = Join-Path (Get-Location) '.gradle-user-home'; .\gradlew.bat test build integrationTest --no-daemon --offline`이다. Windows, Java 25, Docker Linux 엔진 및 실제 PostGIS 17-3.7/Redis 7.4 컨테이너를 사용했다.

| 검증 | 결과 |
|---|---|
| 일반 테스트 | 80개, 실패/오류/건너뜀 0 |
| 실제 DB/Redis 통합 테스트 | 32개, 실패/오류/건너뜀 0 |
| 전체 빌드 | BUILD SUCCESSFUL |
| Git diff 공백 검사 | 통과 |

이번 단계에서 일반 테스트 18개와 통합 테스트 12개를 추가했다. 기존 일반 62개/통합 20개도 유지하고 통과했다. 최초 실행의 테스트 코드 컴파일 오류 두 건은 Instant assertion 메서드와 제네릭 타입 추론을 수정해 해결했다.

확인한 사항은 다음과 같다.

- 1/14일 허용, 0/15일 및 누락/잘못된 입력 거부, 댓글 길이 제한
- 실제 JWT의 401/403, 제3자 및 관리자 거부, 타 계약 이력 ID 거부, 목록 페이지와 당사자 조회
- 나노초 단위 도메인 경계와 PostgreSQL 정밀도에 맞춘 마이크로초 단위 직전/동일/직후 UTC 경계
- 기한 전 접수의 기한 후 승인, 최초 기간 보존, 최대 44일, 거절/취소 후 재신청, 1회 승인 제한
- 병렬 신청 및 중복 승인 중 한 건 성공, 승인 대 거절/취소 중 한 결과만 반영
- 승인 대 반납 요청의 직렬 실행 결과, 반납 중 승인 거부 및 반납 확인과의 경쟁
- PostgreSQL REQUESTED/APPROVED 부분 유니크 및 일수 CHECK 제약
- V4의 실제 진행 중 계약과 Outbox를 보존하는 V5 적용, 재실행 시 추가 적용 0건
- 연장 요청/승인 롤백 시 계약·이력·Outbox 원자성, 정확한 알림 수신자와 기간/기한 payload, Redis 실패 후 같은 이벤트 재시도

검증 DB는 격리된 Testcontainers 환경이다. 운영 DB 마이그레이션이나 배포는 수행하지 않았다. 일반 보고서는 `build/reports/tests/test/index.html`, 통합 보고서는 `build/reports/tests/integrationTest/index.html`에 생성된다.
