package com.example.driver.eta;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 판정에 쓰는 설정값. 모두 "초기값"이며 운행 기록이 쌓이면 조정한다.
 *
 * 앱은 운행 시작 때 DB의 eta_config 값을 읽어 덮어쓴다(없으면 아래 값 그대로).
 * 그래서 숫자를 바꿀 때 앱을 다시 설치하지 않아도 된다.
 * DB의 키 이름은 아래 변수 이름과 같다. 예) eta_config/offRouteM = 60
 */
public final class EtaConfig {

    /** 설정 묶음의 이름. 기록에 남는다. DB에서 값을 바꾸면 version도 함께 바꾼다. */
    public String version = "default-2";

    // ----- 불량 위치 거르기 (계산에서만 빼고 기록에는 남긴다) -----
    /** 정확도가 이 값(m)을 넘는 점은 계산에서 뺀다 */
    public double maxAccuracyM = 50;
    /** 직전 점에서 이 속도(km/h)를 넘게 이동한 것으로 계산되면 뺀다 */
    public double maxJumpKmh = 100;
    /** 속도가 이 값(m/s) 미만이고 이동 거리가 정확도보다 작으면 직전 위치를 유지한다 (정차 중 떨림) */
    public double stationarySpeedMps = 1.0;

    // ----- 운행 상태 -----
    /** 학교 구역: 승차 위치에서 이 반경(m) 안이면 "대기" */
    public double schoolZoneRadiusM = 150;
    /** 경로선을 따라 이 거리(m)를 넘게 나아가면 "가는 중"으로 확정 */
    public double startConfirmGainM = 100;
    /** 운행 시작 시각을 적는 경계: 승차 위치에서 이 거리(m) 뒤 */
    public double startBoundaryM = 20;
    /** 도착 판정 경계: 도착 정류장에서 이 거리(m) 앞 */
    public double arrivalBeforeStopM = 30;
    /** 도착 뒤 정류장에서 이 거리(m)보다 멀어진 상태가 이어지면 "복귀 중" */
    public double stopLeaveRadiusM = 50;
    /** 위 상태가 이 시간(초) 이상 이어져야 한다 */
    public double stopLeaveSec = 10;
    /** 달리는 중에 앱을 켠 경우에도 그 자리부터 운행으로 잡을지 (중간 합류) */
    public boolean midJoinEnabled = true;

    // ----- 노선 이탈 -----
    /** 경로선까지의 거리가 이 값(m)을 넘는 상태가 offRouteSec 이상 이어지면 이탈 */
    public double offRouteM = 50;
    public double offRouteSec = 15;
    /** 경로선까지의 거리가 이 값(m) 안쪽인 상태가 onRouteSec 이상 이어지고 그동안 전진하면 복귀 */
    public double onRouteM = 30;
    public double onRouteSec = 15;
    /** 복귀 판정에서 "전진했다"고 보는 최소 거리(m) */
    public double returnMinGainM = 5;
    /** 이탈한 뒤 이 시간(초) 안에 복귀하지 않으면 그 운행을 중단으로 끝낸다 */
    public double abortSec = 600;

    // ----- 경로선에 올리기 -----
    /** 직전 진행거리의 뒤 이 거리(m)부터 */
    public double windowBehindM = 30;
    /** 앞 이 거리(m)까지만 찾는다 */
    public double windowAheadM = 300;
    /** 수신이 끊긴 동안에는 1초에 이만큼(m)씩 앞쪽 범위를 넓힌다 (시속 60km 정도) */
    public double windowGrowMps = 17;

    // ----- 기록 -----
    /** 위치 기록을 이 시간(초)치씩 묶어서 저장 */
    public double logFlushSec = 60;
    /** 내보낸 ETA를 이 간격(초)으로 기록 (ETA는 2초마다 계산해서 내보내고, 기록만 이 간격) */
    public double etaLogSec = 10;

