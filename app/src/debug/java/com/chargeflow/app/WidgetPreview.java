package com.chargeflow.app;

import android.app.Activity;
import android.appwidget.AppWidgetHost;
import android.appwidget.AppWidgetHostView;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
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
        list.setBackgroundColor(0xFF6B7F99);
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
        add(list, sample(Theme.mint, 9, false, 2.1, 38, 340, 110), 340, 110);
        add(list, sample(Theme.gold, 88, true, 71, 9, 340, 110), 340, 110);
        LinearLayout row = new LinearLayout(this);
        list.addView(row);
        add(row, sample(Theme.ice, 64, false, 1.9, 540, 160, 160), 160, 160);
        add(row, sample(Theme.purple, 35, true, 88.4, 21, 160, 160), 160, 160);
    }

    private View sample(Theme theme, int level, boolean plugged, double watts, double minutes, int w, int h) {
        Battery r = new Battery();
        r.level = level;
        r.plugged = plugged;
        r.full = plugged && level == 100;
        r.charging = plugged && !r.full;
        r.watts = watts;
        r.minutes = minutes;
        return ChargeWidget.build(this, r, theme, w, h).apply(getApplicationContext(), list);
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
