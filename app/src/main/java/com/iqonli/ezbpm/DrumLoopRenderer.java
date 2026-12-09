package com.iqonli.ezbpm;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;

/** Converts the ordered PLAY/WAIT card sequence into one complete, cyclic mono PCM buffer. */
public final class DrumLoopRenderer {
    public static final int SAMPLE_RATE = PcmSample.SAMPLE_RATE;
    public static final int MAX_LOOP_SECONDS = 120;
    public static final int MIN_LOOP_MILLISECONDS = 20;
    public static final int MIN_LOOP_FRAMES = SAMPLE_RATE * MIN_LOOP_MILLISECONDS / 1000;
    public static final int MAX_LOOP_FRAMES = SAMPLE_RATE * MAX_LOOP_SECONDS;
    private static final float EVENT_GAIN = 0.85f;
    private static final float MAX_PEAK = 0.98f;

    private DrumLoopRenderer() {}

    public static final class Card {
        public final boolean play;
        public final int sampleIndex;
        public final boolean block;
        public final String unit;
        public final String value;
        public final String numerator;
        public final String denominator;

        public Card(boolean play, int sampleIndex, boolean block,
                    String unit, String value, String numerator, String denominator) {
            this.play = play;
            this.sampleIndex = sampleIndex;
            this.block = block;
            this.unit = unit == null ? "BPM" : unit;
            this.value = value == null ? "" : value;
            this.numerator = numerator == null ? "" : numerator;
            this.denominator = denominator == null ? "" : denominator;
        }
    }

    public static final class RenderedLoop {
        public final float[] mono;
        public final int frameCount;
        public final int sampleRate;
        public final double durationMs;

        private RenderedLoop(float[] mono) {
            this.mono = mono;
            this.frameCount = mono.length;
            this.sampleRate = SAMPLE_RATE;
            this.durationMs = mono.length * 1000.0 / SAMPLE_RATE;
        }
    }

    private static final class Event {
        final long startFrame;
        final PcmSample sample;
        Event(long startFrame, PcmSample sample) {
            this.startFrame = startFrame;
            this.sample = sample;
        }
    }

    public static RenderedLoop render(List<Card> cards, PcmSample[] sampleBank) {
        return render(cards, sampleBank, () -> false);
    }

    public static RenderedLoop render(List<Card> cards, PcmSample[] sampleBank, BooleanSupplier cancelled) {
        checkCancelled(cancelled);
        if (cards == null || cards.isEmpty()) {
            throw new IllegalArgumentException("卡片序列为空");
        }
        if (sampleBank == null || sampleBank.length != 8) {
            throw new IllegalArgumentException("音色库必须包含 8 个槽位");
        }

        ArrayList<Event> events = new ArrayList<>();
        double timelineFrames = 0;
        long cursor = 0;

        for (int index = 0; index < cards.size(); index++) {
            checkCancelled(cancelled);
            Card card = cards.get(index);
            if (card == null) throw new IllegalArgumentException("第 " + (index + 1) + " 张卡片无效");

            if (card.play) {
                if (card.sampleIndex < 0 || card.sampleIndex >= sampleBank.length) {
                    throw new IllegalArgumentException("第 " + (index + 1) + " 张 PLAY 音色编号无效");
                }
                PcmSample sample = sampleBank[card.sampleIndex];
                if (sample == null || sample.frameCount() == 0) {
                    throw new IllegalArgumentException("音色 " + (card.sampleIndex + 1) + " 尚未准备好");
                }
                events.add(new Event(cursor, sample));
                if (card.block) timelineFrames += sample.frameCount();
            } else {
                double waitMs = waitDurationMs(card);
                timelineFrames += waitMs * SAMPLE_RATE / 1000.0;
            }

            if (!Double.isFinite(timelineFrames) || timelineFrames > MAX_LOOP_FRAMES + 0.000001) throw new IllegalArgumentException("循环超过 120 秒");
            cursor = Math.round(timelineFrames);
            if (cursor > MAX_LOOP_FRAMES) {
                throw new IllegalArgumentException("循环超过 120 秒，请缩短 WAIT 或 BLOCK 音频");
            }
        }

        if (cursor <= 0) {
            throw new IllegalArgumentException("循环时长为 0，至少需要一个有效 WAIT 或 BLOCK");
        }
        if (cursor < MIN_LOOP_FRAMES) {
            throw new IllegalArgumentException("循环时长不能短于 20 ms");
        }
        if (cursor > Integer.MAX_VALUE) throw new IllegalArgumentException("循环过长");

        int loopFrames = (int) cursor;
        float[] mix = new float[loopFrames];

        for (Event event : events) {
            int destination = (int) (event.startFrame % loopFrames);
            float[] source = event.sample.mono;
            for (int i = 0; i < source.length; i++) {
                if ((i & 4095) == 0) checkCancelled(cancelled);
                mix[destination] += source[i] * EVENT_GAIN;
                destination++;
                if (destination == loopFrames) destination = 0;
            }
        }

        float peak = 0;
        for (float value : mix) {
            if (!Float.isFinite(value)) throw new IllegalArgumentException("混音产生了非有限数值");
            peak = Math.max(peak, Math.abs(value));
        }
        if (peak > MAX_PEAK) {
            float gain = MAX_PEAK / peak;
            for (int i = 0; i < mix.length; i++) mix[i] *= gain;
        }

        return new RenderedLoop(mix);
    }

    public static double waitDurationMs(Card card) {
        double value = parse(card.value, "WAIT 数值");
        double numerator = parse(card.numerator, "WAIT 分子");
        double denominator = parse(card.denominator, "WAIT 分母");
        if (value <= 0) throw new IllegalArgumentException("WAIT 数值必须大于 0");
        if (numerator < 0) throw new IllegalArgumentException("WAIT 分子不能小于 0");
        if (denominator <= 0) throw new IllegalArgumentException("WAIT 分母必须大于 0");

        double baseMs;
        if ("BPM".equalsIgnoreCase(card.unit)) {
            baseMs = 60000.0 / value;
        } else if ("ms".equalsIgnoreCase(card.unit)) {
            baseMs = value;
        } else {
            throw new IllegalArgumentException("WAIT 单位只能是 BPM 或 ms");
        }

        double duration = baseMs * numerator / denominator;
        if (!Double.isFinite(duration) || duration < 0) {
            throw new IllegalArgumentException("WAIT 时长无效");
        }
        if (duration > MAX_LOOP_SECONDS * 1000.0) {
            throw new IllegalArgumentException("单个 WAIT 超过 120 秒");
        }
        return duration;
    }

    private static void checkCancelled(BooleanSupplier cancelled) {
        if (Thread.currentThread().isInterrupted() || cancelled.getAsBoolean()) throw new CancellationException("渲染已被更新的工程取代");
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
