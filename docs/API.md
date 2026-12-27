# API 사용 및 호환 안내

위치 관리는 [V11 정확한 내 위치·도서별 공개 API](UNIFIED_PLACES.md)를 사용한다. 기존 보관·저장 목록 API는 호환용으로 유지한다.

기계 판독 문서는 [OpenAPI 3.1 JSON](api/openapi.json)이다. 실제 컨트롤러 작업을 수록하며 경로·메서드와 내부 참조를 테스트에서 검증한다. 런타임 Swagger UI나 공개 문서 엔드포인트를 추가하지 않았다. 기존 인증/서지/등록 DTO는 추가 필드가 있을 수 있으며 전체 필드는 `src/main/java/com/social/bookshare/dto`를 참고한다. 대여·연장·나눔·새 오류 및 위치 응답 스키마는 명시적으로 기술했다.

## 인증 및 기본 규칙

일반 API는 `Authorization: Bearer ACCESS_TOKEN`이 필요하다. signup/login/reissue 및 2fa/authenticate의 기존 진입 정책은 유지한다. reissue는 HttpOnly refreshToken 쿠키, 2fa/authenticate는 사전 인증 토큰 헤더를 사용한다. 토큰 생성·검증 방식과 성공 응답·쿠키 속성은 바꾸지 않았다. 관리자 계정의 거래 강제 변경은 지원하지 않는다.

거래 행위자는 Principal에서만 가져온다. `owner_id`는 권한 근거가 아니며 `loaner_id`는 기존 대여 API에서 대상 선택에만 사용한다. UTC 시각은 ISO 8601 `Z`로 반환한다. 목록은 page=0/size=20, ID 내림차순이며 size는 1~100이다. 검색 page_size는 서지 검색 1~100, 위치 검색 1~20이다.

## 공통 오류

오류 상태의 JSON 구조는 다음과 같다. 성공 응답은 기존 형태를 유지한다.

```json
{
  "timestamp": "2026-12-19T00:00:00Z",
  "status": 403,
  "code": "ACCESS_DENIED",
  "message": "요청을 수행할 권한이 없습니다.",
  "path": "/api/v1/loans/123/location",
  "requestId": "cbec55f7-4b48-4dbe-9930-578bd291f052",
  "fieldErrors": []
}
```

requestId는 서버에서 생성하고 `X-Request-Id` 헤더에도 넣는다. path에는 query string을 포함하지 않는다. 필드 검증 실패는 `fieldErrors: [{"field":"requestedDays","code":"Min"}]`처럼 필드와 제약 이름만 제공한다. 비밀번호·토큰·거절된 값·SQL·내부 예외 메시지/스택을 응답에 복사하지 않는다. 공통 오류 처리기의 500 로그에는 요청 ID와 예외 클래스만 남긴다.

| 상태 | 기본 code | 의미 |
|---|---|---|
| 400 | INVALID_REQUEST | JSON/필드/경로·쿼리 타입/요청 형식 오류 |
| 401 | AUTHENTICATION_REQUIRED | 미인증 또는 기존 로그인/재발급 인증 실패 |
| 403 | ACCESS_DENIED | 당사자·소유자·역할·정확 위치 공개 조건 불충족 |
| 404 | RESOURCE_NOT_FOUND | 없는 도서/거래/위치/경로 |
| 405 | METHOD_NOT_ALLOWED | 미지원 메서드, Allow 헤더 유지 |
| 408 | REQUEST_EXPIRED | 기존 도서 등록 확인 요청 만료 |
| 409 | STATE_CONFLICT | 상태/중복/무결성/동시 변경 충돌 |
| 415 | UNSUPPORTED_MEDIA_TYPE | 지원하지 않는 Content-Type |
| 429 | RATE_LIMIT_EXCEEDED | 재발급 요청 제한, 기존 Retry-After 헤더가 있으면 유지 |
| 500 | INTERNAL_ERROR | 서버 오류 |

