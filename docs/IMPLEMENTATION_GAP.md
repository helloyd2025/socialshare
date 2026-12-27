# Phase 0 현황 및 명세 차이 분석

분석일은 2026-12-12이며 개발 기준은 루트의 `SocialShare_Codex_Development_Spec.md` v1.0이다. 현재 브랜치는 `main`, 기준 커밋은 `18924a516c2b5aca467cd183955106ceac5ab3a5`이다. 사용자 설명상 아직 데이터는 없다. 실제 DB에 접속해 데이터 유무를 검증하지는 않았다.

이 단계에서는 코드 분석과 빌드 기준선 확인, 계획 문서 작성만 수행한다. 기능 코드, API, DB는 변경하지 않는다. 시작 시 `.gitignore` 변경과 미추적 개발 명세서가 있었으며 이전 저장소 준비 작업에서 발생한 상태다.

## 구조와 실행 흐름

단일 Gradle Java 프로젝트다. Java 25, Spring Boot 4.0.1, Gradle Wrapper 9.2.1을 사용한다. `src/main/java`의 Java 파일 78개 전체를 조사했다. README, 프런트엔드, Docker Compose, CI 설정, 버전 관리형 DB 마이그레이션은 저장소에서 확인되지 않았다.

| 위치 | 현재 구성과 역할 |
|---|---|
| 루트 | build.gradle, settings.gradle, Gradle Wrapper, 개발 명세서 |
| config 및 config/security | SecurityFilterChain, JWT 필터·토큰·Principal, JPA 감사, 공간 좌표 팩토리, Redisson, SecureRandom |
| controller/api | 인증·회원, 2FA, 도서 검색, 보유 도서, 위치, 대여 액션, SSE 등 8개 컨트롤러 |
| domain | User, Book, UserBook, Location, LoanHistory, UserKey 등 엔티티 6개 |
| repository | 엔티티별 JpaRepository 6개, JPQL 및 PostGIS 네이티브 쿼리 |
| service 및 service/impl | 서비스 인터페이스 9개와 구현 10개. UserDetailsServiceImpl은 Spring 인터페이스 구현 |
| dto | 요청 13개, 응답 8개, NotificationMessage, DecryptionResult |
| utils | 암호화, 엔티티 참조, 좌표, 도서 해시, 권한, Redis 알림 구독 |
| resources | application.yaml, 확장·인덱스를 선언하는 schema.sql |
| test | SpringBootTest의 contextLoads 한 개와 H2/Redis 테스트 설정 |

회원 가입과 암호 검증, JWT 발급 및 Redis refresh token 보관, TOTP 설정·검증 코드가 존재한다. 도서 등록은 검색/위치 선택 후 Redis에 10분 보관하고 확인 요청에서 Book/UserBook을 저장하는 2단계다. 검색은 data4library와 로컬 DB를 사용한다. 대여 신청은 Redis RMapCache에 3일간 저장하고 승인 때 DB 이력을 만든다. 알림은 Redis PubSub에서 SSE로 전달하도록 구성되어 있다. 이 설명은 코드 존재와 의도에 대한 분석이며 실제 기능 정상 동작을 의미하지 않는다.

## 명세 2장 대조

| 명세 항목 | 실제 상태 | 판단 |
|---|---|---|
| 2.1 Java/Spring/JPA/Security/PostGIS/Redis/JWT/TOTP/Bucket4j | 빌드·설정·코드에 존재 | 대체로 일치. 실행 검증 필요 |
| 2.2 패키지와 엔티티 | 이름과 구조 일치 | 기존 계층 유지 가능 |
| 2.3 UserBook 상태 7개, LoanStatus 5개, LoanAction 9개 | 모두 일치 | 상태를 보존하면서 확장 |
| 2.3 Redis 3일 TTL, 승인 이력과 PREOCCUPIED, 승인·확정 lock | 구현 존재 | 원자성과 실패 처리에는 결함·위험 존재 |
| 2.3 loanDate/loanDays 연체 계산 | LocalDateTime.now와 isAfter 사용 | 확정 경계의 now >= dueDate와 다름 |
| 2.4 dueDate/연장/공유 방식/소유자 대여 기간 부재 | 모두 부재 | Phase 1~3 대상 |
| 2.4 findByUser와 owner 불일치 | findByUser, findByUserAndStatus가 실제 존재 | 파생 쿼리 오류 후보. 컨텍스트 검증 전 |
| 2.4 user_books(isbn13) 인덱스 | schema.sql에 존재하나 엔티티에는 book_id만 존재 | 스키마 선언 불일치 확인 |
| 2.4 테스트 1개 | contextLoads 한 개 | 일치. 기능 검증 없음 |
| 2.4 임의 상태 수정, Location 소유권 | updateUserBook은 status를 그대로 대입. 지정 Location 소유권 검증 부재 | 구현 정비 필요 |

