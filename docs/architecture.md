# 시스템 구조

기사용 앱이 GPS 위치를 수집하고 **ETA까지 계산해** Firebase Realtime Database(RTDB)에 올리면, 학생용 앱이 이를 실시간으로 구독해 지도와 도착 정보 화면에 반영하는 구조입니다. 아직 출발하지 않은 버스는 학생용 앱이 시간표와 구간별 소요 시간 합으로 도착 예정을 계산합니다.

## 구성 요소

| 구성 요소 | 역할 | 사용 기술 |
|---|---|---|
| 기사용 앱 | GPS 위치 수집, 운행 상태 판정(대기 → 가는 중 → 복귀 중), 구간(토막) ETA 계산, 운행 기록 저장 | FusedLocationProviderClient, Foreground Service |
| Firebase Realtime Database | 위치·ETA·운행 상태·원격 명령·운행 기록 전달 | Firebase RTDB |
| 학생용 앱 | 실시간 위치와 ETA 수신, 지도 마커 갱신, 이번 버스·다음 버스 도착 정보 표시 | ValueEventListener, Kakao Map SDK |
| 관리자 모드 (기사용 앱) | 원격 운행 시작·종료, 폰의 호차 등록, 기기 상태 확인 | Firebase 값 변경 |

학생용 앱에는 팀원이 구현한 로그인, 커뮤니티, 분실물, 관리자 화면(Firebase Authentication, Firestore)도 포함되어 있습니다. 백엔드로서 직접 구현한 범위는 위치 수집, RTDB 연동, 관리자 모드, ETA 계산 연동입니다.

## 데이터 흐름

```mermaid
sequenceDiagram
    participant D as 기사용 앱
    participant DB as Firebase RTDB
    participant S as 학생용 앱

    D->>D: FusedLocationProviderClient로 GPS 위치 수집 (2초 간격)
    D->>D: 운행 상태 판정, 구간 ETA 계산
    D->>DB: 위치·ETA 저장 (bus_locations)
    D->>DB: 운행 기록 1분 묶음 저장 (logs)
    DB-->>S: ValueEventListener로 변경 사항 전달
    S->>S: 이번 버스·다음 버스 판단 (ETA, 시간표, 구간 시간 합)
    S->>S: 지도 마커·도착 정보 화면 갱신
```

1. 기사용 앱에서 `FusedLocationProviderClient`로 2초 간격 GPS 위치를 수집합니다.
2. `TripTracker`가 위치로 운행 상태를 판정하고, `EtaModel`이 구간 ETA를 계산합니다.
3. 위치와 ETA를 `bus_locations`에 저장합니다. 운행 기록은 점마다 쓰지 않고 1분 단위 묶음으로 `logs`에 저장해 쓰기 횟수와 용량을 줄입니다.
4. 학생용 앱이 `ValueEventListener`로 데이터를 받아 `BusStatus`가 도착 정보 상태를 정하고 지도 마커에 반영합니다.
5. 운행이 끝나면 끝난 이동 기록(`TripRecord`)을 `eta_history`에 저장해 다음 ETA 계산에 사용합니다.

## 백엔드 설계 결정

### 백그라운드 위치 수집 (Foreground Service)

- **문제**: 기사 폰의 화면이 꺼지면 위치 수집이 끊길 수 있음
- **결정**: 내비게이션 앱을 벤치마킹해 Foreground Service(`LocationTrackingService`)로 수집하도록 제안하고 구현
- **효과**: 화면이 꺼진 상태에서도 위치 수집 지속. 서비스는 평소 GPS를 끈 "대기" 상태로 `control` 값만 지켜보다가 `on`이 되면 측정을 켬. 폰 재부팅·앱 업데이트 시에는 `BootReceiver`가 대기 서비스를 다시 띄워 원격 시작을 받을 수 있게 함 (위치 권한 "항상 허용" 필요)

