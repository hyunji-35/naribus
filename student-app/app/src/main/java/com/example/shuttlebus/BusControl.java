package com.example.shuttlebus;

import android.util.Log;

import androidx.annotation.NonNull;

import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

/**
 * ▶ 기사님 앱의 [운행 시작] / [운행 종료] 상태를 읽는다.
 *
 *   기사님 앱(driver)은 버튼·관리자 모드·23:20 자동 종료 모두 이 값 하나만 바꾼다.
 *     control/{busId}/desired = "on"  → 운행 시작이 눌려 있음
 *                              "off" → 운행 종료가 눌려 있음
 *   (busId = wangsimni_bus_1 / wangsimni_bus_2. bus_locations 노드 이름과 다르다)
 *
 *   콜백 값
 *     true  = 운행 시작이 눌려 있음
 *     false = 운행 종료가 눌려 있음 (또는 값이 없음 = 한 번도 시작 안 함)
 *     null  = 읽을 수 없음 (Realtime Database 규칙에서 control 읽기가 막혀 있는 등)
 *             → 예전처럼 위치(bus_locations)가 살아 있는지로 판단한다.
 */
public final class BusControl {

    private static final String TAG = "BusControl";

    public interface Callback {
        void onChanged(Boolean switchedOn);
    }

    private final DatabaseReference ref;
    private final ValueEventListener listener;

    private BusControl(DatabaseReference ref, ValueEventListener listener) {
        this.ref = ref;
        this.listener = listener;
    }

    public static BusControl listen(String busId, Callback callback) {
        DatabaseReference ref = FirebaseDatabase.getInstance()
                .getReference("control").child(busId).child("desired");
        ValueEventListener l = new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                Object v = snapshot.getValue();
                callback.onChanged("on".equals(v == null ? null : String.valueOf(v)));
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                Log.w(TAG, busId + " 운행 시작/종료 상태를 읽지 못함 → 위치로 판단", error.toException());
                callback.onChanged(null);
            }
        };
        ref.addValueEventListener(l);
        return new BusControl(ref, l);
    }

    public void stop() {
        ref.removeEventListener(listener);
    }
}
