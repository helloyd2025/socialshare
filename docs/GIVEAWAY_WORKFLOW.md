# Phase 4 무료 나눔

## 구현 전 현황 및 위험 분석

2026-12-19 기준 UserBook에 GIVEAWAY/null 기간과 PENDING_GIVEAWAY 상태, 거래 중 수정 차단이 있다. 별도 나눔 이력, 상태 전이, API 및 소유권 이전은 아직 없다. 대여와 연장은 도서 DB 행 잠금과 UTC Clock, 트랜잭션 Outbox를 사용한다. 과거 LoanHistory/LoanApplication 소유자 스냅샷은 이미 보존한다.

확정 명세 3.6, 4.4~4.6, 5.4, 6.4와 사용자 Q3/Q4 결정을 적용한다. 기존 UserBook 레코드의 owner/location을 바꾸고 Book 서지 정보는 그대로 유지한다. 완료 시 HIDDEN이며 GIVEAWAY/null 기간은 유지하므로 새 소유자가 공유 정책을 직접 바꿀 수 있다.

주요 위험과 계획은 다음과 같다.

- 대여·도서 수정·나눔 승인의 교차 경쟁은 동일 UserBook 행을 먼저 잠가 직렬화한다. 기존 삭제 경로도 같은 도서 잠금을 사용하도록 맞춘다.
- 완료는 도서 → 나눔 이력 → 수령 위치 순으로 잠근다. 활성 위치 및 수령자 소유 여부를 신청과 완료 시 검증하고, 승인 때도 재검증한다. 위치 비활성화와 완료가 동시에 진행돼도 유효한 직렬 결과를 유지한다.
- giver/receiver는 신청 당시 스냅샷으로 보존하며 현재 도서 소유자와 분리한다. 과거 신청을 새 소유자가 승인하지 못하도록 giver와 현재 owner를 함께 검증한다.
- DB 부분 유니크로 도서당 APPROVED/DELIVERED 한 건, 도서/신청자당 REQUESTED 한 건을 보장한다. 대여와의 교차 불변식은 도서 잠금과 공유 방식/상태 검증으로 보장한다.
- 상태·소유권·위치·Outbox를 한 트랜잭션에서 변경한다. 중복 수령 및 알림 실패/롤백을 테스트한다. 이력이 있는 보유 도서 삭제는 명시적 충돌로 거부해 이력 FK와 데이터 보존을 유지한다.
- 새 V6 테이블/인덱스만 추가하고 기존 데이터를 백필하거나 삭제하지 않는다. 기존 마이그레이션 SQL은 수정하지 않는다.

## 확정된 Q3/Q4

사용자는 이번 작업에서 아래 권장안을 선택했다.

- REQUESTED 취소는 신청자만 가능하다.
- APPROVED에서는 전달 전 제공자 또는 수령자가 취소할 수 있다. 도서는 HIDDEN으로 복귀하고 소유권/위치는 유지한다. 자동 만료 기한은 추가하지 않는다.
- DELIVERED 및 COMPLETED에서는 일반 취소를 허용하지 않는다. 별도 오류 조정 API는 이번에 임의로 추가하지 않는다.
- 승인 시 다른 REQUESTED 신청을 CLOSED로 마감한다. 명시적 거절(REJECTED), 신청/거래 취소(CANCELED)와 구분한다.
- 승인 거래 취소 후 CLOSED 신청은 자동 복원하지 않는다. 제공자가 도서를 재공개하면 새 신청을 받는다.

## 구현 계획과 검증

1. V6 및 GiveawayHistory 상태/UTC 시각/당사자 스냅샷, UserBook 이전 규칙 추가
2. Principal 기반 서비스와 신청·조회·승인·거절·취소·전달·수령 확인 API, Outbox 연결
3. 도메인/API 권한·상태·위치 검증 및 실제 PostgreSQL 중복 승인/취소/완료 경쟁 테스트
4. V5→V6 데이터 보존, 과거 대여/나눔 조회 및 목록 이전, 롤백과 알림 재시도 검증
5. 전체 test/build/integrationTest 후 변경 파일·API·검증·남은 정책 기록

## API 및 권한

JWT Principal의 ID와 DB의 USER 역할을 검증한다. 클라이언트의 giver_id/receiver_id는 행위자가 될 수 없다. 모든 시각은 ISO UTC Instant다.

| Method | Endpoint | 권한 / 성공 |
|---|---|---|
| POST | `/api/v1/user-books/{userBookId}/giveaways/requests` | 본인 도서가 아닌 GIVEAWAY/AVAILABLE 도서 신청, 201 |
| GET | `/api/v1/user-books/{userBookId}/giveaways/requests` | 현재 소유자의 제공자 신청 목록, 200 |
| GET | `/api/v1/giveaways?userBookId=&page=0&size=20` | 본인이 giver/receiver인 이력만, 200 |
| GET | `/api/v1/giveaways/{giveawayId}` | 이력의 giver/receiver만, 200 |
| POST | `/api/v1/giveaways/{giveawayId}/approve` | 신청 당시 giver이면서 현재 도서 소유자, 200 |
| POST | `/api/v1/giveaways/{giveawayId}/reject` | 신청 당시 giver이면서 현재 도서 소유자, REQUESTED만, 200 |
| POST | `/api/v1/giveaways/{giveawayId}/cancel` | REQUESTED는 receiver, APPROVED는 양쪽 당사자, 200 |
| POST | `/api/v1/giveaways/{giveawayId}/delivery` | giver이면서 현재 도서 소유자, APPROVED만, 200 |
| POST | `/api/v1/giveaways/{giveawayId}/completion` | DELIVERED의 receiver, 200 |

