package com.iqonli.ezbpm;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;

/** Decimal grid. Manual values are never clamped or quantized by this class. */
public final class SliderRange {
    public static final int MAX_INTERVALS = 10000;
    private final BigDecimal min, max, step;
    public final int intervals;

    public SliderRange(double min, double max, double step) {
        if (!Double.isFinite(min) || !Double.isFinite(max) || !Double.isFinite(step))
            throw new IllegalArgumentException("MIN/MAX/STEP 必须是有限数");
        this.min = decimal(min); this.max = decimal(max); this.step = decimal(step);
        BigDecimal span = this.max.subtract(this.min);
        if (span.signum() <= 0) throw new IllegalArgumentException("MIN 必须小于 MAX");
        if (this.step.signum() <= 0 || this.step.compareTo(span) > 0)
            throw new IllegalArgumentException("STEP 必须大于零且不超过 MAX−MIN");
        BigDecimal count=span.divide(this.step,0,RoundingMode.FLOOR);
        if (count.compareTo(BigDecimal.valueOf(MAX_INTERVALS)) > 0)
            throw new IllegalArgumentException("滑动区间最多允许 10000 个步长，请增大 STEP");
        intervals = count.intValueExact();
    }
    private static BigDecimal decimal(double value) {
        return new BigDecimal(Double.toString(value),MathContext.DECIMAL64);
    }
    public String valueAt(int index) {
        int bounded = Math.max(0, Math.min(intervals,index));
        return min.add(step.multiply(BigDecimal.valueOf(bounded))).stripTrailingZeros().toPlainString();
    }
    public int indexOf(double value) {
        if (value <= min.doubleValue()) return 0;
        if (value >= max.doubleValue()) return intervals;
        return Math.max(0,Math.min(intervals,decimal(value).subtract(min).divide(step,0,RoundingMode.HALF_UP).intValue()));
    }
    public boolean outside(double value) { return value < min.doubleValue() || value > max.doubleValue(); }
}
