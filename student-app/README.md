# student-app (학생용 앱)

Firebase Realtime Database의 위치·ETA 데이터를 실시간으로 받아 지도 마커와 도착 정보를 보여주는 Android 앱입니다.

## 구현한 기능

- `ValueEventListener`로 실시간 위치·ETA 데이터 수신
- 지도에 셔틀버스 위치 표시 및 마커 갱신
- 고른 정류장 기준 "이번 버스 / 다음 버스" 도착 정보 표시 (위치 확인 중, 0분, 곧 도착, 도착, 차고지, 운행 종료)
- 아직 출발하지 않은 버스는 시간표와 구간별 소요 시간 합으로 도착 예정 계산

이 앱에는 팀원이 구현한 화면(로그인, 커뮤니티, 분실물, 마이페이지, 관리자 화면 등)도 함께 들어 있습니다. 위치·도착 정보와 관련된 부분은 아래 표의 파일입니다.

## 주요 파일

`app/src/main/java/com/example/shuttlebus/`

| 파일 | 역할 |
|---|---|
| `WangsimniActivity` | 셔틀버스 지도 화면. 정류장 토글, 버스 마커, 도착 정보 |
| `HomeActivity` | 홈 화면. 가까운 정류장의 도착 시간과 다음 버스 |
| `BusBoard` | 지도 화면과 홈 화면이 같은 결과를 보여 주도록 하는 공용 계산. 기사용 앱이 올린 값을 읽어 정렬 |
| `BusStatus` | 이번 버스·다음 버스 한 줄의 상태 판단 (운행종료, 위치 확인 중, 곧 도착 등) |
| `ArrivalPlanner` | 달리는 버스와 출발 전 버스를 모아 이번 버스·다음 버스 결정 |
| `TravelTimes` | 출발 전 버스의 도착 예정에 쓰는 구간 전체 소요 시간 |
| `BusControl` | 기사용 앱의 운행 시작·종료 상태(`control/{호차}/desired`) 읽기 |
| `BusFreshness` | 마지막 갱신 시각으로 오래된 위치 정보를 걸러냄 |
| `BusHeading`, `BusMarkerStyler`, `RoutePoints`, `RouteProgressUtils` | 마커 방향·모양, 노선 좌표, 노선 위 진행률 |
| `NearestStop` | 휴대폰 위치로 가까운 정류장 선택 |
| `QueueVoteActivity` | 정류장 줄 혼잡도 투표 화면 |

## 실행 전 준비

1. `app/google-services.json`: 본인의 Firebase 프로젝트에서 받은 파일을 넣습니다. 형식은 `app/google-services.json.example`을 참고하세요.
2. `local.properties`: `local.properties.example`을 복사해 `sdk.dir`과 카카오 네이티브 앱 키(`KAKAO_NATIVE_APP_KEY`)를 채웁니다. 키는 빌드할 때 `BuildConfig`와 `AndroidManifest.xml`에 주입됩니다.
3. 로그인, 커뮤니티, 분실물 화면은 Firebase Authentication과 Cloud Firestore 설정이 있어야 동작합니다.

자세한 설정은 루트 [README.md](../README.md)의 실행 방법을 참고해 주세요.
