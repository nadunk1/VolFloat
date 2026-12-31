package com.example.volfloat;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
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
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

public class VolumeOverlayService extends Service {
    private WindowManager wm;
    private View overlayView;
    private final Handler hideHandler = new Handler(Looper.getMainLooper());
    private static final long AUTO_HIDE_MS = 3000L;
    private boolean buttonsHidden = false;
    private final Runnable autoHideRunnable = () -> setButtonsVisible(false);
    private AudioManager audio;

    @Override
    public void onCreate() {
        super.onCreate();
        audio = (AudioManager) getSystemService(AUDIO_SERVICE);
        startAsForeground();
        showOverlay();
    }

    private void startAsForeground() {
        String chId = "volfloat_ch";
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel ch = new NotificationChannel(
                    chId, "VolFloat", NotificationManager.IMPORTANCE_LOW);
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null) nm.createNotificationChannel(ch);
            Notification n = new Notification.Builder(this, chId)
                    .setContentTitle("VolFloat active")
                    .setSmallIcon(android.R.drawable.ic_lock_silent_mode_off)
                    .build();
            startForeground(1, n);
        }
    }

    private void showOverlay() {
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(16, 16, 16, 16);

        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#CC141622"));
        bg.setCornerRadius(40f);
        box.setBackground(bg);

        TextView up = makeBtn("+", () -> audio.adjustStreamVolume(
                AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI));
        TextView down = makeBtn("-", () -> audio.adjustStreamVolume(
                AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI));

        box.addView(up);
        box.addView(down);

        int type = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;

        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT
        );
        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        params.gravity = Gravity.TOP | Gravity.START;
        params.x = Math.max(0, dm.widthPixels - 220);
        params.y = 400;

        box.setOnTouchListener(new View.OnTouchListener() {
        int startX, startY;
        float touchX, touchY;
        boolean dragging;

        @Override
        public boolean onTouch(View v, MotionEvent e) {
            android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
            int maxX = Math.max(0, dm.widthPixels - v.getWidth());
            int maxY = Math.max(0, dm.heightPixels - v.getHeight());

            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                        resetAutoHide();
                    startX = params.x;
                    startY = params.y;
                    touchX = e.getRawX();
                    touchY = e.getRawY();
                    dragging = false;
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    int dx = (int) (e.getRawX() - touchX);
                    int dy = (int) (e.getRawY() - touchY);
                    if (!dragging && (Math.hypot(dx, dy) > 14)) {
                        dragging = true;
                    }
                    if (dragging) {
                        params.x = Math.min(maxX, Math.max(0, startX + dx));
                        params.y = Math.min(maxY, Math.max(0, startY + dy));
                        if (overlayView != null) {
                            wm.updateViewLayout(overlayView, params);
                        }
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
    });

        overlayView = box;
        wm.addView(overlayView, params);
        resetAutoHide();
    }

    private TextView makeBtn(String label, Runnable action) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(22f);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(28, 12, 28, 12);
        tv.setOnClickListener(v -> { resetAutoHide(); action.run(); });
        return tv;
    }


    private void setButtonsVisible(boolean visible) {
        buttonsHidden = !visible;
        if (!(overlayView instanceof android.view.ViewGroup)) return;
        android.view.ViewGroup vg = (android.view.ViewGroup) overlayView;
        for (int i = 0; i < vg.getChildCount(); i++) {
            View child = vg.getChildAt(i);
            // Keep first child as compact handle when hidden, hide +/- buttons
            if (vg.getChildCount() > 1 && i > 0) {
                child.setVisibility(visible ? View.VISIBLE : View.GONE);
            }
        }
        overlayView.setAlpha(visible ? 1.0f : 0.45f);
        if (wm != null && overlayView != null) {
            try { wm.updateViewLayout(overlayView, params); } catch (Exception ignored) {}
        }
    }

    private void resetAutoHide() {
        setButtonsVisible(true);
        hideHandler.removeCallbacks(autoHideRunnable);
        hideHandler.postDelayed(autoHideRunnable, AUTO_HIDE_MS);
    }

    @Override
    public void onDestroy() {
        if (wm != null && overlayView != null) {
            wm.removeView(overlayView);
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
