package com.chargeflow.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.util.Log;

import java.util.Locale;

/** Keeps the widget, the lock screen notification and the alerts live while the app is closed. */
public class LiveService extends Service {
    private static final String LIVE = "live";
    private static final String ALERT = "alert";
    static volatile boolean running;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean screenOn = true;

    private final Runnable tick = this::refresh;

    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (Intent.ACTION_SCREEN_ON.equals(intent.getAction())) screenOn = true;
            if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) screenOn = false;
            refresh();
        }
    };

    static void sync(Context context) {
        Intent i = new Intent(context, LiveService.class);
        if (!Battery.prefs(context).getBoolean("live", false)) {
            context.stopService(i);
            return;
        }
        if (running) return;
        try {
            context.startForegroundService(i);
        } catch (IllegalStateException e) {
            // Android refuses this from the background. Opening the app starts it again.
            Log.w("Chargeflow", "Live updates could not start", e);
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        running = true;
        screenOn = getSystemService(PowerManager.class).isInteractive();
        channels(this);
        Notification first = notification(Battery.read(this));
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, first, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(1, first);
        }
        IntentFilter f = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
        f.addAction(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_SCREEN_OFF);
        registerReceiver(receiver, f);
        // The widget no longer needs its own timer.
        ChargeWidget.updateAll(this);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int id) {
        refresh();
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        running = false;
        handler.removeCallbacks(tick);
        unregisterReceiver(receiver);
        ChargeWidget.updateAll(this);
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void refresh() {
        handler.removeCallbacks(tick);
        if (!running) return;
        Battery b = Battery.refresh(this);
        if (b == null) return;
        getSystemService(NotificationManager.class).notify(1, notification(b));
        // With the screen off, Android's own battery events are enough.
        if (screenOn) handler.postDelayed(tick, b.plugged ? 2000 : 15000);
    }

    private static void channels(Context context) {
        NotificationManager m = context.getSystemService(NotificationManager.class);
        NotificationChannel live = new NotificationChannel(LIVE, "Live charging", NotificationManager.IMPORTANCE_LOW);
        live.setShowBadge(false);
        live.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        m.createNotificationChannel(live);
        NotificationChannel alert = new NotificationChannel(ALERT, "Charge and heat alerts", NotificationManager.IMPORTANCE_HIGH);
        alert.enableVibration(true);
        alert.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        m.createNotificationChannel(alert);
    }

    private static Notification.Builder base(Context context, String channel) {
        return new Notification.Builder(context, channel)
                .setSmallIcon(R.drawable.bolt)
                .setColor(Theme.of(context).color)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setContentIntent(PendingIntent.getActivity(context, 0,
                        new Intent(context, MainActivity.class), PendingIntent.FLAG_IMMUTABLE));
    }

    private Notification notification(Battery b) {
        Notification.Builder n = base(this, LIVE).setOngoing(true).setOnlyAlertOnce(true).setShowWhen(false);
        if (Build.VERSION.SDK_INT >= 31) n.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        if (b == null) return n.setContentTitle("Reading the battery").build();
        String heat = b.celsius > 0 ? String.format(Locale.US, "%.1f °C", b.celsius) : "";
        return n.setContentTitle(join(b.level + "%", b.status(), b.power()))
                .setContentText(join(b.time(), heat))
                .setProgress(100, b.level, false)
                .build();
    }

    private static String join(String... parts) {
        StringBuilder s = new StringBuilder();
        for (String p : parts) {
            if (p.isEmpty()) continue;
            if (s.length() > 0) s.append(" · ");
            s.append(p);
        }
        return s.toString();
    }

    static void alert(Context context, int id, String title, String text) {
        channels(context);
        context.getSystemService(NotificationManager.class).notify(id,
                base(context, ALERT).setContentTitle(title).setContentText(text).setAutoCancel(true).build());
    }
}
