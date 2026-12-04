package com.example.shuttlebus;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;

import androidx.core.content.ContextCompat;

/*
 * 벡터 드로어블(XML)을 지도 마커(Label) 아이콘으로 쓰기 위한 변환 유틸.
 * 카카오맵 LabelStyle은 drawable 리소스 id를 직접 받을 수도 있지만,
 * 벡터 드로어블(vector)을 제대로 못 그리는 경우가 있어서
 * 항상 Bitmap으로 직접 그려서 변환한다. (기존 Google Maps 버전과 동일한 방식)
 */
public class MapIconUtils {

    // PNG 같은 일반 이미지(예: 3D 셔틀 일러스트)를 지도 마커용 비트맵으로 변환.
    // widthDp 기준으로 가로 크기를 맞추고 세로는 원본 비율을 유지한다. (실패하면 null)
    public static Bitmap bitmapFromImage(Context context, int imageResId, int widthDp) {
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inScaled = false; // drawable-nodpi 원본 그대로 읽기
        Bitmap src = BitmapFactory.decodeResource(context.getResources(), imageResId, opts);
        if (src == null) return null;

        int targetW = Math.round(widthDp * context.getResources().getDisplayMetrics().density);
        int targetH = Math.round(targetW * (src.getHeight() / (float) src.getWidth()));
        return Bitmap.createScaledBitmap(src, targetW, targetH, true);
    }

    public static Bitmap bitmapFromVector(Context context, int vectorResId) {
        Drawable vectorDrawable = ContextCompat.getDrawable(context, vectorResId);
        if (vectorDrawable == null) {
            return null; // 아이콘을 못 찾으면 null 반환 (호출부에서 기본 스타일로 대체)
        }

        vectorDrawable.setBounds(0, 0,
                vectorDrawable.getIntrinsicWidth(), vectorDrawable.getIntrinsicHeight());

        Bitmap bitmap = Bitmap.createBitmap(
                vectorDrawable.getIntrinsicWidth(),
                vectorDrawable.getIntrinsicHeight(),
                Bitmap.Config.ARGB_8888);

        Canvas canvas = new Canvas(bitmap);
        vectorDrawable.draw(canvas);

        return bitmap;
    }
}
