# SocialShare 개발 지속 작업 명세서 (Codex용)

- 문서 버전: 1.0
- 목적: 기존 SocialShare 저장소를 Codex가 인수하여, 기존 구현을 보존하면서 위치 기반 P2P 도서 공유 서비스의 대여·무료 나눔 정책을 구현하고 안정화하기 위한 작업 지침
- 기준 소스: 사용자가 제공한 `socialshare-main.zip` (압축 내 파일 타임스탬프: 2026-01-22)
- 주의: 이 문서는 기존 소스의 현재 구현 상태와 이후 대화에서 확정된 제품 정책을 구분한다. 저장소의 실제 최신 상태가 ZIP과 다를 수 있으므로 Codex는 작업 시작 시 반드시 현재 체크아웃을 다시 조사해야 한다.

---

## 0. Codex에게 전달할 최우선 지시

당신은 기존 SocialShare 프로젝트를 이어서 개발하는 시니어 Spring 백엔드 엔지니어다.

**먼저 저장소를 읽고 현재 상태를 진단한 다음 구현하라.** 아래 명세만 보고 기존 코드를 통째로 교체하거나, 기존 구조와 무관한 새 프로젝트를 만들지 않는다.

작업 시작 순서:

1. `git status`, 현재 브랜치, 최근 커밋, 프로젝트 루트 구조를 확인한다.
2. `README`, `build.gradle`, 설정 파일, Entity/Repository/Service/Controller/DTO 및 테스트를 확인한다.
3. 기존 구현과 이 명세의 차이를 `docs/IMPLEMENTATION_GAP.md`에 정리한다.
4. 현재 테스트를 실행하고, 실패 여부와 환경 의존성을 기록한다.
5. 구현 계획을 작은 단계로 나눈 뒤, 데이터 모델 → 도메인 로직 → 서비스 → API → 테스트 순서로 작업한다.
6. 각 단계 후 관련 테스트를 실행한다. 마지막에는 전체 테스트 및 빌드 결과를 보고한다.
7. DB 변경은 기존 데이터 손실이 없는 마이그레이션 방식으로 처리한다. 운영 데이터 테이블을 임의로 drop/recreate 하지 않는다.
8. 사용자 확인이 필요한 정책은 임의로 결정하지 말고 `docs/OPEN_QUESTIONS.md`에 남긴다.

**완료 기준:** 단순히 컴파일되는 상태가 아니라, 아래 정책이 서비스 계층에서 검증되고 자동화 테스트로 입증되어야 한다.

---

## 1. 제품 개요 및 범위

### 1.1 제품 정의

SocialShare는 **위치 기반 P2P 도서 공유 플랫폼**이다.

사용자는 자신이 보유한 도서를 등록하고, 위치를 기준으로 다른 사용자가 공유하는 도서를 탐색한다. 도서 공유 방식은 다음 두 가지다.

- `RENT`: 대여
- `GIVEAWAY`: 무료 나눔

핵심 사용자 흐름은 도서 등록 → 주변 공유 도서 탐색 → 대여 신청/승인/확정 및 반납, 또는 무료 나눔 신청/승인/전달/수령 확인이다.

### 1.2 이번 구현 범위

우선순위는 다음과 같다.

1. 기존 회원/인증 및 도서 등록·검색 기능의 회귀 방지
2. 사용자 보유 도서(UserBook)에 공유 방식 및 대여 기간 정책 반영
3. 대여 기간 고정, 연장 신청/승인/거절, 반납 및 연체 계산
4. 무료 나눔 신청·승인·거절·전달·수령 확인 및 소유권 이전
5. 권한 검증, 트랜잭션, 동시성 제어, 알림
6. 테스트 및 API 문서화

### 1.3 이번 범위에서 제외

- 결제/유료 대여/정산: 현재 미정. 이번 구현에서는 결제 기능을 만들지 않는다.
- SNS 기능: 친구/팔로우, 게시물, 댓글, 좋아요, 피드, 독서 커뮤니티는 핵심 기능 이후 확장한다.
- 실제 Gemini API 연동: 의존성이 존재한다는 사실만으로 기능이 구현되어 있다고 간주하지 않는다. 별도 요구가 없으면 이번 대여·나눔 작업에 포함하지 않는다.

---

## 2. 기존 소스 기준 아키텍처 및 현황

아래는 제공된 ZIP에서 확인된 내용이다. Codex는 현재 체크아웃과 차이가 있으면 현재 체크아웃을 우선하고 차이를 기록한다.

### 2.1 기술 스택

- Java toolchain: 25
- Spring Boot: 4.0.1
- Gradle
- Spring Web MVC, Spring Data JPA, Spring Security, Validation
- PostgreSQL 및 Hibernate Spatial/PostGIS
- Redisson/Redis
- JWT 인증, TOTP 2단계 인증
- Bucket4j
- SSE 기반 알림 구현 관련 코드

### 2.2 주요 패키지

기본 패키지: `com.social.bookshare`

- `config`: 보안, JPA 감사, Redis/Redisson, Spatial 설정
- `controller/api`: REST API
- `domain`: `User`, `Book`, `UserBook`, `Location`, `LoanHistory`, `UserKey`
- `dto/request`, `dto/response`
- `repository`
- `service`, `service/impl`
- `utils`

### 2.3 대여 관련 기존 구현

