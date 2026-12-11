package com.iqonli.ezbpm;

import org.junit.Test;
import java.util.List;
import static org.junit.Assert.*;

public class LoopProgramTest {
    @Test public void forwardGlobalReferencesAndSetDependenciesResolve() {
        List<LoopFormatCodec.Command> commands = LoopFormatCodec.parse(
                "wait,tempo * 2,bpm,1,division\nset,division,4\nset,tempo,base + 20\nset,base,100").commands;
        LoopProgram program = new LoopProgram(commands);
        assertEquals(120,program.variable("tempo"),0);
        LoopFormatCodec.Command wait = program.resolveWait(commands.get(0));
        assertEquals(240,Double.parseDouble(wait.value),0);
        assertEquals(4,Double.parseDouble(wait.denominator),0);
        assertEquals("tempo * 2",commands.get(0).value); // raw expression never overwritten
    }
    @Test public void globalErrorsAreRejectedEvenInUnusedDefinitions() {
        for (String source : new String[]{
                "set,a,b\nset,b,a", "set,a,a", "set,a,1\nset,a,2", "set,a,missing",
                "set,1a,2", "set,a,1/0", "set,a,1e309", "wait,missing,bpm,1,1",
                "wait,120,bpm,1,2-2", "wait,-1,ms,1,1", "wait,120,bpm,-1,1"}) {
            try { LoopFormatCodec.parse(source); fail("Accepted: " + source); }
            catch (IllegalArgumentException expected) { assertNotNull(expected.getMessage()); }
        }
    }
    @Test public void namesAreCaseSensitiveAndHaveNoReservedWords() {
        LoopProgram program = new LoopProgram(LoopFormatCodec.parse("set,if,2\nset,IF,3\nset,class,if+IF").commands);
        assertEquals(5,program.variable("class"),0);
    }
    @Test public void formatRoundTripPreservesExpressionsOrderAndSamples() {
        String source = "wait,tempo * 2,bpm,1,4\nplay,await,1+3~\nset,tempo,100 + 20";
        String json = LoopFormatCodec.convert(source);
        assertTrue(json.contains("\"value\": \"tempo * 2\""));
        assertTrue(json.contains("\"samples\": [1, 3]"));
        assertEquals(source,LoopFormatCodec.convert(json));
        assertEquals("wait,120,bpm,1,1",LoopFormatCodec.convert(
                "[{\"type\":\"wait\",\"value\":\"120\",\"unit\":\"bpm\",\"numerator\":\"1\",\"denominator\":1}]"));
    }
    @Test public void sampleFieldsStillRejectExpressionsAndVariables() {
        for (String source : new String[]{"play,await,tempo\nset,tempo,1", "play,await,2*2",
                "[{\"type\":\"play\",\"mode\":\"await\",\"samples\":[\"1+2\"]}]"}) {
            try { LoopFormatCodec.parse(source); fail("Changed Sample syntax: " + source); }
            catch (IllegalArgumentException expected) { assertNotNull(expected.getMessage()); }
        }
    }
    @Test public void unusedSetCanBeZeroOrNegativeButWaitStillHasConstraints() {
        LoopFormatCodec.parse("set,zero,0\nset,offset,-2\nwait,120,bpm,zero,1");
    }
    @Test public void textDiagnosticsUseOriginalLineNumbers() {
        try { LoopFormatCodec.parse("\n\nset,a,missing"); fail("undefined variable accepted"); }
        catch (IllegalArgumentException expected) { assertTrue(expected.getMessage().contains("第3行")); }
    }
    @Test public void compactCycleErrorKeepsOneLocationAndTheWholeChain() {
        try { LoopFormatCodec.parse("set,a,b+1\nset,b,a+1"); fail("cycle accepted"); }
        catch(IllegalArgumentException expected) {
            assertEquals("第2行：循环引用：a→b→a",expected.getMessage());
        }
        try { LoopFormatCodec.parse("set,a,a+1"); fail("self-reference accepted"); }
        catch(IllegalArgumentException expected) {
            assertEquals("第1行：循环引用：a→a",expected.getMessage());
        }
    }
}