기존 특수 코드는 유지한다. `LOAN_PERIOD_NOT_ACCEPTED`는 400, `LOAN_EXTENSION_DEADLINE_PASSED`/`LOAN_EXTENSION_PENDING`/`LOAN_EXTENSION_STATE_CONFLICT`/`GIVEAWAY_STATE_CONFLICT`는 409다. 새 `LOAN_PICKUP_DEADLINE_PASSED`는 승인 만료를 거래 처리에서 발견했을 때 409다. 이미 만료 정리가 끝난 계약의 재확정은 일반 상태 충돌일 수 있다. 클라이언트는 오류 메시지 문자열 대신 status/code를 사용한다.

SSE 연결 전 권한 오류도 JSON이다. 연결이 이미 시작된 후 발생하는 네트워크 종료를 JSON으로 바꾸지 않는다. 재발급의 rate-limit 필터만 제한적으로 버퍼링하므로 SSE 스트림은 버퍼링하지 않는다.

## 대여 및 승인 인수 기한

기존 `POST /api/v1/books/{userBookId}/loan/{actionType}`를 유지한다. actionType은 REQUEST_LOAN/APPROVE_LOAN/CANCEL_LOAN/REJECT_LOAN/CONFIRM_LOAN/VOID_LOAN/REQUEST_RETURN/CANCEL_RETURN/CONFIRM_RETURN이다. 승인·거절·무효화·반납 확인은 소유자, 확정·반납 요청/취소는 해당 대여자가 수행한다.

`loanDays`가 어떤 값으로든 제공되면 400과 제거 안내를 반환한다. 최초 기간은 확정 시 소유자의 도서 설정 1~30일에서 가져온다. 신청 자체의 72시간 만료와 승인 이후 인수의 72시간 만료는 서로 다른 기한이다.

새 승인은 approvedAt과 pickupExpiresAt=approvedAt+72시간을 기록한다. 확정은 `now < pickupExpiresAt`에서만 가능하다. 같거나 늦으면 계약 EXPIRED, 도서 AVAILABLE, 양쪽 Outbox 알림이며 다른 마감 신청은 자동 복원하지 않는다. 주기 작업 및 거래 처리에서 같은 도서 잠금을 사용한다. 조회는 정리 작업이 아직 실행되지 않았어도 기한이 지난 승인을 EXPIRED로 표시하며 DB를 변경하지 않는다.

기존 승인 건은 V7 적용 시점부터 72시간 유예한다. approvedAt은 알 수 없으므로 null을 유지하고 pickupExpiresAt만 정한다. 조회의 approvedAt=null을 실제 승인 일시로 해석하지 않는다. 대여가 확정된 뒤에는 인수 기한으로 만료하지 않는다.

신청/계약 조회는 `GET /api/v1/loan-applications`, `/{id}`, `GET /api/v1/loans`, `/{id}`이다. 계약 조회에는 approvedAt/pickupExpiresAt이 추가된다. 당사자 스냅샷과 기존 대여·연장·나눔의 권한/기간 정책은 각 기능 문서를 따른다.

## 위치 검색 및 거래 장소 정책 (V8)

도서 보관 장소와 거래 장소는 별도 데이터다. 기존 보관 위치를 공개 거래 장소나 상세 약속 장소로 자동 복사하지 않는다. 도서관은 공개 시설 주소·좌표를 반환한다. [상세 정책 및 전환 안내](HANDOFF_LOCATION_POLICY.md).

`GET /api/v1/books/{isbn13}/locations`의 개인 항목은 `handoffPlace`(PUBLIC/AREA, label, address, lat/lon, availability, area)를 포함한다. PUBLIC은 소장자가 명시적으로 지정한 공개 거래 지점이다. AREA는 0.05도 고정 격자의 중심·경계이며 상세 주소는 null이다. 개인 거리 구간과 정렬은 **공개 거래 지점/지역 중심**으로 계산하며 보관 좌표는 쿼리 projection·정렬에 사용하지 않는다. 공개 범위를 설정하지 않은 기존 도서는 위치 검색에 나오지 않는다.

