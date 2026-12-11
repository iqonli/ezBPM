package com.iqonli.ezbpm;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Resolves every SET globally before evaluating numeric parameters. */
public final class LoopProgram {
    private final Map<String, String> definitions = new LinkedHashMap<>();
    private final Map<String, Integer> locations = new HashMap<>();
    private final Map<String, Double> values = new HashMap<>();
    private final Set<String> visiting = new LinkedHashSet<>();

    public LoopProgram(List<LoopFormatCodec.Command> commands) {
        for (int i = 0; i < commands.size(); i++) {
            LoopFormatCodec.Command c = commands.get(i);
            if (!c.set) continue;
            if (!NumericExpression.validName(c.name)) throw error(i, "变量名无效");
            if (definitions.containsKey(c.name))
                throw error(i, "重复定义：" + c.name + "（第" + (locations.get(c.name) + 1) + "项）");
            definitions.put(c.name, c.value); locations.put(c.name, i);
        }
        for (String name : definitions.keySet()) variable(name);
    }

    public double evaluate(String expression) { return NumericExpression.evaluate(expression, this::variable); }

    public double variable(String name) {
        if (values.containsKey(name)) return values.get(name);
        if (!definitions.containsKey(name)) throw new IllegalArgumentException("未定义变量：" + name);
        if (visiting.contains(name)) throw new IllegalArgumentException("循环引用：" + String.join("→", visiting) + "→" + name);
        if (visiting.size() >= 128) throw new IllegalArgumentException("变量依赖过深");
        visiting.add(name);
        try {
            double value = evaluate(definitions.get(name));
            values.put(name, value); return value;
        } catch (IllegalArgumentException invalid) {
            if (invalid instanceof LocatedError) throw invalid;
            throw error(locations.get(name), invalid.getMessage());
        } finally { visiting.remove(name); }
    }

    public LoopFormatCodec.Command resolveWait(LoopFormatCodec.Command command) {
        double value = field(command.value, "value");
        double n = field(command.numerator, "numerator"), d = field(command.denominator, "denominator");
        if (value <= 0) throw new IllegalArgumentException("value必须大于零");
        if (n < 0) throw new IllegalArgumentException("numerator不能小于零");
        if (d <= 0) throw new IllegalArgumentException("denominator必须大于零");
        double ms = ("bpm".equalsIgnoreCase(command.unit) ? 60000.0 / value : value) * n / d;
        if (!Double.isFinite(ms)) throw new IllegalArgumentException("WAIT时长超出有限数值范围");
        return LoopFormatCodec.Command.waitFor(Double.toString(value), command.unit, Double.toString(n), Double.toString(d));
    }

    private double field(String expression, String label) {
        try { return evaluate(expression); }
        catch (IllegalArgumentException invalid) { throw new IllegalArgumentException(label + "：" + invalid.getMessage()); }
    }

    public SliderRange range(LoopFormatCodec.Command command) {
        return new SliderRange(control(command.min,command.name,0), control(command.max,command.name,0),
                control(command.step,command.name,0));
    }

    private double control(String expression, String owner, int depth) {
        if (depth > 128) throw new IllegalArgumentException("滑动条参数依赖过深");
        return NumericExpression.evaluate(expression, name -> {
            if (name.equals(owner)) throw new IllegalArgumentException("MIN/MAX/STEP不能依赖当前变量：" + owner);
            if (!definitions.containsKey(name)) throw new IllegalArgumentException("未定义变量：" + name);
            return control(definitions.get(name),owner,depth+1);
        });
    }

    public static LoopProgram validate(List<LoopFormatCodec.Command> commands) {
        LoopProgram program = new LoopProgram(commands);
        for (int i = 0; i < commands.size(); i++) {
            LoopFormatCodec.Command c = commands.get(i);
            try {
                if (c.hasRange()) program.range(c);
                else if (!c.play && !c.set) program.resolveWait(c);
            } catch (IllegalArgumentException invalid) { throw error(i, invalid.getMessage()); }
        }
        return program;
    }

    private static final class LocatedError extends IllegalArgumentException {
        LocatedError(String message) { super(message); }
    }

    private static IllegalArgumentException error(int index, String message) {
        return new LocatedError("第" + (index + 1) + "项：" + message);
    }
}
