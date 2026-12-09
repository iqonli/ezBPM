package com.iqonli.ezbpm;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Deterministic tap-tempo estimator. All timestamps are monotonic milliseconds. */
public final class TapTempoEngine {
    public enum Mode { NORMAL, SWING }

    public static final long MIN_INTERVAL_MS = 100L;
    public static final long IDLE_RESET_MS = 3000L;
    public static final double TEMPO_CHANGE_RATIO = 0.20;

    private static final int MAX_TEMPO_POINTS = 16;

    private Mode mode = Mode.NORMAL;
    private long lastTapMs = Long.MIN_VALUE;
    private int acceptedTaps;
    private double bpm = Double.NaN;
    private double multiplier = 1.0;
    private final ArrayDeque<Double> normalIntervals = new ArrayDeque<>();
    private final ArrayDeque<Double> swingBeatLengths = new ArrayDeque<>();
    private Double pendingSwingInterval;

    public synchronized Result tap(long timestampMs) {
        if (timestampMs == lastTapMs && lastTapMs != Long.MIN_VALUE) return result(false);
        if (lastTapMs == Long.MIN_VALUE || timestampMs < lastTapMs) {
            clearMeasurements();
            lastTapMs = timestampMs;
            acceptedTaps = 1;
            return result(false);
        }

        long delta = timestampMs - lastTapMs;
        if (delta > IDLE_RESET_MS) {
            clearMeasurements();
            lastTapMs = timestampMs;
            acceptedTaps = 1;
            return result(true);
        }
        if (delta < (mode == Mode.SWING ? 40L : MIN_INTERVAL_MS)) {
            // Ignore accidental double taps without moving the reference timestamp.
            return result(false);
        }

        lastTapMs = timestampMs;
        acceptedTaps++;
        boolean tempoReset = mode == Mode.NORMAL
                ? addNormalInterval((double) delta)
                : addSwingInterval((double) delta);
        return result(tempoReset);
    }

    public synchronized void setMode(Mode newMode) {
        if (newMode == null) throw new IllegalArgumentException("Mode is required");
        if (mode != newMode) {
            mode = newMode;
            reset();
        }
    }

    public synchronized Mode getMode() {
        return mode;
    }

    public synchronized void reset() {
        lastTapMs = Long.MIN_VALUE;
        acceptedTaps = 0; multiplier = 1.0;
        clearMeasurements();
    }

    public synchronized boolean expireIfIdle(long timestampMs) {
        if (lastTapMs != Long.MIN_VALUE && timestampMs > lastTapMs
                && timestampMs - lastTapMs > IDLE_RESET_MS) {
            reset();
            return true;
        }
        return false;
    }

    public synchronized long getLastTapTimestampMs() {
        return lastTapMs;
    }

    public synchronized double getBpm() {
        return bpm * multiplier;
    }

    public synchronized double scaleBpm(double factor) {
        double scaled = multiplier * factor;
        if (!Double.isFinite(factor) || factor <= 0 || !Double.isFinite(scaled) || scaled <= 0 || (Double.isFinite(bpm) && !Double.isFinite(bpm * scaled)))
            throw new IllegalArgumentException("Tempo multiplier is invalid");
        multiplier = scaled;
        return getBpm();
    }

    private boolean addNormalInterval(double interval) {
        boolean changed = !normalIntervals.isEmpty()
                && deviates(interval, median(normalIntervals), TEMPO_CHANGE_RATIO);
        if (changed) normalIntervals.clear();
        normalIntervals.addLast(interval);
        while (normalIntervals.size() > MAX_TEMPO_POINTS) normalIntervals.removeFirst();

        bpm = normalIntervals.size() >= 2
                ? 60000.0 / average(normalIntervals)
                : Double.NaN;
        return changed;
    }

    private boolean addSwingInterval(double interval) {
        if (pendingSwingInterval == null) {
            pendingSwingInterval = interval;
            return false;
        }

        double beatLength = pendingSwingInterval + interval;
        pendingSwingInterval = null;
        boolean changed = !swingBeatLengths.isEmpty()
                && deviates(beatLength, median(swingBeatLengths), TEMPO_CHANGE_RATIO);
        if (changed) swingBeatLengths.clear();
        swingBeatLengths.addLast(beatLength);
        while (swingBeatLengths.size() > MAX_TEMPO_POINTS) swingBeatLengths.removeFirst();

        bpm = swingBeatLengths.size() >= 2
                ? 60000.0 / average(swingBeatLengths)
                : Double.NaN;
        return changed;
    }

    private void clearMeasurements() {
        normalIntervals.clear();
        swingBeatLengths.clear();
        pendingSwingInterval = null;
        bpm = Double.NaN;
    }

    private Result result(boolean tempoReset) {
        int intervals = mode == Mode.NORMAL
                ? normalIntervals.size()
                : swingBeatLengths.size() * 2 + (pendingSwingInterval == null ? 0 : 1);
        return new Result(mode, bpm * multiplier, acceptedTaps, intervals, tempoReset);
    }

    private static boolean deviates(double value, double baseline, double threshold) {
        return baseline > 0 && Math.abs(value - baseline) / baseline > threshold;
    }

    private static double average(Iterable<Double> values) {
        double total = 0;
        int count = 0;
        for (Double value : values) { total += value; count++; }
        return count == 0 ? Double.NaN : total / count;
    }

    private static double median(Iterable<Double> values) {
        List<Double> sorted = new ArrayList<>();
        for (Double value : values) sorted.add(value);
        Collections.sort(sorted);
        int middle = sorted.size() / 2;
        return sorted.size() % 2 == 0
                ? (sorted.get(middle - 1) + sorted.get(middle)) / 2.0
                : sorted.get(middle);
    }

    public static final class Result {
        public final Mode mode;
        public final double bpm;
        public final int acceptedTaps;
        public final int intervalCount;
        public final boolean tempoReset;

        private Result(Mode mode, double bpm, int acceptedTaps,
                       int intervalCount, boolean tempoReset) {
            this.mode = mode;
            this.bpm = bpm;
            this.acceptedTaps = acceptedTaps;
            this.intervalCount = intervalCount;
            this.tempoReset = tempoReset;
        }

        public boolean isStable() {
            return Double.isFinite(bpm) && bpm > 0;
        }
    }
}
