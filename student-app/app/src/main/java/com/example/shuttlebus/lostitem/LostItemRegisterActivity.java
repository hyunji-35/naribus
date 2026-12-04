package com.example.shuttlebus.lostitem;

import com.example.shuttlebus.PhoneSizedActivity;

import android.net.Uri;
import android.graphics.Color;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Log;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;

import com.example.shuttlebus.R;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

public class LostItemRegisterActivity extends PhoneSizedActivity {

    public static final String EXTRA_LOST_ITEM = "extra_lost_item";

    private EditText registerTitle, registerBus, registerDate, registerLocation, registerDescription;
    private TextView registerComplete, registerPhotoText;
    private Uri attachedPhotoUri = null;
    private ActivityResultLauncher<String> pickImageLauncher;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.lost_item_register);

        registerTitle = findViewById(R.id.registerTitle);
        registerBus = findViewById(R.id.registerBus);
        registerDate = findViewById(R.id.registerDate);
        registerLocation = findViewById(R.id.registerLocation);
        registerDescription = findViewById(R.id.registerDescription);
        registerComplete = findViewById(R.id.registerComplete);
        registerPhotoText = findViewById(R.id.registerPhotoText);

        ImageButton registerBack = findViewById(R.id.register_back);
        registerBack.setOnClickListener(v -> finish());

        setupPhotoPicker();
        setupValidationWatchers();

        findViewById(R.id.registerPhoto).setOnClickListener(v -> pickImageLauncher.launch("image/*"));

        registerComplete.setOnClickListener(v -> {
            if (!registerComplete.isEnabled()) return;
            completePost();
        });
    }

    private void setupPhotoPicker() {
        pickImageLauncher = registerForActivityResult(
                new ActivityResultContracts.GetContent(),
                uri -> {
                    if (uri != null){
                        Uri savedUri = copyPhotoToInternalStorage(uri);
                        if (savedUri != null) {
                            attachedPhotoUri = savedUri;
                            registerPhotoText.setText("사진 첨부 완료");
                            registerPhotoText.setTextColor(Color.parseColor("#1B5CFF"));
                            validateForm();
                        } else {
                            Log.e("LostItemRegister", "사진 복사 실패");
                        }
                    }
                }
        );
    }

    private Uri copyPhotoToInternalStorage(Uri sourceUri) {
        try (InputStream in = getContentResolver().openInputStream(sourceUri)) {
            if (in == null) return null;
            File file = new File(getFilesDir(), "lost_item_" + System.currentTimeMillis() + ".jpg");
            try (OutputStream out = new FileOutputStream(file)) {
                byte[] buffer = new byte[4096];
                int len;
                while ((len = in.read(buffer)) != -1) {
                    out.write(buffer, 0, len);
                }
            }
            return Uri.fromFile(file);
        } catch (IOException e) {
            Log.e("LostItemRegister", "사진 복사 실패", e);
            return null;
        }
    }

    private void setupValidationWatchers() {
        TextWatcher watcher = new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                validateForm();
            }

            @Override
            public void afterTextChanged(Editable s) {}
        };
        registerTitle.addTextChangedListener(watcher);
        registerBus.addTextChangedListener(watcher);
        registerDate.addTextChangedListener(watcher);
        registerLocation.addTextChangedListener(watcher);
        registerDescription.addTextChangedListener(watcher);
    }

    private void validateForm() {
        boolean allFilled =
                !registerTitle.getText().toString().trim().isEmpty()
                        && !registerBus.getText().toString().trim().isEmpty()
                        && !registerDate.getText().toString().trim().isEmpty()
                        &&!registerLocation.getText().toString().trim().isEmpty()
                        &&!registerDescription.getText().toString().trim().isEmpty()
                        && attachedPhotoUri != null;

        registerComplete.setEnabled(allFilled);
        registerComplete.setClickable(allFilled);
        registerComplete.setTextColor(allFilled
                ? Color.parseColor("#1B5CFF")
                : Color.parseColor("#B0B6C1"));
    }

    // (변경) 사진을 줄여서 글자(base64)로 바꾼 뒤 Firestore에 바로 저장
    private boolean saving = false;

    private void completePost() {
        if (saving) return;
        saving = true;
        registerComplete.setEnabled(false);
        registerComplete.setText("등록 중…");

        String photo = attachedPhotoUri != null ? PhotoCodec.encode(this, attachedPhotoUri) : null;
        if (attachedPhotoUri != null && photo == null) {
            Toast.makeText(this, "사진을 처리하지 못했어요. 다른 사진을 골라 주세요", Toast.LENGTH_SHORT).show();
            resetSaving();
            return;
        }

        LostItemRepository.add(
                registerTitle.getText().toString().trim(),
                registerBus.getText().toString().trim(),
                registerDate.getText().toString().trim(),
                registerLocation.getText().toString().trim(),
                registerDescription.getText().toString().trim(),
                photo
        ).addOnSuccessListener(ref -> {
            setResult(RESULT_OK);
            finish();
        }).addOnFailureListener(e -> {
            Toast.makeText(this, "등록하지 못했어요. 잠시 후 다시 시도해 주세요", Toast.LENGTH_SHORT).show();
            resetSaving();
        });
    }

    private void resetSaving() {
        saving = false;
        registerComplete.setText("완료");
        validateForm();
    }
}
