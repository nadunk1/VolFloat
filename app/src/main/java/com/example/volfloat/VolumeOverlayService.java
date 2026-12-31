package com.example.volfloat;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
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
    private static final String CHANNEL_ID = "volfloat_overlay";
    private static final int NOTIFICATION_ID = 1;

    private WindowManager wm;
    private WindowManager.LayoutParams overlayParams;
    private View overlayView;
    private AudioManager audioManager;
    private boolean isAttached = false;
    private boolean buttonsVisible = true;

    private final Handler hideHandler = new Handler(Looper.getMainLooper());
    private static final long AUTO_HIDE_MS = 3500L;
    private final Runnable autoHideRunnable = () -> applyVisibility(false, false);

    @Override
    public void onCreate() {
        super.onCreate();
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        audioManager = (AudioManager) getSystemService(AUDIO_SERVICE);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        startAsForeground();
        showOverlay();
        return START_STICKY;
    }

    private void startAsForeground() {
        NotificationManager notifications =
                (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    "Volume Overlay",
                    NotificationManager.IMPORTANCE_LOW
            );
            channel.setDescription("Keeps the floating volume controls running");
            if (notifications != null) {
                notifications.createNotificationChannel(channel);
            }
        }

        PendingIntent openApp = PendingIntent.getActivity(
                this,
                0,
                new Intent(this, MainActivity.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
        Notification notification;
        Notification.Builder builder;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            builder = new Notification.Builder(this, CHANNEL_ID);
        } else {
            builder = new Notification.Builder(this);
        }
        notification = builder
                .setContentTitle("VolFloat")
                .setContentText("Floating volume controls are running")
                .setSmallIcon(android.R.drawable.ic_media_play)
                .setContentIntent(openApp)
                .setOngoing(true)
                .build();

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            );
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }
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

        TextView handle = new TextView(this);
        handle.setText("⋮");
        handle.setTextColor(Color.WHITE);
        handle.setTextSize(22f);
        handle.setGravity(Gravity.CENTER);
        handle.setPadding(24, 14, 24, 14);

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
                if (!isAttached || overlayView == null || overlayParams == null || wm == null) {
                    return false;
                }
                DisplayMetrics metrics = getResources().getDisplayMetrics();
                int w = Math.max(handle.getWidth(), box.getWidth());
                int h = Math.max(handle.getHeight(), box.getHeight());
                int maxX = Math.max(0, metrics.widthPixels - w);
                int maxY = Math.max(0, metrics.heightPixels - h);

                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        startX = overlayParams.x;
                        startY = overlayParams.y;
                        downX = e.getRawX();
                        downY = e.getRawY();
                        dragging = false;
                        return true;
                    case MotionEvent.ACTION_MOVE: {
                        float dx = e.getRawX() - downX;
                        float dy = e.getRawY() - downY;
                        if (!dragging && Math.hypot(dx, dy) > 16f) {
                            dragging = true;
                        }
                        if (dragging) {
                            overlayParams.x = Math.min(maxX, Math.max(0, startX + Math.round(dx)));
                            overlayParams.y = Math.min(maxY, Math.max(0, startY + Math.round(dy)));
                            safeUpdateLayout();
                        }
                        return true;
                    }
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        if (!dragging) {
                            applyVisibility(true, true);
                        } else {
                            scheduleHide();
                        }
                        dragging = false;
                        return true;
                }
                return false;
            }
        };

        handle.setOnTouchListener(dragListener);

        overlayView = box;
        try {
            wm.addView(overlayView, overlayParams);
            isAttached = true;
            applyVisibility(true, true);
        } catch (Exception ignored) {
            overlayView = null;
            isAttached = false;
        }
    }

    private void safeUpdateLayout() {
        if (!isAttached || wm == null || overlayView == null || overlayParams == null) return;
        try {
            wm.updateViewLayout(overlayView, overlayParams);
        } catch (Exception ignored) {
        }
    }

    private void adjustVolume(int direction) {
        scheduleHide();
        if (audioManager != null) {
            try {
                audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI);
            } catch (Exception ignored) {
            }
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

    private void applyVisibility(boolean visible, boolean reschedule) {
        if (!(overlayView instanceof ViewGroup)) return;
        ViewGroup vg = (ViewGroup) overlayView;
        if (buttonsVisible != visible) {
            buttonsVisible = visible;
            for (int i = 1; i < vg.getChildCount(); i++) {
                vg.getChildAt(i).setVisibility(visible ? View.VISIBLE : View.GONE);
            }
            overlayView.setAlpha(visible ? 1.0f : 0.45f);
            safeUpdateLayout();
        }
        if (reschedule) {
            scheduleHide();
        }
    }

    private void scheduleHide() {
        hideHandler.removeCallbacks(autoHideRunnable);
        hideHandler.postDelayed(autoHideRunnable, AUTO_HIDE_MS);
    }

    @Override
    public void onDestroy() {
        hideHandler.removeCallbacks(autoHideRunnable);
        isAttached = false;
        stopForeground(Service.STOP_FOREGROUND_REMOVE);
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
