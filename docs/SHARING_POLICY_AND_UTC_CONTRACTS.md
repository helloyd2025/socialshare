# UserBook 공유 정책 API와 UTC 계약 모델

2026-12-19, 루트 개발 명세서의 확정 정책과 기존 등록/수정 흐름을 기준으로 작업했다.

## 변경된 동작

등록 요청 `POST /api/v1/user-books/register/request`와 수정 `PATCH /api/v1/user-books/inventory/update`에 shareType과 loanPeriodDays를 연결했다. RENT는 1~30일 필수, GIVEAWAY는 기간 null 필수다. 공유 방식과 기간이 없는 이전 요청은 400으로 거부하며 임의의 기본 기간을 넣지 않는다. 수정 요청에도 두 정책 필드를 함께 전달한다.

```json
{"shareType":"RENT","loanPeriodDays":14}
```

```json
{"shareType":"GIVEAWAY","loanPeriodDays":null}
```

위 JSON은 기존 서지·위치·도서 ID 필드에 추가하는 정책 부분이다. 기존 URL과 등록 요청/확정의 2단계 구조를 유지했다. confirm 단계에서도 Redis에서 읽은 정책을 재검증한다. 요청 단계에서 확보한 locationId를 재사용하여 확정 시 같은 위치를 중복 등록하지 않는다. 실제 Redis JSON 왕복 경로도 테스트한다.

GET inventory 응답에 shareType, loanPeriodDays를 추가했다. 등록/수정의 직접 상태 입력은 AVAILABLE/HIDDEN만 허용한다. 신규 등록에서 status를 생략하면 AVAILABLE을 사용한다. 수정에서 locationId와 새 주소를 모두 생략하면 기존 위치를 유지한다. 타인 소유 또는 비활성 위치는 사용할 수 없다. 소유자 ID는 값으로 비교한다.

PENDING_LOAN/LOANED/PENDING_RETURN/PENDING_GIVEAWAY 상태에서는 공유 정책과 위치·상태 등의 메타데이터 수정을 거부한다. PENDING_GIVEAWAY는 도메인 차단용 상태로 추가했으며 나눔 승인 API를 구현한 것은 아니다. 수정 권한 없음은 403, 진행 상태 충돌은 409, 잘못된 정책/상태 입력은 400이다.

## 계약 모델

LoanHistory의 loanDate, returnDate를 Instant로 바꾸고 dueDate, extensionCount, 계약 당시 owner를 추가했다. loanStatus는 문자열로 저장하고 승인 대기를 명시적인 APPROVED로 표현한다. 승인 대기 계약의 loanDays는 null이며, 대여 확정 시 당시 UserBook.loanPeriodDays를 최초 기간으로 고정한다. 신청자가 전달한 기대 기간을 계약 기간으로 복사하지 않는다.

확정 시 주입된 Clock의 UTC 시각을 loanDate로 저장하고 dueDate = loanDate + 최초 기간을 계산한다. 연체는 LOANED 상태에서 now >= dueDate다. 반납은 같은 Clock 기준 시각을 저장하며, 대여 전 시각·중복 확정·중복 반납을 거부한다. extensionCount는 0으로 시작한다. 실제 연장 승인 로직은 후속 작업이다.

반납 확인은 승인 대기 전용 조회 대신 LOANED 계약 조회를 사용한다. 같은 도서의 API 거래와 수정 경로는 UserBook 비관적 잠금 조회를 사용한다. 기존 Redis 잠금 및 알림 흐름의 전체 정합성 개선, DB 신청 서비스 전환, Principal 기반 대여 액션 권한 정리는 후속 단계에 남아 있다. 반납 요청 주체는 임의로 변경하지 않았다.

## DB 변경과 데이터 보존

V3__sharing_policy_and_utc_contracts.sql에 UserBook 공유 필드와 조합 CHECK, 계약 UTC 컬럼·상태·반납 예정일·연장 횟수·소유자 FK, 현재 계약 부분 유니크 인덱스를 추가했다. V1/V2는 수정하지 않았다. 과거 종료 계약과 승인/대여 중 계약 조회를 구분한다.

사용자가 아직 데이터가 없다고 설명한 조건에 맞춰 빈 도서/계약 테이블을 전환한다. 기존 user_books 또는 loan_histories 행이 발견되면 V3는 변경 전에 오류를 내고 트랜잭션을 중단한다. 기존 도서를 일괄 RENT/14일로 지정하거나 출처를 모르는 LocalDateTime을 UTC로 추정 변환하지 않는다. 기존 행이 있는 배포는 먼저 공유 방식·소유자 기간과 원래 시간대에 대한 명시적인 백필 계획이 필요하다. 이 제한은 통합 테스트로 검증한다.

기존 BaseEntity 감사 필드와 알림 시각은 이번 계약 모델 전환 범위에 포함하지 않았다. 운영 DB에는 적용하지 않았으며 테스트 컨테이너에만 적용한다.

## 변경 파일 범위

- UserBook, LoanHistory 및 관련 Repository와 Service 구현
- BookRegisterRequest, UserBookRegisterRequest, UserBookUpdateRequest, UserBookResponse
- UserBookController의 Bean Validation 및 오류 코드
- ISBN-only 등록의 className null 처리와 무라벨 Location 처리
- 등록 DTO의 JSON 기본 생성자 명시 및 선택 필드 setter 보완. 기존 모든 인자 생성자는 JSON creator에서 제외해 ISBN-only 요청의 권수/좌표 생략을 허용
- PostgreSQL 검색 쿼리의 nullable 문자열 파라미터를 명시적 문자열 cast로 처리
- V3 마이그레이션, UserBook/LoanHistory 도메인 테스트, 실제 서비스 기반 MockMvc API 테스트, PostGIS/Redis 통합 테스트와 기존 fixture

## 최종 검증 결과

```powershell
$env:GRADLE_USER_HOME = Join-Path (Get-Location) '.gradle-user-home'
.\gradlew.bat test build integrationTest --no-daemon --offline
```

2026-12-19 최종 실행은 2분 28초 후 BUILD SUCCESSFUL로 종료했다. 일반 테스트 53개와 실제 PostgreSQL/PostGIS·Redis 통합 테스트 10개가 모두 통과했다. 실패·오류·skip은 0개다. bootJar/jar/build 및 git diff --check도 통과했다.

추가 검증은 두 단계 등록과 inventory 응답의 공유 정책, 1/30일 경계, 잘못된 기간 거부, 캐시된 정책의 확정 시 재검증, 수정 권한·위치 소유권·거래 중 수정 차단, 고정 Clock 기반 계약 기간/반납 예정일/연체 경계, 실제 DB의 UTC 저장과 현재 계약 조회, 실제 Redis DTO 왕복, 기존 행이 있을 때 V3 실패와 행 보존을 포함한다.

중간 테스트에서 발견한 문제는 테스트 컨텍스트 간 캐시 중복, 등록 DTO의 생성자 자동 선택, PostgreSQL lower(null 파라미터)의 타입 해석이었다. 컨텍스트의 Redis 모의 Bean 이름을 통일하고 DTO creator를 명시했으며 검색 문자열 파라미터를 cast하여 수정했다. 실패 테스트를 제외하지 않고 최종 전체 실행으로 확인했다.

### 이어서 권장하는 작업

DB LoanApplication을 대여 신청/승인/취소 서비스에 연결하고 3일 만료 작업 및 Principal 기반 거래 권한을 정비한다. 연장 신청/승인 API는 dueDate/extensionCount를 기반으로 이어서 구현한다. 미확정 반납 주체와 나눔 취소 정책은 OPEN_QUESTIONS에 남긴다.
