package com.example.driver;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.driver.eta.EtaModel;
import com.example.driver.eta.SeedLoader;
import com.example.driver.eta.TripRecord;
import com.google.firebase.database.ChildEventListener;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.Query;

import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

/*
 * ETA의 "과거 기록"을 모으고 저장한다.
 *
 *   1) 앱에 든 기본 기록 (assets/eta/*.csv): 10/19~11/03 12일 운행. 설치한 날부터 ETA를 낼 수 있게 한다.
 *   2) DB의 eta_history: 이 앱이 운행마다 잰 토막 시간. 최근 historyDays일(기본 60일)치를 읽는다.
 *      두 호차가 같은 곳에 쓰므로, 다른 호차가 방금 끝낸 운행도 바로 들어온다 (오는 길은 같은 날 기록도 쓴다).
 *
 * 저장 구조: eta_history/{yyyyMMdd}/{기록 id} = TripRecord.toMap()
 *   예) eta_history/20261118/20261118_wangsimni_bus_1_081503_out
 *
 * ★ Realtime Database 규칙에서 eta_history 읽기·쓰기를 허용해야 한다 (logs 와 같게).
 *   막혀 있으면 앱에 든 기본 기록과 이번 실행 중 잰 기록으로만 계산한다 (앱은 멈추지 않는다).
 */
final class EtaHistoryStore {

    private static final String TAG = "EtaHistoryStore";
    static final String PATH = "eta_history";

    private final Context context;
    private final DatabaseReference root;
    private final EtaModel model;
    private Query query;
    private ChildEventListener listener;
    private boolean warnedWriteFailure;

    EtaHistoryStore(Context context, DatabaseReference root, EtaModel model) {
        this.context = context.getApplicationContext();
        this.root = root;
        this.model = model;
    }

    /** 기본 기록을 넣고, DB의 최근 기록을 읽기 시작한다. 새로 쌓이는 기록도 계속 받는다. */
    void start(double historyDays) {
        loadSeed();
        SimpleDateFormat fmt = new SimpleDateFormat("yyyyMMdd", Locale.US);
        fmt.setTimeZone(TimeZone.getTimeZone("Asia/Seoul"));
        long from = System.currentTimeMillis() - (long) (historyDays * 86_400_000L);
        query = root.orderByKey().startAt(fmt.format(new Date(from)));
        listener = new ChildEventListener() {
            @Override
            public void onChildAdded(@NonNull DataSnapshot snapshot, @Nullable String previousChildName) {
                addDay(snapshot);
            }

            @Override
            public void onChildChanged(@NonNull DataSnapshot snapshot, @Nullable String previousChildName) {
                addDay(snapshot);   // 그날 기록이 하나 늘었다. 이미 있는 것은 EtaModel이 걸러 낸다
            }

            @Override
            public void onChildRemoved(@NonNull DataSnapshot snapshot) {}

            @Override
            public void onChildMoved(@NonNull DataSnapshot snapshot, @Nullable String previousChildName) {}

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                Log.w(TAG, "과거 기록을 읽지 못함 (eta_history 읽기 규칙 확인): " + error.getMessage());
            }
        };
        query.addChildEventListener(listener);
    }

    void stop() {
        if (query != null && listener != null) query.removeEventListener(listener);
        query = null;
        listener = null;
    }

    /** 끝난 이동의 기록을 저장한다 (EtaModel에는 부르는 쪽에서 먼저 넣는다) */
    void save(TripRecord r) {
        root.child(String.valueOf(r.day)).child(r.id).setValue(r.toMap())
                .addOnFailureListener(e -> {
                    if (!warnedWriteFailure) {
                        warnedWriteFailure = true;
                        Log.e(TAG, "과거 기록 저장 실패 (eta_history 쓰기 규칙 확인): " + e.getMessage(), e);
                    }
                });
    }

    private void addDay(DataSnapshot day) {
        int added = 0;
        for (DataSnapshot c : day.getChildren()) {
            Object v = c.getValue();
            if (v instanceof Map) {
                if (model.add(TripRecord.fromMap(c.getKey(), (Map<?, ?>) v))) added++;
            }
        }
        if (added > 0) Log.i(TAG, day.getKey() + " 기록 " + added + "건 반영 (모두 " + model.totalRecords() + "건)");
    }

    private void loadSeed() {
        try (Reader in = open("eta/seed_segments.csv")) {
            int n = SeedLoader.loadSegments(in, model);
            Log.i(TAG, "기본 기록 " + n + "건");
        } catch (Exception e) {
            Log.e(TAG, "기본 기록을 읽지 못함: " + e.getMessage(), e);
        }
        try (Reader in = open("eta/seed_stand.csv")) {
            SeedLoader.loadStand(in, model);
        } catch (Exception e) {
            Log.e(TAG, "기본 지금 토막 표(서 있나)를 읽지 못함: " + e.getMessage(), e);
        }
        try (Reader in = open("eta/seed_wait.csv")) {
            SeedLoader.loadWait(in, model);
        } catch (Exception e) {
            Log.e(TAG, "기본 지금 토막 표(경과)를 읽지 못함: " + e.getMessage(), e);
        }
    }

    private Reader open(String asset) throws java.io.IOException {
        return new InputStreamReader(context.getAssets().open(asset), StandardCharsets.UTF_8);
    }
}