ZIP 자체는 현재 제공되지 않아 ZIP과 Git의 파일별 diff는 수행하지 않았다. 명세에 기록된 아키텍처 설명과 현재 체크아웃을 대조했다. 최신 커밋은 유틸리티의 Spring Bean 전환이며 일부 호출부가 이전 정적 호출 형태로 남아 있다.

## 확정 정책과 구현 차이

| 요구사항 | 현재 구현 | 예정 단계 |
|---|---|---|
| RENT/GIVEAWAY, RENT 기간 1~30 필수, GIVEAWAY 기간 null | 엔티티·DTO에 모두 없음 | 1, 2 |
| 확정 당시 소유자 기간을 최초 계약으로 고정 | 신청자의 expectedLoanDays를 승인 때 복사 | 2 |
| 거래 중 방식·기간·위치 변경 금지 | 기존 대여 상태 수정 차단 일부 존재. 도메인은 자유 대입 | 1, 2, 4 |
| dueDate와 정확한 연체 경계, 시간 고정 테스트 | dueDate/Clock 없음, 대여 전 이력에서 null 예외 가능 | 1, 2 |
| 연장 1~14일, 승인 최대 1회, now < dueDate | 엔티티·서비스·API 전부 없음 | 1, 3 |
| 기한 전 접수한 요청은 기한 후에도 LOANED면 처리 가능 | 없음 | 3 |
| 무료 나눔 승인·전달·수령 후 owner/location 이전, HIDDEN | 전부 없음 | 1, 4 |
| 과거 거래 참여자 독립 보존 | LoanHistory에 loaner만 있고 당시 owner 없음 | 1, 4 |
| Principal 기반 권한, 상태별 현재 계약, 중복 방지 | 대여 API는 요청 ID 사용. DB lock/version/활성 거래 유니크 제약 없음 | 1~5 |
| 커밋 후 재시도 가능한 알림 | 거래 중 직접 Redis publish, 재시도 저장소 없음 | 2~5 |

## 확인한 결함과 위험

컴파일 오류를 제외한 항목은 소스 정적 분석 결과다. 실행으로 재현한 결과로 오인하지 않도록 이후 회귀 테스트로 검증한다.