도서관 항목은 `libraryCode`, `label`, `address`, `lat`, `lon`, `homepage`, `phone`을 제공한다. 공개 좌표가 잘못된 항목은 건너뛴다. 도서관 소장은 실시간 대출 가능 보장이 아니다. 도서관에 SocialShare 거래 신청을 생성하지 않는다.

| Endpoint | 권한·기능 |
|---|---|
| `GET /api/v1/loans/{id}/location` | 활성 계약 당사자의 거래 장소 제안 조회. 제안 전 revision=0, 주소·좌표=null |
| `PUT /api/v1/loans/{id}/location` | 소장자의 상세 장소 제안, shareWithParticipant=true 필수 |
| `POST /api/v1/loans/{id}/location/confirm` | 대여자가 확인한 revision 확정 |
| `POST /api/v1/loans/{id}/cancel` | 승인 후 인수 전 양쪽 당사자 모두 취소 가능, 204 |
| `GET /api/v1/giveaways/{id}/location` | APPROVED/DELIVERED 거래 당사자의 제안 조회 |
| `PUT /api/v1/giveaways/{id}/location` | APPROVED 상태 소장자의 상세 장소 제안 |
| `POST /api/v1/giveaways/{id}/location/confirm` | APPROVED 상태 수령자의 revision 확정 |

PUT 본문은 `{label,address,lat,lon,shareWithParticipant:true}`이며 이름/주소는 각각 최대 120/500자다. 확인 POST는 `{revision:1}`이다. 응답에는 userBookId/ownerId, label/address/lat/lon, revision/proposedAt/confirmedAt/confirmed가 포함된다. 호환 필드 locationId는 null이며 저장 장소 ID를 공개하지 않는다. 장소 변경 시 revision을 증가시키고 기존 확정을 해제한다. 오래된 revision 확인은 409다. 장소 미확정 인수/나눔 전달은 409다. 나눔의 승인 후 취소는 기존 `POST /giveaways/{id}/cancel`을 사용한다.

승인 대여는 72시간 인수 기한을 그대로 적용하며, 제안·확정으로 기한을 연장하지 않는다. 만료·취소·완료 및 제3자는 상세 장소에 접근할 수 없다. 대여 중에는 반납 장소를 다시 제안·확정할 수 있다. 보관 위치의 활성/수정 여부와 무관하게 승인 당사자가 명시적으로 공유한 별도 장소를 조회한다. 모든 변경·인수·취소는 같은 도서 행 잠금으로 직렬화한다. 소유권 이전 시 이전 소장자의 공개 거래 장소 설정은 제거한다.

## 기능별 상세

- [등록·공유 정책과 UTC](SHARING_POLICY_AND_UTC_CONTRACTS.md)
- [대여 거래 및 권한](DB_LOAN_WORKFLOW.md)
- [신청·계약 조회와 Outbox](LOAN_QUERIES_AND_OUTBOX.md)
- [연장](LOAN_EXTENSIONS.md)
- [나눔 및 소유권 이전](GIVEAWAY_WORKFLOW.md)
- [Phase 5 변경·CI·검증](PHASE_5_STABILIZATION.md)

과거 단계 문서의 Q7/Q8 미확정 표시는 당시 기록이다. 이번에 확정한 동작은 본 문서와 Phase 5 기록을 우선한다.


## 저장 위치 (V9)

본인 전용 재사용 목록 API와 기존 보관 장소 주소·좌표 수정 계약은 [저장 위치 문서](SAVED_PLACES.md)를 참고한다. 책 저장·거래 장소 제안과 재사용 위치 저장은 서버에서 같은 트랜잭션으로 처리한다.
