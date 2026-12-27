# 빌드 복구 및 인증 회귀 검증

2026-12-12, Java 25.0.1 / Gradle 9.2.1 기준이다. Phase 0의 당시 결과는 PHASE_0_VALIDATION.md에 그대로 보존한다.

## 변경 내용

- TotpServiceImpl은 EncryptionUtils를 생성자로 주입받아 시스템 키 암호화·복호화에 사용한다. disableTfa는 UserRepository로 존재 여부를 확인한다.
- UserKeyServiceImpl은 EncryptionUtils를 주입받아 기존 hybrid 암호화를 사용한다.
- User.updateTfaSecret은 null을 허용하여 기존 disableTfa의 비밀키 삭제 흐름을 복구한다.
- TotpServiceImplTest 6개와 UserKeyServiceImplTest 3개를 추가했다. 실제 암호화 구현, 테스트 전용 키, mock Repository/CodeVerifier/PasswordEncoder를 사용한다.
- SHARED_CONVERSATION_REVIEW.md에 공유 대화에서 확인한 사용자 결정과 이번 작업 선정 근거를 기록했다.

DB 매핑과 스키마, 의존성, API endpoint/request/response, 대여·연장·나눔 정책은 변경하지 않았다. 이전 .gitignore 수정과 개발 명세서는 보존했다.

## 전체 테스트 실행

```powershell
$env:GRADLE_USER_HOME = Join-Path (Get-Location) '.gradle-user-home'
.\gradlew.bat test --no-daemon
```

오프라인 첫 시도는 compileJava를 통과했지만 캐시에 없는 apiguardian-api 때문에 compileTestJava의 의존성 해석에서 중단되었다. 네트워크를 허용한 위 명령으로 의존성을 받아 재실행했다.

주 소스 및 테스트 컴파일은 통과했다. 테스트 10개 중 9개 통과, 1개 실패다.

| 테스트 클래스 | 실행 | 통과 | 실패 |
|---|---|---|---|
| TotpServiceImplTest | 6 | 6 | 0 |
| UserKeyServiceImplTest | 3 | 3 | 0 |
| BookshareApplicationTests | 1 | 0 | 1 |

인증 테스트는 시스템 키 복호화 기반 인증, 유효/무효 코드에 따른 2FA 활성화, 2FA 해제 및 비밀키 삭제, 없는 사용자·비활성 해제 거부, API 키 암호화 저장과 복호화 왕복, 잘못된 비밀번호·없는 사용자 저장 금지를 검증한다.

기존 contextLoads는 Bucket4jCacheConfiguration을 import하면서 `org.springframework.boot.cache.autoconfigure.CacheAutoConfiguration`을 찾지 못해 실패했다. 현재 test runtime classpath의 누락/의존성 구성을 확인해야 하며, 특정 라이브러리 버전의 결함으로 단정하지 않는다. 컴파일 5개 오류는 제거됐지만 전체 애플리케이션 기동 및 전체 빌드는 아직 성공으로 보고할 수 없다.

## 변경 범위의 최종 검증

```powershell
$env:GRADLE_USER_HOME = Join-Path (Get-Location) '.gradle-user-home'
.\gradlew.bat test --tests 'com.social.bookshare.service.impl.*Test' assemble --no-daemon --offline
```

44초 후 BUILD SUCCESSFUL로 종료했다. 인증 테스트 9개가 통과했고 bootJar/jar/assemble이 성공했다. 이 명령은 서비스 테스트만 선택하므로 앞서 실패한 contextLoads의 해결을 의미하지 않는다. 최신 HTML/XML 테스트 보고서는 이 선택 실행 결과로 갱신된다. 전체 테스트 10개 중 1개 실패한 기록은 위 표에 보존한다. `git diff --check`도 통과했다.

## 남은 작업

다음은 Bucket4j 캐시 자동 설정 의존성부터 기동 기준선을 복구하고 기존 Repository 쿼리/Bean/DB·Redis 설정을 검증하는 작업이다. 실패하는 contextLoads를 삭제하거나 제외한 결과를 전체 테스트 성공으로 취급하지 않는다. Phase 1의 날짜 모델·신청 저장소 등 정책 의존 변경 전에 OPEN_QUESTIONS에 기록한 결정을 확인한다.
