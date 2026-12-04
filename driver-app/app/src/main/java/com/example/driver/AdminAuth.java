package com.example.driver;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.text.InputType;
import android.widget.EditText;
import android.widget.Toast;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/*
 * 관리자 모드 비밀번호 확인 담당.
 *
 * - 비밀번호 원문은 코드에 없고, "솔트 + 반복 SHA-256 해시"로만 비교한다.
 *   (APK를 풀어봐도 비밀번호를 바로 알 수 없게 하기 위함)
 * - 솔트와 해시는 소스에 두지 않고, 빌드할 때 local.properties(ADMIN_SALT, ADMIN_HASH)에서
 *   BuildConfig로 넣는다. 값이 비어 있으면 어떤 비밀번호도 통과하지 못한다.
 * - 비밀번호를 5번 틀리면 60초 동안 입력을 막는다.
 * - 비밀번호를 바꾸고 싶으면 tools/make_admin_hash.py로 새 값을 만들어 local.properties에 넣는다.
 *   해시 방식: h = SHA256(salt + pw), 그 뒤 20000번 반복해서 h = SHA256(h + pw)
 */
public final class AdminAuth {

    private static final String SALT = BuildConfig.ADMIN_SALT;
    private static final String HASH = BuildConfig.ADMIN_HASH;
    private static final int ROUNDS = 20000;

    private static final int MAX_FAILS = 5;
    private static final long LOCK_MILLIS = 60_000L;

    private static final String PREFS = "admin_prefs";
    private static final String KEY_FAILS = "fails";
    private static final String KEY_LOCK_UNTIL = "lockUntil";

    private AdminAuth() {}

    // 비밀번호 입력창을 띄우고, 맞으면 AdminActivity로 이동
    public static void promptLogin(final Activity activity) {
        promptPassword(activity, "관리자 모드", () -> {
            Intent adminIntent = new Intent(activity, AdminActivity.class);
            // 관리자 화면이 이미 뒤에 열려 있으면 새로 쌓지 않고 그 화면을 앞으로 가져온다
            adminIntent.addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
            activity.startActivity(adminIntent);
        });
    }

    // 비밀번호 입력창을 띄우고, 맞으면 onSuccess를 실행 (폰 등록 같은 관리자 전용 동작에 쓴다)
    public static void promptPassword(final Activity activity, String title, final Runnable onSuccess) {
        final SharedPreferences prefs = activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE);

        long remain = prefs.getLong(KEY_LOCK_UNTIL, 0) - System.currentTimeMillis();
        if (remain > 0) {
            Toast.makeText(activity, "잠시 후 다시 시도해주세요. (" + (remain / 1000 + 1) + "초)",
                    Toast.LENGTH_SHORT).show();
            return;
        }

        final EditText input = new EditText(activity);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        input.setHint("관리자 비밀번호");

        new AlertDialog.Builder(activity)
                .setTitle(title)
                .setView(input)
                .setPositiveButton("확인", (d, w) -> {
                    String pw = input.getText().toString();
                    if (verify(pw)) {
                        prefs.edit().putInt(KEY_FAILS, 0).apply();
                        onSuccess.run();
                    } else {
                        int fails = prefs.getInt(KEY_FAILS, 0) + 1;
                        SharedPreferences.Editor e = prefs.edit();
                        if (fails >= MAX_FAILS) {
                            e.putInt(KEY_FAILS, 0);
                            e.putLong(KEY_LOCK_UNTIL, System.currentTimeMillis() + LOCK_MILLIS);
                            Toast.makeText(activity, "5번 틀려서 60초간 잠겼습니다.", Toast.LENGTH_SHORT).show();
                        } else {
                            e.putInt(KEY_FAILS, fails);
                            Toast.makeText(activity, "비밀번호가 올바르지 않습니다.", Toast.LENGTH_SHORT).show();
                        }
                        e.apply();
                    }
                })
                .setNegativeButton("취소", null)
                .show();
    }

    private static boolean verify(String pw) {
        if (HASH.isEmpty()) return false; // local.properties에 값이 없으면 막는다
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] pwBytes = pw.getBytes(StandardCharsets.UTF_8);

            md.update(SALT.getBytes(StandardCharsets.UTF_8));
            md.update(pwBytes);
            byte[] h = md.digest();
            for (int i = 0; i < ROUNDS; i++) {
                md.update(h);
                md.update(pwBytes);
                h = md.digest();
            }
            return MessageDigest.isEqual(toHex(h).getBytes(StandardCharsets.UTF_8),
                    HASH.getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            return false;
        }
    }

    private static String toHex(byte[] b) {
        StringBuilder sb = new StringBuilder();
        for (byte x : b) sb.append(String.format("%02x", x));
        return sb.toString();
    }
}