- `UserBook.Status`: `AVAILABLE`, `PENDING_LOAN`, `LOANED`, `PENDING_RETURN`, `HIDDEN`, `EXPIRED`, `BANNED`
- `LoanHistory.LoanStatus`: `LOANED`, `RETURNED`, `CANCELED`, `REJECTED`, `PREOCCUPIED`
- `LoanHistoryServiceImpl.LoanAction`: `REQUEST_LOAN`, `APPROVE_LOAN`, `CANCEL_LOAN`, `REJECT_LOAN`, `CONFIRM_LOAN`, `VOID_LOAN`, `REQUEST_RETURN`, `CANCEL_RETURN`, `CONFIRM_RETURN`
- 대여 신청은 현재 `Redisson RMapCache`에 3일 TTL로 임시 저장하는 구조다.
- 대여 승인 시 `UserBook` 상태 변경 및 `LoanHistory` 생성, 다른 신청의 `PREOCCUPIED` 기록, Redisson lock 사용 로직이 있다.
- 대여 확정 시 `LoanHistory.confirmLoan()`에서 대여일을 기록한다.
- 현재 `LoanHistory`는 `loanDays`와 `loanDate`를 기준으로 연체를 계산한다.

### 2.4 기존 코드에서 확인해야 할 위험/개선 지점

아래는 Codex가 반드시 검증할 항목이며, 조사 없이 모두 결함이라고 단정하지 않는다.

- 현재 `LoanHistory`에는 명시적인 `dueDate`가 없고, 연장 이력도 없다.
- 기존 대여 신청 DTO `LoanRequest`는 신청자가 `expectedLoanDays`를 전달하는 형태다. 확정 정책에서는 대여자가 기간을 선택하지 않도록 바꿔야 한다.
- 기존 `UserBook`에는 공유 방식과 소유자 지정 대여 기간 필드가 없다.
- 기존 대여 action API는 `owner_id`, `loaner_id`를 요청 파라미터로 받는다. 인증 Principal을 기준으로 행위자를 결정하도록 개선하고, 클라이언트가 전달한 사용자 ID를 신뢰하지 않는다.
- 기존 `LoanHistoryRepository`의 승인/현재 대여 조회는 상태와 날짜 null 여부에 의존한다. 연장·나눔 도입 후 모호하지 않도록 명시적인 상태/현재 계약 조회를 재설계한다.
- 기존 Redisson lock의 획득/해제 및 예외 처리, Redis 상태와 DB 트랜잭션 사이의 정합성을 검토한다. InterruptedException을 삼키고 정상 응답으로 끝내지 않는다.
- 기존 `UserBookRepository`에 `findByUser(...)`가 있으나 Entity 필드는 `owner`다. 실제 Spring Data 파생 쿼리와 컴파일/실행 여부를 확인하고 올바른 메서드명으로 정리한다.
- 기존 `schema.sql`에는 `user_books`에 `isbn13` 인덱스를 생성하려는 부분이 있으나 ZIP의 `UserBook` Entity에는 `isbn13` 컬럼이 없다. 실제 DB 스키마와 대조해 수정한다.
- 테스트는 ZIP 기준 컨텍스트 로딩 테스트 1개뿐이다. 도메인/서비스/API/동시성 테스트를 보강한다.
- `UserBook.updateUserBook()`가 상태를 임의로 변경할 수 있는 구조다. 대여/나눔 중 불법 상태 변경이 발생하지 않도록 도메인 메서드 및 서비스 검증을 강화한다.
- 무료 나눔 완료 시 Location은 수령자 소유의 Location이어야 한다. 제공자의 Location을 수령자의 보유 도서에 그대로 연결하지 않는다.

---

## 3. 확정된 제품 정책

아래 항목은 제품 요구사항으로 확정되어 있으며, 구현 편의를 이유로 변경하지 않는다.

### 3.1 공유 방식

`UserBook` 단위로 공유 방식을 저장한다.

- `RENT`: 대여
- `GIVEAWAY`: 무료 나눔

무료 나눔에는 대여 기간이 적용되지 않는다. 대여 도서에는 대여 기간이 필수다.

### 3.2 최초 대여 기간

- 대여 기간은 도서 소유자가 도서별로 설정한다.
- 최소 1일, 최대 30일.
- 대여 공유 도서 등록 시 필수.
- 대여 신청자는 기간을 입력하거나 변경할 수 없다.
- 대여가 확정되는 시점에 당시 `UserBook.loanPeriodDays` 값을 `LoanHistory`에 복사하여 계약 기간으로 고정한다.
- 대여 중에는 `UserBook.loanPeriodDays` 변경을 금지한다.
- 무료 나눔 도서에는 `loanPeriodDays`를 적용하지 않으며 null로 둔다.
- 최초 기간은 `LoanHistory.loanDays`로 보존한다.

### 3.3 대여 연장

- 대여자는 연장 희망 일수를 직접 신청한다.
- 신청 가능 일수: 최소 1일, 최대 14일.
- 대여 계약 건당 **승인되는 연장은 최대 1회**다.
- 거절된 연장은 승인 횟수에 포함하지 않으며, 반납 예정일 전이라면 다시 신청할 수 있다.
- 승인되면 기존 반납 예정일에 신청 일수를 더한다. 연장 기준일을 현재 시각으로 재설정하지 않는다.
- 승인되면 해당 계약은 더 이상 연장할 수 없다.
- 거절되면 기존 반납 예정일을 유지한다.
- 연장 요청 중에도 `UserBook` 및 `LoanHistory`의 대여 상태는 계속 `LOANED`다.
- 연장 신청/승인/거절은 소유자와 현재 대여자만 수행할 수 있다.
- 승인과 반납이 동시에 처리되지 않도록 동일한 도서/대여 계약에 대한 잠금 및 DB 트랜잭션을 적용한다.
- 연장 신청 시 소유자에게 알림, 승인/거절 시 대여자에게 알림을 보낸다.

### 3.4 연장 신청 허용 시점 — 확정 A안

**연장 신청은 반납 예정일 전까지만 허용한다.**

