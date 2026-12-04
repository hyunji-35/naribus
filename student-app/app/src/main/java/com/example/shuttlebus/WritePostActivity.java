package com.example.shuttlebus;

import android.os.Bundle;
import android.widget.EditText;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;


import com.example.shuttlebus.community.PostRepository;

public class WritePostActivity extends PhoneSizedActivity {

    private RadioGroup rgCategory;
    private EditText etTitle, etContent;
    private boolean saving = false; // 연타로 같은 글이 두 번 올라가지 않게

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_write_post);

        rgCategory = findViewById(R.id.rgCategory);
        etTitle = findViewById(R.id.etTitle);
        etContent = findViewById(R.id.etContent);

        // 상단 뒤로가기 버튼(〈) 클릭 시 화면 닫기
        TextView btnBack = findViewById(R.id.btnBack);
        if (btnBack != null) {
            btnBack.setOnClickListener(v -> finish());
        }

        // 1. 하단 큰 버튼(btnSubmit)이 있을 경우 클릭 이벤트 연결
        if (findViewById(R.id.btnSubmit) != null) {
            findViewById(R.id.btnSubmit).setOnClickListener(v -> submitPost());
        }

        // 2. 상단 오른쪽 "완료" 텍스트(btnSubmitTop)가 있을 경우 클릭 이벤트 연결
        TextView btnSubmitTop = findViewById(R.id.btnSubmit);
        if (btnSubmitTop != null) {
            btnSubmitTop.setOnClickListener(v -> submitPost());
        }
    }

    private void submitPost() {
        String title = etTitle.getText().toString().trim();
        String content = etContent.getText().toString().trim();

        // 1. 제목이 비어있으면 등록 막기
        if (title.isEmpty()) {
            Toast.makeText(this, "제목을 입력해주세요", Toast.LENGTH_SHORT).show();
            return;
        }

        // 2. 선택된 카테고리 라디오버튼 찾기
        int selectedId = rgCategory.getCheckedRadioButtonId();
        RadioButton selectedRadio = findViewById(selectedId);
        String category = selectedRadio != null ? selectedRadio.getText().toString() : "자유";

        // 3. (변경) Firestore에 바로 저장 → 커뮤니티 목록은 실시간으로 자동 갱신
        if (saving) return;
        saving = true;
        PostRepository.addPost(category, title, content)
                .addOnSuccessListener(ref -> {
                    setResult(RESULT_OK);
                    finish(); // 글쓰기 화면 닫기
                })
                .addOnFailureListener(e -> {
                    saving = false;
                    Toast.makeText(this, "글을 등록하지 못했어요. 잠시 후 다시 시도해 주세요", Toast.LENGTH_SHORT).show();
                });
    }
}