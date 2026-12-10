package com.iqonli.ezbpm;
import android.content.Context;
import android.content.SharedPreferences;

final class SampleVolumes {
    static SharedPreferences preferences(Context context) { return context.getSharedPreferences("sample_volumes", Context.MODE_PRIVATE); }
    static int[] read(Context context) {
        int[] values = new int[8]; SharedPreferences prefs = preferences(context);
        for (int i = 0; i < 8; i++) values[i] = Math.max(0, Math.min(100, prefs.getInt("volume_" + i, 100)));
        return values;
    }
    static float[] gains(Context context) {
        int[] values = read(context); float[] gains = new float[values.length];
        for (int i = 0; i < gains.length; i++) gains[i] = values[i] / 100f;
        return gains;
    }
    static void set(Context context, int slot, int value) {
        if (slot < 0 || slot >= 8 || value < 0 || value > 100) throw new IllegalArgumentException("Volume out of range");
        preferences(context).edit().putInt("volume_" + slot, value).apply();
    }
}
