package com.iqonli.ezbpm;

import org.junit.Test;
import java.util.List;
import static org.junit.Assert.*;

public class LoopFormatCodecTest {
    private static final String JSON = "[{\"type\":\"play\",\"mode\":\"await\",\"sample\":1},"
            + "{\"type\":\"play\",\"mode\":\"block\",\"sample\":3},"
            + "{\"type\":\"wait\",\"value\":110.12,\"unit\":\"bpm\",\"numerator\":1,\"denominator\":3}]";

    @Test public void parsesJsonAndLineFormatIntoSameCommands() {
        LoopFormatCodec.Parsed json=LoopFormatCodec.parse(JSON);
        LoopFormatCodec.Parsed text=LoopFormatCodec.parse("PLAY, AWAIT, 1\n play , BLOCK , 3 \n WAIT, 110.12, BPM, 1, 3");
        assertEquals(LoopFormatCodec.Format.JSON,json.format);
        assertEquals(LoopFormatCodec.Format.TEXT,text.format);
        assertEquals(json.commands.size(),text.commands.size());
        assertTrue(json.commands.get(0).play);
        assertFalse(json.commands.get(0).block);
        assertEquals(3,json.commands.get(1).sample);
        assertEquals("110.12",json.commands.get(2).value);
    }

    @Test public void conversionRoundTripProducesCanonicalPrettyJson() {
        String text=LoopFormatCodec.convert(JSON);
        assertEquals("play,await,1\nplay,block,3\nwait,110.12,bpm,1,3",text);
        String formatted=LoopFormatCodec.convert(text);
        assertTrue(formatted.startsWith("[\n  {"));
        assertTrue(formatted.contains("\"numerator\": 1"));
        assertEquals(3,LoopFormatCodec.parse(formatted).commands.size());
    }

    @Test public void twoConversionsNormalizeNonCanonicalJson() {
        String source = "[ { TYPE : 'PLAY', MODE : 'AWAIT', SAMPLE : 1, }, "
                + "{ TYPE : 'WAIT', VALUE : 120.000, UNIT : 'BPM', NUMERATOR : 2.0, "
                + "DENOMINATOR : 4.00, }, ]";
        String text = LoopFormatCodec.convert(source);
        assertEquals("play,await,1\nwait,120,bpm,2,4", text);

        String canonical = LoopFormatCodec.convert(text);
        assertTrue(canonical.startsWith("[\n  {"));
        assertTrue(canonical.contains("\"value\": 120"));
        assertTrue(canonical.contains("\"numerator\": 2"));
        assertTrue(canonical.contains("\"denominator\": 4"));
        assertEquals(canonical, LoopFormatCodec.toJson(LoopFormatCodec.parse(canonical).commands));
    }

    @Test public void acceptsWhitespaceAndCaseButRejectsIncompleteRecords() {
        assertEquals(1,LoopFormatCodec.parse("  PlAy , AwAiT , 8  ").commands.size());
        assertEquals(0,LoopFormatCodec.parse("  \n  ").commands.size());
        assertInvalid("play,await");
        assertInvalid("wait,120,bpm,1");
        assertInvalid("wait,120,bpm,1,0");
        assertInvalid("play,await,9");
        assertInvalid("play,other,1");
    }

    @Test public void jsonRequiresExactCompleteFieldsAndFiniteNumbers() {
        assertInvalid("[{\"type\":\"play\",\"mode\":\"await\"}]");
        assertInvalid("[{\"type\":\"play\",\"mode\":\"await\",\"sample\":1,\"extra\":2}]");
        assertInvalid("[{\"type\":\"wait\",\"value\":\"120\",\"unit\":\"bpm\",\"numerator\":1,\"denominator\":1}]");
        assertInvalid("[{\"type\":\"wait\",\"value\":120,\"unit\":\"bpm\",\"numerator\":1,\"denominator\":0}]");
        assertInvalid("[{\"type\":\"wait\",\"value\":1e9999,\"unit\":\"ms\",\"numerator\":1,\"denominator\":1}]");
    }

    @Test public void rejectsBrokenJsonStructureAfterLenientParsing() {
        assertInvalid("[{type: play, mode: await, sample: 1]");
        assertInvalid("[{type: play, mode: await, sample: 1}] trailing");
    }

    @Test public void rejectsUnderflowAndCaseInsensitiveDuplicateFields() {
        assertInvalid("[{type:'wait',value:1e-9999,unit:'ms',numerator:1,denominator:1}]");
        assertInvalid("[{type:'play',TYPE:'play',mode:'await',sample:1}]");
    }

    @Test public void jsonFieldNamesAndEnumValuesAreCaseInsensitive() {
        List<LoopFormatCodec.Command> commands=LoopFormatCodec.parse("[{\"TYPE\":\"PLAY\",\"MODE\":\"AWAIT\",\"SAMPLE\":2}]").commands;
        assertEquals(2,commands.get(0).sample);
    }

    private static void assertInvalid(String value) {
        try { LoopFormatCodec.parse(value); fail("Expected invalid loop: "+value); }
        catch(IllegalArgumentException expected) { assertNotNull(expected.getMessage()); }
    }
}