    // ----- 토막 ETA (셔틀_ETA_전체 노트북에서 정한 값) -----
    /** 이 속도(m/s) 미만인 점이 2개 이어지면 "서 있음" (시속 약 8km. 2장) */
    public double standSpeedMps = 2.24;
    /** 경로선까지 이 거리(m)보다 먼 점은 진행거리를 갱신하지 않는다 (도로 위 점의 99%가 이 안. 3-5) */
    public double progressMaxCrossTrackM = 21.4;
    /** 다른 경로선이 지금 경로선보다 이만큼(m) 더 가까운 상태가 이어지면 그 경로로 바꾼다 */
    public double routeSwitchMarginM = 10;
    /** 친구 방식: 같은 호차 과거를 전체 쪽으로 당기는 정도 (가는 길) */
    public double kFriend = 5;
    /** 친구 방식: 정차 토막은 출발 시각 ± 이 분 안의 운행만 쓴다 (가는 길) */
    public double friendWindowMin = 60;
    /** 지금 토막(D): 같은 토막·같은 경과 칸 값으로 당기는 정도 (가는 길) */
    public double kNow = 3;
    /** 지금 토막(D): 경과 시간을 묶는 칸(초) */
    public double nowBinSec = 10;
    /** 오는 길 "곧 도착": ETA가 이 초 이하 */
    public double soonSec = 60;
    /** 역 자리 반경(m): 역 출발 시각 = 이 안에서 마지막으로 서 있던 시각 (5장, 66.8m) */
    public double stationStopRadiusM = 67;
    /** 학교 자리 반경(m): 학교 도착 = 학교 구역에 들어온 뒤 첫 정차. 그 정차가 이보다 멀면 아래 시간 안에 이 안에 다시 서는지 본다 (5장) */
    public double schoolStopRadiusM = 25;
    /** 학교 자리 밖에 먼저 섰다가 이 분 안에 학교 자리 안에 서면 그 시각을 도착으로 본다 (5장, 13.2분) */
    public double schoolPullInMin = 13.2;
    /** 노선 밖 정차: 정류장 이 반경(m) 밖에서 */
    public double offStopZoneM = 350;
    /** 노선 밖 정차: 경로밖에 있던 시간이 이 초를 넘은 오는 길은 배울 재료에서 뺀다 (밤 주유 3번: 350~755초, 나머지 최대 92초) */
    public double offStopMaxSec = 180;
    /** 오는 길이 이 시간(초) 안에 학교에 도착하지 않으면 그 오는 길은 버린다 */
    public double returnAbortSec = 2400;
    /** 과거 기록을 며칠치 읽을지 (앱에 든 기본 기록은 항상 쓴다) */
    public double historyDays = 60;
    /** 끝난 운행의 토막 시간을 과거 기록으로 저장할지 */
    public boolean learnEnabled = true;

    // ----- 자동 종료 -----
    /** 종료 버튼을 잊은 경우 이 시각(한국 시간, HHmm)에 자동으로 끝낸다. 막차 22:20 + 1시간 */
    public int autoStopHHmm = 2320;

