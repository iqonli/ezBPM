package com.iqonli.ezbpm;

import org.junit.Test;
import java.io.File;
import java.nio.file.Files;
import static org.junit.Assert.*;

public class StorageTest {
    @Test public void cacheCleaningPreservesSiblingProjectAndSamples() throws Exception {
        File root = Files.createTempDirectory("ezbpm-storage").toFile();
        try {
            File files = new File(root, "files"); assertTrue(files.mkdir());
            File sample = new File(files, "sample.pcm");
            Files.write(sample.toPath(), new byte[]{1, 2, 3});
            File cache = new File(root, "cache"); assertTrue(cache.mkdir());
            File nested = new File(cache, "nested"); assertTrue(nested.mkdir());
            Files.write(new File(nested, "temp").toPath(), new byte[]{4, 5});
            assertEquals(2L, SettingsActivity.size(cache));
            assertTrue(SettingsActivity.clearContents(cache));
            assertTrue(cache.isDirectory());
            assertEquals(0L, SettingsActivity.size(cache));
            assertArrayEquals(new byte[]{1, 2, 3}, Files.readAllBytes(sample.toPath()));
        } finally {
            SettingsActivity.clearContents(root);
            assertTrue(root.delete());
        }
    }
}
