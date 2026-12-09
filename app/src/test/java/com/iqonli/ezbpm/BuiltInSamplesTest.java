package com.iqonli.ezbpm;

import org.junit.Test;
import static org.junit.Assert.*;

public class BuiltInSamplesTest {
    @Test public void eightSlotsMapToTheUploadedOriginalFiles() {
        assertEquals(8, BuiltInSamples.NAMES.length);
        assertArrayEquals(new String[]{
                "1_kick.wav", "2_clap.wav", "3_snare.wav", "4_chat.wav",
                "5_ohat.wav", "6_hihat.wav", "7_ride.wav", "8_crash.wav"
        }, BuiltInSamples.FILES);
        assertEquals("Kick", BuiltInSamples.NAMES[0]);
        assertEquals("Clap", BuiltInSamples.NAMES[1]);
        assertEquals("Crash", BuiltInSamples.NAMES[7]);
    }

    @Test public void stripsOnlyTheInvalidWaveWrapperAroundOggPayload() {
        byte[] payload = new byte[]{'O','g','g','S',1,2,3,4,5};
        byte[] wrapped = new byte[54 + payload.length];
        wrapped[0] = 'R'; wrapped[1] = 'I'; wrapped[2] = 'F'; wrapped[3] = 'F';
        System.arraycopy(payload, 0, wrapped, 54, payload.length);
        assertArrayEquals(payload, BuiltInSamples.extractAudioPayload(wrapped));
    }

    @Test public void validPcmWaveIsKeptByteForByte() {
        byte[] wav = new byte[]{'R','I','F','F',1,2,3,4,'W','A','V','E',9,8,7};
        assertArrayEquals(wav, BuiltInSamples.extractAudioPayload(wav));
    }

    @Test public void oldDefaultNamesMigrateBySlot() {
        assertTrue(BuiltInSamples.isDefaultNameForSlot(1, "Snare"));
        assertTrue(BuiltInSamples.isDefaultNameForSlot(4, "Clap"));
        assertFalse(BuiltInSamples.isDefaultNameForSlot(4, "My custom clap"));
    }
}
