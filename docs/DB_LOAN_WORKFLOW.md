# DB 대여 신청·3일 만료·Principal 권한

후속 조회·알림 작업에서 커밋 후 직접 발행을 영속 Outbox로 전환했다. 아래는 당시 구현 기록이며 최신 조회 API, 재시도와 전달 한계는 LOAN_QUERIES_AND_OUTBOX.md를 따른다.

2026-12-19 사용자 요청에 따라 대여 신청 저장소를 DB LoanApplication으로 전환했다. 반납 요청·취소는 대여자, 반납 확인은 소유자로 확정했고, 기존 loanDays 요청은 400으로 거부하는 방식을 적용했다.

## API

기존 `POST /api/v1/books/{userBookId}/loan/{actionType}`를 유지한다. actionType은 기존 REQUEST_LOAN, APPROVE_LOAN 등 enum 이름을 사용하며 대소문자를 구분하지 않는다. 로그인 JWT Principal의 ID만 행위자로 사용한다. 서비스에서도 현재 도서 소유자·현재 대여자·신청자 및 USER 역할을 검증한다. ADMIN 강제 처리를 섞지 않는다.

| 액션 | 권한 및 대상 |
|---|---|
| REQUEST_LOAN | 소유자 이외 로그인 사용자 본인. AVAILABLE/RENT만 가능 |
| CANCEL_LOAN | 본인의 REQUESTED 신청만 가능 |
| APPROVE_LOAN / REJECT_LOAN | 현재 소유자. loaner_id로 처리할 신청자를 지정 |
| CONFIRM_LOAN | 승인된 대여자 본인 |
| VOID_LOAN | 현재 소유자. 확정 전 승인 무효화 |
| REQUEST_RETURN / CANCEL_RETURN | 현재 대여자 본인 |
| CONFIRM_RETURN | 현재 소유자 |

borrower 액션에 loaner_id를 보내면 로그인 사용자 ID와 일치해야 한다. owner 액션에서 loaner_id는 대상 선택용이며 권한 근거가 아니다. VOID/반납 처리에서 생략하면 현재 계약의 대여자를 조회한다. legacy owner_id는 선택적으로 수신하지만 행위자 결정에 사용하지 않는다.

loanDays는 빈 값·문자열·숫자를 포함해 제공 시 400과 LOAN_PERIOD_NOT_ACCEPTED 코드, 파라미터 제거 안내를 반환한다. 새 신청은 기간을 전달하지 않는다. 최초 계약 기간은 대여 확정 시 소유자 설정값을 사용한다. 인증 없음 401, 권한 없음 403, 도서 없음 404, 잘못된 액션/대상 선택 형식 400, 현재 상태·중복·만료 충돌 409로 응답한다.

## DB 상태와 만료

Redis RMap/RMapCache는 대여 신청에 사용하지 않는다. 모든 신규 신청은 DB에 requestedAt/expiresAt을 저장한다. 유효 기간은 정확히 72시간이고 now >= expiresAt부터 처리할 수 없다. 만료 행은 삭제하지 않고 EXPIRED와 processedAt을 보존한다.

거래 액션은 UserBook → REQUESTED LoanApplication ID 순으로 DB 잠금을 잡는다. 만료 신청을 정리·flush한 다음 액션을 처리하므로 만료 직후 재신청 INSERT가 부분 유니크 인덱스와 충돌하지 않는다. 유효한 중복 신청은 409다. 만료된 신청의 승인 등 상태 충돌은 LoanConflictException을 사용하며, 이 예외 전에는 만료 정리 외의 변경을 수행하지 않는다. 이 예외에 한해 만료 정리를 커밋하고 409를 반환한다. DB 오류·권한 오류 등의 예외는 일반적으로 롤백한다.

승인 시 선택 신청은 APPROVED, 다른 유효 신청은 REJECTED로 처리한다. 기존 LoanHistory의 PREOCCUPIED 기록은 유지한다. 동시 승인과 만료 경합은 동일 도서 DB 잠금으로 직렬화하고 DB 유니크 제약을 유지한다. Redis lock의 lease/트랜잭션 경계를 혼용하던 방식은 이 서비스에서 제거했다.

승인된 계약에 대한 대여자 확정 기한은 여전히 미확정이다. 3일은 REQUESTED 신청에 적용하며 APPROVED 계약을 임의로 만료시키지 않는다. 이를 변경할 경우 OPEN_QUESTIONS Q7의 정책 확인이 필요하다.

## 주기적 정리

