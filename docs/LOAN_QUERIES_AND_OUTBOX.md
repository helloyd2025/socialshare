# 신청·계약 조회와 알림 Outbox

2026-12-19 작업이다. 기존 대여 액션과 DB 신청 흐름을 유지하면서 당사자 조회와 영속 알림 발행을 추가했다.

## 조회 API

모든 경로는 JWT 인증과 USER 역할을 요구한다. Principal의 사용자 ID를 사용하며 요청의 사용자 ID로 권한을 정하지 않는다.

| Method와 URL | 결과 |
|---|---|
| GET /api/v1/loan-applications | 본인이 소유자로 기록되거나 신청자인 신청 목록 |
| GET /api/v1/loan-applications/{id} | 해당 신청의 소유자·신청자만 상세 조회 |
| GET /api/v1/loans | 본인이 계약 당시 소유자이거나 대여자인 LoanHistory 목록 |
| GET /api/v1/loans/{id} | 해당 이력의 소유자·대여자만 상세 조회 |

목록에는 선택 userBookId 필터와 page/size가 있다. page는 0부터, size는 기본 20·최대 100이며 ID 내림차순으로 정렬한다. 응답은 items, page, size, totalElements, totalPages다. 권한 없는 데이터는 목록·count에서 제외한다. 타인 상세는 403, 없는 ID는 404, 잘못된 페이지는 400, 인증 없음은 401이다.

신청 DTO는 id/userBookId/ownerId/applicantId/status/requestedAt/expiresAt/processedAt을 반환한다. 만료 정리 작업 전이라도 기한이 지난 REQUESTED는 조회 시 EXPIRED로 표시한다. GET은 DB 상태를 변경하지 않으며 이 경우 processedAt은 아직 null일 수 있다.

계약 DTO는 id/userBookId/ownerId/borrowerId/status/loanDays/loanDate/dueDate/returnDate/extensionCount/overdue를 반환한다. 기존 LoanHistory의 취소·거절·PREOCCUPIED 등 처리 이력도 포함하므로 확정 전·종료 이력의 일부 날짜/기간은 null이다. 날짜는 UTC Instant다. 비밀번호·이메일·정확한 위치·엔티티 객체는 반환하지 않는다.

LoanApplication에도 당시 소유자 FK를 추가했다. LoanHistory와 마찬가지로 현재 UserBook.owner가 바뀌어도 과거 당사자의 조회 권한이 바뀌지 않는다. 새 소유자가 이전 거래의 당사자가 아니라면 조회할 수 없다.

## Outbox와 재시도

대여 거래와 동일 트랜잭션에서 notification_outbox에 eventId(UUID), 전체 JSON payload, PENDING 상태와 UTC 시각을 저장한다. 원래의 커밋 후 직접 발행 Listener/Event는 제거했다. 거래 롤백 시 신청·계약 변경과 Outbox 모두 롤백한다. 직렬화 실패도 거래를 롤백하며 알림을 조용히 버리지 않는다.

별도 Dispatcher가 기본 5초 fixed delay로 한 번에 최대 100건을 조회한다. 각 Delivery는 REQUIRES_NEW 트랜잭션에서 행을 잠그고 아직 전송할 시각인지 확인한 뒤 기존 Redis NotificationService로 발행한다. 정상 발행은 SENT/시도 횟수/발행 시각을 저장한다. 발행 실패는 PENDING을 유지하고 attempts, nextAttemptAt, 예외 클래스명을 기록한다. 민감한 예외 메시지는 lastError에 저장하지 않는다.

재시도 간격은 5초부터 10초·20초 순으로 늘어나며 최대 1시간이다. 최대 시도 횟수로 자동 폐기하지 않으므로 장애가 해소되면 다시 처리할 수 있다. 처리 완료/실패 기록은 자동 삭제하지 않는다. 보존 기간 및 운영자 모니터링·재처리 화면은 후속 운영 작업이다.

notifications.outbox.enabled와 notifications.outbox.scan-delay-ms로 실행을 제어한다. 거래 중 Outbox 저장은 스케줄을 꺼도 수행한다. 테스트에서는 스케줄만 끄고 고정 Clock으로 Dispatcher/Delivery를 실행한다.

같은 DB 행을 두 작업자가 처리할 때 정상적으로 SENT가 기록된 이벤트는 재발행하지 않는다. 다만 Redis 발행 성공 후 DB 커밋 전에 프로세스가 중단되면 재발행될 수 있다. 정확히 한 번 전송을 보장하지 않는다. 재시도에서도 payload의 eventId를 유지하며 SSE id에도 같은 값을 전달하므로 클라이언트는 eventId로 중복 제거해야 한다.

SENT는 Redis 발행 완료를 뜻하며 사용자 화면의 수신·읽음 확인을 뜻하지 않는다. Redis PubSub/SSE는 오프라인 사용자에게 자동 재생하지 않는다. Last-Event-ID 기반 replay나 사용자별 알림 보관함은 이번 구현에 포함하지 않았다. 신청·계약의 현재 영속 상태는 새 조회 API로 복구할 수 있다.

## DB 변경

V4__notification_outbox_and_application_owner.sql을 추가했다. 이전 마이그레이션은 수정하지 않았다. Outbox 테이블과 재시도 후보 부분 인덱스, 신청 owner_id 및 당사자별 목록 인덱스를 추가했다.

기존 신청의 owner_id는 현재 UserBook 소유자로 백필한다. 현재 버전에는 소유권 이전 API가 없어 정상 흐름에서는 당시 소유자와 일치한다. 별도로 DB 소유자를 수동 변경한 데이터가 있다면 적용 전 이 관계를 점검해야 한다. 행 삭제·재생성은 하지 않는다. V3 데이터가 있는 DB를 V4로 올린 뒤 신청 행·신청자·상태와 소유자 백필을 검증하는 테스트를 추가했다.

운영 DB에는 적용하지 않았다. 주요 파일은 LoanQueryController/Service, 조회용 Repository 메서드와 DTO record, NotificationOutbox 엔티티·Repository·Service·Delivery·Dispatcher·Scheduling·PayloadCodec, 기존 대여 알림 연결부 및 V4 SQL이다. NotificationMessage/SSE에는 eventId를 추가했다.

## 최종 검증

```powershell
$env:GRADLE_USER_HOME = Join-Path (Get-Location) '.gradle-user-home'
.\gradlew.bat test build integrationTest --no-daemon --offline
```

2026-12-19 최종 실행은 3분 14초 후 BUILD SUCCESSFUL로 종료했다. 일반 테스트 62개와 실제 PostgreSQL/PostGIS·Redis 통합 테스트 20개가 모두 통과했고 실패·오류·skip은 0개다. bootJar/jar/build 및 git diff --check도 통과했다.

JWT 기반 목록·상세 권한과 페이지 제한, 과거 소유자 스냅샷 권한, 만료 표시의 읽기 전용 동작, 거래 롤백 시 Outbox 롤백, 발행 실패·백오프·성공 재처리, 두 작업자의 동일 이벤트 처리, 실제 Redis 메시지 수신, 기존 V3 신청 데이터의 V4 업그레이드·소유자 백필·재실행 안전성을 확인했다. 운영 DB에는 적용하지 않았다.

### 이어서 권장하는 작업

정해진 연장 정책을 LoanExtension 이력·서비스·API에 연결한다. 신청 1~14일, 승인 1회, 반납 예정일 전 신청, 승인과 반납의 동시 처리 방지를 구현하고 Outbox 알림을 재사용한다.
