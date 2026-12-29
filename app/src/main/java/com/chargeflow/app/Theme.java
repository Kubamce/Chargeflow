package com.chargeflow.app;

import android.content.Context;

/** Liquid colors. The same names and colors are in index.html and in the wave drawings. */
enum Theme {
    mint(0xFF3EE58F, 0xFF7EA6FF, R.id.wave_mint_slow, R.id.wave_mint_fast, R.drawable.still_mint),
    purple(0xFFB08AFF, 0xFF8C97BD, R.id.wave_purple_slow, R.id.wave_purple_fast, R.drawable.still_purple),
    gold(0xFFFFB938, 0xFF8FA3C7, R.id.wave_gold_slow, R.id.wave_gold_fast, R.drawable.still_gold),
    ice(0xFF55CFFF, 0xFF8C9BB8, R.id.wave_ice_slow, R.id.wave_ice_fast, R.drawable.still_ice),
    rose(0xFFFF78B8, 0xFF939FC4, R.id.wave_rose_slow, R.id.wave_rose_fast, R.drawable.still_rose);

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

    static Theme of(Context context) {
        try {
            return valueOf(Battery.prefs(context).getString("theme", "mint"));
        } catch (IllegalArgumentException e) {
            return mint;
        }
    }
}
