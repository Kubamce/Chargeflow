package com.chargeflow.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Remembers every charge and the battery's capacity month by month, and decides when to alert. */
final class ChargeLog {
    private static final int KEEP = 200;
    private static final long SHORTEST = 60_000;
    /** A cable that drops out for a moment continues the same charge. */
    private static final long BLIP = 8_000;

    private static JSONObject open;
    private static boolean loaded;
    private static long lastSave;
    private static boolean hot;

    private ChargeLog() {
    }

    private static SharedPreferences store(Context context) {
        return context.getSharedPreferences("log", Context.MODE_PRIVATE);
    }

    static synchronized void onReading(Context context, Battery b) {
        try {
            long now = System.currentTimeMillis();
            if (!loaded) {
                String s = store(context).getString("open", null);
                open = s == null ? null : new JSONObject(s);
                loaded = true;
            }
            if (b.plugged) {
                if (open == null) begin(context, b, now);
                track(context, b, now);
            } else if (open != null) {
                finish(context);
            }
            if (LiveService.running) alerts(context, b);
            if (b.level >= 80 && b.mAh > 0) capacity(context, b.mAh * 100 / b.level, now);
        } catch (JSONException e) {
            open = null;
            store(context).edit().remove("open").apply();
        }
    }

    private static void begin(Context context, Battery b, long now) throws JSONException {
        JSONArray all = charges(context);
        JSONObject last = all.length() > 0 ? all.getJSONObject(all.length() - 1) : null;
        if (last != null && now - last.getLong("end") < BLIP) {
            open = last;
            all.remove(all.length() - 1);
            store(context).edit().putString("charges", all.toString()).apply();
            return;
        }
        open = new JSONObject().put("start", now).put("end", now).put("from", b.level).put("source", b.source)
                .put("peak", 0).put("wms", 0).put("ms", 0).put("hot", -1);
        if (b.mAh > 0) open.put("mAh0", b.mAh);
        lastSave = 0;
    }

    private static void track(Context context, Battery b, long now) throws JSONException {
        long gap = Math.max(0, Math.min(now - open.getLong("end"), 600_000));
        if (b.charging && b.watts >= 0) {
            open.put("peak", Math.max(open.getDouble("peak"), b.watts));
            open.put("wms", open.getDouble("wms") + b.watts * gap);
            open.put("ms", open.getLong("ms") + gap);
        }
        open.put("end", now).put("to", b.level).put("hot", Math.max(open.getDouble("hot"), b.celsius));
        if (b.mAh > 0) open.put("mAh1", b.mAh);
        if (b.full && !open.has("fullAt")) open.put("fullAt", now);
        if (now - lastSave > 20_000) save(context, now);
    }

    private static void save(Context context, long now) {
        lastSave = now;
        store(context).edit().putString("open", open.toString()).apply();
    }

    private static void finish(Context context) throws JSONException {
        JSONObject done = open;
        open = null;
        SharedPreferences.Editor e = store(context).edit().remove("open");
        if (done.getLong("end") - done.getLong("start") >= SHORTEST) {
            JSONArray all = charges(context);
            all.put(done);
            while (all.length() > KEEP) all.remove(0);
            e.putString("charges", all.toString());
        }
        e.apply();
    }

    private static void alerts(Context context, Battery b) throws JSONException {
        SharedPreferences p = Battery.prefs(context);
        if (open != null && p.getBoolean("alarm", false)) {
            int target = p.getInt("alarmLevel", 80);
            if (b.level >= target && open.getInt("from") < target && open.optInt("alarmed") != target) {
                open.put("alarmed", target);
                save(context, System.currentTimeMillis());
                LiveService.alert(context, 2, "Battery is at " + b.level + "%",
                        target >= 100 ? "Fully charged. You can unplug now." : "You reached your " + target + "% limit. You can unplug now.");
            }
        }
        if (p.getBoolean("heat", false) && b.celsius > 0) {
            int limit = p.getInt("heatC", 43);
            if (!hot && b.celsius >= limit) {
                hot = true;
                LiveService.alert(context, 3, String.format(Locale.US, "Battery is hot: %.1f °C", b.celsius),
                        b.plugged ? "Unplug it or move it somewhere cooler." : "Close heavy apps or move it somewhere cooler.");
            } else if (b.celsius < limit - 2) {
                hot = false;
            }
        }
    }

    /** One sample a day, averaged by month. */
    private static void capacity(Context context, double mAh, long now) throws JSONException {
        String day = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date(now));
        SharedPreferences s = store(context);
        if (mAh < 500 || day.equals(s.getString("capacityDay", ""))) return;
        JSONObject all = new JSONObject(s.getString("capacity", "{}"));
        String month = day.substring(0, 7);
        JSONObject m = all.has(month) ? all.getJSONObject(month) : new JSONObject().put("sum", 0).put("n", 0);
        m.put("sum", m.getDouble("sum") + mAh).put("n", m.getInt("n") + 1);
        s.edit().putString("capacity", all.put(month, m).toString()).putString("capacityDay", day).apply();
    }

    private static JSONArray charges(Context context) {
        try {
            return new JSONArray(store(context).getString("charges", "[]"));
        } catch (JSONException e) {
            return new JSONArray();
        }
    }

    static synchronized String export(Context context) {
        try {
            return new JSONObject().put("charges", charges(context))
                    .put("capacity", new JSONObject(store(context).getString("capacity", "{}"))).toString();
        } catch (JSONException e) {
            return "{\"charges\":[],\"capacity\":{}}";
        }
    }

    /** Names a finished charge, or deletes it when name is null. */
    static synchronized void edit(Context context, long start, String name) {
        JSONArray all = charges(context);
        try {
            for (int i = 0; i < all.length(); i++) {
                if (all.getJSONObject(i).getLong("start") != start) continue;
                if (name == null) all.remove(i);
                else all.getJSONObject(i).put("name", name.length() > 30 ? name.substring(0, 30) : name);
                break;
            }
            store(context).edit().putString("charges", all.toString()).apply();
        } catch (JSONException ignored) {
            // An unreadable entry is left as it is.
        }
    }
}
