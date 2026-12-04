package com.example.driver.eta;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;

/**
 * 앱에 든 기본 과거 기록(assets/eta/*.csv)을 EtaModel에 넣는다. 안드로이드에 의존하지 않는다.
 *
 * 기본 기록 = 10/19~11/03 12일 운행 기록을 셔틀_ETA_전체 노트북으로 정리한 것.
 *   seed_segments.csv  운행 × 경로마다 토막 걸린 초 (day,bus,route,startMin,secs)
 *                      이상 운행(월요일 18:20 한양대역·마장역 운행 3번)과 밤 주유 운행 3번의 오는 길은 뺐다
 *   seed_stand.csv     지금 토막(D) 표: 경로·토막·경과 칸·서 있나마다 남은 초의 합과 개수 (route,j,bin,st,sum,n)
 *   seed_wait.csv      지금 토막(D) 표: 경로·토막·경과 칸마다 남은 초의 합과 개수 (route,j,bin,sum,n)
 *
 * DB에 쌓이는 새 기록과 함께 쓰므로, 처음 설치한 날부터 ETA를 낼 수 있다.
 */
public final class SeedLoader {

    private SeedLoader() {}

    /** @return 넣은 운행 수 */
    public static int loadSegments(Reader in, EtaModel model) throws IOException {
        BufferedReader r = new BufferedReader(in);
        String line = r.readLine(); // 머리줄
        int n = 0;
        int row = 0;
        while ((line = r.readLine()) != null) {
            line = line.trim();
            if (line.isEmpty()) continue;
            String[] p = line.split(",");
            if (p.length < 5) continue;
            row++;
            TripRecord t = new TripRecord();
            t.day = Integer.parseInt(p[0]);
            t.bus = Integer.parseInt(p[1]);
            t.route = p[2];
            t.outbound = t.route.startsWith("가는길");
            t.startMin = Integer.parseInt(p[3]);
            t.secs = TripRecord.parseSecs(p[4]);
            t.id = "seed_" + row;
            if (model.add(t)) n++;
        }
        return n;
    }

    public static int loadStand(Reader in, EtaModel model) throws IOException {
        BufferedReader r = new BufferedReader(in);
        String line = r.readLine();
        int n = 0;
        while ((line = r.readLine()) != null) {
            String[] p = line.trim().split(",");
            if (p.length < 6) continue;
            model.addSeedStand(p[0], Integer.parseInt(p[1]), Integer.parseInt(p[2]),
                    Integer.parseInt(p[3]) != 0, Double.parseDouble(p[4]), Double.parseDouble(p[5]));
            n++;
        }
        return n;
    }

    public static int loadWait(Reader in, EtaModel model) throws IOException {
        BufferedReader r = new BufferedReader(in);
        String line = r.readLine();
        int n = 0;
        while ((line = r.readLine()) != null) {
            String[] p = line.trim().split(",");
            if (p.length < 5) continue;
            model.addSeedWait(p[0], Integer.parseInt(p[1]), Integer.parseInt(p[2]),
                    Double.parseDouble(p[3]), Double.parseDouble(p[4]));
            n++;
        }
        return n;
    }
}
