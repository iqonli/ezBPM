package com.iqonli.ezbpm;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;

public final class DrumLoopRenderer {
    public static final int SAMPLE_RATE = PcmSample.SAMPLE_RATE;
    public static final int MAX_LOOP_SECONDS = 120;
    public static final int MIN_LOOP_MILLISECONDS = 20;
    public static final int MIN_LOOP_FRAMES = SAMPLE_RATE * MIN_LOOP_MILLISECONDS / 1000;
    public static final int MAX_LOOP_FRAMES = SAMPLE_RATE * MAX_LOOP_SECONDS;
    private static final float EVENT_GAIN = .85f;
    private static final float MAX_PEAK = .98f;
    private static final int METER_WINDOW_FRAMES = 480;

    private DrumLoopRenderer() {}

    public static final class Card {
        public final long id;
        public final boolean play, block, vibration;
        public final List<Integer> samples;
        public final int sampleIndex;
        public final String unit, value, numerator, denominator;

        public Card(boolean play, int sampleIndex, boolean block, String unit, String value,
                    String numerator, String denominator) {
            this(-1L, play, Collections.singletonList(sampleIndex), block, false, unit, value, numerator, denominator);
        }

        public Card(long id, boolean play, int sampleIndex, boolean block, String unit, String value,
                    String numerator, String denominator) {
            this(id, play, Collections.singletonList(sampleIndex), block, false, unit, value, numerator, denominator);
        }

        public Card(long id, boolean play, List<Integer> samples, boolean block, boolean vibration,
                    String unit, String value, String numerator, String denominator) {
            this.id = id;
            this.play = play;
            this.block = block;
            this.vibration = vibration;
            ArrayList<Integer> ordered = new ArrayList<>(samples == null ? Collections.emptyList() : samples);
            Collections.sort(ordered);
            this.samples = Collections.unmodifiableList(ordered);
            this.sampleIndex = ordered.isEmpty() ? -1 : ordered.get(0);
            this.unit = unit == null ? "BPM" : unit;
            this.value = value == null ? "" : value;
            this.numerator = numerator == null ? "" : numerator;
            this.denominator = denominator == null ? "" : denominator;
        }
    }

    private static final class Event {
        final long start;
        final int slot;
        final float gain;
        final PcmSample sample;
        Event(long start, int slot, PcmSample sample, float gain) {
            this.start = start;
            this.slot = slot;
            this.sample = sample;
            this.gain = gain;
        }
    }

    private static final class Timing {
        final long id, start, duration;
        Timing(long id, long start, long duration) {
            this.id = id;
            this.start = start;
            this.duration = duration;
        }
    }

    public static final class RenderedLoop {
        public final float[] mono, left, right;
        public final int frameCount, sampleRate, sampleCount;
        public final double durationMs;
        private final List<Event> events;
        private final List<Timing> timings;
        private final List<Integer> vibrationFrames;
        private final float masterGain;
        private final float[][] scratch;

        private RenderedLoop(float[] left, float[] right, List<Event> events,
                             List<Timing> timings, List<Long> vibrationStarts,
                             int sampleCount, float masterGain) {
            this.left = left;
            this.right = right;
            this.mono = new float[left.length];
            for (int i = 0; i < left.length; i++) mono[i] = (left[i] + right[i]) * .5f;
            this.frameCount = left.length;
            this.sampleRate = SAMPLE_RATE;
            this.sampleCount = sampleCount;
            this.durationMs = left.length * 1000.0 / SAMPLE_RATE;
            this.events = Collections.unmodifiableList(new ArrayList<>(events));
            this.timings = Collections.unmodifiableList(new ArrayList<>(timings));
            ArrayList<Integer> starts = new ArrayList<>();
            for (Long start : vibrationStarts) {
                int frame = (int) Math.floorMod(start, left.length);
                if (!starts.contains(frame)) starts.add(frame);
            }
            this.vibrationFrames = Collections.unmodifiableList(starts);
            this.masterGain = masterGain;
            this.scratch = new float[sampleCount][METER_WINDOW_FRAMES];
        }

        /** Reuses the pre-rendered loop and adjusts only changed Sample contributions. */
        void readStereo(int frame, int count, float[] output, float[] gains, float[] previous) {
            for (int i = 0; i < count; i++) {
                output[i * 2] = left[frame + i]; output[i * 2 + 1] = right[frame + i];
            }
            for (Event event : events) {
                float end = gainAt(gains, event.slot, event.gain);
                float start = gainAt(previous, event.slot, event.gain);
                if (start == event.gain && end == event.gain) continue;
                int source = Math.floorMod(frame - (int) (event.start % frameCount), frameCount) - frameCount;
                for (; source < event.sample.frameCount(); source += frameCount) {
                    int begin = Math.max(0, -source), stop = Math.min(count, event.sample.frameCount() - source);
                    for (int i = begin; i < stop; i++) {
                        float ramp = Math.min(1f, (i + 1) / 240f);
                        float delta = (start + (end - start) * ramp - event.gain) * EVENT_GAIN * masterGain;
                        output[i * 2] += event.sample.left[source + i] * delta;
                        output[i * 2 + 1] += event.sample.right[source + i] * delta;
                    }
                }
            }
        }

