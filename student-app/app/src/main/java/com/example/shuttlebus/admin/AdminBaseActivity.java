package com.example.shuttlebus.admin;

import com.example.shuttlebus.PhoneSizedActivity;

import android.graphics.Color;
import android.os.Bundle;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

import com.example.shuttlebus.R;
import com.example.shuttlebus.data.UserAccess;

/**
 * ▶ 관리자 화면들의 공통 부모.
 *   - 화면을 열 때마다 진짜 관리자인지 다시 확인하고, 아니면 바로 닫는다
 *     (마이페이지에서 버튼을 숨기는 것과 별개로 한 번 더 막기 / 서버 보안 규칙이 최종 방어)
 *   - 상단바, 확인 팝업, 선택 팝업, 글자 입력 팝업 같은 반복되는 기능을 모아 둔다
 */
public abstract class AdminBaseActivity extends PhoneSizedActivity {

    public interface Choice {
        void onChoose(int which);
    }

    public interface TextInput {
        void onText(String text);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(Color.parseColor("#F8F7FD"));
        UserAccess.isAdmin(isAdmin -> {
            if (!isAdmin) {
                Toast.makeText(this, "관리자만 들어갈 수 있어요", Toast.LENGTH_SHORT).show();
                finish();
            }
        });
    }

    /** 공통 상단바(top_bar.xml) 제목 + 뒤로가기 */
    protected void setupTopBar(String title) {
        TextView tvTitle = findViewById(R.id.tvTopBarTitle);
        if (tvTitle != null) tvTitle.setText(title);
        View back = findViewById(R.id.btnBack);
        if (back != null) back.setOnClickListener(v -> finish());
    }

    protected void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    /** 되돌릴 수 없는 작업 전에 한 번 더 묻기 */
    protected void confirm(String title, String message, String positive, Runnable onYes) {
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(message)
                .setNegativeButton("취소", null)
                .setPositiveButton(positive, (d, w) -> onYes.run())
                .show();
    }

    /** 여러 항목 중 하나 고르기 */
    protected void choose(String title, String[] items, Choice choice) {
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setItems(items, (d, which) -> choice.onChoose(which))
                .setNegativeButton("닫기", null)
                .show();
    }

    /** 한 줄 글자 입력받기 */
    protected void askText(String title, String initial, String hint, TextInput input) {
        EditText et = new EditText(this);
        et.setText(initial);
        et.setHint(hint);
        et.setSelection(et.getText().length());
        FrameLayout box = new FrameLayout(this);
        int pad = Math.round(20 * getResources().getDisplayMetrics().density);
        box.setPadding(pad, pad / 2, pad, 0);
        box.addView(et);
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setView(box)
                .setNegativeButton("취소", null)
                .setPositiveButton("저장", (d, w) -> {
                    String text = et.getText().toString().trim();
                    if (!text.isEmpty()) input.onText(text);
                })
                .show();
    }
}
