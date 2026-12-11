package com.iqonli.ezbpm;

/** Small, deterministic arithmetic language; never executes Java or script code. */
public final class NumericExpression {
    public interface Variables { double get(String name); }
    private NumericExpression() {}

    public static boolean validName(String name) {
        if (name == null || name.isEmpty()) return false;
        int first = name.codePointAt(0);
        if (first != '_' && !Character.isUnicodeIdentifierStart(first)) return false;
        for (int i = Character.charCount(first); i < name.length();) {
            int c = name.codePointAt(i);
            if (c != '_' && !Character.isUnicodeIdentifierPart(c)) return false;
            i += Character.charCount(c);
        }
        return true;
    }

    /** Rewrites identifier tokens, never substrings or scientific-notation exponents. */
    public static String renameVariable(String expression,String oldName,String newName) {
        if(expression==null || !validName(oldName) || !validName(newName) || oldName.equals(newName))return expression;
        return mapIdentifiers(expression,token->token.equals(oldName)?newName:token);
    }

    public static java.util.Set<String> variables(String expression) {
        java.util.Set<String> names=new java.util.LinkedHashSet<>();
        if(expression!=null)mapIdentifiers(expression,token->{names.add(token);return token;});
        return names;
    }

    private static String mapIdentifiers(String expression,java.util.function.UnaryOperator<String> map) {
        StringBuilder out=new StringBuilder();
        int i=0;
        while(i<expression.length()) {
            int start=i,c=expression.codePointAt(i);
            if((c>='0'&&c<='9') || c=='.') {
                i++;
                while(i<expression.length() && expression.charAt(i)>='0' && expression.charAt(i)<='9')i++;
                if(c!='.' && i<expression.length() && expression.charAt(i)=='.') {
                    i++;
                    while(i<expression.length() && expression.charAt(i)>='0' && expression.charAt(i)<='9')i++;
                }
                if(i<expression.length() && (expression.charAt(i)=='e'||expression.charAt(i)=='E')) {
                    i++;
                    if(i<expression.length() && (expression.charAt(i)=='+'||expression.charAt(i)=='-'))i++;
                    while(i<expression.length() && expression.charAt(i)>='0' && expression.charAt(i)<='9')i++;
                }
                out.append(expression,start,i);
            } else if(c=='_' || Character.isUnicodeIdentifierStart(c)) {
                i+=Character.charCount(c);
                while(i<expression.length()) {
                    c=expression.codePointAt(i);
                    if(c!='_' && !Character.isUnicodeIdentifierPart(c))break;
                    i+=Character.charCount(c);
                }
                String token=expression.substring(start,i);
                out.append(map.apply(token));
            } else {
                i+=Character.charCount(c);out.append(expression,start,i);
            }
        }
        return out.toString();
    }

    public static double evaluate(String expression, Variables variables) {
        if (expression == null || expression.length() > 4096)
            throw new IllegalArgumentException("表达式为空或过长");
        Parser p = new Parser(expression, variables);
        double result = p.sum();
        p.space();
        if (p.pos != expression.length()) throw p.error("存在无法识别的内容");
        return finite(result);
    }

    private static double finite(double value) {
        if (!Double.isFinite(value)) throw new IllegalArgumentException("结果超出有限数值范围");
        return value;
    }

    private static final class Parser {
        final String text;
        final Variables variables;
        int pos, depth;
        Parser(String text, Variables variables) { this.text = text; this.variables = variables; }
        void space() { while (pos < text.length() && Character.isWhitespace(text.charAt(pos))) pos++; }
        boolean take(char c) { space(); if (pos < text.length() && text.charAt(pos) == c) { pos++; return true; } return false; }
        IllegalArgumentException error(String message) { return new IllegalArgumentException(message + "（字符" + (pos + 1) + "）"); }
        double sum() {
            double n = product();
            while (true) {
                if (take('+')) n = finite(n + product());
                else if (take('-')) n = finite(n - product());
                else return n;
            }
        }
        double product() {
            double n = unary();
            while (true) {
                if (take('*')) n = finite(n * unary());
                else if (take('/')) {
                    double d = unary();
                    if (d == 0) throw error("不能除以零");
                    n = finite(n / d);
                } else return n;
            }
        }
        double unary() {
            if (++depth > 128) throw error("表达式嵌套过深");
            try {
                if (take('+')) return unary();
                if (take('-')) return -unary();
                if (take('(')) {
                    double n = sum();
                    if (!take(')')) throw error("缺少右括号");
                    return n;
                }
                space();
                if (pos == text.length()) throw error("缺少数值或变量");
                int start = pos, c = text.codePointAt(pos);
                if (c == '_' || Character.isUnicodeIdentifierStart(c)) {
                    pos += Character.charCount(c);
                    while (pos < text.length()) {
                        c = text.codePointAt(pos);
                        if (c != '_' && !Character.isUnicodeIdentifierPart(c)) break;
                        pos += Character.charCount(c);
                    }
                    return finite(variables.get(text.substring(start, pos)));
                }
                boolean digits = false;
                while (pos < text.length() && digit(text.charAt(pos))) { pos++; digits = true; }
                if (pos < text.length() && text.charAt(pos) == '.') {
                    pos++;
                    while (pos < text.length() && digit(text.charAt(pos))) { pos++; digits = true; }
                }
                if (!digits) throw error("需要数值或变量");
                if (pos < text.length() && (text.charAt(pos) == 'e' || text.charAt(pos) == 'E')) {
                    pos++;
                    if (pos < text.length() && (text.charAt(pos) == '+' || text.charAt(pos) == '-')) pos++;
                    int exponent = pos;
                    while (pos < text.length() && digit(text.charAt(pos))) pos++;
                    if (pos == exponent) throw error("指数不完整");
                }
                try { return finite(Double.parseDouble(text.substring(start, pos))); }
                catch (NumberFormatException invalid) { throw error("非法数字"); }
            } finally { depth--; }
        }
        boolean digit(char c) { return c >= '0' && c <= '9'; }
    }
}
