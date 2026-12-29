package com.chargeflow.app;

import android.content.Context;
import android.os.Build;

/** Liquid colors. The same names and colors are in index.html and in the wave drawings. */
enum Theme {
    mint(0xFF3EE58F, 0xFF7EA6FF, R.id.wave_mint_slow, R.id.wave_mint_fast, R.drawable.still_mint),
    purple(0xFFB08AFF, 0xFF8C97BD, R.id.wave_purple_slow, R.id.wave_purple_fast, R.drawable.still_purple),
    gold(0xFFFFB938, 0xFF8FA3C7, R.id.wave_gold_slow, R.id.wave_gold_fast, R.drawable.still_gold),
    ice(0xFF55CFFF, 0xFF8C9BB8, R.id.wave_ice_slow, R.id.wave_ice_fast, R.drawable.still_ice),
    rose(0xFFFF78B8, 0xFF939FC4, R.id.wave_rose_slow, R.id.wave_rose_fast, R.drawable.still_rose),
    ocean(0xFF4C8DFF, 0xFF8795C2, R.id.wave_ocean_slow, R.id.wave_ocean_fast, R.drawable.still_ocean),
    lime(0xFFBCE84A, 0xFF93A3B8, R.id.wave_lime_slow, R.id.wave_lime_fast, R.drawable.still_lime),
    silver(0xFFD3DBE8, 0xFF8D98AB, R.id.wave_silver_slow, R.id.wave_silver_fast, R.drawable.still_silver),
    aurora(0xFF3FE8B4, 0xFF7F95D6, R.id.wave_aurora_slow, R.id.wave_aurora_fast, R.drawable.still_aurora),
    sunset(0xFFFF9A4D, 0xFFA393BE, R.id.wave_sunset_slow, R.id.wave_sunset_fast, R.drawable.still_sunset);

    final int color;
    final int idle;
    final int slow;
    final int fast;
    final int still;

    Theme(int color, int idle, int slow, int fast, int still) {
        this.color = color;
        this.idle = idle;
        this.slow = slow;
        this.fast = fast;
        this.still = still;
    }

    /** The glass widget needs rounded clipping, which arrived in Android 12. */
    static boolean glass(Context context) {
        return Build.VERSION.SDK_INT >= 31 && "glass".equals(Battery.prefs(context).getString("style", "solid"));
    }

    static Theme of(Context context) {
        try {
            return valueOf(Battery.prefs(context).getString("theme", "mint"));
        } catch (IllegalArgumentException e) {
            return mint;
        }
    }
}
