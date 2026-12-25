package de.danoeh.antennapod.ui.screen.playback.video;

import android.content.Context;
import android.content.SharedPreferences;

public class ListenOnly {
    private static final String PREF_NAME = "ListenOnly";
    private static final String PREF_ACTIVE = "active";

    private ListenOnly() {
    }

    public static boolean isActive(Context context) {
        return getPreferences(context).getBoolean(PREF_ACTIVE, false);
    }

    public static void setActive(Context context, boolean active) {
        getPreferences(context).edit().putBoolean(PREF_ACTIVE, active).apply();
    }

    private static SharedPreferences getPreferences(Context context) {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }
}
