package com.chargeflow.app;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.widget.RemoteViews;

import java.util.Locale;

/** Home screen widget. The liquid is animated by the launcher, so this code only runs to refresh the numbers. */
public class ChargeWidget extends AppWidgetProvider {
    private static final String REFRESH = "com.chargeflow.app.REFRESH";

    static final class Reading {
        int level;
        boolean plugged;
        boolean charging;
        boolean full;
        /** Negative when the phone doesn't report it. */
        double watts = -1;
        double minutes = -1;
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);
        String action = intent.getAction();
        if (REFRESH.equals(action) || Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) updateAll(context);
    }

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        updateAll(context);
    }

    @Override
    public void onAppWidgetOptionsChanged(Context context, AppWidgetManager manager, int id, Bundle options) {
        updateAll(context);
    }

    @Override
    public void onDisabled(Context context) {
        context.getSystemService(AlarmManager.class).cancel(refreshIntent(context));
    }

    static void updateAll(Context context) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        int[] ids = manager.getAppWidgetIds(new ComponentName(context, ChargeWidget.class));
        if (ids.length == 0) return;
        Reading r = read(context);
        if (r != null) {
            for (int id : ids) {
                Bundle o = manager.getAppWidgetOptions(id);
                manager.updateAppWidget(id, build(context, r,
                        o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0),
                        o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0)));
            }
        }
        // Runs only while the phone is already awake, so it never wakes it up.
        context.getSystemService(AlarmManager.class).setRepeating(AlarmManager.ELAPSED_REALTIME,
                SystemClock.elapsedRealtime() + 60_000, 60_000, refreshIntent(context));
    }

    private static PendingIntent refreshIntent(Context context) {
        return PendingIntent.getBroadcast(context, 0, new Intent(context, ChargeWidget.class).setAction(REFRESH),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("battery", Context.MODE_PRIVATE);
    }

    /** Phones disagree on units: most report microamps, some report milliamps. */
    private static double milliamps(Context context, int raw) {
        if (raw == Integer.MIN_VALUE || raw == 0) return -1;
        SharedPreferences p = prefs(context);
        double a = Math.abs((double) raw);
        boolean micro = p.getBoolean("micro", false);
        if (a > 20000 && !micro) {
            micro = true;
            p.edit().putBoolean("micro", true).apply();
        }
        return (micro ? a / 1000 : a) * (p.getBoolean("dual", false) ? 2 : 1);
    }

    private static Reading read(Context context) {
        Intent i = context.getApplicationContext()
                .registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (i == null) return null;
        BatteryManager b = context.getSystemService(BatteryManager.class);
        Reading r = new Reading();
        r.level = Math.round(i.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) * 100f
                / Math.max(1, i.getIntExtra(BatteryManager.EXTRA_SCALE, 100)));
        int status = i.getIntExtra(BatteryManager.EXTRA_STATUS, 0);
        r.plugged = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) > 0;
        r.full = r.plugged && (status == BatteryManager.BATTERY_STATUS_FULL || r.level >= 100);
        r.charging = r.plugged && status == BatteryManager.BATTERY_STATUS_CHARGING && !r.full;

        double volts = i.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0);
        if (volts > 100000) volts /= 1e6;
        else if (volts >= 20) volts /= 1e3;
        double mA = milliamps(context, b.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW));
        if (mA >= 0 && volts > 0) r.watts = mA * volts / 1000;

        double mAh = b.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER);
        if (mAh > 20000) mAh /= 1000;
        if (r.charging) {
            long ms = Build.VERSION.SDK_INT >= 28 ? b.computeChargeTimeRemaining() : -1;
            if (ms > 0) r.minutes = ms / 60000.0;
            else if (mAh > 0 && mA > 50 && r.level >= 20) r.minutes = mAh * (100.0 / r.level - 1) / mA * 60;
        } else if (!r.plugged && mAh > 0 && mA > 20) {
            r.minutes = mAh / mA * 60;
        }
        return r;
    }

    private static String duration(double minutes) {
        int m = (int) Math.max(1, Math.round(minutes));
        return m < 60 ? m + " min" : m / 60 + "h " + m % 60 + "m";
    }

    static RemoteViews build(Context context, Reading r, int widthDp, int heightDp) {
        boolean small = widthDp > 0 && widthDp < 280;
        boolean tall = !small && widthDp >= 290 && heightDp >= 150;
        RemoteViews v = new RemoteViews(context.getPackageName(),
                small ? R.layout.widget_small : tall ? R.layout.widget_wide_tall : R.layout.widget_wide);
        boolean low = r.level <= 20 && !r.charging && !r.full;
        boolean fast = r.charging && r.watts >= 15;
        show(v, R.id.wave_fast, fast);
        show(v, R.id.wave_slow, r.full || r.charging && !fast);
        show(v, R.id.wave_low, low);
        show(v, R.id.wave_idle, !low && !r.charging && !r.full);
        show(v, R.id.bolt, r.charging);

        // Slide the liquid down inside the tank. The numbers match the 98-unit-high tank drawing.
        double tank = (tall ? 126 : 84) * context.getResources().getDisplayMetrics().density;
        double top = (93.5 - 83 * Math.min(100, r.level) / 100.0 - 6) / 98 * tank;
        v.setViewPadding(R.id.fill, 0, (int) Math.max(0, Math.round(top)), 0, 0);

        String status = r.full ? "Full" : r.charging ? "Charging" : r.plugged ? "Not charging" : "On battery";
        String watts = r.watts < 0 || r.full ? "" : String.format(Locale.US, "%.1f W", r.watts);
        String eta = r.minutes <= 0 ? "" : r.charging ? "Full in " + duration(r.minutes) : duration(r.minutes) + " left";
        v.setTextViewText(R.id.percent, r.level + "%");
        v.setTextViewText(R.id.status, status);
        v.setTextColor(R.id.status, r.charging || r.full ? 0xFF3EE58F : low ? 0xFFFF7566 : 0xFF7EA6FF);
        v.setTextViewText(R.id.watts, watts);
        if (!small) v.setTextViewText(R.id.eta, eta);
        v.setContentDescription(android.R.id.background,
                "Battery " + r.level + "%, " + status + ". " + watts + " " + eta);
        v.setOnClickPendingIntent(android.R.id.background, PendingIntent.getActivity(context, 0,
                new Intent(context, MainActivity.class), PendingIntent.FLAG_IMMUTABLE));
        return v;
    }

    private static void show(RemoteViews v, int id, boolean on) {
        v.setViewVisibility(id, on ? View.VISIBLE : View.GONE);
    }
}