- `now < dueDate`인 경우에만 신청 가능.
- 반납 예정일 당일(`now >= dueDate`)부터 신청 불가.
- 연체가 시작된 뒤에는 신청 불가.
- 연장 신청이 반납 예정일 전에 정상 접수되었다면 소유자는 반납 예정일이 지난 후에도 해당 신청을 승인 또는 거절할 수 있다. 단, 반납이 이미 완료되었거나 계약이 더 이상 `LOANED`가 아니라면 승인할 수 없다.
- 시간대 기준을 프로젝트 전체에서 일관되게 사용한다. DB/서버 시간대 및 `Clock` 주입 전략을 확인하고 테스트에서 시간을 고정할 수 있게 한다.

### 3.5 최대 대여 가능 기간

최초 최대 30일 + 승인 연장 최대 14일 = 최초 대여 시작일 기준 최대 44일이다.

단, 연장은 최초 기간이 아니라 기존 `dueDate`에 더한다.

### 3.6 무료 나눔

- 무료 나눔은 금전 거래 없이 소유권을 이전하는 방식이다.
- 나눔 신청자는 수령 의사를 신청한다.
- 제공자는 신청을 승인 또는 거절할 수 있다.
- 제공자가 승인하면 다른 신청은 마감한다.
- 승인 후 실제 도서 전달을 진행한다.
- 제공자가 전달 완료를 표시한다.
- 수령자가 수령 확인을 완료하면 소유권을 이전한다.
- 나눔 완료 이후 일반 취소는 허용하지 않는다. 오류 정정은 운영자 조정 절차로 처리한다.
- 나눔 완료 시 기존 `UserBook` 레코드의 `owner`를 제공자에서 수령자로 변경하는 방식을 우선한다. `Book` 서지 정보는 유지한다.
- 기존 소유자의 보유 도서 목록에서는 빠지고, 수령자의 보유 도서 목록에 자동 등록된다.
- 수령자 보유 도서는 자동 공유하지 않는다. 완료 후 기본 상태는 `HIDDEN`(비공개)이다.
- 수령자는 본인 소유의 `Location`을 선택하거나 등록해야 한다. 제공자 소유 Location을 그대로 연결하지 않는다.
- 나눔 이력은 별도로 보존한다. 소유권이 변경되어도 과거 제공자/수령자/진행 상태를 조회할 수 있어야 한다.
- 완료된 나눔을 `UserBook.Status.GIVEN_AWAY`로 유지할 필요는 없다. 현재 소유자의 보유 도서 레코드이므로 `HIDDEN`이 기본값이다.

### 3.7 SNS/결제 확장

SNS와 결제는 이번 핵심 구현에서 제외하되, 도메인 경계를 훼손하지 않도록 설계한다. 대여 및 나눔은 별도 거래 이력 엔티티로 분리한다.

---

## 4. 권장 데이터 모델 변경

Codex는 기존 naming convention과 DB 스키마를 확인한 뒤 아래 개념을 반영한다. 필드명/타입은 기존 프로젝트 규칙에 맞춰 조정할 수 있으나 정책 의미는 유지한다.

### 4.1 UserBook 변경

기존 `UserBook`에 다음을 추가한다.

| 필드 | 타입 예시 | 규칙 |
|---|---|---|
| `shareType` | enum `ShareType` | `RENT`, `GIVEAWAY`; 필수 |
| `loanPeriodDays` | Integer | RENT만 1~30 필수, GIVEAWAY는 null |

기존 `owner`, `location`, `book`, `comment`, `status`는 유지한다.

도메인 메서드 예시:
- `registerAsRent(periodDays)`
- `registerAsGiveaway()`
- `changeLoanPeriod(periodDays)` — 대여/나눔 진행 중에는 금지
- `transferOwnership(newOwner, receiverLocation)` — 완료된 나눔 트랜잭션에서만 호출
- 기존 `updateUserBook()`에서 상태를 무제한 변경하지 않도록 정비

`UserBook.Status` 기존 값은 유지하고, 나눔 신청 승인 후 진행 상태 표현이 필요하면 `PENDING_GIVEAWAY`를 추가한다. `GIVEN_AWAY`는 소유권 이전 방식에서는 기본적으로 추가하지 않는다. 나눔 진행 상태는 `GiveawayHistory.status`가 관리한다.

### 4.2 LoanHistory 변경

기존 `LoanHistory`에 다음을 추가/정비한다.

| 필드 | 타입 예시 | 설명 |
|---|---|---|
| `dueDate` | LocalDateTime | 현재 반납 예정 시각 |
| `extensionCount` | Integer | 승인된 연장 횟수, 기본 0 |
| `loanDays` | Integer | 최초 계약 대여 일수, 1~30 |
| `loanDate` | LocalDateTime | 실제 대여 확정 시각 |
| `returnDate` | LocalDateTime | 실제 반납 확인 시각 |

- `dueDate`는 대여 확정 시 `loanDate + loanDays`로 계산한다.
- 연장 승인 시 `dueDate = dueDate + requestedDays`.
- `loanDays`는 최초 기간을 보존하며 연장으로 변경하지 않는다.
- `isOverdue()`는 `returnDate == null && now >= dueDate` 기준으로 판단한다. 정확한 경계 규칙은 `Clock`과 테스트로 일관되게 구현한다.
- 실제 반납일은 `returnDate`에 저장한다.
- 현재 계약 조회가 여러 건 중 하나를 잘못 선택하지 않도록 repository query와 unique/locking 전략을 정비한다.

### 4.3 신규 LoanExtension 엔티티

대여 연장 신청은 별도 이력으로 관리한다.

권장 필드:

| 필드 | 타입 예시 | 설명 |
|---|---|---|
| `id` | Long | PK |
| `loanHistory` | ManyToOne | 대상 대여 계약 |
| `requestedDays` | Integer | 1~14 |
| `status` | enum | `REQUESTED`, `APPROVED`, `REJECTED`, `CANCELED` |
| `requestedAt` | LocalDateTime | 신청 시각 |
| `processedAt` | LocalDateTime | 승인/거절 처리 시각 |
| `comment` | String | 선택 메모 |
| `createdAt/updatedAt` | BaseEntity | 감사 필드 |

