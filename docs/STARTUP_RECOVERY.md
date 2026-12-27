# 애플리케이션 기동 기준선 복구

2026-12-12 작업이다. 루트 개발 명세서와 Phase 0 분석을 기준으로 기동 차단 요소를 순서대로 수정했다. 이전 단계의 당시 실패 기록은 보존한다.

## 수정 범위

| 파일 | 변경 이유 |
|---|---|
| build.gradle | spring-boot-starter-cache 누락 보완. Caffeine JCache 및 Bucket4j JCache 8.15.0 추가. 기존 테스트 설정에서 요구하던 H2 드라이버를 testRuntimeOnly로 추가 |
| config/ApplicationConfig.java | PasswordEncoder와 RestTemplate 주입 누락 해결. BCryptPasswordEncoder 선택, Spring 캐시 활성화 |
| config/TotpConfig.java | 기존 TOTP starter JAR에 spring.factories로만 선언된 TotpAutoConfiguration을 명시적으로 import. 기존 라이브러리 기본 설정 유지 |
| config/RedissonConfig.java | 서버 주소가 없는 Config를 복구. spring.data.redis.host/port 사용, 종료 시 shutdown |
| repository/BookRepository.java | JPQL DTO 패키지와 imageURL 속성을 실제 코드에 맞춤 |
| dto/response/BookSearchResult.java | JPQL의 Kdc 타입에 맞는 생성자 추가. 기존 String 생성자 유지 |
| repository/UserBookRepository.java 및 service/impl/UserBookServiceImpl.java | 존재하지 않는 user 속성 대신 owner 기반 파생 조회 사용 |
| repository/LocationRepository.java | userId 조회 인자를 User에서 Long으로 정정 |
| main/resources/application.yaml | 캐시 공급자 명시, Bucket4j 목록 구조와 bandwidths, IP cache-key를 실제 설정 형식에 맞춤 |
| test/resources/application.yaml | H2 드라이버와 호환되는 일반 모드 사용, KEY 예약어 처리, PostgreSQL 전용 schema.sql 실행 제외, DDL 오류 시 실패, 테스트 전용 키/설정 추가 |
| BookshareApplicationTests.java | 기존 contextLoads 유지. Redis만 MockitoBean으로 대체. DB 매핑/검색·소유자 조회 및 실제 Bucket4j 필터의 IP별 요청 제한 검증 추가 |
| config/CacheConfigurationTest.java, ApplicationConfigTest.java | 캐시 자동 설정, 필수 Bean, 암호 검증, Redis 주소 설정 검증 |

## 구현 선택과 검증 한계

캐시 자동 설정 클래스만 추가한 뒤에는 실제 Bucket4j 캐시 공급자 부재가 드러났다. Caffeine/JCache를 이번 실행 기준으로 선택했다. 프로세스 내부 캐시이므로 서버 재시작 시 요청 제한 이력이 초기화되고 여러 서버의 요청 횟수는 합산되지 않는다. Redis 기반 분산 제한으로의 전환은 별도 통합 검증 후 진행할 수 있다. 대여 신청 및 refresh token 저장소는 기존 Redis를 유지한다.

기존 설정의 IP별 분당 10회 의도는 유지한다. filters/rate-limits/bandwidths를 목록으로 고치고 getRemoteAddr()를 키로 사용한다. 이 선택은 반납·대여·나눔의 미확정 제품 정책을 확정하지 않는다.

테스트는 H2로 JPA 매핑과 JPQL을 실제 실행한다. PostgreSQL 모드에서 ordinal enum의 TINYINT와 충돌해 일반 H2 모드로 정비했다. PostgreSQL 전용 schema.sql과 PostGIS 네이티브 쿼리는 H2에서 실행하지 않는다. Redis는 모의 객체이며 실제 연결·TTL·PubSub·잠금은 검증하지 않는다. 전체 테스트 성공이 운영 환경 기동 완료를 뜻하지 않는다.

PasswordEncoder Bean은 기존 코드에 없으므로 BCrypt를 구현 기본값으로 선택했다. 사용자 설명상 데이터는 없으며 실제 DB 비밀번호 형식은 조사하지 않았다. 향후 기존 데이터가 발견되면 해시 형식의 호환성을 확인해야 한다. 테스트 키는 공개된 가짜 값이며 운영 설정에는 추가하지 않았다.

DB 스키마 및 데이터 마이그레이션을 실행하지 않았다. API URL/요청/응답은 변경하지 않았다. Phase 1 신규 도메인은 아직 구현하지 않았다.

## 참고 자료

[Spring Boot 캐시 문서](https://docs.spring.io/spring-boot/reference/io/caching.html)와 [Bucket4j 0.14.0 설정 문서](https://raw.githubusercontent.com/MarcGiffing/bucket4j-spring-boot-starter/bucket4j-spring-boot-starter-parent-0.14.0/README.adoc)를 참고했다. 실제 사용 중인 0.14.0-RC1 JAR/POM도 확인해 캐시 구성 및 Bucket4j 코어 버전 8.15.0을 대조했다. TOTP JAR의 spring.factories와 TotpAutoConfiguration 존재를 확인했다.

## 최종 검증 결과

```powershell
$env:GRADLE_USER_HOME = Join-Path (Get-Location) '.gradle-user-home'
.\gradlew.bat test build --no-daemon --offline
```

최종 실행은 1분 45초 후 BUILD SUCCESSFUL로 종료했다. 15개 테스트 전부 통과했다. 기존 인증 테스트 9개, 전체 컨텍스트 로딩 1개, JPA 검색/소유자 조회 1개, Bucket4j 실제 필터 제한 1개, 캐시 및 필수 Bean/Redis 주소 설정 3개다. 테스트 제외·실패 무시는 사용하지 않았다. bootJar/jar/check/build도 성공했고 git diff --check가 통과했다.

기동 문제는 캐시 자동 설정 클래스 누락 → H2 드라이버/테스트 설정 누락 → TOTP/필수 Bean 누락 → 캐시 공급자 부재 및 다중 공급자 선택 → 실제 조회 경로 오류 순으로 드러났다. 각각 수정 후 재실행했다. 필터 회귀 테스트는 같은 IP 10회 허용/11번째 429와 다른 IP 허용을 확인했다. DB 테스트는 H2이며 실제 PostGIS SQL 또는 Redis 연결을 검증한 결과는 아니다.

### 다음 단계

PostgreSQL/PostGIS·Redis 통합 테스트 환경과 비파괴 마이그레이션 기준을 마련하는 것이 다음 순서다. 이어 Phase 1의 ShareType/UserBook 기간·도메인 검증부터 구현한다. 신청 저장소·시간 저장 방식 등 미확정 정책은 해당 모델을 확정하기 전에 OPEN_QUESTIONS.md 기준으로 확인한다.