        private static float gainAt(float[] gains, int slot, float fallback) {
            return gains != null && slot < gains.length ? gains[slot] : fallback;
        }

        public synchronized void sampleRmsAt(int frame, float[] output) { sampleRmsAt(frame, output, null); }

        public synchronized void sampleRmsAt(int frame, float[] output, float[] gains) {
            if (output == null || output.length < sampleCount) {
                throw new IllegalArgumentException("RMS output must have one value per Sample");
            }
            Arrays.fill(output, 0f);
            int start = Math.floorMod(frame, frameCount);
            for (int s = 0; s < sampleCount; s++) Arrays.fill(scratch[s], 0f);
            for (Event event : events) {
                int eventStart = (int) (event.start % frameCount);
                float[] source = event.sample.mono;
                float[] target = scratch[event.slot];
                for (int i = 0; i < METER_WINDOW_FRAMES; i++) {
                    int sourceIndex = (start + i) % frameCount - eventStart;
                    if (sourceIndex < 0) sourceIndex += frameCount;
                    for (int j = sourceIndex; j < source.length; j += frameCount) {
                        target[i] += source[j] * EVENT_GAIN * gainAt(gains, event.slot, event.gain) * masterGain;
                    }
                }
            }
            for (int s = 0; s < sampleCount; s++) {
                double sum = 0;
                for (int i = 0; i < METER_WINDOW_FRAMES; i++) {
                    float value = scratch[s][i];
                    sum += value * value;
                }
                output[s] = (float) Math.sqrt(sum / METER_WINDOW_FRAMES);
            }
        }

        public float cardProgress(long id, int frame) {
            int position = Math.floorMod(frame, frameCount);
            for (Timing timing : timings) {
                if (timing.id == id) {
                    int start = (int) (timing.start % frameCount);
                    if (position < start) return 0f;
                    if (timing.duration <= 0) return 1f;
                    return Math.min(1f, (position - start) / (float) timing.duration);
                }
            }
            return 0f;
        }

        public List<Integer> vibrationFrames() { return vibrationFrames; }
    }

    public static RenderedLoop render(List<Card> cards, PcmSample[] bank) {
        return render(cards, bank, () -> false);
    }

    public static RenderedLoop render(List<Card> cards, PcmSample[] bank, BooleanSupplier cancelled) {
        float[] gains = new float[bank == null ? 0 : bank.length]; Arrays.fill(gains, 1f);
        return render(cards, bank, gains, cancelled);
    }

