package com.iqonli.ezbpm;

import org.junit.Test;
import java.util.Arrays;
import java.util.List;
import static org.junit.Assert.*;

public class LoopFormatCodecTest {
    private static final String JSON = "[{\"type\":\"play\",\"mode\":\"await\",\"samples\":[1,3],\"vibration\":true},"
            + "{\"type\":\"play\",\"mode\":\"block\",\"samples\":[2,4,5],\"vibration\":false},"
            + "{\"type\":\"wait\",\"value\":110.12,\"unit\":\"bpm\",\"numerator\":1,\"denominator\":3}]";

    @Test public void parsesJsonAndTextWithMultipleSamplesAndVibration() {
        LoopFormatCodec.Parsed json=LoopFormatCodec.parse(JSON);
        LoopFormatCodec.Parsed text=LoopFormatCodec.parse("PLAY, AWAIT, 1 + 3~\nplay,block,2+4+5\nWAIT,110.12,BPM,1,3");
        assertEquals(LoopFormatCodec.Format.JSON,json.format);
        assertEquals(LoopFormatCodec.Format.TEXT,text.format);
        assertEquals(Arrays.asList(1,3),json.commands.get(0).samples);
        assertTrue(json.commands.get(0).vibration);
        assertEquals(Arrays.asList(1,3),text.commands.get(0).samples);
        assertTrue(text.commands.get(0).vibration);
        assertEquals(Arrays.asList(2,4,5),text.commands.get(1).samples);
        assertFalse(text.commands.get(1).vibration);
        assertEquals("110.12",json.commands.get(2).value);
    }

    @Test public void conversionRoundTripUsesCanonicalFormats() {
        String text=LoopFormatCodec.convert(JSON);
        assertEquals("play,await,1+3~\nplay,block,2+4+5\nwait,110.12,bpm,1,3",text);
        String formatted=LoopFormatCodec.convert(text);
        assertTrue(formatted.contains("\"samples\": [1, 3]"));
        assertTrue(formatted.contains("\"vibration\": true"));
        assertEquals(3,LoopFormatCodec.parse(formatted).commands.size());
    }

    @Test public void oldSingleSampleJsonAndTextRemainCompatible() {
        LoopFormatCodec.Command oldJson=LoopFormatCodec.parse("[{\"type\":\"play\",\"mode\":\"await\",\"sample\":8}]").commands.get(0);
        LoopFormatCodec.Command oldText=LoopFormatCodec.parse("play,block,8").commands.get(0);
        assertEquals(Arrays.asList(8),oldJson.samples);
        assertEquals(Arrays.asList(8),oldText.samples);
        assertFalse(oldJson.vibration);
        assertFalse(oldText.vibration);
    }

    @Test public void sampleCountHasNoEightSlotLimit() {
        LoopFormatCodec.Command command=LoopFormatCodec.parse("play,await,1+3+8+9+27+128~").commands.get(0);
        assertEquals(Arrays.asList(1,3,8,9,27,128),command.samples);
        assertTrue(command.vibration);
    }

    @Test public void twoConversionsNormalizeNonCanonicalJson() {
        String source="[ { TYPE : 'PLAY', MODE : 'AWAIT', SAMPLES : [3, 1], VIBRATION: true, }, "
                + "{ TYPE : 'WAIT', VALUE : 120.000, UNIT : 'BPM', NUMERATOR : 2.0, DENOMINATOR : 4.00, }, ]";
        String text=LoopFormatCodec.convert(source);
        assertEquals("play,await,1+3~\nwait,120,bpm,2,4",text);
        String canonical=LoopFormatCodec.convert(text);
        assertTrue(canonical.contains("\"samples\": [1, 3]"));
        assertTrue(canonical.contains("\"value\": 120"));
    }

    @Test public void acceptsWhitespaceAndCaseButRejectsIncompleteRecords() {
        assertEquals(1,LoopFormatCodec.parse("  PlAy , AwAiT , 8  ").commands.size());
        assertEquals(0,LoopFormatCodec.parse("  \n  ").commands.size());
        assertInvalid("play,await");
        assertInvalid("play,await,1++3");
        assertInvalid("play,await,1+");
        assertInvalid("play,await,1+1");
        assertInvalid("play,await,0");
        assertInvalid("play,await,1.5");
        assertInvalid("wait,120,bpm,1");
        assertInvalid("wait,120,bpm,1,0");
    }

    @Test public void jsonRequiresExactFieldsAndPositiveUniqueSamples() {
        assertInvalid("[{\"type\":\"play\",\"mode\":\"await\",\"samples\":[1,1]}]");
        assertInvalid("[{\"type\":\"play\",\"mode\":\"await\",\"samples\":[0]}]");
        assertInvalid("[{\"type\":\"play\",\"mode\":\"await\",\"samples\":[1.2]}]");
        assertInvalid("[{\"type\":\"play\",\"mode\":\"await\",\"samples\":[1],\"vibration\":\"yes\"}]");
        assertInvalid("[{\"type\":\"play\",\"mode\":\"await\",\"samples\":[1],\"vibration\":null}]");
        assertInvalid("[{\"type\":\"play\",\"mode\":\"await\"}]");
        assertInvalid("[{\"type\":\"play\",\"mode\":\"await\",\"sample\":1,\"extra\":2}]");
    }

    @Test public void jsonFieldNamesAndEnumValuesAreCaseInsensitive() {
        List<LoopFormatCodec.Command> commands=LoopFormatCodec.parse("[{\"TYPE\":\"PLAY\",\"MODE\":\"AWAIT\",\"SAMPLES\":[2,1],\"VIBRATION\":true}]").commands;
        assertEquals(Arrays.asList(1,2),commands.get(0).samples);
    }

    @Test public void vibrationOnlyCardRoundTripsWithoutInventingSamples() {
        LoopFormatCodec.Parsed parsed = LoopFormatCodec.parse("play,await,~");
        assertTrue(parsed.commands.get(0).samples.isEmpty());
        assertTrue(parsed.commands.get(0).vibration);
        assertEquals("play,await,~", LoopFormatCodec.convert(LoopFormatCodec.convert("play,await,~")));
        assertTrue(LoopFormatCodec.parse("play,block,").commands.get(0).samples.isEmpty());
    }

    private static void assertInvalid(String value) {
        try { LoopFormatCodec.parse(value); fail("Expected invalid loop: "+value); }
        catch(IllegalArgumentException expected) { assertNotNull(expected.getMessage()); }
    }
}

