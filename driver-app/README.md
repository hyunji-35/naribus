# driver-app (기사용 앱)

셔틀버스에 설치한 기기에서 GPS 위치를 2초 간격으로 수집하고, 운행 상태를 판정해 ETA를 계산한 뒤 Firebase Realtime Database로 보내는 Android 앱입니다. 원격 운행 제어를 위한 관리자 모드도 포함합니다.

## 구현한 기능

- `FusedLocationProviderClient`로 GPS 위치 수집, Firebase Realtime Database 전송
- Foreground Service 기반 백그라운드 위치 수집 (화면이 꺼져도 수집 지속)
- 관리자 모드: 원격 운행 시작·종료, 폰 호차 등록, 마지막 신호 시각·배터리 상태 확인
- 운행 상태 판정(대기 → 가는 중 → 복귀 중)과 구간(토막) ETA 계산: 분석 노트북의 최종 방식을 Java로 옮김
- 운행 기록을 1분 단위로 묶어 `logs`에 저장 (분석 데이터 수집)

## 주요 파일

`app/src/main/java/com/example/driver/`

| 파일 | 역할 |
|---|---|
| `LocationTrackingService` | 항상 살아 있는 Foreground Service. 대기 모드(`control` 값만 감시)와 측정 모드(GPS 수집) 전환 |
| `LocationHelper` | 위치 수집(2초 간격), 위치 전송, 오래된 위치 감지 |
| `DriveActivity` | 기사용 메인 화면(운행 대기·운행 중), 운행 시작·종료 버튼 |
| `HomeActivity` | 시작 화면. 로고 길게 누르기로 관리자 모드 진입 |
| `AdminActivity` | 관리자 모드: 원격 운행 시작·종료, 폰 등록·해제, 기기 상태 확인 |
| `AdminAuth` | 관리자 비밀번호 확인 (소금 + 반복 SHA-256 해시 비교, 5회 오류 시 60초 잠금) |
| `DeviceRegistry`, `RegistrationFlow` | 폰을 호차에 등록하고 한 호차에 한 대만 측정하도록 관리 |
| `TrackLogger` | 운행 기록(`logs`)을 1분 묶음으로 저장 |
| `EtaHistoryStore` | 앱 내장 기본 기록과 `eta_history`의 과거 기록을 불러와 ETA 계산에 사용 |
| `BootReceiver` | 재부팅·업데이트 후 대기 서비스 재시작 |
| `eta/TripTracker` | 위치로 운행 상태를 판정하고 끝난 이동의 구간 시간을 측정 |
| `eta/EtaModel` | 구간 ETA 계산 (현재 구간 남은 시간 + 이후 구간 예측 합) |
| `eta/LegProgress`, `eta/RouteCatalog`, `eta/SegmentCatalog` | 경로선 위 진행거리 계산, 경로선·구간 경계 |
| `eta/SeedLoader`, `eta/TripRecord`, `eta/LogBuffer` | 내장 기록 읽기, 과거 기록 한 건, 기록 묶음 버퍼 |

`eta/` 패키지는 안드로이드에 의존하지 않는 순수 Java라서 JUnit으로 테스트할 수 있습니다 (`app/src/test`).

## 실행 전 준비

1. `app/google-services.json`: 본인의 Firebase 프로젝트에서 받은 파일을 넣습니다. 형식은 `app/google-services.json.example`을 참고하세요.
2. `local.properties`: `local.properties.example`을 복사해 `sdk.dir`과 관리자 비밀번호 값을 채웁니다.
   - `python tools/make_admin_hash.py`를 실행해 비밀번호를 입력하면 `ADMIN_SALT`, `ADMIN_HASH` 값이 출력됩니다.
   - 값을 넣지 않으면 관리자 모드는 어떤 비밀번호로도 열리지 않습니다.
3. 실제 안드로이드 기기(minSdk 24)에서 실행합니다. 백그라운드 수집에는 위치 권한 "항상 허용"이 필요합니다.

자세한 설정과 관리자 모드 진입 방법은 루트 [README.md](../README.md)의 실행 방법을 참고해 주세요.