LoanExpiryScheduling은 기본 활성화이며 60초 fixed delay로 LoanApplicationExpirySweep을 호출한다. 한 번에 만료 도서 최대 100개를 조회하고 각 도서를 별도 트랜잭션에서 정리한다. 실패 시 다음 실행에서 다시 조회한다. 중복 실행은 expire의 멱등성과 도서 잠금으로 보호한다. 대량 backlog가 있어도 액션 시각 검증으로 만료 신청의 승인은 차단한다.

설정은 loans.expiry.enabled와 loans.expiry.scan-delay-ms다. 일반·통합 테스트에서는 예약 실행을 끄고 고정 Clock과 runBatch/expireBook 직접 호출로 경계를 검증한다. 운영에서는 예약 실행과 함께 거래 시점의 정리를 모두 사용한다.

## 알림

대여 상태가 커밋된 후 기존 NotificationService로 이벤트를 발행한다. 롤백된 신청은 알림을 보내지 않는다. Redis 알림 실패를 잡아 거래 커밋을 되돌리지 않는다. 기존 PubSub 발행/구독 토픽 불일치도 USER_NOTIFICATIONS로 맞췄다.

알림에 senderId/userBookId를 추가했고 타인의 SSE 구독은 Principal 검사로 403 처리한다. NotificationMessage의 기본 생성자와 Redisson 전용 Jackson 2 JavaTime 모듈을 보완해 실제 Redis에서 날짜를 포함한 메시지를 직렬화·수신하도록 했다. HTTP의 Jackson 설정은 변경하지 않았다.

영속 Outbox와 전달 실패 재시도는 아직 구현하지 않았다. 커밋 후 Redis 발행 실패 시 로그만 남고 해당 알림은 유실될 수 있다. 거래·신청 DB 이력은 보존된다. 이 한계는 후속 알림 안정화에서 해결해야 한다.

## 전환 시 유의 사항과 변경 파일

기존 Redis 임시 신청을 DB로 자동 수입하지 않는다. 사용자는 아직 데이터가 없다고 설명했으므로 별도 이관을 수행하지 않았다. 실제 운영에 기존 Redis 대기 신청이 있다면 서비스 전환 전에 이관하거나 재신청을 안내해야 한다. Redis의 회원 인증·등록 캐시는 유지한다. 신규 DB 컬럼이나 Flyway 변경은 이번 작업에 없다.

주요 변경은 LoanHistoryService/Impl, LoanHistoryController, LoanApplicationRepository, LoanApplicationExpiryService/Sweep, LoanExpiryScheduling, LoanConflictException, LoanNotificationEvent/Listener, SecurityConfig, 기존 NotificationListener와 테스트다.

추가로 NotificationController/Message, RedissonConfig 및 Jackson 2 날짜 모듈 의존성을 보완했다.

검증은 실제 JWT API 권한·위조 ID·기간 파라미터 거부, 신청/승인/취소/거절/무효화/반납 흐름, 고정 시각의 만료 경계 및 재신청, PostgreSQL 동시 승인·승인/만료 경합, 트랜잭션 롤백 시 알림 차단과 발행 실패 시 커밋 보존을 포함한다.

## 최종 검증 결과

```powershell
$env:GRADLE_USER_HOME = Join-Path (Get-Location) '.gradle-user-home'
.\gradlew.bat test build integrationTest --no-daemon
```

2026-12-19 최종 실행은 2분 57초 후 BUILD SUCCESSFUL로 종료했다. 일반 테스트 59개, 실제 PostgreSQL/PostGIS·Redis 통합 테스트 17개가 모두 통과했고 실패·오류·skip은 0개다. 패키징, build와 git diff --check도 통과했다.

실제 JWT를 사용하는 요청 흐름, 타인 ID 위조 차단, 신청·승인·취소·거절·무효화·반납, 72시간 만료 경계와 만료 직후 재신청, 주기적 정리의 멱등성, 두 승인 중 하나만 성공, 승인과 만료의 경합, 커밋/롤백 알림 경계, 실제 Redis 알림 수신과 타인 SSE 구독 차단을 검증했다. 테스트 DB 외의 운영 DB에는 접속하거나 데이터를 변경하지 않았다.

### 이어서 권장하는 작업

신청·계약 조회 API와 알림 Outbox/재시도를 보완하면 DB의 영속 상태를 사용자에게 안정적으로 제공할 수 있다. 이후 대여 연장 신청/승인/거절/취소를 dueDate·extensionCount 모델에 연결한다. 나눔 취소·마감 상태와 승인 후 확정 기한 등 미결 정책은 별도로 유지한다.
