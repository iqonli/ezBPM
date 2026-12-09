package com.iqonli.ezbpm;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Strict loop data with JSON and line-oriented text representations. */
public final class LoopFormatCodec {
    public enum Format { JSON, TEXT }

    public static final class Command {
        public final boolean play, block;
        public final int sample;
        public final String value, unit, numerator, denominator;
        private Command(boolean play, boolean block, int sample, String value, String unit, String numerator, String denominator) {
            this.play=play; this.block=block; this.sample=sample; this.value=value; this.unit=unit;
            this.numerator=numerator; this.denominator=denominator;
        }
        public static Command play(String mode, int sample) {
            return new Command(true, "block".equalsIgnoreCase(mode), sample, null, null, null, null);
        }
        public static Command waitFor(String value, String unit, String numerator, String denominator) {
            return new Command(false, false, 0, value, unit.toLowerCase(Locale.ROOT), numerator, denominator);
        }
    }

    public static final class Parsed {
        public final Format format;
        public final List<Command> commands;
        private Parsed(Format format, List<Command> commands) {
            this.format=format; this.commands=Collections.unmodifiableList(new ArrayList<>(commands));
        }
    }

    private LoopFormatCodec() {}

    public static Parsed parse(String source) {
        String text=source==null?"":source.trim();
        Format format=text.startsWith("[")||text.startsWith("{")?Format.JSON:Format.TEXT;
        return new Parsed(format,format==Format.JSON?parseJson(text):parseText(source==null?"":source));
    }

    public static String convert(String source) {
        Parsed parsed=parse(source);
        return parsed.format==Format.JSON?toText(parsed.commands):toJson(parsed.commands);
    }

    public static String toJson(List<Command> commands) {
        JSONArray array=new JSONArray();
        try {
            for(Command command:commands) {
                JSONObject object=new JSONObject();
                if(command.play) {
                    object.put("type","play"); object.put("mode",command.block?"block":"await"); object.put("sample",command.sample);
                } else {
                    object.put("type","wait"); object.put("value",jsonNumber(command.value)); object.put("unit",command.unit);
                    object.put("numerator",jsonNumber(command.numerator)); object.put("denominator",jsonNumber(command.denominator));
                }
                array.put(object);
            }
            return array.toString(2);
        } catch(JSONException|NumberFormatException error) {
            throw new IllegalArgumentException("无法格式化 Loop："+error.getMessage(),error);
        }
    }

    public static String toText(List<Command> commands) {
        StringBuilder out=new StringBuilder();
        for(Command command:commands) {
            if(out.length()>0)out.append('\n');
            if(command.play)out.append("play,").append(command.block?"block":"await").append(',').append(command.sample);
            else out.append("wait,").append(displayNumber(command.value)).append(',').append(command.unit).append(',')
                    .append(displayNumber(command.numerator)).append(',').append(displayNumber(command.denominator));
        }
        return out.toString();
    }

    private static List<Command> parseJson(String text) {
        try {
            JSONArray array=new JSONArray(text); ArrayList<Command> commands=new ArrayList<>(array.length());
            for(int i=0;i<array.length();i++) {
                Object value=array.get(i);
                if(!(value instanceof JSONObject))throw itemError(i,"必须是对象");
                Map<String,Object> fields=fields((JSONObject)value,i);
                String type=string(fields.get("type"),i,"type").toLowerCase(Locale.ROOT);
                if("play".equals(type)) {
                    exactFields(fields,set("type","mode","sample"),i);
                    String mode=string(fields.get("mode"),i,"mode").toLowerCase(Locale.ROOT);
                    if(!"await".equals(mode)&&!"block".equals(mode))throw itemError(i,"mode 只能是 await 或 block");
                    int sample=integer(fields.get("sample"),i,"sample");
                    if(sample<1||sample>8)throw itemError(i,"sample 必须为 1–8");
                    commands.add(Command.play(mode,sample));
                } else if("wait".equals(type)) {
                    exactFields(fields,set("type","value","unit","numerator","denominator"),i);
                    String unit=string(fields.get("unit"),i,"unit").toLowerCase(Locale.ROOT);
                    if(!"bpm".equals(unit)&&!"ms".equals(unit))throw itemError(i,"unit 只能是 bpm 或 ms");
                    String v=numeric(fields.get("value"),i,"value"), n=numeric(fields.get("numerator"),i,"numerator"), d=numeric(fields.get("denominator"),i,"denominator");
                    validateWait(v,n,d,i);
                    commands.add(Command.waitFor(v,unit,n,d));
                } else throw itemError(i,"type 只能是 play 或 wait");
            }
            return commands;
        } catch(JSONException error) {
            throw new IllegalArgumentException("JSON 格式无效："+error.getMessage(),error);
        }
    }

