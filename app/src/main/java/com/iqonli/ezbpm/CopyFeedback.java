package com.iqonli.ezbpm;

import java.util.HashMap;
import java.util.Map;

/** Ephemeral copy feedback is keyed by card identity, never by recycled Views. */
final class CopyFeedback {
    static final int SOURCE = 0xFFFFFDE7; // White + 12% Yellow 500 (#FFEB3B).
    static final int COPY = 0xFFEAF5EA;   // White + 12% Green 500 (#4CAF50).
    static final int HISTORY = 0xFFE4F2FE; // White + 12% Blue 500.
    void added(long id, long now) { entries.putIfAbsent(id, new Entry(COPY, now)); }
    void restored(long id, long now) { entries.put(id, new Entry(HISTORY, now)); }
    void clearHistory() { entries.values().removeIf(entry -> entry.color == HISTORY); }
    private static final long HOLD_MS = 3000, FADE_MS = 2000;
    private record Entry(int color, long start) {}
    private final Map<Long, Entry> entries = new HashMap<>();

    void mark(long source, long copy, long now) {
        entries.put(source, new Entry(SOURCE, now));
        entries.put(copy, new Entry(COPY, now));
    }

    int color(long id, long now) {
        Entry entry = entries.get(id);
        if (entry == null) return 0xFFFFFFFF;
        long elapsed = Math.max(0, now - entry.start);
        if (elapsed < HOLD_MS) return entry.color;
        if (elapsed >= HOLD_MS + FADE_MS) return 0xFFFFFFFF;
        float t = (elapsed - HOLD_MS) / (float) FADE_MS;
        t = t * t * (3 - 2 * t);
        int result = 0xFF000000;
        for (int shift = 0; shift <= 16; shift += 8) {
            int channel = (entry.color >> shift) & 255;
            result |= Math.round(channel + (255 - channel) * t) << shift;
        }
        return result;
    }

    boolean active(long now) {
        entries.values().removeIf(entry -> now - entry.start >= HOLD_MS + FADE_MS);
        return !entries.isEmpty();
    }
}
