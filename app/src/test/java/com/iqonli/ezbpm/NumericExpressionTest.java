package com.iqonli.ezbpm;

import org.junit.Test;
import static org.junit.Assert.*;

public class NumericExpressionTest {
    private double eval(String text) {
        return NumericExpression.evaluate(text, name -> {
            if (name.equals("tempo")) return 120;
            if (name.equals("if")) return 2;
            throw new IllegalArgumentException("undefined: " + name);
        });
    }
    @Test public void precedenceParenthesesSignsAndFractionalDivision() {
        assertEquals(14,eval("2 + 3 * 4"),0);
        assertEquals(20,eval("(2 + 3) * 4"),0);
        assertEquals(.5,eval("1 / 2"),0);
        assertEquals(-3,eval("-(1 + 2)"),0);
        assertEquals(3,eval("1--2"),0);
        assertEquals(1,eval("8/4/2"),0);
    }
    @Test public void variablesKeywordsDecimalsAndScientificNotation() {
        assertEquals(60,eval("tempo / if"),0);
        assertEquals(.25,eval(".5 * 5e-1"),0);
        assertEquals(1000,eval("1E+3"),0);
        assertTrue(NumericExpression.validName("class"));
        assertTrue(NumericExpression.validName("_tempo1"));
        assertTrue(NumericExpression.validName("速度"));
        assertFalse(NumericExpression.validName("1tempo"));
        assertFalse(NumericExpression.validName("a-b"));
        assertFalse(NumericExpression.validName("$tempo"));
        assertFalse(NumericExpression.validName(""));
    }
    @Test public void malformedOrUnsafeExpressionsAreRejected() {
        for (String text : new String[]{"", "1+", "(1+2", "2(3)", "1,5", "1/0", "0/0", "1e309", "1e+", "a=1", "sin(1)", "2**3", "undefined"}) {
            try { eval(text); fail("Accepted: " + text); }
            catch (IllegalArgumentException expected) { assertNotNull(expected.getMessage()); }
        }
    }
    @Test public void nestingIsBounded() {
        try { eval("(".repeat(150)+"1"+")".repeat(150)); fail("unbounded nesting"); }
        catch (IllegalArgumentException expected) { assertTrue(expected.getMessage().contains("嵌套")); }
    }
}
