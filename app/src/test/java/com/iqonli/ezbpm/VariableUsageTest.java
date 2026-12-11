package com.iqonli.ezbpm;

import org.junit.Test;
import java.util.*;
import static org.junit.Assert.*;

public class VariableUsageTest {
    private Set<Long> used(String source) {
        List<LoopFormatCodec.Command> commands=LoopFormatCodec.parse(source).commands;
        List<Long> ids=new ArrayList<>();
        for(int i=0;i<commands.size();i++)ids.add(100L+i);
        return VariableUsage.usedCardIds(commands,ids);
    }
    @Test public void followsForwardAndTransitiveReferences() {
        assertEquals(new HashSet<>(Arrays.asList(101L,102L)),used(
                "wait,tempo,bpm,1,1\nset,tempo,base+20\nset,base,100\nset,unused,tempo+10"));
    }
    @Test public void ignoresUnusedChainsAndSliderBounds() {
        assertTrue(used("set,a,120\nset,b,a,0,a*2,1\nwait,120,bpm,1,1").isEmpty());
        assertEquals(Collections.singleton(101L),used(
                "set,bounds,240\nset,tempo,120,0,bounds,1\nwait,tempo,bpm,1,1"));
    }
    @Test public void includesWaitFractionVariablesAndUnicodeNames() {
        assertEquals(new HashSet<>(Arrays.asList(100L,101L,102L)),used(
                "set,速度,120\nset,分子,1\nset,分母,2\nwait,速度,bpm,分子,分母"));
    }
    @Test public void distinguishesWholeNamesAndScientificExponents() {
        assertEquals(Collections.singleton(100L),used(
                "set,e,2\nset,E,3\nset,e1,4\nwait,1e3+2E-3+e,ms,1,1"));
        assertTrue(used("set,tempo,120\nplay,block,1").isEmpty());
    }
}