    public static RenderedLoop render(List<Card> cards, PcmSample[] bank, float[] gains, BooleanSupplier cancelled) {
        check(cancelled);
        if (bank == null || bank.length == 0) throw new IllegalArgumentException("Sample bank is empty");
        if (gains == null || gains.length != bank.length) throw new IllegalArgumentException("Sample volume count mismatch");
        for (float gain : gains) if (!Float.isFinite(gain) || gain < 0 || gain > 1) throw new IllegalArgumentException("Sample volume out of range");
        if (cards == null) throw new IllegalArgumentException("Card sequence is invalid");
        if (cards.isEmpty()) {
            float[] silence = new float[MIN_LOOP_FRAMES];
            return new RenderedLoop(silence, silence.clone(), Collections.emptyList(),
                    Collections.emptyList(), Collections.emptyList(), bank.length, 1f);
        }

        ArrayList<Event> events = new ArrayList<>();
        ArrayList<Timing> timings = new ArrayList<>();
        ArrayList<Long> vibrationStarts = new ArrayList<>();
        ArrayList<Long> pendingAwaits = new ArrayList<>();
        double timeline = 0;
        long cursor = 0, firstGroupStart = -1, firstGroupDuration = 0;

        for (int i = 0; i < cards.size(); i++) {
            check(cancelled);
            Card card = cards.get(i);
            if (card == null) throw new IllegalArgumentException("Card " + (i + 1) + " is invalid");
            long start = cursor;
            if (card.play) {
                HashSet<Integer> unique = new HashSet<>();
                long longest = 0;
                for (Integer slotValue : card.samples) {
                    if (slotValue == null || slotValue < 0 || slotValue >= bank.length || !unique.add(slotValue)) {
                        throw new IllegalArgumentException("PLAY " + (i + 1) + " has an invalid Sample index");
                    }
                    PcmSample sample = bank[slotValue];
                    if (sample == null || sample.frameCount() == 0) {
                        throw new IllegalArgumentException("Sample " + (slotValue + 1) + " is not ready");
                    }
                    events.add(new Event(cursor, slotValue, sample, gains[slotValue]));
                    longest = Math.max(longest, sample.frameCount());
                }
                if (card.vibration) vibrationStarts.add(cursor);
                if (!card.block) {
                    pendingAwaits.add(card.id);
                    continue;
                }
                timeline += longest;
            } else {
                timeline += waitDurationMs(card) * SAMPLE_RATE / 1000.0;
            }
            if (!Double.isFinite(timeline) || timeline > MAX_LOOP_FRAMES + .000001) {
                throw new IllegalArgumentException("Loop exceeds 120 seconds");
            }
            cursor = Math.round(timeline);
            if (cursor > MAX_LOOP_FRAMES) throw new IllegalArgumentException("Loop exceeds 120 seconds");
            long duration = Math.max(0, cursor - start);
            if (duration > 0) {
                for (Long id : pendingAwaits) timings.add(new Timing(id, start, duration));
                pendingAwaits.clear();
                timings.add(new Timing(card.id, start, duration));
                if (firstGroupStart < 0) {
                    firstGroupStart = start;
                    firstGroupDuration = duration;
                }
            } else {
                timings.add(new Timing(card.id, start, 0));
            }
        }

        if (cursor <= 0) throw new IllegalArgumentException("Loop duration is zero; add a valid WAIT or BLOCK");
        if (cursor < MIN_LOOP_FRAMES) throw new IllegalArgumentException("Loop duration must be at least 20 ms");
        for (Long id : pendingAwaits) timings.add(new Timing(id, firstGroupStart, firstGroupDuration));

        int frames = (int) cursor;
        float[] mixLeft = new float[frames];
        float[] mixRight = new float[frames];
        for (Event event : events) {
            int destination = (int) (event.start % frames);
            for (int i = 0; i < event.sample.frameCount(); i++) {
                if ((i & 4095) == 0) check(cancelled);
                mixLeft[destination] += event.sample.left[i] * EVENT_GAIN * event.gain;
                mixRight[destination] += event.sample.right[i] * EVENT_GAIN * event.gain;
                if (++destination == frames) destination = 0;
            }
        }

        float peak = 0;
        for (int i = 0; i < frames; i++) {
            if (!Float.isFinite(mixLeft[i]) || !Float.isFinite(mixRight[i])) {
                throw new IllegalArgumentException("Mixing produced a non-finite value");
            }
            peak = Math.max(peak, Math.max(Math.abs(mixLeft[i]), Math.abs(mixRight[i])));
        }
        float gain = peak > MAX_PEAK ? MAX_PEAK / peak : 1f;
        if (gain < 1f) {
            for (int i = 0; i < frames; i++) {
                mixLeft[i] *= gain;
                mixRight[i] *= gain;
            }
        }
        return new RenderedLoop(mixLeft, mixRight, events, timings, vibrationStarts, bank.length, gain);
    }

    public static double waitDurationMs(Card card) {
        double value = parse(card.value, "WAIT value");
        double numerator = parse(card.numerator, "WAIT numerator");
        double denominator = parse(card.denominator, "WAIT denominator");
        if (value <= 0) throw new IllegalArgumentException("WAIT value must be positive");
        if (numerator < 0) throw new IllegalArgumentException("WAIT numerator cannot be negative");
        if (denominator <= 0) throw new IllegalArgumentException("WAIT denominator must be positive");
        double base;
        if ("BPM".equalsIgnoreCase(card.unit)) base = 60000.0 / value;
        else if ("ms".equalsIgnoreCase(card.unit)) base = value;
        else throw new IllegalArgumentException("WAIT unit must be BPM or ms");
        double duration = base * numerator / denominator;
        if (!Double.isFinite(duration) || duration < 0) throw new IllegalArgumentException("WAIT duration is invalid");
        if (duration > MAX_LOOP_SECONDS * 1000.0) throw new IllegalArgumentException("Single WAIT exceeds 120 seconds");
        return duration;
    }

    private static void check(BooleanSupplier cancelled) {
        if (Thread.currentThread().isInterrupted() || cancelled.getAsBoolean()) {
            throw new CancellationException("Render superseded by a newer project");
        }
    }

    private static double parse(String raw, String label) {
        try {
            double value = Double.parseDouble(raw.trim().replace(',', '.'));
            if (!Double.isFinite(value)) throw new NumberFormatException();
            return value;
        } catch (Exception ignored) {
            throw new IllegalArgumentException(label + " is invalid");
        }
    }
}