신청 본문은 `{"receiverLocationId":45,"comment":"직접 수령 가능합니다."}`다. 위치 ID는 필수 양수이며 comment는 선택/최대 1000자다. 새 위치는 기존 Location 등록 API로 먼저 등록한다. 처리 API에는 본문이 필요 없다.

응답 View는 id, userBookId, giverId, receiverId, receiverLocationId, status, requestedAt, approvedAt, deliveredAt, completedAt, processedAt, processedById, comment다. 종료 처리의 processedAt/processedById는 거절·마감·취소·완료 시각과 행위자를 보존한다. 승인/전달 시각은 각각 별도로 보존한다. 주소/정확 좌표를 새로운 나눔 조회 응답에 추가하지 않는다.

목록은 기존 PageResult(items/page/size/totalElements/totalPages)이며 ID 내림차순, size 1~100이다. 현재 소유자용 도서별 목록은 자신의 giver 이력만 보여 준다. 이전 소유자의 다른 신청자 정보를 새 소유자에게 넘기지 않는다. 과거 제공자는 범용 목록/상세에서 본인 이력을 계속 조회한다.

400은 필드/액션/페이지 오류, 401은 미인증, 403은 권한·타인 위치, 404는 없는 도서/이력/위치, 409는 상태·중복·비활성 위치 충돌이다. 409 본문은 `{"code":"GIVEAWAY_STATE_CONFLICT","message":"..."}`다. 관리자에게 일반 사용자 거래 강제 권한을 부여하지 않는다.

## 소유권 이전 및 기존 API 영향

- Book ID/서지와 UserBook ID는 유지한다. 최종 트랜잭션에서 owner=receiver, location=receiverLocation, status=HIDDEN, history=COMPLETED를 함께 기록한다. 공유 방식은 GIVEAWAY/기간 null을 유지한다.
- 기존 대여/연장 이력 및 신청의 소유자 스냅샷은 바뀌지 않는다. 새 소유자가 과거 대여 신청을 승인/거절하지 못하도록 기존 대여 서비스도 신청 owner를 검증한다. 신청자 취소 시 생성하는 처리 이력의 owner와 알림 수신자도 신청 당시 소유자로 보존한다. 신청자가 나눔으로 현재 소유자가 된 경우에도 본인의 과거 신청 취소는 가능하다. 이전 소유자의 대기 대여 신청을 자동으로 다른 상태로 바꾸지 않는다. 기존 취소/72시간 만료를 유지하며 만료 전 같은 신청자의 중복 재신청은 기존처럼 409가 될 수 있다.
- 거래 이력이 있는 도서 삭제는 409이며 HIDDEN을 사용할 수 있다. 이력 또는 보유 도서가 참조하는 위치 삭제도 409이고 비활성화를 사용할 수 있다. FK 이력 보존과 일치하는 명시적 오류로 바꾼 것이다.
- 기존 도서 삭제도 도서 행을 잠근다. 나눔 진행 중 도서 수정/삭제 및 제공자 보관 위치 변경은 차단한다. 수령 위치 비활성화는 완료 시 재검증하고, 비활성 상태라면 이전하지 않는다. 다시 활성화한 뒤 같은 수령 확인을 재시도할 수 있다.
- Location 수정/삭제의 기존 일괄 400 응답은 미존재 404, 권한 403, 상태 충돌 409로 구분했다. Long 경로 변수의 잘못된 NotBlank 검증도 Positive로 수정했다. 위치 소유자 비교는 값으로 비교한다.

## DB 및 알림

V6__giveaway_histories.sql은 별도 테이블, FK, 시간/상태/당사자 CHECK와 REQUESTED/활성 나눔 부분 유니크, 도서/제공자/수령자 조회 인덱스를 추가한다. 기존 행의 백필·삭제·열 변경은 없다. 자동 down migration은 제공하지 않으며, 운영 적용 시 백업 및 전진 마이그레이션을 사용한다. 완료된 소유권과 이력을 구버전 배포로 임의 복구하지 않는다.

Outbox 이벤트는 GIVEAWAY:REQUEST/APPROVE/REJECT/CANCEL/CLOSED/DELIVERY/COMPLETION이다. 신청·수령 확인은 giver, 승인·거절·마감·전달은 receiver, 취소는 반대 당사자에게 간다. title/sender/senderId/userBookId/giveawayId/status 및 최초 comment를 보존한다. 기존 재시도와 이벤트 ID를 재사용하며 실패 시 거래 상태를 되돌리지 않는다. Redis PubSub/SSE의 오프라인 수신 보관·읽음 확인은 기존과 같이 제공하지 않는다.