    private static List<Command> parseText(String text) {
        ArrayList<Command> commands=new ArrayList<>();
        String[] lines=text.split("\\r\\n|\\n|\\r",-1);
        for(int i=0;i<lines.length;i++) {
            String line=lines[i].trim(); if(line.isEmpty())continue;
            String[] parts=line.split(",",-1);
            for(int j=0;j<parts.length;j++)parts[j]=parts[j].trim();
            String type=parts[0].toLowerCase(Locale.ROOT);
            if("play".equals(type)) {
                if(parts.length!=3)throw lineError(i,"PLAY 必须包含 type、mode、sample");
                String mode=parts[1].toLowerCase(Locale.ROOT);
                if(!"await".equals(mode)&&!"block".equals(mode))throw lineError(i,"mode 只能是 await 或 block");
                int sample=integer(parts[2],i,"sample");
                if(sample<1||sample>8)throw lineError(i,"sample 必须为 1–8");
                commands.add(Command.play(mode,sample));
            } else if("wait".equals(type)) {
                if(parts.length!=5)throw lineError(i,"WAIT 必须包含 type、value、unit、numerator、denominator");
                String unit=parts[2].toLowerCase(Locale.ROOT);
                if(!"bpm".equals(unit)&&!"ms".equals(unit))throw lineError(i,"unit 只能是 bpm 或 ms");
                validateWaitLine(parts[1],parts[3],parts[4],i);
                commands.add(Command.waitFor(number(parts[1]),unit,number(parts[3]),number(parts[4])));
            } else throw lineError(i,"type 只能是 play 或 wait");
        }
        return commands;
    }

    private static Map<String,Object> fields(JSONObject object,int index) {
        HashMap<String,Object> result=new HashMap<>();
        java.util.Iterator<String> iterator=object.keys();
        while(iterator.hasNext()) {
            String key=iterator.next(), normalized=key.toLowerCase(Locale.ROOT);
            if(result.containsKey(normalized))throw itemError(index,"存在重复字段 "+key);
            try { result.put(normalized,object.get(key)); }
            catch(JSONException error) { throw itemError(index,"字段 "+key+" 无效"); }
        }
        return result;
    }

    private static void exactFields(Map<String,Object> fields,Set<String> expected,int index) {
        if(!fields.keySet().equals(expected)) {
            HashSet<String> missing=new HashSet<>(expected); missing.removeAll(fields.keySet());
            HashSet<String> extra=new HashSet<>(fields.keySet()); extra.removeAll(expected);
            throw itemError(index,"字段不完整；缺少 "+missing+"，多余 "+extra);
        }
    }

    private static Set<String> set(String... values) {
        HashSet<String> result=new HashSet<>(); Collections.addAll(result,values); return result;
    }

    private static String string(Object value,int index,String field) {
        if(!(value instanceof String)||((String)value).trim().isEmpty())throw itemError(index,field+" 必须是非空字符串");
        return ((String)value).trim();
    }

    private static String numeric(Object value,int index,String field) {
        if(!(value instanceof Number))throw itemError(index,field+" 必须是 JSON 数字");
        try { return number(value.toString()); }
        catch(RuntimeException error) { throw itemError(index,field+" 必须是有限数字"); }
    }

    private static int integer(Object value,int index,String field) {
        try {
            if(!(value instanceof Number))throw new NumberFormatException();
            return new BigDecimal(value.toString()).intValueExact();
        } catch(RuntimeException error) { throw itemError(index,field+" 必须是整数"); }
    }

    private static int integer(String value,int line,String field) {
        try { return new BigDecimal(value).intValueExact(); }
        catch(RuntimeException error) { throw lineError(line,field+" 必须是整数"); }
    }

    private static void validateWait(String value,String numerator,String denominator,int index) {
        try {
            BigDecimal v=new BigDecimal(value), n=new BigDecimal(numerator), d=new BigDecimal(denominator);
            if(v.signum()<=0)throw itemError(index,"value 必须大于 0");
            if(n.signum()<0)throw itemError(index,"numerator 不能小于 0");
            if(d.signum()<=0)throw itemError(index,"denominator 必须大于 0");
        } catch(NumberFormatException error) { throw itemError(index,"value、numerator、denominator 必须是有限数字"); }
    }

    private static void validateWaitLine(String value,String numerator,String denominator,int line) {
        try {
            BigDecimal v=new BigDecimal(value), n=new BigDecimal(numerator), d=new BigDecimal(denominator);
            if(v.signum()<=0)throw lineError(line,"value 必须大于 0");
            if(n.signum()<0)throw lineError(line,"numerator 不能小于 0");
            if(d.signum()<=0)throw lineError(line,"denominator 必须大于 0");
        } catch(NumberFormatException error) { throw lineError(line,"value、numerator、denominator 必须是有限数字"); }
    }

    private static Object jsonNumber(String value) {
        try { return new BigDecimal(number(value)); }
        catch (RuntimeException invalid) { return JSONObject.NULL; }
    }

    private static String displayNumber(String value) {
        if (value == null) return "";
        try { return number(value); }
        catch (RuntimeException invalid) { return value.trim(); }
    }

    private static String number(String value) {
        BigDecimal decimal = new BigDecimal(value.trim());
        double converted = decimal.doubleValue();
        if (!Double.isFinite(converted) || (decimal.signum() != 0 && converted == 0d))
            throw new NumberFormatException("number is outside finite double range");
        return decimal.stripTrailingZeros().toPlainString();
    }
    private static IllegalArgumentException itemError(int index,String message) { return new IllegalArgumentException("第 "+(index+1)+" 项："+message); }
    private static IllegalArgumentException lineError(int index,String message) { return new IllegalArgumentException("第 "+(index+1)+" 行："+message); }
}
