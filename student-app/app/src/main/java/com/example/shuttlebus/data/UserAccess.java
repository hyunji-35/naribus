package com.example.shuttlebus.data;

import android.app.Activity;
import android.widget.Toast;

import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.SetOptions;

import java.util.HashMap;
import java.util.Map;

/**
 * ▶ 사용자 / 관리자 권한 관련 기능.
 *
 *   Firestore 구조
 *   - admins/{uid}  : 이 문서가 있으면 관리자 (Firebase 콘솔에서 첫 관리자를 직접 만들어 줘야 함)
 *   - users/{uid}   : { name, studentId, lastSeen, banned }  (banned = 글쓰기 제한, 관리자만 바꿀 수 있음)
 */
public final class UserAccess {

    public interface Result {
        void onResult(boolean value);
    }

    private UserAccess() {}

    /** 앱을 열 때마다 내 정보(users/{uid})를 최신으로 기록 → 관리자 화면의 사용자 목록에 보임 */
    public static void touchMyProfile() {
        String uid = Session.uid();
        if (uid == null) return;
        Map<String, Object> data = new HashMap<>();
        data.put("name", Session.displayName());
        data.put("studentId", Session.studentId());
        data.put("lastSeen", FieldValue.serverTimestamp());
        Session.db().collection("users").document(uid).set(data, SetOptions.merge());
    }

    /** 내가 관리자인지 확인 (admins/{uid} 문서가 있는지) */
    public static void isAdmin(Result result) {
        String uid = Session.uid();
        if (uid == null) {
            result.onResult(false);
            return;
        }
        Session.db().collection("admins").document(uid).get()
                .addOnSuccessListener(doc -> result.onResult(doc.exists()))
                .addOnFailureListener(e -> result.onResult(false));
    }

    /**
     * 글쓰기 제한(banned)된 사용자인지 확인한 뒤, 괜찮으면 onAllowed 실행.
     * 제한된 사용자면 안내 메시지만 띄운다.
     */
    public static void requireCanWrite(Activity activity, Runnable onAllowed) {
        String uid = Session.uid();
        if (uid == null) {
            Toast.makeText(activity, "로그인이 필요해요", Toast.LENGTH_SHORT).show();
            return;
        }
        Session.db().collection("users").document(uid).get()
                .addOnSuccessListener(doc -> {
                    if (Session.bool(doc, "banned")) {
                        Toast.makeText(activity, "관리자에 의해 글쓰기가 제한된 계정이에요", Toast.LENGTH_LONG).show();
                    } else {
                        onAllowed.run();
                    }
                })
                // 네트워크 문제 등으로 확인 못 하면 일단 허용 (서버 보안 규칙이 한 번 더 막아줌)
                .addOnFailureListener(e -> onAllowed.run());
    }
}
