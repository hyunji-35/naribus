package com.example.shuttlebus;

import android.content.Context;

import androidx.appcompat.app.AppCompatActivity;

/**
 * ▶ 모든 화면의 공통 부모. 태블릿에서도 휴대폰과 같은 비율로 보이게 한다.
 *
 *   화면이 만들어지기 전(attachBaseContext)에 이 화면의 "화면 밀도(dpi)"를 바꿔서,
 *   태블릿의 짧은 쪽 너비가 휴대폰 너비(411dp)처럼 계산되게 한다.
 *   → 글자·버튼·카드·이미지가 모두 같은 비율로 커져서 휴대폰과 같은 배치가 된다.
 *   휴대폰에서는 아무것도 바꾸지 않는다. (계산은 PhoneScale.wrap)
 */
public abstract class PhoneSizedActivity extends AppCompatActivity {

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(PhoneScale.wrap(newBase));
    }
}
