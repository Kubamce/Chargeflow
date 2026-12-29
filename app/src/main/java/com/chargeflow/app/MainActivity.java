package com.chargeflow.app;

import android.Manifest;
import android.app.Activity;
import android.app.NotificationManager;
import android.appwidget.AppWidgetManager;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import org.json.JSONException;
import org.json.JSONObject;

/** Reads the battery once a second and hands the raw values to assets/index.html. */
public class MainActivity extends Activity implements SensorEventListener {
    private static final IntentFilter BATTERY = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);

    private final Handler handler = new Handler(Looper.getMainLooper());
    private WebView web;
    private BatteryManager battery;
    private SensorManager sensors;
    private boolean ready;
    private int lastPlugged = -1;
    private int ticks;
    private boolean bedside;
    private double designCapacity;
    private int insetTop;
    private int insetBottom;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            handler.removeCallbacks(this);
            push(registerReceiver(null, BATTERY));
            if (!LiveService.running && ticks++ % 3 == 0) Battery.refresh(MainActivity.this);
            handler.postDelayed(this, 1000);
        }
    };

    /** Fires the moment the charger is connected or removed, without waiting for the next tick. */
    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            push(intent);
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        battery = (BatteryManager) getSystemService(Context.BATTERY_SERVICE);
        sensors = (SensorManager) getSystemService(Context.SENSOR_SERVICE);
        designCapacity = readDesignCapacity();

        web = new WebView(this);
        web.setBackgroundColor(Color.rgb(5, 7, 11));
        web.setVerticalScrollBarEnabled(false);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.getSettings().setTextZoom(100);
        web.getSettings().setUserAgentString(web.getSettings().getUserAgentString() + " ChargeflowApp");
        web.addJavascriptInterface(new Bridge(), "App");
        web.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                ready = true;
                sendInsets();
                tick.run();
            }
        });
        web.setOnApplyWindowInsetsListener((view, insets) -> {
            // From Android 11 the page draws behind the system bars; before that the system pads it.
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets bars = insets.getInsets(
                        WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout()
                                | WindowInsets.Type.ime());
                insetTop = bars.top;
                insetBottom = bars.bottom;
            }
            sendInsets();
            return insets;
        });
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
            getWindow().setStatusBarColor(Color.TRANSPARENT);
            getWindow().setNavigationBarColor(Color.TRANSPARENT);
            getWindow().setNavigationBarContrastEnforced(false);
        }
        setContentView(web);
        web.loadUrl("file:///android_asset/index.html");
    }

    @Override
    protected void onResume() {
        super.onResume();
        web.onResume();
        registerReceiver(receiver, BATTERY);
        Sensor accelerometer = sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        if (accelerometer != null) {
            sensors.registerListener(this, accelerometer, SensorManager.SENSOR_DELAY_UI);
        }
        LiveService.sync(this);
        ChargeWidget.updateAll(this);
        if (ready) web.evaluateJavascript("onSettings()", null);
        tick.run();
    }

    @Override
    protected void onPause() {
        handler.removeCallbacks(tick);
        unregisterReceiver(receiver);
        sensors.unregisterListener(this);
        web.onPause();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        web.destroy();
        super.onDestroy();
    }

    /** Called from index.html, which is the only page this app ever loads. */
    private class Bridge {
        @JavascriptInterface
        public String getSettings() {
            SharedPreferences p = Battery.prefs(MainActivity.this);
            try {
                return new JSONObject()
                        .put("live", p.getBoolean("live", false))
                        .put("alarm", p.getBoolean("alarm", false))
                        .put("alarmLevel", p.getInt("alarmLevel", 80))
                        .put("heat", p.getBoolean("heat", false))
                        .put("heatC", p.getInt("heatC", 43))
                        .put("dual", p.getBoolean("dual", false))
                        .put("theme", Theme.of(MainActivity.this).name())
                        .put("style", p.getString("style", "solid"))
                        .put("blocked", !getSystemService(NotificationManager.class).areNotificationsEnabled())
                        .toString();
            } catch (JSONException e) {
                return "{}";
            }
        }

        @JavascriptInterface
        public void set(String key, String value) {
            SharedPreferences.Editor e = Battery.prefs(MainActivity.this).edit();
            boolean on = "true".equals(value);
            switch (key) {
                case "live":
                    e.putBoolean("live", on);
                    if (!on) e.putBoolean("alarm", false).putBoolean("heat", false);
                    break;
                case "alarm":
                case "heat":
                    // Alerts need the app to keep running.
                    e.putBoolean(key, on);
                    if (on) e.putBoolean("live", true);
                    break;
                case "dual":
                    e.putBoolean(key, on);
                    break;
                case "alarmLevel":
                case "heatC":
                    e.putInt(key, Integer.parseInt(value));
                    break;
                case "theme":
                case "style":
                    e.putString(key, value);
                    break;
                default:
                    return;
            }
            e.apply();
            runOnUiThread(() -> {
                boolean asks = on && (key.equals("live") || key.equals("alarm") || key.equals("heat"));
                if (asks && Build.VERSION.SDK_INT >= 33
                        && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
                }
                LiveService.sync(MainActivity.this);
                ChargeWidget.updateAll(MainActivity.this);
            });
        }

        @JavascriptInterface
        public String getHistory() {
            return ChargeLog.export(MainActivity.this);
        }

        @JavascriptInterface
        public void nameCharge(String start, String name) {
            ChargeLog.edit(MainActivity.this, Long.parseLong(start), name);
        }

        @JavascriptInterface
        public void deleteCharge(String start) {
            ChargeLog.edit(MainActivity.this, Long.parseLong(start), null);
        }

        @JavascriptInterface
        public void openAppSettings() {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", getPackageName(), null)));
        }

        @JavascriptInterface
        public void bedside(boolean on, boolean dim) {
            runOnUiThread(() -> showBedside(on, dim));
        }

        @JavascriptInterface
        public void addWidget() {
            runOnUiThread(() -> {
                AppWidgetManager manager = AppWidgetManager.getInstance(MainActivity.this);
                boolean asked = manager.isRequestPinAppWidgetSupported() && manager.requestPinAppWidget(
                        new ComponentName(MainActivity.this, ChargeWidget.class), null, null);
                if (!asked) {
                    Toast.makeText(MainActivity.this,
                            "Hold an empty spot on your home screen, then choose Widgets and Chargeflow",
                            Toast.LENGTH_LONG).show();
                }
            });
        }
    }

    /** Full screen, screen kept on, free to rotate. */
    private void showBedside(boolean on, boolean dim) {
        bedside = on;
        Window w = getWindow();
        if (on) w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else w.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        WindowManager.LayoutParams p = w.getAttributes();
        p.screenBrightness = on && dim ? 0.03f : WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
        w.setAttributes(p);
        setRequestedOrientation(on ? ActivityInfo.SCREEN_ORIENTATION_FULL_USER : ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        w.getDecorView().setSystemUiVisibility(on
                ? View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                : View.SYSTEM_UI_FLAG_VISIBLE);
    }

    @Override
    public void onBackPressed() {
        if (bedside) web.evaluateJavascript("closeBedside()", null);
        else super.onBackPressed();
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] names, int[] results) {
        super.onRequestPermissionsResult(code, names, results);
        // The notification is posted again now that it is allowed.
        LiveService.sync(this);
        if (ready) web.evaluateJavascript("onSettings()", null);
    }

    private void sendInsets() {
        if (!ready) return;
        float density = getResources().getDisplayMetrics().density;
        web.evaluateJavascript("setInsets(" + insetTop / density + "," + insetBottom / density + ")", null);
    }

    private void push(Intent i) {
        if (!ready || i == null) return;
        int plugged = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
        if (lastPlugged == 0 && plugged > 0) {
            web.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        }
        if (lastPlugged != plugged) Battery.refresh(this);
        lastPlugged = plugged;

        JSONObject o = new JSONObject();
        try {
            extra(o, "level", i, BatteryManager.EXTRA_LEVEL);
            extra(o, "scale", i, BatteryManager.EXTRA_SCALE);
            extra(o, "status", i, BatteryManager.EXTRA_STATUS);
            extra(o, "health", i, BatteryManager.EXTRA_HEALTH);
            extra(o, "voltage", i, BatteryManager.EXTRA_VOLTAGE);
            extra(o, "temp", i, BatteryManager.EXTRA_TEMPERATURE);
            // Android 14+, but some phones fill it in earlier.
            extra(o, "cycles", i, "android.os.extra.CYCLE_COUNT");
            // Not in the public API; present on most phones.
            extra(o, "maxCur", i, "max_charging_current");
            extra(o, "maxVolt", i, "max_charging_voltage");
            o.put("plugged", plugged);
            o.put("tech", i.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY));
            property(o, "curNow", BatteryManager.BATTERY_PROPERTY_CURRENT_NOW);
            property(o, "curAvg", BatteryManager.BATTERY_PROPERTY_CURRENT_AVERAGE);
            property(o, "counter", BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER);
            if (Build.VERSION.SDK_INT >= 28) {
                long ms = battery.computeChargeTimeRemaining();
                if (ms > 0) o.put("timeToFull", ms);
            }
            if (designCapacity > 0) o.put("design", designCapacity);
            o.put("model", Build.MANUFACTURER + " " + Build.MODEL);
            o.put("android", Build.VERSION.RELEASE);
        } catch (JSONException e) {
            return;
        }
        web.evaluateJavascript("onBattery(" + o + ")", null);
    }

    private static void extra(JSONObject o, String key, Intent i, String name) throws JSONException {
        if (i.hasExtra(name)) o.put(key, i.getIntExtra(name, 0));
    }

    /** Phones that lack a reading return 0 or the minimum value, so both are left out. */
    private void property(JSONObject o, String key, int id) throws JSONException {
        int v = battery.getIntProperty(id);
        if (v != Integer.MIN_VALUE && v != 0) o.put(key, v);
    }

    /** The factory capacity has no public API. If a phone blocks this, the app hides that row. */
    private double readDesignCapacity() {
        try {
            Class<?> type = Class.forName("com.android.internal.os.PowerProfile");
            Object profile = type.getConstructor(Context.class).newInstance(this);
            return (Double) type.getMethod("getBatteryCapacity").invoke(profile);
        } catch (Throwable t) {
            return 0;
        }
    }

    @Override
    public void onSensorChanged(SensorEvent e) {
        if (ready) web.evaluateJavascript("onTilt(" + e.values[0] + "," + e.values[1] + ")", null);
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
    }
}