정책:
- 한 계약에 승인된 연장은 최대 1건.
- 동시에 `REQUESTED` 상태인 연장 신청은 최대 1건.
- 거절 후에는 반납 예정일 전까지 재신청 가능.
- 취소는 대여자 본인이 요청 상태에서만 가능.
- DB 제약/트랜잭션/잠금으로 동시 중복 신청을 막는다.

`LoanHistory.extensionCount`와 연장 이력 상태는 반드시 같은 트랜잭션에서 정합성을 유지한다.

### 4.4 신규 GiveawayHistory 엔티티

무료 나눔 진행 및 이력을 별도 관리한다.

권장 필드:

| 필드 | 타입 예시 | 설명 |
|---|---|---|
| `id` | Long | PK |
| `userBook` | ManyToOne | 나눔 대상 UserBook |
| `giver` | User | 제공자 |
| `receiver` | User | 신청/수령자 |
| `receiverLocation` | Location | 수령자 본인 소유 Location |
| `status` | enum | 진행 상태 |
| `requestedAt` | LocalDateTime | 신청 시각 |
| `approvedAt` | LocalDateTime | 승인 시각 |
| `deliveredAt` | LocalDateTime | 제공자 전달 완료 시각 |
| `completedAt` | LocalDateTime | 수령 확인 및 소유권 이전 시각 |
| `comment` | String | 선택 메모 |
| `createdAt/updatedAt` | BaseEntity | 감사 필드 |

상태:
- `REQUESTED`
- `APPROVED`
- `REJECTED`
- `CANCELED`
- `DELIVERED`
- `COMPLETED`

진행 규칙:
- 여러 사용자가 신청할 수 있는 단계는 `REQUESTED`로 관리한다.
- 제공자가 한 신청을 승인하면 나머지 `REQUESTED` 신청은 더 이상 승인할 수 없게 처리한다. 필요 시 나머지를 `REJECTED` 또는 별도 `CLOSED`로 정리한다. 이 상태 표현은 기존 API/UX와 맞춰 구현하되, 중복 승인은 절대 허용하지 않는다.
- 제공자 승인 시 `UserBook`을 `PENDING_GIVEAWAY`로 전환한다.
- 전달 완료는 승인된 거래에서 제공자만 처리한다.
- 수령 확인은 승인된 수령자만 처리한다.
- 수령 확인 완료 시 소유권 이전 및 이력 `COMPLETED` 처리를 원자적으로 수행한다.
- 완료 후 취소 불가.

### 4.5 과거 소유자 정보 보존

나눔 완료 시 `UserBook.owner`를 변경하므로 과거 대여/나눔 거래의 행위자 정보는 거래 이력에 독립적으로 보존되어야 한다.

- `LoanHistory`는 대여자와 대여 계약을 보존한다.
- `GiveawayHistory`는 giver/receiver를 보존한다.
- 과거 이력이 현재 `UserBook.owner` 변경으로 의미가 바뀌지 않도록 조회 DTO와 Repository를 설계한다.

### 4.6 ERD 개념 관계

- `User 1:N UserBook` (현재 소유자)
- `Book 1:N UserBook`
- `Location 1:N UserBook` (현재 보관/공유 위치; Location 소유자와 UserBook owner 일치 검증)
- `UserBook 1:N LoanHistory`
- `LoanHistory 1:N LoanExtension`
- `UserBook 1:N GiveawayHistory`
- `GiveawayHistory`는 `giver`, `receiver`, `receiverLocation`을 별도 참조

기존 데이터 마이그레이션 시:
- 기존 UserBook의 `shareType`은 제품 결정에 맞춰 일괄 `RENT`로 볼 수 있는지 검토한다. 데이터 의미를 확인하지 않고 자동 변환하지 말고, 마이그레이션 기본값/백필을 명시한다.
- 기존 대여 중인 `LoanHistory`의 `dueDate`는 `loanDate + loanDays`로 백필한다.
- `extensionCount`는 0으로 백필한다.
- 마이그레이션 스크립트는 재실행 안전성과 롤백 전략을 갖춘다.

---

## 5. 상태 전이 규칙

### 5.1 UserBook 상태

기존:
- `AVAILABLE`
- `PENDING_LOAN`
- `LOANED`
- `PENDING_RETURN`
- `HIDDEN`
- `EXPIRED`
- `BANNED`

추가 고려:
- `PENDING_GIVEAWAY`: 제공자가 신청을 승인하고 전달/수령 확인을 기다리는 동안 사용

대여 흐름:
- `AVAILABLE` → 대여 승인 → `PENDING_LOAN`
- `PENDING_LOAN` → 대여자 확정 → `LOANED`
- `PENDING_LOAN` → 소유자 무효화 → `AVAILABLE`
- `LOANED` → 반납 요청 → `PENDING_RETURN`
- `PENDING_RETURN` → 반납 요청 취소 → `LOANED`
- `PENDING_RETURN` → 소유자 반납 확인 → `AVAILABLE`

무료 나눔 흐름:
- 공유 가능한 나눔 도서 상태에서 신청 접수는 `UserBook` 상태를 바꾸지 않아도 된다.
- 제공자 승인 → `PENDING_GIVEAWAY`
- 전달 완료 및 수령 확인 → `owner`를 receiver로 변경, `location`을 receiverLocation으로 변경, status `HIDDEN`
- 승인 후 거래 취소/실패 시 복귀 정책을 명시적으로 구현한다. 단, 완료 후 취소는 불가.

