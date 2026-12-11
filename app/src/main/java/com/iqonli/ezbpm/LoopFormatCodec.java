package com.iqonli.ezbpm;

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
        public final boolean play, block, vibration;
        public final boolean set;
        public final String name;
        public final String min, max, step;
        public boolean hasRange() { return min != null; }
        public final int sample;
        public final List<Integer> samples;
        public final String value, unit, numerator, denominator;
        private Command(boolean play, boolean block, List<Integer> samples, boolean vibration,
                        String value, String unit, String numerator, String denominator) {
            this(play, block, samples, vibration, value, unit, numerator, denominator, false, "", null, null, null);
        }
        private Command(boolean play, boolean block, List<Integer> samples, boolean vibration,
                        String value, String unit, String numerator, String denominator, boolean set, String name,
                        String min, String max, String step) {
            this.play=play; this.block=block; this.set=set; this.name=name;
            this.min=min; this.max=max; this.step=step;
            ArrayList<Integer> ordered=new ArrayList<>(samples==null?Collections.emptyList():samples);
            Collections.sort(ordered); this.samples=Collections.unmodifiableList(ordered);
            this.sample=ordered.isEmpty()?1:ordered.get(0); this.vibration=vibration;
            this.value=value; this.unit=unit; this.numerator=numerator; this.denominator=denominator;
        }
        public static Command play(String mode,int sample) {
            return play(mode,Collections.singletonList(sample),false);
        }
        public static Command play(String mode,List<Integer> samples,boolean vibration) {
            return new Command(true,"block".equalsIgnoreCase(mode),samples,vibration,null,null,null,null);
        }
        public static Command set(String name, String value) {
            return set(name,value,null,null,null);
        }
        public static Command set(String name, String value, String min, String max, String step) {
            if ((min != null || max != null || step != null) && (min == null || max == null || step == null))
                throw new IllegalArgumentException("min、max、step必须同时提供");
            return new Command(false,false,Collections.emptyList(),false,value,null,null,null,true,name,min,max,step);
        }
        public static Command waitFor(String value,String unit,String numerator,String denominator) {
            return new Command(false,false,Collections.emptyList(),false,value,unit.toLowerCase(Locale.ROOT),numerator,denominator);
        }
    }

    public static final class Parsed {
        public final Format format;
        public final List<Command> commands;

        private Parsed(Format format, List<Command> commands) {
            this.format = format;
            this.commands = Collections.unmodifiableList(new ArrayList<>(commands));
        }
    }

    private LoopFormatCodec() { }

    public static Parsed parse(String source) {
        String text = source == null ? "" : source.trim();
        Format format = text.startsWith("[") || text.startsWith("{") ? Format.JSON : Format.TEXT;
        List<Command> commands = format == Format.JSON ? parseJson(text) : parseText(source == null ? "" : source);
        if (format == Format.JSON) LoopProgram.validate(commands);
        return new Parsed(format, commands);
    }

    /** Switches JSON and line format; each conversion emits the canonical representation. */
    public static String convert(String source) {
        Parsed parsed = parse(source);
        return parsed.format == Format.JSON ? toText(parsed.commands) : toJson(parsed.commands);
    }

    public static String toJson(List<Command> commands) {
        StringBuilder out=new StringBuilder("[");
        for(int i=0;i<commands.size();i++){
            Command c=commands.get(i); if(c==null)throw new IllegalArgumentException("Loop item cannot be null");
            out.append(i==0?"\n":",\n").append("  {\n");
            if(c.set){
                out.append("    \"type\": \"set\",\n")
                    .append("    \"name\": ").append(quote(c.name)).append(",\n")
                    .append("    \"value\": ").append(jsonNumber(c.value));
                if (c.hasRange()) out.append(",\n    \"min\": ").append(jsonNumber(c.min))
                    .append(",\n    \"max\": ").append(jsonNumber(c.max))
                    .append(",\n    \"step\": ").append(jsonNumber(c.step));
                out.append('\n');
            }else if(c.play){
                out.append("    \"type\": \"play\",\n")
                    .append("    \"mode\": ").append(quote(c.block?"block":"await")).append(",\n")
                    .append("    \"samples\": [");
                for(int j=0;j<c.samples.size();j++){if(j>0)out.append(", ");out.append(c.samples.get(j));}
                out.append("],\n").append("    \"vibration\": ").append(c.vibration).append('\n');
            }else{
                out.append("    \"type\": \"wait\",\n")
                    .append("    \"value\": ").append(jsonNumber(c.value)).append(",\n")
                    .append("    \"unit\": ").append(quote(c.unit)).append(",\n")
                    .append("    \"numerator\": ").append(jsonNumber(c.numerator)).append(",\n")
                    .append("    \"denominator\": ").append(jsonNumber(c.denominator)).append('\n');
            }
            out.append("  }");
        }
        if(!commands.isEmpty())out.append('\n');
        return out.append(']').toString();
    }

    public static String toText(List<Command> commands) {
        StringBuilder out=new StringBuilder();
        for(Command c:commands){
            if(out.length()>0)out.append('\n');
            if(c.set){
                out.append("set,").append(c.name).append(',').append(displayNumber(c.value));
                if (c.hasRange()) out.append(',').append(displayNumber(c.min)).append(',')
                    .append(displayNumber(c.max)).append(',').append(displayNumber(c.step));
            }else if(c.play){
                out.append("play,").append(c.block?"block":"await").append(',');
                for(int i=0;i<c.samples.size();i++){if(i>0)out.append('+');out.append(c.samples.get(i));}
                if(c.vibration)out.append('~');
            }else{
                out.append("wait,").append(displayNumber(c.value)).append(',').append(c.unit).append(',')
                    .append(displayNumber(c.numerator)).append(',').append(displayNumber(c.denominator));
            }
        }
        return out.toString();
    }

    private static List<Command> parseJson(String text) {
        final Object root;
        try{root=new JsonParser(text).parse();}
        catch(IllegalArgumentException e){throw new IllegalArgumentException("JSON format invalid:"+e.getMessage(),e);}
        if(!(root instanceof List<?>))throw new IllegalArgumentException("JSON root must be an array");
        List<?> items=(List<?>)root; ArrayList<Command> commands=new ArrayList<>(items.size());
        for(int i=0;i<items.size();i++){
            Object value=items.get(i);if(!(value instanceof Map<?,?>))throw itemError(i,"must be an object");
            Map<String,Object> f=fields((Map<?,?>)value,i);
            String type=string(f.get("type"),i,"type").toLowerCase(Locale.ROOT);
            if("play".equals(type)){
                boolean legacy=f.containsKey("sample")&&!f.containsKey("samples");
                Set<String> expected=legacy?set("type","mode","sample"):set("type","mode","samples");
                if(f.containsKey("vibration"))expected.add("vibration");
                exactFields(f,expected,i);
                String mode=string(f.get("mode"),i,"mode").toLowerCase(Locale.ROOT);
                if(!"await".equals(mode)&&!"block".equals(mode))throw itemError(i,"mode must be await or block");
                List<Integer> samples=legacy?Collections.singletonList(integer(f.get("sample"),i,"sample")):parseSampleArray(f.get("samples"),i);
                validateSamples(samples,i);
                boolean vibration=f.containsKey("vibration") && optionalBoolean(f.get("vibration"),i,"vibration");
                commands.add(Command.play(mode,samples,vibration));
            }else if("set".equals(type)){
                boolean range = f.containsKey("min") || f.containsKey("max") || f.containsKey("step");
                exactFields(f,range ? set("type","name","value","min","max","step") : set("type","name","value"),i);
                commands.add(Command.set(string(f.get("name"),i,"name"), numeric(f.get("value"),i,"value"),
                        range ? numeric(f.get("min"),i,"min") : null,
                        range ? numeric(f.get("max"),i,"max") : null,
                        range ? numeric(f.get("step"),i,"step") : null));
            }else if("wait".equals(type)){
                exactFields(f,set("type","value","unit","numerator","denominator"),i);
                String unit=string(f.get("unit"),i,"unit").toLowerCase(Locale.ROOT);
                if(!"bpm".equals(unit)&&!"ms".equals(unit))throw itemError(i,"unit must be bpm or ms");
                String v=numeric(f.get("value"),i,"value"),n=numeric(f.get("numerator"),i,"numerator"),d=numeric(f.get("denominator"),i,"denominator");
                commands.add(Command.waitFor(v,unit,n,d));
            }else throw itemError(i,"type must be play, wait or set");
        }
        return commands;
    }
    private static List<Integer> parseSampleArray(Object value,int index){
        if(!(value instanceof List<?>))throw itemError(index,"samples must be an array");
        ArrayList<Integer> result=new ArrayList<>();
        for(Object sample:(List<?>)value)result.add(integer(sample,index,"samples item"));
        return result;
    }
    private static void validateSamples(List<Integer> samples,int index){
        if(samples==null)throw itemError(index,"samples must be an array");
        HashSet<Integer> unique=new HashSet<>();
        for(Integer sample:samples){
            if(sample==null||sample<=0)throw itemError(index,"sample numbers must be positive integers");
            if(!unique.add(sample))throw itemError(index,"duplicate sample number "+sample);
        }
    }
    private static boolean optionalBoolean(Object value,int index,String field){
        if(!(value instanceof Boolean))throw itemError(index,field+" must be true or false");
        return (Boolean)value;
    }
    private static List<Command> parseText(String text){
        ArrayList<Command> commands=new ArrayList<>();
        ArrayList<Integer> sourceLines=new ArrayList<>();
        String[] lines=text.split("\\r\\n|\\n|\\r",-1);
        for(int i=0;i<lines.length;i++){
            String line=lines[i].trim();if(line.isEmpty())continue;
            sourceLines.add(i+1);
            String[] parts=line.split(",",-1);for(int j=0;j<parts.length;j++)parts[j]=parts[j].trim();
            String type=parts[0].toLowerCase(Locale.ROOT);
            if("play".equals(type)){
                if(parts.length!=3)throw lineError(i,"PLAY requires type, mode and samples");
                String mode=parts[1].toLowerCase(Locale.ROOT);
                if(!"await".equals(mode)&&!"block".equals(mode))throw lineError(i,"mode must be await or block");
                String encoded=parts[2].trim();boolean vibration=encoded.endsWith("~");
                if(vibration)encoded=encoded.substring(0,encoded.length()-1).trim();

                String[] numbers=encoded.split("\\+",-1);ArrayList<Integer> samples=new ArrayList<>();
                if (!encoded.isEmpty()) for(String n:numbers){if(n.trim().isEmpty())throw lineError(i,"sample number cannot be empty");samples.add(integer(n.trim(),i,"sample"));}
                validateSamples(samples,i);commands.add(Command.play(mode,samples,vibration));
            }else if("set".equals(type)){
                if(parts.length!=3 && parts.length!=6)throw lineError(i,"SET requires type,name,value or type,name,value,min,max,step");
                commands.add(Command.set(parts[1],parts[2],parts.length==6?parts[3]:null,
                        parts.length==6?parts[4]:null,parts.length==6?parts[5]:null));
            }else if("wait".equals(type)){
                if(parts.length!=5)throw lineError(i,"WAIT requires type, value, unit, numerator and denominator");
                String unit=parts[2].toLowerCase(Locale.ROOT);
                if(!"bpm".equals(unit)&&!"ms".equals(unit))throw lineError(i,"unit must be bpm or ms");
                commands.add(Command.waitFor(displayNumber(parts[1]),unit,displayNumber(parts[3]),displayNumber(parts[4])));
            }else throw lineError(i,"type must be play, wait or set");
        }
        try { LoopProgram.validate(commands); }
        catch (IllegalArgumentException invalid) {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("第(\\d+)项").matcher(invalid.getMessage());
            StringBuffer message = new StringBuffer();
            while (m.find()) {
                int index = Integer.parseInt(m.group(1)) - 1;
                m.appendReplacement(message, "第" + sourceLines.get(index) + "行");
            }
            m.appendTail(message);
            throw new IllegalArgumentException(message.toString(), invalid);
        }
        return commands;
    }

    private static Map<String, Object> fields(Map<?, ?> object, int index) {
        HashMap<String, Object> result = new HashMap<>();
        for (Map.Entry<?, ?> entry : object.entrySet()) {
            if (!(entry.getKey() instanceof String)) throw itemError(index, "Field names must be strings");
            String key = (String) entry.getKey();
            String normalized = key.toLowerCase(Locale.ROOT);
            if (result.containsKey(normalized)) throw itemError(index, "Duplicate field " + key);
            result.put(normalized, entry.getValue());
        }
        return result;
    }

    private static void exactFields(Map<String, Object> fields, Set<String> expected, int index) {
        if (!fields.keySet().equals(expected)) {
            HashSet<String> missing = new HashSet<>(expected);
            missing.removeAll(fields.keySet());
            HashSet<String> extra = new HashSet<>(fields.keySet());
            extra.removeAll(expected);
            String message=missing.isEmpty() ? "" : "缺少字段：" + String.join(",",new java.util.TreeSet<>(missing));
            if(!extra.isEmpty())message+=(message.isEmpty()?"":"；") + "多余字段：" + String.join(",",new java.util.TreeSet<>(extra));
            throw itemError(index,message);
        }
    }

    private static Set<String> set(String... values) {
        HashSet<String> result = new HashSet<>();
        Collections.addAll(result, values);
        return result;
    }

    private static String string(Object value, int index, String field) {
        if (!(value instanceof String) || ((String) value).trim().isEmpty())
            throw itemError(index, field + " must be a non-empty string");
        return ((String) value).trim();
    }

    private static String numeric(Object value, int index, String field) {
        if (value instanceof String) {
            String expression = ((String)value).trim();
            if (expression.isEmpty()) throw itemError(index, field + " cannot be empty");
            return displayNumber(expression);
        }
        if (!(value instanceof Number)) throw itemError(index, field + " must be a JSON number or expression string");
        try {
            return number(value.toString());
        } catch (RuntimeException error) {
            throw itemError(index, field + " must be a finite number");
        }
    }

    private static int integer(Object value, int index, String field) {
        try {
            if (!(value instanceof Number)) throw new NumberFormatException();
            return new BigDecimal(value.toString()).intValueExact();
        } catch (RuntimeException error) {
            throw itemError(index, field + " must be an integer");
        }
    }

    private static int integer(String value, int line, String field) {
        try {
            return new BigDecimal(value).intValueExact();
        } catch (RuntimeException error) {
            throw lineError(line, field + " must be an integer");
        }
    }

    private static String jsonNumber(String value) {
        try {
            return number(value);
        } catch (RuntimeException invalid) {
            return quote(value == null ? "" : value.trim());
        }
    }

    private static String quote(String value) {
        StringBuilder out = new StringBuilder("\"");
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"': out.append("\\\""); break;
                case '\\': out.append("\\\\"); break;
                case '\b': out.append("\\b"); break;
                case '\f': out.append("\\f"); break;
                case '\n': out.append("\\n"); break;
                case '\r': out.append("\\r"); break;
                case '\t': out.append("\\t"); break;
                default:
                    if (c < 0x20) out.append(String.format(Locale.ROOT, "\\u%04x", (int) c));
                    else out.append(c);
            }
        }
        return out.append('"').toString();
    }

    private static String displayNumber(String value) {
        if (value == null) return "";
        try {
            return number(value);
        } catch (RuntimeException invalid) {
            return value.trim().replaceAll("\\s+", " ");
        }
    }

    private static String number(String value) {
        BigDecimal decimal = new BigDecimal(value.trim());
        double converted = decimal.doubleValue();
        if (!Double.isFinite(converted) || (decimal.signum() != 0 && converted == 0d))
            throw new NumberFormatException("number is outside finite double range");
        return decimal.stripTrailingZeros().toPlainString();
    }

    private static IllegalArgumentException itemError(int index, String message) {
        return new IllegalArgumentException("第" + (index + 1) + "项：" + message);
    }

    private static IllegalArgumentException lineError(int index, String message) {
        return new IllegalArgumentException("第" + (index + 1) + "行：" + message);
    }

    /** Tolerant parser for pasted drafts; serialized output is always canonical JSON. */
    private static final class JsonParser {
        private final String source;
        private int position;

        JsonParser(String source) {
            this.source = source;
        }

        Object parse() {
            skipWhitespace();
            Object value = readValue();
            skipWhitespace();
            if (position != source.length()) fail("存在多余内容");
            return value;
        }

        private Object readValue() {
            skipWhitespace();
            if (position >= source.length()) fail("缺少值");
            char c = source.charAt(position);
            if (c == '[') return readArray();
            if (c == '{') return readObject();
            if (c == '"' || c == 39) return readString();
            if (c == '-' || isDigit(c)) return readNumber();
            return readBareValue();
        }

        private List<Object> readArray() {
            position++;
            skipWhitespace();
            ArrayList<Object> values = new ArrayList<>();
            if (consume(']')) return values;
            while (true) {
                values.add(readValue());
                skipWhitespace();
                if (consume(']')) return values;
                expect(',');
                skipWhitespace();
                if (consume(']')) return values;
            }
        }

        private Map<String, Object> readObject() {
            position++;
            skipWhitespace();
            HashMap<String, Object> values = new HashMap<>();
            if (consume('}')) return values;
            while (true) {
                String key = peek('"') || peek((char) 39) ? readString() : readBareToken();
                if (key.isEmpty()) fail("对象字段名无效");
                skipWhitespace();
                expect(':');
                Object value = readValue();
                if (values.containsKey(key)) fail("Duplicate field " + key);
                values.put(key, value);
                skipWhitespace();
                if (consume('}')) return values;
                expect(',');
                skipWhitespace();
                if (consume('}')) return values;
            }
        }

        private String readString() {
            char quote = source.charAt(position++);
            StringBuilder value = new StringBuilder();
            while (position < source.length()) {
                char c = source.charAt(position++);
                if (c == quote) return value.toString();
                if (c < 0x20) fail("字符串包含未转义控制字符");
                if (c != '\\') {
                    value.append(c);
                    continue;
                }
                if (position >= source.length()) fail("字符串转义不完整");
                char escaped = source.charAt(position++);
                switch (escaped) {
                    case '"': value.append('"'); break;
                    case 39: value.append((char) 39); break;
                    case '\\': value.append('\\'); break;
                    case '/': value.append('/'); break;
                    case 'b': value.append('\b'); break;
                    case 'f': value.append('\f'); break;
                    case 'n': value.append('\n'); break;
                    case 'r': value.append('\r'); break;
                    case 't': value.append('\t'); break;
                    case 'u':
                        if (position + 4 > source.length()) fail("Unicode转义不完整");
                        int code = 0;
                        for (int i = 0; i < 4; i++) {
                            int digit = Character.digit(source.charAt(position++), 16);
                            if (digit < 0) fail("Unicode转义无效");
                            code = (code << 4) | digit;
                        }
                        value.append((char) code);
                        break;
                    default: fail("字符串转义无效");
                }
            }
            fail("字符串未闭合");
            return "";
        }

        private Object readBareValue() {
            String token = readBareToken();
            if (token.isEmpty()) fail("无法识别的值");
            if ("true".equals(token)) return Boolean.TRUE;
            if ("false".equals(token)) return Boolean.FALSE;
            if ("null".equals(token)) return null;
            return token;
        }

        private String readBareToken() {
            int start = position;
            while (position < source.length()) {
                char c = source.charAt(position);
                if (Character.isWhitespace(c) || c == ',' || c == ']' || c == '}' || c == ':') break;
                position++;
            }
            return source.substring(start, position);
        }

        private BigDecimal readNumber() {
            int start = position;
            consume('-');
            if (consume('0')) {
                if (position < source.length() && isDigit(source.charAt(position))) fail("数字不能有前导零");
            } else {
                if (position >= source.length() || source.charAt(position) < '1' || source.charAt(position) > '9')
                    fail("数字格式无效");
                while (position < source.length() && isDigit(source.charAt(position))) position++;
            }
            if (consume('.')) {
                int fraction = position;
                while (position < source.length() && isDigit(source.charAt(position))) position++;
                if (fraction == position) fail("小数部分不能为空");
            }
            if (position < source.length() && (source.charAt(position) == 'e' || source.charAt(position) == 'E')) {
                position++;
                if (!consume('+')) consume('-');
                int exponent = position;
                while (position < source.length() && isDigit(source.charAt(position))) position++;
                if (exponent == position) fail("指数部分不能为空");
            }
            try {
                return new BigDecimal(source.substring(start, position));
            } catch (NumberFormatException error) {
                fail("数字格式无效");
                return BigDecimal.ZERO;
            }
        }

        private Object readLiteral(String literal, Object value) {
            if (!source.startsWith(literal, position)) fail("字面量无效");
            position += literal.length();
            return value;
        }

        private void skipWhitespace() {
            while (true) {
                while (position < source.length()) {
                    char c = source.charAt(position);
                    if (c == ' ' || c == '\t' || c == '\n' || c == '\r') position++;
                    else break;
                }
                if (source.startsWith("//", position) || (position < source.length() && source.charAt(position) == '#')) {
                    while (position < source.length() && source.charAt(position) != '\n' && source.charAt(position) != '\r') position++;
                    continue;
                }
                if (source.startsWith("/*", position)) {
                    int end = source.indexOf("*/", position + 2);
                    if (end < 0) fail("注释未闭合");
                    position = end + 2;
                    continue;
                }
                return;
            }
        }

        private boolean consume(char expected) {
            if (position < source.length() && source.charAt(position) == expected) {
                position++;
                return true;
            }
            return false;
        }

        private boolean peek(char expected) {
            return position < source.length() && source.charAt(position) == expected;
        }

        private void expect(char expected) {
            if (!consume(expected)) fail("缺少字符：" + expected);
        }

        private void fail(String message) {
            throw new IllegalArgumentException("位置" + (position + 1) + "：" + message);
        }

        private static boolean isDigit(char c) {
            return c >= '0' && c <= '9';
        }
    }
}

