package com.iqonli.ezbpm;

import org.junit.Test;
import java.io.File;
import java.nio.file.Files;
import static org.junit.Assert.*;

public class PcmSampleStoreTest {
    @Test public void saveAndLoadRoundTripsPcm() throws Exception {
        File directory = Files.createTempDirectory("ezbpm-pcm").toFile();
        try {
            float[] data = new float[]{-0.9f, -0.25f, 0f, 0.5f, 0.9f};
            PcmSampleStore.save(directory, 2, new PcmSample(data, "Rim"));
            PcmSample loaded = PcmSampleStore.load(directory, 2, "Rim");
            assertNotNull(loaded);
            assertEquals("Rim", loaded.name);
            assertArrayEquals(data, loaded.mono, 0.000001f);
        } finally {
            deleteRecursively(directory);
        }
    }

    @Test public void missingCacheReturnsNull() throws Exception {
        File directory = Files.createTempDirectory("ezbpm-pcm-empty").toFile();
        try {
            assertNull(PcmSampleStore.load(directory, 0, "Kick"));
        } finally {
            deleteRecursively(directory);
        }
    }

    private static void deleteRecursively(File file) {
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) for (File child : children) deleteRecursively(child);
        }
        file.delete();
    }
}
