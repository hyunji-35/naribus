package com.example.shuttlebus;/*
 * driver 프로젝트가 Firebase Realtime Database "bus_locations/{방면}"에 쓰는
 * 데이터를 그대로 읽어오기 위한 모델. Firebase는 필드 이름으로 매칭하기 때문에
 * driver 프로젝트의 BusLocationData와 필드명이 정확히 같아야 함.
 */

public class BusLocationData {

    public double latitude;
    public double longitude;
    public String direction;      // "왕십리역 방면" / "한양대역 방면"
    public long timestampMillis;  // 위치를 받아온 시각
    public int etaMinutes;        // 도착 예정 시간(분)

    // Firebase가 스냅샷을 객체로 변환할 때 필요한 기본 생성자
    public BusLocationData() {}

    public BusLocationData(double latitude, double longitude, String direction,
                            long timestampMillis, int etaMinutes) {
        this.latitude = latitude;
        this.longitude = longitude;
        this.direction = direction;
        this.timestampMillis = timestampMillis;
        this.etaMinutes = etaMinutes;
    }
}
