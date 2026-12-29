package com.chargeflow.app;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.os.BatteryManager;
import android.os.Build;

import java.util.Locale;

/** One battery reading, used by the widget, the notification and the history. */
final class Battery {
    int level;
    /** BatteryManager.BATTERY_PLUGGED_*, or 0 on battery. */
    int source;
    boolean plugged;
    boolean charging;
    boolean full;
    /** These four are negative when the phone doesn't report them. */
    double watts = -1;
    double minutes = -1;
    double celsius = -1;
    double mAh = -1;

    static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("battery", Context.MODE_PRIVATE);
    }

    /** Reads the battery and passes the result to the history, the alerts and the widgets. */
    static Battery refresh(Context context) {
        Battery b = read(context);
        if (b != null) {
            ChargeLog.onReading(context, b);
            ChargeWidget.update(context, b);
        }
        return b;
    }

    static Battery read(Context context) {
        Intent i = context.getApplicationContext()
                .registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (i == null) return null;
        BatteryManager m = context.getSystemService(BatteryManager.class);
        Battery b = new Battery();
        b.level = Math.round(i.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) * 100f
                / Math.max(1, i.getIntExtra(BatteryManager.EXTRA_SCALE, 100)));
        int status = i.getIntExtra(BatteryManager.EXTRA_STATUS, 0);
        b.source = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
        b.plugged = b.source > 0;
        b.full = b.plugged && (status == BatteryManager.BATTERY_STATUS_FULL || b.level >= 100);
        b.charging = b.plugged && status == BatteryManager.BATTERY_STATUS_CHARGING && !b.full;
        if (i.hasExtra(BatteryManager.EXTRA_TEMPERATURE)) {
            b.celsius = i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10.0;
        }

        double volts = i.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0);
        if (volts > 100000) volts /= 1e6;
        else if (volts >= 20) volts /= 1e3;
        double mA = milliamps(context, m.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW));
        if (mA >= 0 && volts > 0) b.watts = mA * volts / 1000;

        double charge = m.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER);
        if (charge > 20000) charge /= 1000;
        if (charge > 0) b.mAh = charge;

        if (b.charging) {
            long ms = Build.VERSION.SDK_INT >= 28 ? m.computeChargeTimeRemaining() : -1;
            if (ms > 0) b.minutes = ms / 60000.0;
            else if (charge > 0 && mA > 50 && b.level >= 20) b.minutes = charge * (100.0 / b.level - 1) / mA * 60;
        } else if (!b.plugged && charge > 0 && mA > 20) {
            b.minutes = charge / mA * 60;
        }
        return b;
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

    String status() {
        return full ? "Full" : charging ? "Charging" : plugged ? "Not charging" : "On battery";
    }

    String power() {
        return watts < 0 || full ? "" : String.format(Locale.US, "%.1f W", watts);
    }

    String time() {
        if (minutes <= 0) return "";
        int m = (int) Math.max(1, Math.round(minutes));
        String t = m < 60 ? m + " min" : m / 60 + "h " + m % 60 + "m";
        return charging ? "Full in " + t : t + " left";
    }
}