공유 도서 노출:
- `AVAILABLE` 상태만 탐색 노출하는 기존 정책을 확인한다.
- `HIDDEN`, `PENDING_GIVEAWAY`, `LOANED`, `PENDING_RETURN`, `BANNED`, `EXPIRED`는 일반 검색 결과에 노출하지 않는다. 기존 제품 동작이 다르면 차이를 기록한다.

### 5.2 LoanHistory 상태

기존 enum 값은 유지하되 상태 null을 “승인됐지만 아직 확정되지 않음”의 의미로 계속 사용하지 않는 방향을 권장한다. 가능하면 명시적 `APPROVED` 상태를 도입해 null 상태를 제거한다. 단, 기존 데이터 호환성과 repository query를 함께 마이그레이션한다.

권장 상태:
- `APPROVED`: 소유자 승인, 대여자 확정 대기
- `LOANED`: 대여 확정
- `RETURNED`: 반납 완료
- `CANCELED`
- `REJECTED`
- `PREOCCUPIED`

기존 시스템과 호환이 필요하면 단계적 마이그레이션을 수행한다.

### 5.3 LoanExtension 상태

- `REQUESTED` → `APPROVED`
- `REQUESTED` → `REJECTED`
- `REQUESTED` → `CANCELED` (대여자 취소)
- terminal 상태에서 재처리 불가

### 5.4 GiveawayHistory 상태

- `REQUESTED` → `APPROVED` / `REJECTED` / `CANCELED`
- `APPROVED` → `DELIVERED`
- `DELIVERED` → `COMPLETED`
- `COMPLETED`는 terminal 상태이며 일반 취소/수정 불가

---

## 6. API 설계 제안

기존 API 규칙을 존중하되, 인증 사용자 식별은 `@AuthenticationPrincipal PrincipalDetails`에서 가져온다. `owner_id`, `loaner_id`, `giver_id`, `receiver_id`를 클라이언트가 임의로 전달해 행위자를 결정하게 하지 않는다.

모든 요청은 DTO + Bean Validation을 사용하고, 일관된 오류 응답 형식을 사용한다. 아래 URL은 권장안이며 기존 클라이언트 호환성 확인 후 확정한다.

### 6.1 도서 등록/수정

기존:
- `POST /api/v1/user-books/register/request`
- `POST /api/v1/user-books/register/confirm`
- `GET /api/v1/user-books/inventory`
- `PATCH /api/v1/user-books/inventory/update`
- `DELETE /api/v1/user-books/inventory/{userBookId}/delete`

변경:
- 등록 요청 DTO에 `shareType` 추가.
- `shareType=RENT`이면 `loanPeriodDays` 필수(1~30).
- `shareType=GIVEAWAY`이면 `loanPeriodDays`는 null.
- 등록 확정 시에도 서버에서 동일 규칙 재검증.
- 수정 시 소유자 확인, 공유/거래 상태 확인.
- 대여 중(`PENDING_LOAN`, `LOANED`, `PENDING_RETURN`) 또는 나눔 진행 중(`PENDING_GIVEAWAY`)에는 공유 방식/대여 기간/위치 등 거래에 영향을 주는 필드 변경 금지.
- 사용자가 status를 직접 전달해 임의로 `LOANED`/`PENDING_RETURN` 등으로 바꾸지 못하게 한다. 상태 변경은 도메인 액션으로만 한다.

예시 등록 데이터:
```json
{
  "shareType": "RENT",
  "loanPeriodDays": 14,
  "comment": "책 상태 양호",
  "locationId": 12
}
```

무료 나눔:
```json
{
  "shareType": "GIVEAWAY",
  "loanPeriodDays": null,
  "comment": "무료로 나눔합니다",
  "locationId": 12
}
```

### 6.2 대여 기존 API

기존:
- `POST /api/v1/books/{userBookId}/loan/{actionType}`

현재 신청 요청에 `loanDays`를 전달하는 구조는 제거하거나 무시하지 말고 명시적으로 deprecate/호환 정책을 정한다. 새 대여 신청은 신청 기간을 받지 않는다. 서버가 `UserBook.loanPeriodDays`를 읽어 계약에 저장한다.

권장 action:
- `request`: 대여 신청 (현재 사용자 = 대여자)
- `approve`: 소유자 승인
- `reject`: 소유자 거절
- `cancel`: 신청자 취소
- `confirm`: 승인된 대여자가 대여 확정
- `void`: 소유자가 확정 전 승인 무효화
- `return/request`: 현재 대여자 반납 요청
- `return/cancel`: 반납 요청 취소 주체는 기존 구현을 확인하고 정책/권한을 명확히 정의
- `return/confirm`: 소유자 반납 확인

기존 코드의 `requestReturn()`은 소유자가 요청하도록 구현되어 있으나 일반적인 흐름과 혼동될 수 있다. 기존 클라이언트/제품 의도를 확인한 후 API/권한을 정리하고, 이 명세에 없는 반납 요청 주체를 임의로 뒤집지 말고 `OPEN_QUESTIONS.md`에 기록한다.

대여 신청 검증:
- 도서가 `RENT`인지 확인.
- 도서 상태가 신청 가능한 상태인지 확인.
- 신청자가 소유자 본인이 아닌지 확인.
- 대여 기간은 서버가 `UserBook.loanPeriodDays`에서 가져온다.
- 기존 Redis 3일 TTL 정책은 유지할지, DB 영속 신청으로 바꿀지 기존 동작과 운영 요구를 분석한 후 결정한다. 어떤 경우든 TTL 만료/취소/승인 시 데이터 정합성을 보장한다.

### 6.3 대여 연장 API (신규)

