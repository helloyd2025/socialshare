# V9 실제 계정·영속성 검증 (2026-12-20)

## 환경 복구와 적용

WSLService가 Stop Pending 상태에 걸려 Docker Desktop Linux 엔진의 named pipe가 생성되지 않았다. 사용자가 관리자 복구를 승인한 후 `scripts/repair-wsl-service.ps1`로 멈춘 WSL 서비스 프로세스를 종료하고 WSLService와 com.docker.service를 시작했다. Docker Desktop 재시작 후 `docker info`가 linux를 반환했다. WSL 배포판 초기화나 Docker 데이터 삭제는 하지 않았다.

프로젝트에 기존 DB 연결 설정이 없어 `compose.local.yaml`로 로컬 검증 DB를 새로 구성했다. PostgreSQL 17/PostGIS 3.7과 Redis 7.4를 영구 볼륨에 저장하며 호스트 127.0.0.1의 5432/6379로 연결한다. API는 127.0.0.1:8080, 앱 미리보기는 localhost:4173이다. 운영 DB에 마이그레이션을 적용한 것은 아니다.

Flyway 이력에서 V1~V9의 success=true와 V9 `private saved places`를 확인했다. API 재시작 시에도 9개 마이그레이션 검증 및 schema version=9를 확인했다.

## 실제 확인 결과

검증 계정은 `location-check@socialshare.local`이며 실제 회원가입·로그인 API로 생성했다. 비밀번호는 Git에서 제외된 `.local/location-account.json`, 서버의 DB 비밀번호와 키는 `.local/server.env`에 보관한다. 액세스 토큰은 검증 스크립트의 프로세스 메모리에서만 사용한다.

| 항목 | 관찰 결과 |
| --- | --- |
| 보관 장소 추가·수정 | ID 1의 주소와 좌표를 수정한 뒤 GET과 PostgreSQL 행에서 일치 확인 |
| 저장 위치 추가·수정 | PUBLIC ID 1의 이름·주소·좌표 수정 후 재조회 일치 |
| 중복 방지 | 같은 위치 반복 저장과 도서 저장 후에도 저장 위치 ID 1 재사용 |
| 지역 정밀도 | AREA ID 2에 상세 주소가 없고, 선택한 원래 좌표 대신 격자 중심 37.575/126.975 저장 |
| 등록·도서 재사용 | 실제 Redis 대기 요청 → 직접 등록 확정 → 도서 ID 1에 저장 위치 적용 |
| 앱 화면 추가·수정 | 실제 API 모드에서 보관 장소 ID 2를 추가하고 ‘앱에서 수정한 보관 장소’ 및 주소로 변경 |
| 앱 화면 재사용 | 도서 관리에서 저장 위치를 선택하고 보관 장소 ID 2로 변경 저장 |
| 재로그인 | 앱 로그아웃 후 동일 계정으로 로그인하고 수정된 장소·저장 위치 표시 확인 |
| 앱 종료·재실행 | 검증 브라우저 탭을 완전히 닫고 새 탭에서 API 연결·로그인 후 동일 데이터 표시 확인 |
| 서버·컨테이너 재시작 | API와 로컬 PostgreSQL/Redis 컨테이너 재시작 후 기존 위치 ID·주소·좌표 및 V9 이력이 유지됨을 직접 SQL로 확인 |

`scripts/verify-location-persistence.mjs`는 앱과 같은 API 클라이언트를 사용한다. prepare 단계는 데이터 생성·수정·도서 재사용, verify 단계는 새 로그인 세션에서 기존 ID와 값을 검증한다. 결과는 `.local/location-prepare-result.json` 및 `.local/location-verify-result.json`에 저장한다.

최종 `test build integrationTest` 성공: 일반 테스트 128개, 실제 PostGIS/Redis 통합 테스트 55개, 실패·오류·skip 모두 0. 통합 테스트에 실제 Redis를 거친 거래 위치 포함 직접 등록 및 저장 목록 확인을 추가했다. 기존 위치 검색 테스트는 보관 주소 비공개를 유지하면서 명시적으로 공개한 거래 위치를 허용하는 V8 정책에 맞게 수정했다.

검증 중 직접 등록의 표지 URL null 처리 오류와 비공식 도서 ID의 생성 형식/검증 규칙 불일치를 수정했다. 표지 없는 수동 등록이 실제 DB와 Redis에서 통과한다. 테스트와 앱을 함께 실행하는 중 재로그인 500 응답이 한 번 관찰됐으며, 서버·컨테이너 재시작 후 API 및 앱의 반복 재로그인은 성공했다. 해당 응답의 상세 원인은 확정하지 않았다.

## 재현

```powershell
# Docker Desktop Linux 엔진을 실행한 상태
.\scripts\start-local.ps1
# 다른 터미널에서
node --experimental-strip-types scripts/verify-location-persistence.mjs prepare
node --experimental-strip-types scripts/verify-location-persistence.mjs verify
```

이미 빌드했다면 `start-local.ps1 -SkipBuild`, 인프라만 필요하면 `-InfrastructureOnly`를 사용한다. 빌드와 서버를 동시에 실행할 때 Gradle 출력 폴더가 충돌하지 않도록 서버는 완성된 JAR로 실행한다. 코드를 바꾸면 새로 빌드해야 한다. 환경 파일을 재생성하거나 볼륨을 삭제하면 기존 키/DB와 맞지 않거나 데이터가 사라질 수 있으므로 정상 재시작에는 그대로 사용한다.

## 범위

앱 종료·재실행은 브라우저에서 실행하는 Expo 웹 앱으로 검증했다. 이 Windows 환경에는 Android SDK/연결 기기가 없어 Android·iOS 실기기 종료/재실행 및 SecureStore 자동 세션 복원은 실행하지 않았다. 네이티브 실기기 검증과 웹 앱 검증을 동일하게 취급하지 않는다.

외부 서지·도서관 API 키는 로컬에서 미설정 상태다. 이번 계정·위치·영속성 검증은 외부 키가 필요 없는 저장 위치·보관 장소·직접 등록 경로를 사용했다. 외부 제공자의 검색 결과나 실사용자의 GPS는 검증 데이터로 사용하지 않았다.
