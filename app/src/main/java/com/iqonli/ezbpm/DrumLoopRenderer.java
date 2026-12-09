package com.iqonli.ezbpm;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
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
        public final boolean play;
        public final int sampleIndex;
        public final boolean block;
        public final String unit, value, numerator, denominator;

        public Card(boolean play, int sampleIndex, boolean block, String unit, String value,
                    String numerator, String denominator) {
            this(-1L, play, sampleIndex, block, unit, value, numerator, denominator);
        }

        public Card(long id, boolean play, int sampleIndex, boolean block, String unit, String value,
                    String numerator, String denominator) {
            this.id = id;
            this.play = play;
            this.sampleIndex = sampleIndex;
            this.block = block;
            this.unit = unit == null ? "BPM" : unit;
            this.value = value == null ? "" : value;
            this.numerator = numerator == null ? "" : numerator;
            this.denominator = denominator == null ? "" : denominator;
        }
    }

    private static final class Event {
        final long start;
        final int slot;
        final PcmSample sample;
        Event(long start, int slot, PcmSample sample) {
            this.start = start;
            this.slot = slot;
            this.sample = sample;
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
        /** Compatibility mono view; playback uses the preserved left/right buffers. */
        public final float[] mono;
        public final float[] left;
        public final float[] right;
        public final int frameCount, sampleRate;
        public final double durationMs;
        private final List<Event> events;
        private final List<Timing> timings;
        private final float masterGain;
        private final float[][] scratch = new float[8][METER_WINDOW_FRAMES];

        private RenderedLoop(float[] left, float[] right, List<Event> events,
                             List<Timing> timings, float masterGain) {
            this.left = left;
            this.right = right;
            this.mono = new float[left.length];
            for (int i = 0; i < left.length; i++) mono[i] = (left[i] + right[i]) * .5f;
            this.frameCount = left.length;
            this.sampleRate = SAMPLE_RATE;
            this.durationMs = left.length * 1000.0 / SAMPLE_RATE;
            this.events = Collections.unmodifiableList(new ArrayList<>(events));
            this.timings = Collections.unmodifiableList(new ArrayList<>(timings));
            this.masterGain = masterGain;
        }

        public synchronized void sampleRmsAt(int frame, float[] output) {
            if (output == null || output.length < 8) {
                throw new IllegalArgumentException("响度输出数组必须有 8 个槽位");
            }
            Arrays.fill(output, 0f);
            int start = Math.floorMod(frame, frameCount);
            for (int s = 0; s < 8; s++) Arrays.fill(scratch[s], 0f);
            for (Event event : events) {
                int eventStart = (int) (event.start % frameCount);
                float[] source = event.sample.mono;
                float[] target = scratch[event.slot];
                for (int i = 0; i < METER_WINDOW_FRAMES; i++) {
                    int sourceIndex = (start + i) % frameCount - eventStart;
                    if (sourceIndex < 0) sourceIndex += frameCount;
                    for (int j = sourceIndex; j < source.length; j += frameCount) {
                        target[i] += source[j] * EVENT_GAIN * masterGain;
                    }
                }
            }
            for (int s = 0; s < 8; s++) {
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
    }

    public static RenderedLoop render(List<Card> cards, PcmSample[] bank) {
        return render(cards, bank, () -> false);
    }

    public static RenderedLoop render(List<Card> cards, PcmSample[] bank, BooleanSupplier cancelled) {
        check(cancelled);
        if (bank == null || bank.length != 8) throw new IllegalArgumentException("音色库必须包含 8 个槽位");
        if (cards == null) throw new IllegalArgumentException("卡片序列无效");
        if (cards.isEmpty()) {
            float[] silence = new float[MIN_LOOP_FRAMES];
            return new RenderedLoop(silence, silence.clone(),
                    Collections.emptyList(), Collections.emptyList(), 1f);
        }

        ArrayList<Event> events = new ArrayList<>();
        ArrayList<Timing> timings = new ArrayList<>();
        ArrayList<Long> pendingAwaits = new ArrayList<>();
        double timeline = 0;
        long cursor = 0, firstGroupStart = -1, firstGroupDuration = 0;

        for (int i = 0; i < cards.size(); i++) {
            check(cancelled);
            Card card = cards.get(i);
            if (card == null) throw new IllegalArgumentException("第 " + (i + 1) + " 张卡片无效");
            long start = cursor;
            if (card.play) {
                if (card.sampleIndex < 0 || card.sampleIndex >= bank.length) {
                    throw new IllegalArgumentException("第 " + (i + 1) + " 张 PLAY 音色编号无效");
                }
                PcmSample sample = bank[card.sampleIndex];
                if (sample == null || sample.frameCount() == 0) {
                    throw new IllegalArgumentException("音色 " + (card.sampleIndex + 1) + " 尚未准备好");
                }
                events.add(new Event(cursor, card.sampleIndex, sample));
                if (!card.block) {
                    pendingAwaits.add(card.id);
                    continue;
                }
                timeline += sample.frameCount();
            } else {
                timeline += waitDurationMs(card) * SAMPLE_RATE / 1000.0;
            }
            if (!Double.isFinite(timeline) || timeline > MAX_LOOP_FRAMES + .000001) {
                throw new IllegalArgumentException("循环超过 120 秒");
            }
            cursor = Math.round(timeline);
            if (cursor > MAX_LOOP_FRAMES) {
                throw new IllegalArgumentException("循环超过 120 秒，请缩短 WAIT 或 BLOCK 音频");
            }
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

        if (cursor <= 0) throw new IllegalArgumentException("循环时长为 0，至少需要一个有效 WAIT 或 BLOCK");
        if (cursor < MIN_LOOP_FRAMES) throw new IllegalArgumentException("循环时长不能短于 20 ms");
        for (Long id : pendingAwaits) timings.add(new Timing(id, firstGroupStart, firstGroupDuration));

        int frames = (int) cursor;
        float[] mixLeft = new float[frames];
        float[] mixRight = new float[frames];
        for (Event event : events) {
            int destination = (int) (event.start % frames);
            for (int i = 0; i < event.sample.frameCount(); i++) {
                if ((i & 4095) == 0) check(cancelled);
                mixLeft[destination] += event.sample.left[i] * EVENT_GAIN;
                mixRight[destination] += event.sample.right[i] * EVENT_GAIN;
                if (++destination == frames) destination = 0;
            }
        }

        float peak = 0;
        for (int i = 0; i < frames; i++) {
            if (!Float.isFinite(mixLeft[i]) || !Float.isFinite(mixRight[i])) {
                throw new IllegalArgumentException("混音产生了非有限数值");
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
        return new RenderedLoop(mixLeft, mixRight, events, timings, gain);
    }

    public static double waitDurationMs(Card card) {
        double value = parse(card.value, "WAIT 数值");
        double numerator = parse(card.numerator, "WAIT 分子");
        double denominator = parse(card.denominator, "WAIT 分母");
        if (value <= 0) throw new IllegalArgumentException("WAIT 数值必须大于 0");
        if (numerator < 0) throw new IllegalArgumentException("WAIT 分子不能小于 0");
        if (denominator <= 0) throw new IllegalArgumentException("WAIT 分母必须大于 0");
        double base;
        if ("BPM".equalsIgnoreCase(card.unit)) base = 60000.0 / value;
        else if ("ms".equalsIgnoreCase(card.unit)) base = value;
        else throw new IllegalArgumentException("WAIT 单位只能是 BPM 或 ms");
        double duration = base * numerator / denominator;
        if (!Double.isFinite(duration) || duration < 0) throw new IllegalArgumentException("WAIT 时长无效");
        if (duration > MAX_LOOP_SECONDS * 1000.0) throw new IllegalArgumentException("单个 WAIT 超过 120 秒");
        return duration;
    }

    private static void check(BooleanSupplier cancelled) {
        if (Thread.currentThread().isInterrupted() || cancelled.getAsBoolean()) {
            throw new CancellationException("渲染已被更新的工程取代");
        }
    }

    private static double parse(String raw, String label) {
        try {
            double value = Double.parseDouble(raw.trim().replace(',', '.'));
            if (!Double.isFinite(value)) throw new NumberFormatException();
            return value;
        } catch (Exception ignored) {
            throw new IllegalArgumentException(label + "无效");
        }
    }
}