권장:
- `POST /api/v1/loans/{loanHistoryId}/extensions`
- `POST /api/v1/loans/{loanHistoryId}/extensions/{extensionId}/approve`
- `POST /api/v1/loans/{loanHistoryId}/extensions/{extensionId}/reject`
- `POST /api/v1/loans/{loanHistoryId}/extensions/{extensionId}/cancel`
- `GET /api/v1/loans/{loanHistoryId}/extensions` (필요 시)

신청 body:
```json
{
  "requestedDays": 7,
  "comment": "시험 기간이라 일주일 연장하고 싶습니다."
}
```

신청 검증:
1. 인증 사용자가 해당 계약의 현재 대여자인가?
2. 계약 상태가 `LOANED`인가?
3. 현재 시각이 `dueDate`보다 이전인가? 반드시 `now < dueDate`.
4. `requestedDays`가 1~14인가?
5. `extensionCount == 0`인가?
6. 같은 계약에 `REQUESTED` 상태 연장 신청이 없는가?
7. 반납 처리 중/완료가 아닌가?

승인 검증:
1. 인증 사용자가 해당 `UserBook`의 현재 소유자인가?
2. 연장 요청이 `REQUESTED`인가?
3. 계약이 아직 `LOANED`인가? 반납 완료/반납 처리 상태라면 승인 불가.
4. `extensionCount == 0`인가?
5. 승인 처리와 반납 처리의 경쟁 조건을 잠금으로 방지한다.
6. 트랜잭션 내에서 `dueDate += requestedDays`, `extensionCount += 1`, extension status `APPROVED`, `processedAt` 기록을 함께 수행한다.

거절:
- 소유자만 가능.
- `REQUESTED`에서만 가능.
- `dueDate`와 `extensionCount`는 변경하지 않는다.
- 상태를 `REJECTED`로 바꾸고 처리 시각을 기록한다.
- 반납 예정일 전이라면 이후 새 신청이 가능하다.

취소:
- 대여자만 가능.
- `REQUESTED`에서만 가능.
- `CANCELED` 처리한다.

### 6.4 무료 나눔 API (신규)

권장:
- `POST /api/v1/user-books/{userBookId}/giveaways/requests` — 신청
- `GET /api/v1/user-books/{userBookId}/giveaways/requests` — 제공자 신청 목록
- `POST /api/v1/giveaways/{giveawayId}/approve` — 제공자 승인
- `POST /api/v1/giveaways/{giveawayId}/reject` — 제공자 거절
- `POST /api/v1/giveaways/{giveawayId}/cancel` — 신청자 취소
- `POST /api/v1/giveaways/{giveawayId}/delivery` — 제공자 전달 완료
- `POST /api/v1/giveaways/{giveawayId}/completion` — 수령자 수령 확인 및 소유권 이전

신청 body 예시:
```json
{
  "receiverLocationId": 45,
  "comment": "직접 수령 가능합니다."
}
```

신청 검증:
- 도서 `shareType=GIVEAWAY`.
- 도서가 신청 가능한 공개 상태.
- 신청자가 현재 소유자가 아님.
- `receiverLocation`은 신청자 본인 소유이며 활성화된 위치.
- 같은 사용자/같은 도서에 중복 신청 불가.
- 승인된 거래가 있으면 새 신청을 받지 않는다.

승인:
- 현재 소유자만 가능.
- 해당 나눔 신청이 `REQUESTED`.
- 도서가 여전히 나눔 가능한 상태.
- 한 도서에 승인된 나눔은 최대 1건.
- 승인 시 `UserBook.status=PENDING_GIVEAWAY`.
- 다른 대기 신청은 승인 불가 상태로 마감한다.

전달 완료:
- 승인된 거래의 제공자만 가능.
- `APPROVED` 상태에서만 `DELIVERED`로 변경.
- `deliveredAt` 기록.

수령 확인 및 소유권 이전:
- `DELIVERED` 상태의 receiver만 가능.
- receiverLocation이 여전히 receiver 소유인지 재검증.
- 동일 트랜잭션 안에서:
  1. UserBook 현재 owner가 giver인지 검증
  2. UserBook location을 receiverLocation으로 변경
  3. UserBook owner를 receiver로 변경
  4. UserBook status를 `HIDDEN`으로 변경
  5. GiveawayHistory를 `COMPLETED`로 변경하고 completedAt 기록
  6. 필요한 알림 이벤트 생성
- 동시 완료 요청은 한 번만 성공해야 한다.
- 완료 후 일반 취소 불가.

### 6.5 응답 및 오류

일관된 오류 응답 DTO를 권장한다.

예:
```json
{
  "code": "LOAN_EXTENSION_DEADLINE_PASSED",
  "message": "반납 예정일 당일부터는 연장 신청할 수 없습니다."
}
```

권장 HTTP:
- 200/201: 성공
- 204: 성공, 본문 없음
- 400: 요청 형식/필드 검증 실패
- 401: 인증 없음
- 403: 권한 없음
- 404: 대상 없음
- 409: 현재 상태와 충돌, 중복 신청, 이미 처리됨
- 500: 예기치 못한 서버 오류

현재 Controller가 여러 예외를 모두 400으로 바꾸는 방식은 개선한다. 내부 예외 메시지/스택트레이스를 외부에 노출하지 않는다.

---

## 7. 권한 및 보안 규칙

- 행위자 ID는 JWT 인증 Principal에서 가져온다.
- request body/query의 userId/ownerId/loanerId/giverId/receiverId는 권한 판정의 근거로 사용하지 않는다.
- 대여 신청/연장 신청/나눔 신청: 인증된 신청자만.
- 대여 승인/거절/반납 확인: 현재 소유자만.
- 대여 확정/연장 취소: 현재 대여자만.
- 연장 승인/거절: 현재 소유자만.
- 나눔 승인/거절/전달 완료: 현재 제공자만.
- 나눔 수령 확인: 해당 수령자만.
- receiverLocation은 receiver 소유여야 한다.
- `ADMIN`의 거래 강제 변경은 별도 운영자 기능과 감사 로그를 설계하기 전까지 일반 사용자 API에 섞지 않는다.
- 다른 사용자의 도서/거래 ID를 추측해 접근하는 IDOR를 테스트한다.

