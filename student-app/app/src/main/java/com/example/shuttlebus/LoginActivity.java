package com.example.shuttlebus;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.Toast;


import com.google.android.material.button.MaterialButton;
import com.google.firebase.auth.FirebaseAuth;

public class LoginActivity extends PhoneSizedActivity {

    private static final String PREFS = "login_prefs";
    private static final String EMAIL_DOMAIN = "@shuttlebus.app"; // 학번 → 가짜 이메일로 변환용

    private EditText etStudentId, etPassword;
    private CheckBox cbSaveId, cbSavePwd;
    private MaterialButton btnLogin;
    private SharedPreferences prefs;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_login);

        etStudentId = findViewById(R.id.etStudentId);
        etPassword = findViewById(R.id.etPassword);
        cbSaveId = findViewById(R.id.cbSaveId);
        cbSavePwd = findViewById(R.id.cbSavePwd);
        btnLogin = findViewById(R.id.btnLogin);
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);

        // 저장해둔 값 복원
        cbSaveId.setChecked(prefs.getBoolean("saveId", false));
        cbSavePwd.setChecked(prefs.getBoolean("savePwd", false));
        if (cbSaveId.isChecked()) etStudentId.setText(prefs.getString("id", ""));
        if (cbSavePwd.isChecked()) etPassword.setText(prefs.getString("pwd", ""));

        btnLogin.setOnClickListener(v -> attemptLogin());
    }

    private void attemptLogin() {
        String id = etStudentId.getText().toString().trim();
        String pwd = etPassword.getText().toString();
        if (id.isEmpty() || pwd.isEmpty()) {
            Toast.makeText(this, "학번과 비밀번호를 입력해줘", Toast.LENGTH_SHORT).show();
            return;
        }

        btnLogin.setEnabled(false); // 연타 방지
        FirebaseAuth.getInstance()
                .signInWithEmailAndPassword(id + EMAIL_DOMAIN, pwd)
                .addOnSuccessListener(result -> {
                    saveCredentials(id, pwd);
                    startActivity(new Intent(this, MainActivity.class));
                    finish();
                })
                .addOnFailureListener(e -> {
                    btnLogin.setEnabled(true);
                    Toast.makeText(this, "학번 또는 비밀번호를 확인해줘", Toast.LENGTH_SHORT).show();
                });
    }

    private void saveCredentials(String id, String pwd) {
        SharedPreferences.Editor ed = prefs.edit();
        ed.putBoolean("saveId", cbSaveId.isChecked());
        ed.putBoolean("savePwd", cbSavePwd.isChecked());
        if (cbSaveId.isChecked()) ed.putString("id", id); else ed.remove("id");
        if (cbSavePwd.isChecked()) ed.putString("pwd", pwd); else ed.remove("pwd");
        ed.apply();
    }
}