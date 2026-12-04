package com.example.shuttlebus;

/**
 * 버스 한 대의 "현재 상태"를 담는 데이터 클래스.
 * 노선(1/2/3)이 버스마다 고정된 게 아니라 매번 랜덤이기 때문에,
 * routeId 같은 필드는 두지 않고 실시간 위치로 계산한 결과(progressRatio)만 들고 있는다.
 */
public class BusRouteState {

    public String busId;

    /** Firebase의 etaMinutes 값을 그대로 반영 (도착까지 남은 분) */
    public int etaMinutes;

    /** 매칭된 노선 기준 진행률. 0.0(출발지) ~ 1.0(도착지) */
    public float progressRatio;

    /** 이 버스가 마지막으로 매칭된 노선의 인덱스 (0,1,2 ...).
     *  다음 계산 때 "이전 매칭"을 넘겨줘서 노선 경계에서 값이 튀는 걸 막는 데 쓴다. */
    public int lastMatchedRouteIndex = -1;
}
