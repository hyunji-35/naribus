package com.example.driver;

/*
 * 실시간 위치 한 건. 학생용 앱이 읽는 값이다.
 *
 * Realtime Database 저장 경로: bus_locations/{direction}/{busLabel}
 * 예) bus_locations/왕십리역 방면/왕십리역 1호차
 * 최신 한 건만 덮어쓴다. 쌓아 두는 기록은 logs/ 아래에 따로 저장한다(TrackLogger).
 *
 * 값이 null인 필드는 DB에 아예 들어가지 않는다.
 *
 * etaMinutes는 숫자(분)다. 학생용 앱이 숫자만 읽기 때문이다. 글자가 필요하면 etaText를 쓴다.
 * ETA 계산 방법은 etaMethod에 남긴다 ("segment" = 토막 방식).
 * etaMinutes는 왕십리역 도착이고, 학교 도착 ETA는 returnEta... 필드에 따로 넣는다
 * (학생용 앱이 etaMinutes를 "왕십리역까지"로 보여 주므로 섞지 않는다).
 */
public class BusLocationData {

    // ----- 기존 필드 -----
    public String busId;          // "wangsimni_bus_1" 처럼 차량을 구분하는 고유 ID
    public String lineId;         // "wangsimni_line" / "hanyang_line"
    public double latitude;
    public double longitude;
    public String direction;      // "왕십리역 방면" / "한양대역 방면"
    public long timestampMillis;  // 위치를 측정한 시각 (GPS 시각, UTC 밀리초)
    public String updatedAt;      // "2026.10.12 08:35:16" 형태의 한국 시간
    public Integer etaMinutes;    // 왕십리역 도착까지 남은 분 (올림). "곧 도착"이면 0. ETA가 없으면 null
    public double currentSpeedKmh; // GPS가 준 지금 속도 (km/h)
    public String isDriving;      // "운행 중"

    // ----- 새 필드 -----
    public String state;          // waiting / outbound / returning / inactive / unregistered
    public String stateText;      // 대기 / 가는 중 / 복귀 중 / 운행 아님 / 노선 미등록 (+ 노선 이탈, 도착)
    public String legId;          // 지금 계산에 쓰는 경로. 예) 가는길_1 / 가는길_2
    public String tripId;         // 운행 번호. 가는 중일 때만
    public Integer etaSeconds;    // 왕십리역 도착까지 남은 초. ETA가 없으면 null
    public Long arrivalAtMillis;  // 도착 예정 시각 = 위치 측정 시각 + 남은 시간. 학생용 앱은 이 값으로 남은 시간을 센다
    public String etaText;        // "4분" / "곧 도착" / "도착"
    public String etaMethod;      // 계산 방법. "segment" (토막 방식)
    public String targetStop;     // ETA의 목표 정류장. 예) 왕십리역
    public Double progressMeters;     // 구간 시작점부터 달린 거리(m). 가는 중일 때만
    public Double routeLengthMeters;  // 구간 전체 길이(m)
    public Boolean offRoute;      // 노선 이탈 중인지. 가는 중일 때만
    public Boolean arrived;       // 도착 정류장 구역에 들어왔는지. 가는 중일 때만
    public String segment;        // 지금 토막 이름. 예) S3 (정차 토막), R4 (주행 토막)
    public Boolean soon;          // "곧 도착" (가는 길: 마지막 정차 토막을 지남)

    // ----- 오는 길 (역 출발 → 학교 도착). 복귀 중일 때만 -----
    public Integer returnEtaSeconds;   // 학교 도착까지 남은 초
    public Integer returnEtaMinutes;   // 학교 도착까지 남은 분 (올림). "곧 도착"이면 0
    public Long returnArrivalAtMillis; // 학교 도착 예정 시각
    public String returnEtaText;       // "6분" / "곧 도착"
    public String returnTargetStop;    // "한양여대"
    public String returnLegId;         // 오는길_1 / 오는길_2
    public Double returnProgressMeters;
    public Double returnRouteLengthMeters; // 오는 길 구간 길이(m). 학생 앱 게이지 = returnProgressMeters ÷ 이 값
    public Boolean returnOffRoute;     // 노선 밖에 1분 넘게 있음 (주유 등). 이때 ETA는 늦어질 수 있다

    // Firebase가 스냅샷을 객체로 변환할 때 필요한 기본 생성자
    public BusLocationData() {}

    @Override
    public String toString() {
        return "BusLocationData{" +
                "busId='" + busId + '\'' +
                ", lat=" + latitude +
                ", lng=" + longitude +
                ", state=" + state +
                ", tripId=" + tripId +
                ", progressMeters=" + progressMeters +
                ", etaSeconds=" + etaSeconds +
                ", returnEtaSeconds=" + returnEtaSeconds +
                ", offRoute=" + offRoute +
                ", arrived=" + arrived +
                ", currentSpeedKmh=" + currentSpeedKmh +
                ", updatedAt='" + updatedAt + '\'' +
                '}';
    }
}
