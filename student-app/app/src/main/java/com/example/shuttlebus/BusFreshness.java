package com.example.shuttlebus;

import com.google.firebase.database.DataSnapshot;

/**
 * ▶ "이 버스 위치가 지금도 살아 있는 정보인가?"를 판단하는 공용 유틸.
 *
 *   기사님 앱이 꺼져도 Firebase에는 마지막 위치/ETA가 그대로 남아 있어서,
 *   운행이 끝난 밤에도 "곧 도착"이 뜨는 문제가 있었다.
 *   기사님 앱이 함께 올려주는 timestampMillis(위치를 받은 시각)가 STALE_MS 보다 오래됐으면
 *   "운행 중이 아닌 버스"로 보고 지도/홈 화면에서 뺀다.
 *
 *   timestampMillis 값이 아예 없으면(예전 기사님 앱) 판단할 수 없으므로 살아 있는 것으로 본다.
 */
public final class BusFreshness {

    /** 이 시간(3분) 넘게 위치가 안 올라오면 운행 중이 아닌 것으로 본다 */
    public static final long STALE_MS = 3 * 60 * 1000L;

    private BusFreshness() {}

    /** Firebase 스냅샷에서 timestampMillis 읽기 (없거나 숫자가 아니면 null) */
    public static Long readTimestamp(DataSnapshot snapshot) {
        Object raw = snapshot.child("timestampMillis").getValue();
        return raw instanceof Number ? ((Number) raw).longValue() : null;
    }

    /** 위치가 오래돼서 믿을 수 없는지 */
    public static boolean isStale(Long timestampMillis) {
        return timestampMillis != null && System.currentTimeMillis() - timestampMillis > STALE_MS;
    }
}
