package com.chargeflow.app;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.View;
import android.widget.RemoteViews;

/** Home screen widget. The liquid is animated by the launcher, so this code only runs to refresh the numbers. */
public class ChargeWidget extends AppWidgetProvider {
    private static final String REFRESH = "com.chargeflow.app.REFRESH";
    private static String shown = "";

    @Override
    public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);
        if (REFRESH.equals(intent.getAction())) updateAll(context);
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
        shown = "";
        Battery.refresh(context);
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        AlarmManager alarms = context.getSystemService(AlarmManager.class);
        boolean any = manager.getAppWidgetIds(new ComponentName(context, ChargeWidget.class)).length > 0;
        if (!any || LiveService.running) {
            alarms.cancel(refreshIntent(context));
        } else {
            // Runs only while the phone is already awake, so it never wakes it up.
            alarms.setRepeating(AlarmManager.ELAPSED_REALTIME,
                    SystemClock.elapsedRealtime() + 60_000, 60_000, refreshIntent(context));
        }
    }

    /** Redraws the widgets, but only when something on them has changed. */
    static void update(Context context, Battery b) {
        String now = b.level + b.status() + b.power() + b.time() + Theme.of(context) + Theme.glass(context);
        if (now.equals(shown)) return;
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        for (int id : manager.getAppWidgetIds(new ComponentName(context, ChargeWidget.class))) {
            Bundle o = manager.getAppWidgetOptions(id);
            manager.updateAppWidget(id, build(context, b, Theme.of(context), Theme.glass(context),
                    o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0),
                    o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0)));
        }
        shown = now;
    }

    private static PendingIntent refreshIntent(Context context) {
        return PendingIntent.getBroadcast(context, 0, new Intent(context, ChargeWidget.class).setAction(REFRESH),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    static RemoteViews build(Context context, Battery b, Theme theme, boolean glass, int widthDp, int heightDp) {
        boolean small = widthDp > 0 && widthDp < 280;
        boolean tall = !small && widthDp >= 290 && heightDp >= 150;
        RemoteViews v = new RemoteViews(context.getPackageName(),
                glass ? small ? R.layout.widget_small_glass : tall ? R.layout.widget_wide_tall_glass : R.layout.widget_wide_glass
                        : small ? R.layout.widget_small : tall ? R.layout.widget_wide_tall : R.layout.widget_wide);
        boolean moving = b.charging || b.full;
        boolean low = b.level <= 20 && !moving;
        boolean fast = b.charging && b.watts >= 15;
        for (Theme t : Theme.values()) {
            show(v, t.fast, t == theme && fast);
            show(v, t.slow, t == theme && moving && !fast);
        }
        show(v, R.id.still, !moving);
        v.setImageViewResource(R.id.still, low ? R.drawable.still_low : theme.still);
        show(v, R.id.bolt, b.charging);

        // Slide the liquid down inside the tank. The numbers match the 98-unit-high tank drawing.
        double tank = (tall ? 126 : 84) * context.getResources().getDisplayMetrics().density;
        double top = (93.5 - 83 * Math.min(100, b.level) / 100.0 - 6) / 98 * tank;
        v.setViewPadding(R.id.fill, 0, (int) Math.max(0, Math.round(top)), 0, 0);

        v.setTextViewText(R.id.percent, b.level + "%");
        if (small) v.setTextViewTextSize(R.id.percent, TypedValue.COMPLEX_UNIT_DIP, b.level > 99 ? 25 : 30);
        v.setTextViewText(R.id.status, b.status());
        v.setTextColor(R.id.status, moving ? theme.color : low ? 0xFFFF7566 : glass ? 0xFFE3E8F2 : theme.idle);
        v.setTextViewText(R.id.watts, b.power());
        if (!small) v.setTextViewText(R.id.eta, b.time());
        v.setContentDescription(android.R.id.background,
                "Battery " + b.level + "%, " + b.status() + ". " + b.power() + " " + b.time());
        v.setOnClickPendingIntent(android.R.id.background, PendingIntent.getActivity(context, 0,
                new Intent(context, MainActivity.class), PendingIntent.FLAG_IMMUTABLE));
        return v;
    }

    private static void show(RemoteViews v, int id, boolean on) {
        v.setViewVisibility(id, on ? View.VISIBLE : View.GONE);
    }
}