### 원격 운행 제어와 기기 관리 (관리자 모드)

```mermaid
flowchart LR
    ADM["관리자 모드"] -->|"control/{호차}/desired 값 변경"| DB[("Firebase RTDB")]
    DB -.->|"원격 명령 수신"| D["기사용 앱 (공기계)"]
    D -->|"위치·마지막 신호·배터리 상태"| DB
    DB -->|"상태 확인"| ADM
```

- 원격 명령은 Firebase 값(`control/{호차}/desired` = on / off)만 변경하고, 관리자 모드를 쓰는 폰 자체는 위치를 측정하지 않음
- 폰을 호차별로 등록(`bus_registry`)하고, 마지막 신호 시각과 배터리 상태(`status`)를 확인
- 기사용 앱이 1분마다 `status`에 신호를 보내고, 마지막 신호가 3분 넘게 없으면 관리자 모드에서 "신호 없음"으로 표시
- 기사용 앱을 직접 켜지 않아도 데이터 수집을 시작·종료할 수 있어, 12일 데이터 수집 기간의 운영에 사용
- 관리자 비밀번호는 소금(salt)과 해시만 앱에 두는 방식이며, 값은 저장소에 포함하지 않고 `local.properties`로 주입 (루트 README의 실행 방법 참고)

### 데이터 품질 표시

- 위치 오차 반경이 50m를 초과한 기록(A), 이전 위치 대비 비정상적으로 멀리 이동한 기록(J)을 앱에서 표시해 분석 단계에서 제외

## 학생용 앱 도착 정보 상태

위치 확인 중, 0분, 곧 도착, 도착, 차고지, 운행 종료

- 곧 도착: 가는 길은 마지막 정차 구간을 벗어난 뒤, 오는 길은 ETA가 60초 이하일 때 ([eta-validation.md](eta-validation.md)의 곧 도착 규칙)
- 기사용 앱이 꺼져도 RTDB에는 마지막 값이 남아 있어, `BusFreshness`가 마지막 갱신 시각으로 오래된 정보를 걸러냄

## Realtime Database 구조

```text
Realtime Database
├─ bus_locations
│   └─ {방향}/{호차}  실시간 위치와 ETA
├─ bus_registry
│   └─ {호차}  폰 등록 정보 (기기 식별)
├─ control
│   └─ {호차}/desired  운행 시작·종료 명령 (on / off)
├─ status
│   └─ {호차}  마지막 신호 시각, 배터리·충전 상태
├─ logs
│   └─ {날짜}/{호차}/points, events, trips, sessions  운행 기록 (지우지 않음)
├─ eta_history
│   └─ {날짜}/{id}  끝난 이동의 구간별 소요 시간 (다음 ETA 계산에 사용)
└─ eta_config
    └─ ETA 판정 기준값 (앱 재설치 없이 조정)
```

학생용 앱의 로그인·커뮤니티·분실물·공지·시간표 설정은 Cloud Firestore를 사용합니다.

## 보안 규칙과 비용

### RTDB 보안 규칙 및 관리자 접근

- 졸업작품 범위에서는 앱에서 실시간 데이터를 송수신할 수 있도록 주요 데이터 경로에 읽기·쓰기 권한을 허용
- 관리자 모드는 앱 내부 비밀번호 비교 방식으로 접근하도록 구현
- 한계: 기사용 앱·관리자 모드의 RTDB 쓰기는 인증 기반 접근 제어를 적용하지 못함. 운영 단계에서는 Firebase Authentication과 경로별 규칙 강화가 필요

### 데이터 전송 및 사용량

- 위치 전송 주기: GPS 위치 정보를 2초 간격으로 수집하여 Firebase Realtime Database에 전송
- 데이터 저장량: 34.47MB (현재 기준)
- 데이터 다운로드량: 412.64MB (최근 30일 기준, 11월 3일\~12월 3일)
- 읽기·쓰기 횟수: 별도 측정하지 않음