---

## 8. 트랜잭션 및 동시성

대여/연장/나눔은 돈이 오가지 않더라도 소유권과 거래 상태가 바뀌는 기능이므로 강한 정합성이 필요하다.

- 같은 `UserBook`에 대한 대여 승인, 대여 확정, 반납 처리, 나눔 승인, 나눔 완료를 상호 배타적으로 처리한다.
- 같은 `LoanHistory`에 대한 연장 신청/승인/거절/취소/반납을 상호 배타적으로 처리한다.
- Redisson lock을 유지한다면 lock key 규칙, lease time, watchdog, interruption, finally unlock을 검토한다.
- 가능하면 DB pessimistic lock 또는 version 기반 optimistic locking을 함께 사용한다. Redis lock만으로 DB 무결성을 보장한다고 가정하지 않는다.
- DB 상태 변경과 알림 발행은 트랜잭션 커밋 이후 발행하거나 Outbox 패턴을 고려한다. DB 롤백됐는데 알림만 전송되는 상황을 방지한다.
- 유니크 제약/부분 인덱스 등 DB 차원의 중복 방지 수단을 검토한다.
- Redis에 신청 데이터를 보관하는 기존 방식과 새 영속 이력 사이에 중복/유실이 생기지 않도록 일관된 진실의 원천(source of truth)을 정한다.

---

## 9. 알림

기존 NotificationService/SSE/Redis PubSub 구조를 재사용하되, 현재 코드의 이벤트 명명 규칙과 DTO를 조사한다.

필요한 이벤트:
- 대여 신청 → 소유자
- 대여 승인/거절 → 대여 신청자
- 대여 확정/무효화 → 상대방
- 반납 요청/취소/확정 → 상대방
- 연장 신청 → 소유자
- 연장 승인/거절 → 대여자
- 나눔 신청 → 제공자
- 나눔 승인/거절 → 신청자
- 전달 완료 → 수령자
- 수령 확인 및 소유권 이전 → 제공자

알림 실패가 거래 DB 상태를 되돌리는 원인이 되어서는 안 된다. 알림은 재시도 가능하게 설계한다.

---

## 10. 테스트 명세 및 완료 조건

### 10.1 도서 등록/수정 테스트

- RENT + loanPeriodDays 1: 성공
- RENT + loanPeriodDays 30: 성공
- RENT + 기간 null/0/31: 실패
- GIVEAWAY + loanPeriodDays null: 성공
- GIVEAWAY + loanPeriodDays 값 존재: 실패 또는 명시적 무시가 아닌 검증 오류
- 거래 중 기간/공유 방식 변경: 실패
- 타인 UserBook 수정/삭제: 403

### 10.2 대여 테스트

- RENT 도서만 대여 신청 가능
- GIVEAWAY 도서 대여 신청 불가
- 신청자가 대여 기간을 조작해도 서버 설정 기간만 적용
- 대여 승인 시 승인자 권한 검증
- 대여 확정 시 loanDate/dueDate 설정
- 소유자 무효화/신청자 취소/거절의 상태와 이력 검증
- 반납 요청/취소/확정 권한 및 상태 검증
- 동시 대여 승인 시 한 건만 성공
- Redis 신청 TTL 만료/삭제 시 DB 상태 정합성 검증

### 10.3 연장 테스트

- 신청 일수 1/14 성공, 0/15 실패
- 대여자만 신청 가능
- 소유자/제3자 신청 불가
- LOANED가 아니면 신청 불가
- `now < dueDate` 신청 성공
- `now == dueDate` 신청 실패
- `now > dueDate` 연체 중 신청 실패
- 신청 당시 유효했던 요청은 dueDate 이후에도 반납 전이면 소유자가 처리 가능
- 반납 완료 후 승인 불가
- 동일 계약에 pending 신청 중복 불가
- 거절 후 dueDate 전 재신청 가능
- 승인 1회 후 재신청 불가
- 거절 시 dueDate/extensionCount 불변
- 승인 시 기존 dueDate에 정확히 requestedDays 추가
- 최초 loanDays는 변경되지 않음
- 연장 승인과 반납 동시 실행 시 한 흐름만 유효하게 완료
- 대여 연장 최대 누적 1회, 최대 추가 14일

### 10.4 무료 나눔 테스트

- GIVEAWAY만 신청 가능
- RENT 도서 나눔 신청 불가
- 소유자 본인 신청 불가
- 타인 Location 지정 불가
- 중복 신청 불가
- 제공자만 승인/거절/전달 완료 가능
- 한 도서에 승인 거래가 2개 생기지 않음
- 승인 후 다른 신청은 마감
- DELIVERED 이전 수령 확인 불가
- 수령자만 수령 확인 가능
- 수령 확인 시 owner/location/status가 한 트랜잭션으로 변경
- 수령자 보유 도서는 HIDDEN
- Book 서지 정보 유지
- giver/receiver 이력 보존
- 완료 후 취소 불가
- 동시 수령 확인 요청은 한 번만 성공

### 10.5 품질 테스트

- Controller 권한 테스트
- Service 단위 테스트
- Repository 통합 테스트
- PostgreSQL/PostGIS와 Redis를 포함하는 통합 테스트 전략
- 동시성 테스트
- 시간 경계 테스트는 `Clock` 주입으로 결정론적으로 검증
- 기존 회원/인증/도서 검색/위치 검색/알림 기능 회귀 테스트

### 10.6 최종 완료 기준

