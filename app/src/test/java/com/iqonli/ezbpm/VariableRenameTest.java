package com.iqonli.ezbpm;

import org.junit.Test;
import java.util.Arrays;
import static org.junit.Assert.*;

public class VariableRenameTest {
    @Test public void renameMatchesWholeUnicodeIdentifiersAndKeepsFormatting() {
        assertEquals("速度2 + a1 + _a + A",NumericExpression.renameVariable("a + a1 + _a + A","a","速度2"));
        assertEquals("bpm*2",NumericExpression.renameVariable("速度*2","速度","bpm"));
        assertEquals("1e3+2E-3+tempo",NumericExpression.renameVariable("1e3+2E-3+e","e","tempo"));
    }
    @Test public void scansAllNumericFieldsWithoutChangingDefinitionsOrSamples() {
        MainActivity.CardItem set=new MainActivity.CardItem(1,false);
        set.set=true;set.name="a";set.value="a+1";set.min="a-2";set.max="a*2";set.step="a/10";
        MainActivity.CardItem wait=new MainActivity.CardItem(2,false);
        wait.value="a";wait.numerator="a+1";wait.denominator="a*2";
        MainActivity.CardItem play=new MainActivity.CardItem(3,true);play.value="a";
        assertTrue(MainActivity.renameVariableReferences(Arrays.asList(set,wait,play),"a","b",false));
        assertEquals("a",wait.value);
        assertTrue(MainActivity.renameVariableReferences(Arrays.asList(set,wait,play),"a","b",true));
        assertEquals("a",set.name);assertEquals("b+1",set.value);assertEquals("b-2",set.min);
        assertEquals("b*2",set.max);assertEquals("b/10",set.step);
        assertEquals("b",wait.value);assertEquals("b+1",wait.numerator);assertEquals("b*2",wait.denominator);
        assertEquals("a",play.value);assertEquals(Arrays.asList(0),play.samples);
    }
    @Test public void noReferenceOrInvalidNamesDoNotOfferReplacement() {
        MainActivity.CardItem c=new MainActivity.CardItem(1,false);c.value="aa+1";
        assertFalse(MainActivity.renameVariableReferences(Arrays.asList(c),"a","b",false));
        assertEquals("a+1",NumericExpression.renameVariable("a+1","a","1b"));
    }
}
