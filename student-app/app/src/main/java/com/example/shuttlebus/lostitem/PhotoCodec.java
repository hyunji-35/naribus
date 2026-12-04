package com.example.shuttlebus.lostitem;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.util.Base64;
import android.util.LruCache;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;

/**
 * ▶ 분실물 사진 ↔ 글자(base64) 변환.
 *   Firestore 문서 하나는 1MB까지 저장할 수 있어서, 사진을 긴 변 800px · JPEG 품질 70 정도로 줄여
 *   보통 100KB 안팎의 글자로 바꿔 저장한다. 화면에 그릴 때는 다시 그림으로 바꾸고, 같은 사진은 캐시에 둔다.
 */
public final class PhotoCodec {

    private static final int MAX_SIDE = 800;
    private static final int MAX_BYTES = 700 * 1024; // 문서 크기 여유를 두고 700KB 이하로
    private static final LruCache<String, Bitmap> cache = new LruCache<>(30);

    private PhotoCodec() {}

    /** 사진 파일(Uri) → 줄인 JPEG → base64 문자열 (실패하면 null) */
    public static String encode(Context context, Uri uri) {
        try {
            // 1) 크기만 먼저 읽어서 대략 줄일 비율 계산 (메모리 절약)
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream in = context.getContentResolver().openInputStream(uri)) {
                BitmapFactory.decodeStream(in, null, bounds);
            }
            int sample = 1;
            while (bounds.outWidth / (sample * 2) >= MAX_SIDE && bounds.outHeight / (sample * 2) >= MAX_SIDE) {
                sample *= 2;
            }
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            Bitmap decoded;
            try (InputStream in = context.getContentResolver().openInputStream(uri)) {
                decoded = BitmapFactory.decodeStream(in, null, opts);
            }
            if (decoded == null) return null;

            // 2) 긴 변을 MAX_SIDE 로 맞추기
            float scale = Math.min(1f, MAX_SIDE / (float) Math.max(decoded.getWidth(), decoded.getHeight()));
            Bitmap scaled = scale < 1f
                    ? Bitmap.createScaledBitmap(decoded, Math.round(decoded.getWidth() * scale),
                    Math.round(decoded.getHeight() * scale), true)
                    : decoded;

            // 3) JPEG 압축 (너무 크면 품질을 낮춰 다시)
            int quality = 70;
            byte[] bytes;
            do {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                scaled.compress(Bitmap.CompressFormat.JPEG, quality, out);
                bytes = out.toByteArray();
                quality -= 15;
            } while (bytes.length > MAX_BYTES && quality > 20);

            return Base64.encodeToString(bytes, Base64.NO_WRAP);
        } catch (Exception e) {
            return null;
        }
    }

    /** base64 문자열 → 그림 (없거나 깨졌으면 null) */
    public static Bitmap decode(String cacheKey, String base64) {
        if (base64 == null || base64.isEmpty()) return null;
        Bitmap cached = cache.get(cacheKey);
        if (cached != null) return cached;
        try {
            byte[] bytes = Base64.decode(base64, Base64.DEFAULT);
            Bitmap bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
            if (bmp != null) cache.put(cacheKey, bmp);
            return bmp;
        } catch (Exception e) {
            return null;
        }
    }
}