| 우선순위 | 근거 파일 | 발견 내용과 영향 |
|---|---|---|
| 최우선 | service/impl/TotpServiceImpl.java, UserKeyServiceImpl.java | Spring Bean으로 전환된 EncryptionUtils/EntityMapper를 정적으로 호출하는 5곳. 컴파일 차단 |
| 최우선 | controller/api/LoanHistoryController.java, service/impl/LoanHistoryServiceImpl.java | Principal을 사용하지 않고 요청 owner_id/loaner_id로 권한 검사. 타인 ID를 이용한 거래 조작 위험. 신청의 상태·자기 도서 검증도 없음 |
| 높음 | repository/LoanHistoryRepository.java, LoanHistoryServiceImpl.confirmReturn | 반납 확인에서 승인 전용 조회(loanStatus null, loanDate null)를 재사용. 확정 시 LOANED와 loanDate가 저장되므로 현재 대여를 찾지 못함 |
| 높음 | repository/LoanHistoryRepository.java | findCurrentOccupant가 개별 이력 상태를 거르지 않고 도서 상태/returnDate만 확인. 취소·거절 이력이 섞여 Optional 다중 결과 가능 |
| 높음 | repository/UserBookRepository.java | 엔티티에 없는 user 속성으로 파생 조회 2개 선언 |
| 높음 | repository/BookRepository.java | JPQL 생성자 패키지가 dto.BookSearchResult로 실제 dto.response와 다름. b.imageUrl도 실제 imageURL과 다름. 생성자 인자 Kdc와 String 타입 불일치도 검증 필요 |
| 높음 | repository/BookRepository.java, resources/schema.sql | 네이티브 조회에서 ub.isbn13와 ub.loaner_id 사용. 실제 UserBook은 book_id 관계로 Book을 참조하고 loaner 필드가 없음 |
| 높음 | LoanHistoryServiceImpl.approveLoan/confirmLoan | Redis 읽기·검증 일부가 잠금 전에 수행됨. 10초 고정 lease, 트랜잭션 커밋 전 unlock, DB 잠금 부재. InterruptedException은 interrupt만 복구하고 정상 반환 |
| 높음 | LoanHistoryServiceImpl | Redis 삭제와 DB 저장/커밋의 원자성 없음. 취소는 RMap, 신청은 RMapCache 사용으로 TTL 자료구조 접근 방식도 통합 검증 필요 |
| 높음 | domain/LoanHistory.java, cancelOrRejectLoan | Builder가 기본 loanDays=14를 null로 덮음. 취소/거절 이력 생성 시 loanDays 미설정으로 NOT NULL과 충돌. loanStatus에 Enumerated가 없어 현재 문자열 저장을 가정할 수 없음 |
| 높음 | UserBookServiceImpl, LocationServiceImpl | Long ID를 !=로 비교해 동일 ID라도 객체에 따라 거부 가능. 보유 도서의 지정 Location 소유권/활성 여부 검사 없음 |
| 높음 | UserBook.updateUserBook, 등록 DTO와 서비스 | 사용자 입력 status를 거래 상태로 설정 가능. 등록 Builder의 기본 status도 null로 덮일 수 있음 |
| 높음 | NotificationServiceImpl, NotificationListener | 발행 USER_NOTIFICATIONS와 구독 user-notifications 불일치. 현재 연결로 알림 전달 불가 |
| 높음 | NotificationController | subscribe/{userId}에 Principal 소유권 확인 없음. 타인 알림 구독 및 연결 덮어쓰기 위험 |
| 높음 | config/RedissonConfig.java | new Config 이후 Redis 서버 주소 설정 없이 Redisson.create 호출. spring.data.redis 설정을 수동 Bean에 연결하지 않음. 기동 검증 필요 |
| 높음 | UserServiceImpl, BookServiceImpl, config | PasswordEncoder와 RestTemplate 주입이 필요하나 저장소에 해당 Bean 정의가 없음. 실제 컨텍스트 기동으로 확인 필요 |
| 높음 | domain/User.java, TotpServiceImpl.disableTfa | updateTfaSecret(null)을 호출하지만 메서드가 strip() 수행. 2FA 해제 시 null 예외 |
| 중간 | BookServiceImpl.searchPrivateBooks | 선택값 className을 무조건 toUpperCase. ISBN만 조회 시 null 예외. 부분 검색도 필수 서지 값이 필요한 해시 생성으로 실패 가능 |
| 중간 | BookServiceImpl, GeometryUtils | 거리 계산 메서드는 lat/lon 순서와 미터 반환인데 호출부는 lon/lat 전달 및 km 기준과 혼용. 도서관 응답 lat/lon도 뒤바뀜 |
| 중간 | UserBookServiceImpl, domain/Location | 좌표로 위치 등록 시 null label을 전달하지만 Builder가 strip(). 등록 요청·확정 양쪽에서 위치 생성도 수행 |
| 중간 | BookUtils, domain/Book | 비공식 ISBN 해시는 Base64 기반인데 검증 패턴은 16진수만 허용. nullable 이미지/권수 등 Builder 처리에도 null 위험 |
| 중간 | Controller/DTO 전반 | RequestBody에 Valid가 없고 Long 경로에 NotBlank 사용. action enum 변환은 try 밖에 있어 오류 응답 불일치 |
| 중간 | JwtTokenProvider, JwtAuthenticationFilter | refresh 검증은 audience 검사를 건너뜀. Redis 일치 검사도 있으므로 즉시 우회로 단정하지 않음. 필터 Bean 등록과 직접 생성 중복도 회귀 검증 대상 |
| 중간 | resources/application.yaml | ddl-auto update로 버전별 변경 이력 부재. PostGIS 방언 설정이 중복되어 실제 의존성에서 클래스/우선순위 검증 필요. Bucket4j와 TOTP 자동 설정도 기동 전 미검증 |
| 중간 | DTO/Redis 경계 | 생성자·불변 DTO와 JsonJacksonCodec 역직렬화 왕복, 외부 API의 분류/권수 포맷 변환 미검증 |

## 환경과 검증 범위

Java 25는 설치되어 있다. PostgreSQL/PostGIS 및 Redis가 필요하며 `.env`에 DB_HOST, DB_USER, DB_PASSWORD, JWT_SECRET, DATA4LIB_KEY, SYS_ENCRYPT_KEY를 제공하는 설정이다. GEMINI_API_KEY 참조 설정은 있으나 실제 Gemini 호출 구현은 발견되지 않았다. 비밀값은 조사·문서에 복사하지 않았다.

테스트 설정은 H2 PostgreSQL 모드와 Redis localhost를 사용하지만 build.gradle에 H2 의존성이 없다. PostGIS geometry와 공간 SQL까지 H2로 검증할 수 있다고 가정하지 않는다. 테스트 classpath의 application.yaml이 메인 설정을 대체하는 방식과 필수 키 누락도 컨텍스트 기동 때 확인해야 한다.

현재 셸 PATH에서 docker, psql, redis-cli 명령은 확인되지 않았다. 서비스 실행 여부나 다른 설치 위치는 검증하지 않았으므로 미설치로 단정하지 않는다. 실제 DB를 연결하거나 schema.sql을 실행하지 않았다.

빌드 재실행 명령과 결과는 `PHASE_0_VALIDATION.md`에 기록한다. 테스트가 컴파일에서 차단되면 통과 수를 주장하지 않는다.

## 다음 구현 순서

`IMPLEMENTATION_PLAN.md`의 단계와 검증 조건을 따른다. 정책 판단이 필요한 항목은 `OPEN_QUESTIONS.md`에서 관리한다. 현재 단계에서 미확정 정책을 선택하거나 데이터에 기본값을 강제하지 않았다.