    /**
     * DB에서 읽은 값으로 덮어쓴다. 모르는 키와 형식이 틀린 값은 무시한다.
     * @return 실제로 바뀐 항목 수
     */
    public int applyOverrides(Map<String, Object> values) {
        if (values == null) return 0;
        int changed = 0;
        for (Map.Entry<String, Object> e : values.entrySet()) {
            String key = e.getKey();
            Object v = e.getValue();
            if (key == null || v == null) continue;
            if ("version".equals(key)) {
                version = String.valueOf(v);
                changed++;
                continue;
            }
            if ("midJoinEnabled".equals(key)) {
                if (v instanceof Boolean) {
                    midJoinEnabled = (Boolean) v;
                    changed++;
                }
                continue;
            }
            if ("learnEnabled".equals(key)) {
                if (v instanceof Boolean) {
                    learnEnabled = (Boolean) v;
                    changed++;
                }
                continue;
            }
            if (!(v instanceof Number)) continue;
            double d = ((Number) v).doubleValue();
            if (Double.isNaN(d) || Double.isInfinite(d) || d < 0) continue;
            switch (key) {
                case "maxAccuracyM": maxAccuracyM = d; break;
                case "maxJumpKmh": maxJumpKmh = d; break;
                case "stationarySpeedMps": stationarySpeedMps = d; break;
                case "schoolZoneRadiusM": schoolZoneRadiusM = d; break;
                case "startConfirmGainM": startConfirmGainM = d; break;
                case "startBoundaryM": startBoundaryM = d; break;
                case "arrivalBeforeStopM": arrivalBeforeStopM = d; break;
                case "stopLeaveRadiusM": stopLeaveRadiusM = d; break;
                case "stopLeaveSec": stopLeaveSec = d; break;
                case "offRouteM": offRouteM = d; break;
                case "offRouteSec": offRouteSec = d; break;
                case "onRouteM": onRouteM = d; break;
                case "onRouteSec": onRouteSec = d; break;
                case "returnMinGainM": returnMinGainM = d; break;
                case "abortSec": abortSec = d; break;
                case "windowBehindM": windowBehindM = d; break;
                case "windowAheadM": windowAheadM = d; break;
                case "windowGrowMps": windowGrowMps = d; break;
                case "logFlushSec": logFlushSec = Math.max(10, d); break;
                case "etaLogSec": etaLogSec = Math.max(2, d); break;
                case "autoStopHHmm": autoStopHHmm = (int) d; break;
                case "standSpeedMps": standSpeedMps = d; break;
                case "progressMaxCrossTrackM": progressMaxCrossTrackM = d; break;
                case "routeSwitchMarginM": routeSwitchMarginM = d; break;
                case "kFriend": kFriend = d; break;
                case "friendWindowMin": friendWindowMin = d; break;
                case "kNow": kNow = d; break;
                case "nowBinSec": nowBinSec = Math.max(1, d); break;
                case "soonSec": soonSec = d; break;
                case "stationStopRadiusM": stationStopRadiusM = d; break;
                case "schoolStopRadiusM": schoolStopRadiusM = d; break;
                case "schoolPullInMin": schoolPullInMin = d; break;
                case "offStopZoneM": offStopZoneM = d; break;
                case "offStopMaxSec": offStopMaxSec = d; break;
                case "returnAbortSec": returnAbortSec = d; break;
                case "historyDays": historyDays = d; break;
                default: continue;
            }
            changed++;
        }
        return changed;
    }

    /** 기록에 남길 현재 값 전체 */
    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("version", version);
        m.put("maxAccuracyM", maxAccuracyM);
        m.put("maxJumpKmh", maxJumpKmh);
        m.put("stationarySpeedMps", stationarySpeedMps);
        m.put("schoolZoneRadiusM", schoolZoneRadiusM);
        m.put("startConfirmGainM", startConfirmGainM);
        m.put("startBoundaryM", startBoundaryM);
        m.put("arrivalBeforeStopM", arrivalBeforeStopM);
        m.put("stopLeaveRadiusM", stopLeaveRadiusM);
        m.put("stopLeaveSec", stopLeaveSec);
        m.put("midJoinEnabled", midJoinEnabled);
        m.put("offRouteM", offRouteM);
        m.put("offRouteSec", offRouteSec);
        m.put("onRouteM", onRouteM);
        m.put("onRouteSec", onRouteSec);
        m.put("returnMinGainM", returnMinGainM);
        m.put("abortSec", abortSec);
        m.put("windowBehindM", windowBehindM);
        m.put("windowAheadM", windowAheadM);
        m.put("windowGrowMps", windowGrowMps);
        m.put("logFlushSec", logFlushSec);
        m.put("etaLogSec", etaLogSec);
        m.put("autoStopHHmm", autoStopHHmm);
        m.put("standSpeedMps", standSpeedMps);
        m.put("progressMaxCrossTrackM", progressMaxCrossTrackM);
        m.put("routeSwitchMarginM", routeSwitchMarginM);
        m.put("kFriend", kFriend);
        m.put("friendWindowMin", friendWindowMin);
        m.put("kNow", kNow);
        m.put("nowBinSec", nowBinSec);
        m.put("soonSec", soonSec);
        m.put("stationStopRadiusM", stationStopRadiusM);
        m.put("schoolStopRadiusM", schoolStopRadiusM);
        m.put("schoolPullInMin", schoolPullInMin);
        m.put("offStopZoneM", offStopZoneM);
        m.put("offStopMaxSec", offStopMaxSec);
        m.put("returnAbortSec", returnAbortSec);
        m.put("historyDays", historyDays);
        m.put("learnEnabled", learnEnabled);
        return m;
    }
}
