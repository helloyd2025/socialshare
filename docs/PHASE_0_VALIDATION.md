# Phase 0 검증 기록

2026-12-12, Windows PowerShell, Java Temurin 25.0.1, Gradle Wrapper 9.2.1, main 커밋 `18924a5` 기준이다. 기능 코드를 수정하지 않은 상태에서 재실행했다.

## 실행 명령

```powershell
$env:GRADLE_USER_HOME = Join-Path (Get-Location) '.gradle-user-home'
.\gradlew.bat test --no-daemon --offline
```

첫 실행은 샌드박스에서 컴파일 오류와 기존 캐시 JAR 접근 거부가 함께 발생했다. 사용자 권한으로 같은 오프라인 명령을 다시 실행했고 접근 거부 없이 코드의 컴파일 오류 5건을 확인했다. 재실행은 42초 후 exit code 1로 종료했다. 캐시된 의존성을 사용했고 새로운 라이브러리를 추가하지 않았다.

| 파일과 줄 | 오류 |
|---|---|
| TotpServiceImpl.java 76 | EncryptionUtils.encryptWithSystemKey 인스턴스 메서드 정적 호출 |
| TotpServiceImpl.java 97 | EncryptionUtils.decryptWithSystemKey 인스턴스 메서드 정적 호출 |
| TotpServiceImpl.java 121 | EncryptionUtils.decryptWithSystemKey 인스턴스 메서드 정적 호출 |
| TotpServiceImpl.java 136 | EntityMapper.getReference 인스턴스 메서드 정적 호출 |
| UserKeyServiceImpl.java 42 | EncryptionUtils.encryptHybrid 인스턴스 메서드 정적 호출 |

결과는 `compileJava FAILED`이며 테스트 실행 단계에 도달하지 못했다. 실행된 테스트는 0개이고 테스트 성공/실패 집계는 생성되지 않았다. 등록된 contextLoads 한 개도 실행되지 않았다. 따라서 컨텍스트, DB/Redis 통합, 보안, 기능, 동시성의 정상 동작을 입증하지 못했다. 전체 build 명령은 별도로 실행하지 않았으며 선행 컴파일이 실패한 상태다.

`git diff --check`는 통과했다. Phase 0에서는 문서 4개만 새로 작성했다. 기존 `.gitignore` 수정과 미추적 개발 명세서는 보존했다. 애플리케이션 소스·빌드 의존성·DB 스키마·API는 변경하지 않았다. DB 접속, 마이그레이션 실행, 외부 API 호출도 수행하지 않았다.

## 다음 검증

먼저 5개 호출을 Bean 주입 방식으로 복구한 뒤 compileJava를 재실행한다. 이후 컨텍스트를 실행해 Bean 정의, Redis 구성, 파생 쿼리/JPQL, H2 설정 문제를 순서대로 확인한다. 분석 문서의 추가 결함은 정적 분석 결과이며 개별 회귀 테스트로 검증할 예정이다. PostgreSQL/PostGIS와 Redis 통합 테스트 환경은 별도로 마련해야 한다.
