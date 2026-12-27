# SocialShare

주변의 책을 찾고, 내 책을 빌려주거나 무료로 나누는 도서 공유 서비스입니다. Spring Boot API와 Expo 기반 모바일·웹 앱을 함께 관리합니다.

## 주요 기능

- **책 찾기와 내 서재:** 제목·저자·ISBN 검색, 주변 공유 도서·도서관 조회, 도서 등록과 공유 정책 관리
- **대여:** 신청·승인·거절·취소, 인수 확인, 반납 요청·확인, 기간 연장과 기한 만료 처리
- **무료 나눔:** 신청부터 전달·수령 완료까지의 거래 및 소유권 이전, 과거 거래 당사자 보존
- **내 위치와 공개 범위:** 개인 보관 장소 관리, GPS·지도·주소 검색, 도서별 정확한 장소/대략적인 지역 공개, 거래 장소 제안·상호 확정
- **도서·위치 연결 그래프:** 보관·거래 관계 시각화, 여러 책 선택 및 드래그를 통한 위치 일괄 변경, 적용 전 확인과 서버의 원자적 처리
- **계정과 알림:** 회원가입·로그인, JWT 인증, TOTP 2단계 인증, SSE 알림과 Outbox 전달 처리

## 기술 구성

| 영역 | 구성 |
| --- | --- |
| 백엔드 | Java 25, Spring Boot 4.0.1, Spring Security, JPA/Hibernate Spatial |
| 데이터 | PostgreSQL 17 + PostGIS 3.7, Flyway V1~V11, Redis 7.4 / Redisson |
| 앱 | Expo SDK 58, React Native 0.88, React 19.3, TypeScript 6 |
| 지도 | Google Maps / Apple Maps, 지도 키 없는 Android·웹의 Leaflet / OpenStreetMap, Photon 주소 검색 |
| 검증 | JUnit, Testcontainers, Node.js 테스트, TypeScript 검사, GitHub Actions |

## 빠르게 체험하기

Node.js 24를 권장합니다. 기본 **데모 모드**는 백엔드 없이 실행되며, 데이터는 메모리에만 보관됩니다.

```powershell
git clone https://github.com/helloyd2025/socialshare.git
cd socialshare/mobile
npm ci
npm start
```

Expo Go에서 해당 SDK를 지원하는지 확인한 후 QR을 스캔합니다. Android 에뮬레이터는 `npm run android`, macOS의 iOS 시뮬레이터는 `npm run ios`로 실행합니다.

웹 미리보기는 다음과 같이 실행하고 <http://localhost:4173>을 엽니다.

```powershell
npm run export:web
npm run preview
```

미리보기 서버는 `/api/v1/*` 요청을 기본적으로 `http://localhost:8080`으로 전달합니다. 개발 중 화면을 바로 갱신하려면 `npm run web`을 사용할 수 있습니다. API·주소 검색 프록시 설정은 [앱 실행 안내](mobile/README.md)를 참고하세요.

## 로컬 백엔드 실행

Java 25, 실행 중인 Docker Linux 엔진, PowerShell 7 이상이 필요합니다. 저장소 루트에서 실행합니다.

```powershell
$env:GRADLE_USER_HOME = Join-Path (Get-Location) '.gradle-user-home'
./scripts/start-local.ps1
```

스크립트는 로컬 개발용 비밀번호·키를 `.local/server.env`에 생성하고, Docker Compose로 PostgreSQL/PostGIS와 Redis를 기동한 뒤 백엔드를 빌드·실행합니다. API는 `http://127.0.0.1:8080`에서 실행됩니다. DB·Redis 데이터는 Docker 볼륨에 보존됩니다. 인프라만 실행하려면 `-InfrastructureOnly`, 기존 빌드로 실행하려면 `-SkipBuild`를 사용합니다.

앱의 **내 정보 → 연결 설정**에서 API origin을 지정하고 **이 서버에 연결**을 선택합니다. 웹 미리보기에서는 `http://localhost:4173`을 사용해 프록시를 거칩니다. 이 스크립트는 백엔드를 루프백 주소에 바인딩하므로 실제 휴대폰 연결에는 별도 네트워크·HTTPS 설정이 필요합니다.

### 수동 설정

직접 준비한 PostgreSQL/PostGIS와 Redis를 사용할 때는 다음 환경 변수를 설정합니다. 루트 `.env`도 읽을 수 있으며 실제 값은 Git에 올리지 않습니다.

| 환경 변수 | 용도 |
| --- | --- |
| `DB_HOST` | PostgreSQL JDBC URL, 예: `jdbc:postgresql://127.0.0.1:5432/socialshare_dev` |
| `DB_USER`, `DB_PASSWORD` | DB 계정 |
| `JWT_SECRET` | JWT 서명 설정 |
| `SYS_ENCRYPT_KEY` | 서버 암호화 설정 |
| `GEMINI_API_KEY` | Gemini 연동 |
| `DATA4LIB_KEY` | 도서관 정보나루 연동 |

Redis 기본 주소는 `localhost:6379`이며 다른 주소는 `SPRING_DATA_REDIS_HOST`, `SPRING_DATA_REDIS_PORT`로 설정합니다. 상세 설정은 [application.yaml](src/main/resources/application.yaml)을 참고하세요.

