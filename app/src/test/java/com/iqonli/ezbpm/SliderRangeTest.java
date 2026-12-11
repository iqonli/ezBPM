package com.iqonli.ezbpm;

import org.junit.Test;
import java.util.List;
import static org.junit.Assert.*;

public class SliderRangeTest {
    @Test public void decimalStepsAndUnalignedMaximumStayOnTheGrid() {
        SliderRange r=new SliderRange(0,1,.1);
        assertEquals("0.3",r.valueAt(3));assertEquals(10,r.intervals);
        r=new SliderRange(0,10,3);assertEquals(3,r.intervals);assertEquals("9",r.valueAt(3));
        r=new SliderRange(-1,1,.5);assertEquals("-0.5",r.valueAt(1));
    }
    @Test public void manualValuesAreNotModifiedAndThumbIsClamped() {
        SliderRange r=new SliderRange(0,10,1);
        assertEquals(2,r.indexOf(1.5));assertEquals(0,r.indexOf(-5));assertEquals(10,r.indexOf(99));
        assertTrue(r.outside(-5));assertFalse(r.outside(1.5));
    }
    @Test public void invalidRangesAndTooManyStepsFail() {
        for(double[] bad:new double[][]{{1,1,1},{2,1,1},{0,10,0},{0,10,-1},{0,10,11},{0,1,.00001},{0,Double.POSITIVE_INFINITY,1}}) {
            try{new SliderRange(bad[0],bad[1],bad[2]);fail("Accepted invalid range");}
            catch(IllegalArgumentException expected){assertNotNull(expected.getMessage());}
        }
        assertEquals(10000,new SliderRange(0,1,.0001).intervals);
        assertEquals(10000,new SliderRange(0,10000.5,1).intervals);
    }
    @Test public void setRangeRoundTripsWithExpressionsAndNoNewCommandType() {
        String text="set,tempo,base + 20,0,base * 2,1\nset,base,100";
        String json=LoopFormatCodec.convert(text);
        assertTrue(json.contains("\"type\": \"set\""));assertFalse(json.contains("\"type\": \"slide\""));
        assertTrue(json.contains("\"min\": 0"));assertEquals(text,LoopFormatCodec.convert(json));
        List<LoopFormatCodec.Command> c=LoopFormatCodec.parse(text).commands;
        LoopProgram p=new LoopProgram(c);assertEquals(120,p.variable("tempo"),0);
        assertEquals("200",p.range(c.get(0)).valueAt(200));
    }
    @Test public void expressionsAndOutOfRangeValuesArePreservedUntilDragging() {
        List<LoopFormatCodec.Command> c=LoopFormatCodec.parse("set,x,100 + 20,0,10,1").commands;
        LoopProgram p=new LoopProgram(c);
        assertEquals("100 + 20",c.get(0).value);assertEquals(120,p.variable("x"),0);
        assertTrue(p.range(c.get(0)).outside(p.variable("x")));
        assertEquals("10",p.range(c.get(0)).valueAt(10));
    }
    @Test public void partialBoundsAndSelfDependentControlsAreRejected() {
        String[] invalid={"set,x,1,0,10","set,x,1,x,10,1","set,x,1,0,y,1\nset,y,x+10",
                "set,x,1,0,10,0","set,x,1,0,10,1/0",
                "[{\"type\":\"set\",\"name\":\"x\",\"value\":1,\"min\":0}]"};
        for(String text:invalid) {
            try{LoopFormatCodec.parse(text);fail("Accepted invalid controls: "+text);}
            catch(IllegalArgumentException expected){assertNotNull(expected.getMessage());}
        }
    }
    @Test public void brokenDependentBoundsDoNotDisableTheControllingSlider() {
        List<LoopFormatCodec.Command> c=java.util.Arrays.asList(
                LoopFormatCodec.Command.set("a","20","0","30","1"),
                LoopFormatCodec.Command.set("b","5","a","10","1"));
        LoopProgram editing=new LoopProgram(c);
        assertEquals(20,editing.range(c.get(0)).indexOf(editing.variable("a")));
        try{editing.range(c.get(1));fail("Invalid dependent range accepted");}
        catch(IllegalArgumentException expected){assertNotNull(expected.getMessage());}
        try{LoopProgram.validate(c);fail("Invalid full program accepted");}
        catch(IllegalArgumentException expected){assertNotNull(expected.getMessage());}
    }
}
