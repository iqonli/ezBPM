package com.iqonli.ezbpm;

import android.content.Context;
import android.content.SharedPreferences;

/** Small local-only project snapshot store. The JSON schema is owned by MainActivity. */
public final class ProjectStore {
    private static final String PREFS = "ezbpm_project";
    private static final String KEY_PROJECT = "project_json";

    private ProjectStore() {}

    public static String load(Context context) {
        try { return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_PROJECT, null); }
        catch (ClassCastException corruptPreference) { return null; }
    }

    public static void save(Context context, String json) {
        SharedPreferences preferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        preferences.edit().putString(KEY_PROJECT, json).apply();
    }

    public static void clear(Context context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY_PROJECT).apply();
    }
}