## 변경 파일

- domain/GiveawayHistory.java, UserBook.java, LoanHistory.java — 이력과 나눔/이전/취소 규칙, 과거 신청의 명시적 소유자 스냅샷
- repository/GiveawayHistoryRepository.java, UserBookRepository.java, LocationRepository.java — 조회, 잠금, 보존 제약 검사
- service/GiveawayService.java, controller/api/GiveawayController.java — 거래·조회·Principal·Outbox
- service/impl/LoanHistoryServiceImpl.java — 이전 소유자 신청의 승인/거절 권한 보강
- service/impl/UserBookServiceImpl.java, LocationServiceImpl.java 및 해당 기존 Controller — 잠금, 이력 보존 삭제 응답
- db/migration/V6__giveaway_histories.sql — 기존 데이터 보존 마이그레이션
- domain/GiveawayHistoryTest.java, UserBookApiTest.java, InfrastructureIntegrationTest.java — 정책/API/실제 DB 검증
- 이 문서, OPEN_QUESTIONS.md, IMPLEMENTATION_PLAN.md, README.md — 확정 정책과 사용/검증 안내

## 남은 정책

Q3/Q4는 이번 사용자 답변으로 확정했다. Q6 실제 레거시 데이터 발견 시 백필, Q7 대여 승인 후 인수 기한, Q8 위치 공개 범위는 기존 미확정 상태를 유지한다. 전달 완료 이후의 오류·분쟁 정정을 위한 운영자 기능은 별도 설계가 필요하며 일반 취소 API에 넣지 않는다.

## 검증 결과 — 2026-12-19

최종 실행 명령은 `$env:GRADLE_USER_HOME = Join-Path (Get-Location) '.gradle-user-home'; .\gradlew.bat test build integrationTest --no-daemon --offline`이다. Windows/Java 25 및 Docker Linux 엔진의 실제 PostgreSQL/PostGIS 17-3.7, Redis 7.4 컨테이너에서 검증했다.

| 검증 | 결과 |
|---|---|
| 일반·도메인·실제 JWT API 테스트 | 97개, 실패/오류/건너뜀 0 |
| PostgreSQL/PostGIS·Redis 통합 테스트 | 45개, 실패/오류/건너뜀 0 |
| test/build/integrationTest | BUILD SUCCESSFUL |
| 최종 Git diff 공백 검사 | 통과 |

기존 일반 80개/통합 32개를 유지하고, 일반 17개/통합 13개를 추가했다. 검증 내용은 다음과 같다.

- GIVEAWAY만 신청, 자기 도서/타인 위치/비활성 위치/누락·잘못된 입력/중복 신청 거부
- JWT Principal 권한, 관리자 일반 거래 거부, 제공자만 승인·거절·전달, 수령자만 수령 확인
- REQUESTED의 신청자 취소와 APPROVED의 양쪽 취소, 취소 후 HIDDEN, CLOSED 자동 복원 없음 및 재공개 후 새 신청
- DELIVERED 전 완료 불가, DELIVERED/COMPLETED 일반 취소 불가, 잘못된 시각 전이 거부
- 완료 전 소유권 유지, 완료 후 같은 UserBook/Book ID 및 서지 보존, owner/location/HIDDEN/COMPLETED의 원자적 변경, 보유 목록 이동
- 과거 제공자/수령자 조회 및 제3자 거부, 두 번의 실제 나눔 이후에도 대여/나눔 스냅샷과 권한 보존
- 이전 소유자의 대여 신청을 새 소유자가 승인/거절하지 못함, 신청자 취소의 처리 이력/알림은 과거 소유자 보존, 신청자가 현재 소유자가 된 경우에도 본인 과거 신청 취소 가능
- 실제 DB 병렬 신청·승인·수령 완료 한 건 성공, 전달과 취소 및 위치 비활성화와 완료의 직렬 결과 일관성
- 도서당 활성 나눔 및 도서/수령자 REQUESTED 부분 유니크, 종료 처리 시각·행위자 CHECK 제약
- V5의 계약/연장/Outbox를 보존하는 V6 적용, 재실행 시 추가 마이그레이션 0건
- 신청/승인/마감/소유권 이전/Outbox 롤백, 알림 수신자 검증, Redis 실패 뒤 같은 이벤트 재시도 및 완료 상태 유지
- 참조 이력이 있는 도서·위치 삭제 409, 나눔 진행 중 도서 및 제공자 위치 수정 차단

보고서는 `build/reports/tests/test/index.html`과 `build/reports/tests/integrationTest/index.html`에 생성했다. 운영 DB에 마이그레이션을 적용하거나 배포하지 않았다.

## 권장 다음 작업

Phase 5 안정화로 API 오류 응답 형식·문서와 CI 회귀 검증을 정비한다. Q7 인수 기한과 Q8 위치 공개 범위는 권장안을 제시하고 사용자 확정 후 해당 동작에 반영한다. 현재 미확정 정책을 임의로 구현하지 않는다.
