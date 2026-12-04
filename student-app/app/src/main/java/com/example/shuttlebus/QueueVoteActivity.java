package com.example.shuttlebus;

import android.content.res.ColorStateList;
import android.graphics.Color;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;


import com.example.shuttlebus.data.QueueRepository;


/**
 * ▶ 정류장 줄 혼잡도 투표 화면 (홈 화면 [혼잡도 투표] 버튼으로 들어옴).
 *
 *   - 카드 2개: 왕십리역 정류장 줄 / 한양여대 정문 정류장 줄
 *   - 각 카드: 최근 10분 투표 인원, 줄 아이콘 5개 + 결과(여유/보통/혼잡), 분포 막대,
 *     투표 = 노선 위 정류장 3개 중 하나를 누르면 지도 핀이 꽂힘 (QueueStopSelector)
 *   - 버스 안 혼잡도가 아니라 "정류장에 선 줄" 기준
 *   - 결과는 셔틀 지도 화면의 [실시간 도착 정보] 시트에서 ETA 옆에 표시된다 (같은 QueueRepository 사용)
 */
public class QueueVoteActivity extends PhoneSizedActivity {

    private static final int PEOPLE_COUNT = 5;

    /** 정류장 카드 하나 */
    private class StopCard {
        final String stopId;
        final View root;
        final TextView total, result, hint, myVote;
        final TextView[] counts = new TextView[3];
        final View[] bars = new View[3];
        final LinearLayout people;
        final QueueStopSelector selector;
        QueueRepository.Handle handle;
        Integer myLevel;
        boolean sending;

        StopCard(View root, String stopId, String name, int dotColor) {
            this.root = root;
            this.stopId = stopId;
            ((TextView) root.findViewById(R.id.queueStopName)).setText(name);
            root.findViewById(R.id.queueDot).setBackgroundTintList(ColorStateList.valueOf(dotColor));
            total = root.findViewById(R.id.queueCountTotal);
            result = root.findViewById(R.id.queueResult);
            hint = root.findViewById(R.id.queueHint);
            myVote = root.findViewById(R.id.queueMyVote);
            counts[0] = root.findViewById(R.id.queueCount0);
            counts[1] = root.findViewById(R.id.queueCount1);
            counts[2] = root.findViewById(R.id.queueCount2);
            bars[0] = root.findViewById(R.id.queueBar0);
            bars[1] = root.findViewById(R.id.queueBar1);
            bars[2] = root.findViewById(R.id.queueBar2);
            people = root.findViewById(R.id.queuePeople);

            // 줄 서 있는 사람 아이콘 5개
            for (int i = 0; i < PEOPLE_COUNT; i++) {
                ImageView p = new ImageView(QueueVoteActivity.this);
                p.setImageResource(R.drawable.ic_queue_person);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(20), dp(24));
                if (i > 0) lp.setMarginStart(-dp(4)); // 살짝 겹쳐서 "줄"처럼
                people.addView(p, lp);
            }

            // 투표: 노선 위 정류장 3개(여유 / 보통 / 혼잡) 중 하나를 누르면 지도 핀이 꽂힘
            LinearLayout optionRow = root.findViewById(R.id.queueOptions);
            selector = new QueueStopSelector(QueueVoteActivity.this);
            optionRow.addView(selector, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
            selector.setOnLevelPickListener(this::vote);
            render(new QueueRepository.Summary());
        }

        /** 노선 위 핀 위치를 내 선택에 맞추기 */
        private void paintOptions() {
            selector.setSelectedLevel(myLevel);
        }