- [ ] 기존 구조/현황 및 차이 분석 문서 작성
- [ ] DB 마이그레이션 추가 및 데이터 백필 전략 문서화
- [ ] 공유 방식/대여 기간 등록·수정 검증
- [ ] 최초 대여 기간 1~30일 정책 구현
- [ ] 대여 신청자가 기간을 변경할 수 없도록 수정
- [ ] dueDate 기반 연체 계산 구현
- [ ] 연장 1회, 최대 14일 구현
- [ ] 반납 예정일 전까지만 연장 신청 허용
- [ ] 무료 나눔 전체 흐름 및 소유권 이전 구현
- [ ] 권한/동시성/트랜잭션 보장
- [ ] 알림 이벤트 구현
- [ ] 테스트 및 빌드 성공
- [ ] API 문서/README 갱신
- [ ] 구현하지 못한 항목과 정책 미결 사항 보고

---

## 11. 권장 구현 단계

### Phase 0 — 현황 파악 및 기준선 확보
- 저장소 구조, 브랜치, 변경 사항 확인
- 전체 소스 조사
- 현재 빌드/테스트 실행
- `docs/IMPLEMENTATION_GAP.md` 작성
- 위험 요소 및 마이그레이션 계획 작성

### Phase 1 — 도메인/DB 모델
- `ShareType` 추가
- UserBook 필드 및 도메인 메서드 변경
- LoanHistory dueDate/extensionCount 추가
- LoanExtension 및 GiveawayHistory 추가
- DB migration 및 백필
- Entity/Repository 테스트

### Phase 2 — 대여 정책 수정
- 대여 신청 DTO에서 대여자 지정 기간 제거
- 소유자 설정 기간을 계약에 스냅샷
- dueDate/연체 계산
- 대여 상태/권한 검증 정리
- 기존 대여 API 호환성 처리

### Phase 3 — 연장 기능
- 연장 신청/승인/거절/취소 서비스 및 API
- 반납 예정일 전 신청 조건
- 연장 승인 1회 제한
- 동시성/알림/테스트

### Phase 4 — 무료 나눔
- 나눔 신청/승인/거절/취소
- 전달 완료/수령 확인
- 소유권 및 수령자 Location 이전
- 이력/알림/동시성/테스트

### Phase 5 — 안정화
- 권한 및 IDOR 검증
- DB 제약/인덱스 점검
- 오류 응답 표준화
- 전체 회귀 테스트
- README 및 API 문서 업데이트

각 Phase는 작은 커밋 단위로 나누고, 사용자 요청 없이 unrelated refactoring을 넓게 수행하지 않는다.

---

## 12. 미확정 사항 — Codex가 임의 결정하지 말 것

다음은 지금까지 확정되지 않았거나 기존 코드 의도 확인이 필요한 항목이다. 구현에 꼭 필요하면 `docs/OPEN_QUESTIONS.md`에 영향과 대안을 기록하고 사용자 확인을 요청한다.

1. **대여 반납 요청 주체:** 기존 구현은 소유자가 `REQUEST_RETURN`을 수행한다. 제품 의도상 대여자가 반납 의사를 요청하고 소유자가 확인하는 방식인지, 기존 방식을 유지할지 확인 필요.
2. **대여 신청 저장소:** 기존 Redis 3일 TTL 임시 저장 구조를 유지할지, 신청부터 DB에 영속화할지 결정 필요. 기존 구조의 유실/정합성 위험을 분석해 대안 제시.
3. **나눔 승인 후 취소/미전달:** 완료 전 거래를 취소할 수 있는 주체, 취소 허용 시점, UserBook 상태 복구 방식이 미확정. 완료 후 일반 취소 불가만 확정.
4. **다중 나눔 신청 마감 상태:** 승인되지 않은 나머지 신청을 `REJECTED`, `CANCELED`, `CLOSED` 중 무엇으로 표현할지 결정 필요. 중복 승인 금지는 확정.
5. **시간 기준:** dueDate를 LocalDateTime으로 저장할지 OffsetDateTime/Instant로 정비할지, 사용자 표시 시간대 정책을 프로젝트 기준과 맞춰 결정.
6. **기존 데이터의 shareType 백필:** 기존 도서 전체를 RENT로 처리할지, 별도 점검 후 백필할지 결정.
7. **대여 승인 후 대여자 확정 기한:** 기존 승인 후 대여 확정의 만료 정책은 현재 명확하지 않다. 기존 동작을 조사하고 별도 결정.
8. **위치 노출/공개 범위:** 공유 도서 검색에서 정확한 주소를 공개하는지, 거리/대략 위치만 제공하는지 기존 API 및 제품 정책 확인.
9. **나눔 완료 후 기존 LoanHistory와 UserBook 연결:** UserBook 레코드 owner를 변경하는 설계에서 과거 이력 조회가 안정적으로 유지되는지 확인. 필요 시 거래 시점 소유자 스냅샷 필드 추가.

---

## 13. Codex 최종 보고 형식

작업을 마치면 다음 순서로 보고한다.

1. **구현 요약:** 어떤 기능을 구현했는지
2. **변경 파일:** 신규/수정 파일과 주요 변경점
3. **DB 변경:** migration 파일, 백필 내용, 롤백 유의사항
4. **API 변경:** endpoint, method, request/response, 인증 권한
5. **정책 반영 확인:** 대여 1~30일, 연장 1회/최대 14일/반납 예정일 전 신청, 무료 나눔 소유권 이전
6. **테스트 결과:** 실행 명령, 통과/실패 수, 실행 환경
7. **미해결 사항:** `OPEN_QUESTIONS.md` 및 추가 확인이 필요한 점
8. **다음 작업 제안:** 우선순위가 높은 다음 단계

**중요:** 테스트를 실행하지 않았다면 성공했다고 표현하지 않는다. 환경 문제로 실행하지 못했다면 그 사실과 이유를 명시한다.
