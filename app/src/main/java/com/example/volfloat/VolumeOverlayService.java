package com.example.volfloat;

import android.app.Service;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

public class VolumeOverlayService extends Service {
    private WindowManager wm;
    private WindowManager.LayoutParams overlayParams;
    private View overlayView;
    private AudioManager audioManager;

    private final Handler hideHandler = new Handler(Looper.getMainLooper());
    private static final long AUTO_HIDE_MS = 3000L;
    private final Runnable autoHideRunnable = () -> setButtonsVisible(false);

    @Override
    public void onCreate() {
        super.onCreate();
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        audioManager = (AudioManager) getSystemService(AUDIO_SERVICE);
        showOverlay();
    }

    private void showOverlay() {
        if (wm == null || overlayView != null) return;

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(10, 14, 10, 14);

        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xCC121212);
        bg.setCornerRadius(36f);
        bg.setStroke(2, 0x33FFFFFF);
        box.setBackground(bg);

        TextView handle = makeBtn("⋮", () -> resetAutoHide());
        TextView volUp = makeBtn("+", () -> adjustVolume(AudioManager.ADJUST_RAISE));
        TextView volDown = makeBtn("-", () -> adjustVolume(AudioManager.ADJUST_LOWER));

        box.addView(handle);
        box.addView(volUp);
        box.addView(volDown);

        int type = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;

        overlayParams = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT
        );

        DisplayMetrics dm = getResources().getDisplayMetrics();
        overlayParams.gravity = Gravity.TOP | Gravity.START;
        overlayParams.x = Math.max(0, dm.widthPixels - 180);
        overlayParams.y = Math.max(0, dm.heightPixels / 3);

        View.OnTouchListener dragListener = new View.OnTouchListener() {
            int startX, startY;
            float downX, downY;
            boolean dragging;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                DisplayMetrics metrics = getResources().getDisplayMetrics();
                int maxX = Math.max(0, metrics.widthPixels - box.getWidth());
                int maxY = Math.max(0, metrics.heightPixels - box.getHeight());

                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        resetAutoHide();
                        startX = overlayParams.x;
                        startY = overlayParams.y;
                        downX = e.getRawX();
                        downY = e.getRawY();
                        dragging = false;
                        return true;
                    case MotionEvent.ACTION_MOVE: {
                        float dx = e.getRawX() - downX;
                        float dy = e.getRawY() - downY;
                        if (!dragging && Math.hypot(dx, dy) > 14f) {
                            dragging = true;
                        }
                        if (dragging) {
                            overlayParams.x = Math.min(maxX, Math.max(0, startX + Math.round(dx)));
                            overlayParams.y = Math.min(maxY, Math.max(0, startY + Math.round(dy)));
                            wm.updateViewLayout(overlayView, overlayParams);
                        }
                        return true;
                    }
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        if (!dragging) {
                            v.performClick();
                        }
                        dragging = false;
                        return true;
                }
                return false;
            }
        };

        box.setOnTouchListener(dragListener);
        handle.setOnTouchListener(dragListener);

        overlayView = box;
        wm.addView(overlayView, overlayParams);
        resetAutoHide();
    }

    private void adjustVolume(int direction) {
        resetAutoHide();
        if (audioManager != null) {
            audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI);
        }
    }

    private TextView makeBtn(String label, Runnable action) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(22f);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(24, 14, 24, 14);
        tv.setOnClickListener(v -> action.run());
        return tv;
    }

    private void setButtonsVisible(boolean visible) {
        if (!(overlayView instanceof ViewGroup)) return;
        ViewGroup vg = (ViewGroup) overlayView;
        for (int i = 1; i < vg.getChildCount(); i++) {
            vg.getChildAt(i).setVisibility(visible ? View.VISIBLE : View.GONE);
        }
        overlayView.setAlpha(visible ? 1.0f : 0.45f);
        if (wm != null && overlayView != null && overlayParams != null) {
            try {
                wm.updateViewLayout(overlayView, overlayParams);
            } catch (Exception ignored) {
            }
        }
    }

    private void resetAutoHide() {
        setButtonsVisible(true);
        hideHandler.removeCallbacks(autoHideRunnable);
        hideHandler.postDelayed(autoHideRunnable, AUTO_HIDE_MS);
    }

    @Override
    public void onDestroy() {
        hideHandler.removeCallbacks(autoHideRunnable);
        if (wm != null && overlayView != null) {
            try {
                wm.removeView(overlayView);
            } catch (Exception ignored) {
            }
            overlayView = null;
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
