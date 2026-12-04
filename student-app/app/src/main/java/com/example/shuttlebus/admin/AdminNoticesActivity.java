package com.example.shuttlebus.admin;

import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.os.Bundle;
import android.view.View;
import android.widget.EditText;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import com.example.shuttlebus.R;
import com.example.shuttlebus.data.AdminLog;
import com.example.shuttlebus.data.Notice;
import com.example.shuttlebus.data.NoticeRepository;
import com.example.shuttlebus.data.Session;
import com.google.firebase.Timestamp;
import com.google.firebase.firestore.FieldValue;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * ▶ 관리자 모드 > 운행 공지 관리.
 *   - 새 공지 작성: 종류(운행 중단/지연/시간 변경/안내) + 제목 + 내용 + 언제까지 보여줄지
 *   - 공지를 누르면: 공지 내리기 / 종료 시각 바꾸기 / 다시 올리기 / 삭제
 *   작성한 공지는 학생 앱의 홈 · 지도 화면 위쪽 배너와 커뮤니티 공지사항 줄에 바로 보인다.
 */
public class AdminNoticesActivity extends AdminListActivity {

    public interface DateTimeCallback {
        void onPicked(Date date);
    }

    private final NoticeRepository.Listener listener = this::render;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setupTopBar("운행 공지 관리");
        setupAction("＋ 새 공지 작성", this::openEditor);
        NoticeRepository.start();
        NoticeRepository.addListener(listener);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        NoticeRepository.removeListener(listener);
    }

    private void render(List<Notice> all) {
        List<AdminRow> rows = new ArrayList<>();
        for (Notice n : all) {
            String badge;
            int style;
            if (n.isShowingNow()) {
                badge = "표시 중";
                style = AdminRow.BADGE_ACCENT;
            } else if (n.active) {
                badge = "기간 종료";
                style = AdminRow.BADGE_NEUTRAL;
            } else {
                badge = "내림";
                style = AdminRow.BADGE_NEUTRAL;
            }
            rows.add(new AdminRow(
                    "[" + n.type + "] " + n.title,
                    n.body,
                    "게시 " + Session.dateTime(n.createdAt) + "  ·  종료 " + Session.dateTime(n.endAt),
                    badge, style,
                    () -> showActions(n)));
        }
        showRows(rows, "아직 올린 공지가 없어요");
    }

    private void showActions(Notice n) {
        if (n.isShowingNow()) {
            choose(n.title, new String[]{"공지 내리기", "종료 시각 바꾸기", "삭제"}, which -> {
                if (which == 0) {
                    confirm("공지 내리기", "학생 화면에서 이 공지를 바로 내릴까요?", "내리기",
                            () -> update(n, "공지 내림", map("active", false)));
                } else if (which == 1) {
                    pickDateTime(n.endAt, date -> update(n, "공지 종료 시각 변경", map("endAt", new Timestamp(date))));
                } else {
                    confirmDelete(n);
                }
            });
        } else {
            choose(n.title, new String[]{"다시 올리기", "삭제"}, which -> {
                if (which == 0) {
                    pickDateTime(endOfToday(), date -> {
                        Map<String, Object> m = map("active", true);
                        m.put("endAt", new Timestamp(date));
                        update(n, "공지 다시 올림", m);
                    });
                } else {
                    confirmDelete(n);
                }
            });
        }
    }

    private void confirmDelete(Notice n) {
        confirm("공지 삭제", "이 공지를 완전히 삭제할까요? 되돌릴 수 없어요.", "삭제", () ->
                Session.db().collection("notices").document(n.id).delete()
                        .addOnSuccessListener(x -> {
                            AdminLog.write("공지 삭제", n.title);
                            toast("삭제했어요");
                        }));
    }

    private void update(Notice n, String logAction, Map<String, Object> changes) {
        Session.db().collection("notices").document(n.id).update(changes)
                .addOnSuccessListener(x -> {
                    AdminLog.write(logAction, n.title);
                    toast("반영했어요");
                })
                .addOnFailureListener(e -> toast("저장하지 못했어요"));
    }

    private static Map<String, Object> map(String key, Object value) {
        Map<String, Object> m = new HashMap<>();
        m.put(key, value);
        return m;
    }

    // ───────────────────────── 새 공지 작성 ─────────────────────────

    private void openEditor() {
        View view = getLayoutInflater().inflate(R.layout.dialog_admin_notice, null);
        RadioGroup typeGroup = view.findViewById(R.id.noticeTypeGroup);
        EditText etTitle = view.findViewById(R.id.noticeTitle);
        EditText etBody = view.findViewById(R.id.noticeBody);
        TextView tvEnd = view.findViewById(R.id.noticeEnd);

        for (int i = 0; i < Notice.TYPES.length; i++) {
            RadioButton rb = new RadioButton(this);
            rb.setId(View.generateViewId());
            rb.setText(Notice.TYPES[i]);
            typeGroup.addView(rb);
            if (i == 0) rb.setChecked(true);
        }

        final Date[] end = {endOfToday()};
        tvEnd.setText(Session.dateTime(end[0]) + "  (눌러서 바꾸기)");
        tvEnd.setOnClickListener(v -> pickDateTime(end[0], date -> {
            end[0] = date;
            tvEnd.setText(Session.dateTime(date) + "  (눌러서 바꾸기)");
        }));

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("새 운행 공지")
                .setView(view)
                .setNegativeButton("취소", null)
                .setPositiveButton("올리기", null) // 아래에서 직접 처리 (입력 확인 후 닫기)
                .create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String title = etTitle.getText().toString().trim();
            if (title.isEmpty()) {
                etTitle.setError("제목을 입력해 주세요");
                return;
            }
            if (end[0].getTime() <= System.currentTimeMillis()) {
                toast("종료 시각은 지금보다 뒤여야 해요");
                return;
            }
            RadioButton checked = typeGroup.findViewById(typeGroup.getCheckedRadioButtonId());
            String type = checked != null ? checked.getText().toString() : "안내";

            Map<String, Object> data = new HashMap<>();
            data.put("type", type);
            data.put("title", title);
            data.put("body", etBody.getText().toString().trim());
            data.put("active", true);
            data.put("endAt", new Timestamp(end[0]));
            data.put("createdAt", FieldValue.serverTimestamp());
            data.put("createdBy", Session.uid());
            Session.db().collection("notices").add(data)
                    .addOnSuccessListener(ref -> {
                        AdminLog.write("공지 등록", "[" + type + "] " + title);
                        toast("공지를 올렸어요. 학생 화면에 바로 보여요");
                        dialog.dismiss();
                    })
                    .addOnFailureListener(e -> toast("공지를 올리지 못했어요"));
        }));
        dialog.show();
    }

    // ───────────────────────── 날짜 + 시각 고르기 ─────────────────────────

    private static Date endOfToday() {
        Calendar c = Calendar.getInstance();
        c.set(Calendar.HOUR_OF_DAY, 23);
        c.set(Calendar.MINUTE, 59);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTime();
    }

    private void pickDateTime(Date initial, DateTimeCallback callback) {
        Calendar c = Calendar.getInstance();
        c.setTime(initial);
        new DatePickerDialog(this, (dp, y, m, d) -> {
            c.set(y, m, d);
            new TimePickerDialog(this, (tp, h, min) -> {
                c.set(Calendar.HOUR_OF_DAY, h);
                c.set(Calendar.MINUTE, min);
                c.set(Calendar.SECOND, 0);
                callback.onPicked(c.getTime());
            }, c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), true).show();
        }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show();
    }
}