```powershell
./gradlew.bat bootRun
```

로컬 시작 스크립트의 외부 API 키는 미설정용 값이므로 실제 외부 조회에는 발급받은 키가 필요합니다. Flyway가 스키마를 관리하고 Hibernate는 `validate`만 수행합니다. 기존 DB는 [마이그레이션 안내](docs/PHASE_1_DATABASE_FOUNDATION.md)를 확인한 뒤 연결하세요. 자동 baseline과 DB 초기화는 사용하지 않습니다.

## 검증

백엔드 일반 테스트와 빌드:

```powershell
$env:GRADLE_USER_HOME = Join-Path (Get-Location) '.gradle-user-home'
./gradlew.bat test build --no-daemon
```

실제 PostgreSQL/PostGIS·Redis 통합 테스트에는 Docker Linux 엔진이 필요합니다. `build`와 별도로 명시적으로 실행합니다.

```powershell
./gradlew.bat integrationTest --no-daemon
```

앱 검사와 플랫폼별 번들 생성:

```powershell
cd mobile
npm ci
npm run typecheck
npm test
$env:EXPO_OFFLINE = '1'
npx expo install --check
npx expo export --platform all
```

Linux/macOS에서는 Gradle 명령을 `bash ./gradlew`로 실행합니다. GitHub Actions에는 [백엔드 CI](.github/workflows/ci.yml)와 [앱 CI](.github/workflows/mobile.yml)가 있습니다. 실제 계정 기반 위치 검증 스크립트는 `scripts/verify-*.mjs`에 있으며, 별도 테스트 데이터와 로컬 서버를 전제로 합니다.

## 프로젝트 구조

```text
src/main/java/com/social/bookshare/  API·도메인·서비스·저장소·설정
src/main/resources/db/migration/    Flyway 마이그레이션
src/test/                          단위·API 회귀 테스트
src/integrationTest/               PostGIS·Redis 통합 테스트
mobile/                            Expo 모바일·웹 앱
docs/                              API·정책·구현 및 검증 기록
scripts/                           로컬 실행·복구·검증 도구
.github/workflows/                 CI 워크플로
```

## 문서

| 문서 | 내용 |
| --- | --- |
| [개발 명세](SocialShare_Codex_Development_Spec.md) · [구현 계획](docs/IMPLEMENTATION_PLAN.md) | 목표와 단계별 작업 |
| [API 안내](docs/API.md) · [OpenAPI 3.1](docs/api/openapi.json) | 요청·응답, 오류와 호환 정책 |
| [앱 개발·실행 안내](mobile/README.md) | 기기 연결, 지도 설정, 화면별 API와 제약 |
| [Android 데모 APK·실기기 검증](docs/ANDROID_DEMO.md) | 설치형 데모, 키 없는 지도 선택과 검증 범위 |
| [대여 흐름](docs/DB_LOAN_WORKFLOW.md) · [연장](docs/LOAN_EXTENSIONS.md) · [무료 나눔](docs/GIVEAWAY_WORKFLOW.md) | 거래 상태와 권한 |
| [신청·계약 조회 및 Outbox](docs/LOAN_QUERIES_AND_OUTBOX.md) | 조회와 알림 전달 |
| [거래 장소 정책](docs/HANDOFF_LOCATION_POLICY.md) · [내 위치 통합](docs/UNIFIED_PLACES.md) | 위치 공개·합의·데이터 이관 |
| [도서·위치 연결 그래프](docs/LOCATION_GRAPH.md) | 위치 일괄 변경·드래그 및 검증 기록 |
| [통합 테스트](docs/INTEGRATION_TESTING.md) · [로컬 검증](docs/LOCAL_LOCATION_VERIFICATION.md) | 테스트 환경과 재현 절차 |
| [안정화](docs/PHASE_5_STABILIZATION.md) · [정책 결정 기록](docs/OPEN_QUESTIONS.md) | 결정 이력과 확인 사항 |

각 문서에는 단계별 과거 기록이 포함되어 있습니다. 최신 변경은 해당 문서의 후속 기록과 현재 코드·마이그레이션을 함께 확인하세요.

## 현재 검증 범위

Android 데모 1.0.2는 Galaxy S20 FE 5G(Android 13)에 설치해 시작 화면과 지도 표시·확대·이동·위치 선택·좌표 적용을 확인했습니다. [실기기 검증 기록](docs/ANDROID_DEMO.md)을 참고하세요. Android/iOS/웹 번들 생성과 실제 기기 검증은 별개이며, 실제 API 연결의 쿠키·SSE, iOS 실기기, 스토어 배포는 추가 검증이 필요합니다. EAS 빌드 프로필은 `mobile/eas.json`에 준비되어 있습니다.

알림 목록은 연결 중 수신한 최근 항목을 표시하며, 과거 알림 조회·읽음 상태·백그라운드 푸시는 제공하지 않습니다. 기기 로그아웃은 클라이언트 세션을 지우며, 서버 refresh token 폐기 API는 별도 작업입니다. 실제 서비스 연결 시에는 HTTPS를 사용하고 지도·주소 검색 제공자의 운영 설정을 준비하세요. 상세 제약은 [앱 안내](mobile/README.md)에 정리되어 있습니다.
