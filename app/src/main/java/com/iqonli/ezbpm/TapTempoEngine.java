package com.iqonli.ezbpm;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Deterministic tap-tempo estimator. All timestamps are monotonic milliseconds. */
public final class TapTempoEngine {
    public enum Mode { NORMAL, SWING }

    public static final long MIN_INTERVAL_MS = 100L;
    public static final double TEMPO_CHANGE_RATIO = 0.20;

    private static final int MAX_TEMPO_POINTS = 16;

    private double changeRatio = TEMPO_CHANGE_RATIO;

    public synchronized void setChangeRatio(double ratio) {
        if(!Double.isFinite(ratio)||ratio<=0||ratio>1)throw new IllegalArgumentException("Invalid tolerance");
        if(changeRatio!=ratio){changeRatio=ratio;suspectNormal=null;suspectSwing=null;}
    }

    private Mode mode = Mode.NORMAL;
    private long lastTapMs = Long.MIN_VALUE;
    private int acceptedTaps;
    private double bpm = Double.NaN;
    private final ArrayDeque<Double> normalIntervals = new ArrayDeque<>();
    private final ArrayDeque<Double> swingBeatLengths = new ArrayDeque<>();
    private Double pendingSwingInterval;
    private Double suspectNormal, suspectSwing;

    public synchronized Result tap(long timestampMs) {
        if (timestampMs == lastTapMs && lastTapMs != Long.MIN_VALUE) return result(false);
        if (lastTapMs == Long.MIN_VALUE || timestampMs < lastTapMs) {
            clearMeasurements();
            lastTapMs = timestampMs;
            acceptedTaps = 1;
            return result(false);
        }

        long delta = timestampMs - lastTapMs;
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
            double previous = bpm;
            mode = newMode;
            reset();
            bpm = previous;
        }
    }

    public synchronized boolean tapChangePending() { return suspectNormal!=null || suspectSwing!=null; }

    public synchronized Mode getMode() {
        return mode;
    }

    public synchronized void reset() {
        lastTapMs = Long.MIN_VALUE;
        acceptedTaps = 0;
        clearMeasurements();
    }

    /** Activity recreation retains the readout without reviving an obsolete sampling window. */
    public synchronized void restoreReadout(double value) {
        if (!Double.isFinite(value) || value <= 0) throw new IllegalArgumentException("Invalid BPM readout");
        reset(); bpm = value;
    }

    public synchronized long getLastTapTimestampMs() {
        return lastTapMs;
    }

    public synchronized double getBpm() {
        return bpm;
    }


    private boolean addNormalInterval(double interval) {
        return addPoint(normalIntervals, interval, false);
    }

    private boolean addSwingInterval(double interval) {
        if (pendingSwingInterval == null) {
            pendingSwingInterval = interval;
            return false;
        }
        double beatLength = pendingSwingInterval + interval;
        pendingSwingInterval = null;
        return addPoint(swingBeatLengths, beatLength, true);
    }

    /** Keep one suspect point outside the window until the next complete point resolves it. */
    private boolean addPoint(ArrayDeque<Double> points, double next, boolean swing) {
        Double suspect = swing ? suspectSwing : suspectNormal;
        boolean changed = false;
        if (points.isEmpty()) {
            append(points, next);
        } else {
            double baseline = median(points);
            boolean outside = deviates(next, baseline, changeRatio);
            if (suspect == null) {
                if (outside) suspect = next;
                else append(points, next);
            } else if (!outside) {
                // The suspect was isolated: interpolate only from its two normal neighbours.
                append(points, (points.getLast() + next) / 2.0);
                append(points, next);
                suspect = null;
            } else if ((suspect - baseline) * (next - baseline) < 0
                    && !deviates((suspect + next) / 2.0, baseline, changeRatio)) {
                // A late/early middle tap changed two intervals but not their combined duration.
                double repaired = (suspect + next) / 2.0;
                append(points, repaired); append(points, repaired);
                suspect = null;
            } else if ((suspect - baseline) * (next - baseline) > 0
                    && Math.abs(next - suspect) / Math.min(next, suspect) <= changeRatio) {
                points.clear(); append(points, suspect); append(points, next);
                suspect = null; changed = true;
            } else {
                // Inconsistent outliers: keep the old estimate and observe the newest candidate.
                suspect = next;
            }
        }
        if (swing) suspectSwing = suspect; else suspectNormal = suspect;
        if (points.size() >= 2) bpm = 60000.0 / average(points);
        else bpm = Double.NaN;
        return changed;
    }

    private static void append(ArrayDeque<Double> points, double value) {
        points.addLast(value);
        while (points.size() > MAX_TEMPO_POINTS) points.removeFirst();
    }

    private void clearMeasurements() {
        normalIntervals.clear();
        swingBeatLengths.clear();
        pendingSwingInterval = null; suspectNormal = null; suspectSwing = null;
        bpm = Double.NaN;
    }

    private Result result(boolean tempoReset) {
        int intervals = mode == Mode.NORMAL
                ? normalIntervals.size()
                : swingBeatLengths.size() * 2 + (pendingSwingInterval == null ? 0 : 1);
        return new Result(mode, bpm, acceptedTaps, intervals, tempoReset,
                mode==Mode.NORMAL ? suspectNormal!=null : suspectSwing!=null);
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
        public final boolean tempoChangePending;

        private Result(Mode mode, double bpm, int acceptedTaps,
                       int intervalCount, boolean tempoReset, boolean tempoChangePending) {
            this.mode = mode;
            this.bpm = bpm;
            this.acceptedTaps = acceptedTaps;
            this.intervalCount = intervalCount;
            this.tempoReset = tempoReset;
            this.tempoChangePending = tempoChangePending;
        }

        public boolean isStable() {
            return Double.isFinite(bpm) && bpm > 0;
        }
    }
}

