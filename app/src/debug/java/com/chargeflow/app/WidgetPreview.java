package com.chargeflow.app;

import android.app.Activity;
import android.appwidget.AppWidgetHost;
import android.appwidget.AppWidgetHostView;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

/** Debug builds only: one real bound widget, then sample states at several sizes. */
public class WidgetPreview extends Activity {
    private LinearLayout list;
    private AppWidgetHost host;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setFitsSystemWindows(true);
        // Bright on top, dark below, to check the glass style is readable on any wallpaper.
        list.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xFFFFFFFF, 0xFFFFB36B, 0xFFE0508C, 0xFF3A49C9, 0xFF0B1B3A}));
        setContentView(list);
        host = new AppWidgetHost(getApplicationContext(), 7);
        host.startListening();
        AppWidgetManager m = AppWidgetManager.getInstance(this);
        int id = host.allocateAppWidgetId();
        Bundle o = new Bundle();
        o.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 340);
        o.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 160);
        boolean bound = m.bindAppWidgetIdIfAllowed(id, new ComponentName(this, ChargeWidget.class), o);
        Log.i("WidgetPreview", "bound " + bound);
        if (bound) {
            AppWidgetHostView v = host.createView(getApplicationContext(), id, m.getAppWidgetInfo(id));
            v.setPadding(0, 0, 0, 0);
            add(list, v, 340, 160);
        }
        add(list, sample(Theme.sunset, true, 88, true, 71, 9, 340, 110), 340, 110);
        add(list, sample(Theme.mint, true, 9, false, 2.1, 38, 340, 110), 340, 110);
        LinearLayout row = new LinearLayout(this);
        list.addView(row);
        add(row, sample(Theme.ocean, true, 64, false, 1.9, 540, 160, 160), 160, 160);
        add(row, sample(Theme.lime, true, 100, true, 0, 0, 160, 160), 160, 160);
        add(list, sample(Theme.silver, false, 45, true, 40, 24, 340, 110), 340, 110);
    }

    private View sample(Theme theme, boolean glass, int level, boolean plugged, double watts, double minutes, int w, int h) {
        Battery r = new Battery();
        r.level = level;
        r.plugged = plugged;
        r.full = plugged && level == 100;
        r.charging = plugged && !r.full;
        r.watts = watts;
        r.minutes = minutes;
        return ChargeWidget.build(this, r, theme, glass, w, h).apply(getApplicationContext(), list);
    }

    private void add(LinearLayout parent, View v, int w, int h) {
        float d = getResources().getDisplayMetrics().density;
        FrameLayout f = new FrameLayout(this);
        f.addView(v, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams((int) (w * d), (int) (h * d));
        p.setMargins((int) (12 * d), (int) (12 * d), 0, 0);
        parent.addView(f, p);
    }
}