        void render(QueueRepository.Summary s) {
            if (!sending) myLevel = s.myLevel;
            total.setText("최근 10분 · " + s.total + "명");

            // 결과 + 줄 아이콘
            int filled;
            int onColor, offColor;
            if (s.level != null) {
                int lv = s.level;
                result.setText(QueueRepository.label(lv) + " · " + QueueRepository.description(lv));
                result.setTextColor(QueueRepository.textColor(lv));
                hint.setText(QueueRepository.hint(lv));
                double avg = (double) (s.counts[1] + 2 * s.counts[2]) / s.total;
                filled = 1 + (int) Math.round(avg * 2); // 평균 0~2 → 아이콘 1~5개
                onColor = QueueRepository.strongColor(lv);
                offColor = QueueRepository.softColor(lv);
            } else {
                result.setText(s.total == 0 ? "아직 투표가 없어요" : "투표가 적어요");
                result.setTextColor(getColor(R.color.home_title));
                hint.setText(s.total == 0 ? "첫 번째로 줄 상황을 알려 주세요"
                        : QueueRepository.MIN_VOTES + "명 이상 투표하면 결과가 나와요");
                filled = 0;
                onColor = QueueRepository.grayText();
                offColor = Color.parseColor("#DDD8EE");
            }
            for (int i = 0; i < people.getChildCount(); i++) {
                ((ImageView) people.getChildAt(i)).setColorFilter(i < filled ? onColor : offColor);
            }

            // 분포 막대 + 인원
            for (int level = 0; level < 3; level++) {
                counts[level].setText(QueueRepository.label(level) + " " + s.counts[level] + "명");
                LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) bars[level].getLayoutParams();
                if (s.total == 0) {
                    lp.weight = 1;
                    bars[level].setVisibility(View.VISIBLE);
                    bars[level].setBackgroundTintList(ColorStateList.valueOf(Color.parseColor("#EEEAFB")));
                } else {
                    lp.weight = s.counts[level];
                    bars[level].setVisibility(s.counts[level] > 0 ? View.VISIBLE : View.GONE);
                    bars[level].setBackgroundTintList(ColorStateList.valueOf(QueueRepository.strongColor(level)));
                }
                // 맨 앞에 보이는 칸은 왼쪽 여백 없이
                lp.setMarginStart(0);
                bars[level].setLayoutParams(lp);
            }
            boolean first = true;
            for (View bar : bars) {
                if (bar.getVisibility() != View.VISIBLE) continue;
                LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) bar.getLayoutParams();
                lp.setMarginStart(first ? 0 : dp(3));
                bar.setLayoutParams(lp);
                first = false;
            }

            myVote.setText(myLevel == null ? "정류장에서 본 줄 상황을 골라 주세요"
                    : "내 선택: " + QueueRepository.label(myLevel) + " · 10분 안에는 다시 바꿀 수 있어요");
            paintOptions();
        }

        private void vote(int level) {
            if (sending) return;
            Integer before = myLevel;
            myLevel = level;   // 바로 색이 바뀌도록 먼저 표시
            sending = true;
            paintOptions();
            QueueRepository.vote(stopId, level, success -> {
                sending = false;
                if (success) {
                    Toast.makeText(QueueVoteActivity.this, "알려줘서 고마워요!", Toast.LENGTH_SHORT).show();
                } else {
                    myLevel = before;
                    paintOptions();
                    Toast.makeText(QueueVoteActivity.this, "투표를 저장하지 못했어요. 인터넷 연결을 확인해 주세요", Toast.LENGTH_SHORT).show();
                }
            });
        }

        void start() {
            handle = QueueRepository.listen(stopId, this::render);
        }

        void stop() {
            if (handle != null) handle.stop();
            handle = null;
        }
    }

    private StopCard stationCard, schoolCard;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_queue_vote);
        getWindow().setStatusBarColor(Color.WHITE);

        findViewById(R.id.btnQueueBack).setOnClickListener(v -> finish());

        stationCard = new StopCard(findViewById(R.id.queueCardStation), QueueRepository.STATION,
                "왕십리역 정류장 줄", Color.parseColor("#7D4FE3"));
        schoolCard = new StopCard(findViewById(R.id.queueCardSchool), QueueRepository.SCHOOL,
                "한양여대 정문 정류장 줄", Color.parseColor("#1D9E75"));
    }

    @Override
    protected void onStart() {
        super.onStart();
        stationCard.start();
        schoolCard.start();
    }

    @Override
    protected void onStop() {
        super.onStop();
        stationCard.stop();
        schoolCard.stop();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
