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

    @Test public void saveAndLoadPreservesStereoChannels() throws Exception {
        File directory = Files.createTempDirectory("ezbpm-stereo").toFile();
        try {
            float[] left = new float[]{.1f, .2f, .3f};
            float[] right = new float[]{-.4f, -.5f, -.6f};
            PcmSampleStore.save(directory, 0, new PcmSample(left, right, "Stereo"));
            PcmSample loaded = PcmSampleStore.load(directory, 0, "unused");
            assertArrayEquals(left, loaded.left, 0f);
            assertArrayEquals(right, loaded.right, 0f);
        } finally {
            deleteRecursively(directory);
        }
    }

    @Test public void sampleSlotsAreNotLimitedToEight() throws Exception {
        File directory = Files.createTempDirectory("ezbpm-pcm-dynamic").toFile();
        try {
            PcmSampleStore.save(directory, 127, new PcmSample(new float[]{.2f, -.3f}, "Sample 128"));
            PcmSample loaded = PcmSampleStore.load(directory, 127, "ignored");
            assertNotNull(loaded);
            assertEquals("Sample 128", loaded.name);
            assertArrayEquals(new float[]{.2f, -.3f}, loaded.mono, 0f);
            PcmSampleStore.delete(directory, 127);
            assertNull(PcmSampleStore.load(directory, 127, "ignored"));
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


    @Test public void deleteRemovesSlotCacheAndAllInterruptedTemporaryFiles() throws Exception {
        File dir=Files.createTempDirectory("ezbpm-delete").toFile();
        try{
            PcmSampleStore.save(dir,0,new PcmSample(new float[]{.1f},"custom"));
            File cacheDir=new File(dir,"audio-samples");
            File orphan= new File(cacheDir,"slot-1.pcm123456.tmp");
            assertTrue(orphan.createNewFile());
            PcmSampleStore.delete(dir,0);
            assertNull(PcmSampleStore.load(dir,0,"Kick"));
            assertFalse(orphan.exists());
        }finally{deleteRecursively(dir);}
    }

    @Test public void cacheKeepsItsOwnNameAndTruncationMetadata() throws Exception {
        File dir=Files.createTempDirectory("ezbpm-meta").toFile();
        try{
            PcmSampleStore.save(dir,0,new PcmSample(new float[]{.1f},"new import",true));
            PcmSample loaded=PcmSampleStore.load(dir,0,"stale project name");
            assertEquals("new import",loaded.name);assertTrue(loaded.truncated);
        }finally{deleteRecursively(dir);}
    }
    @Test public void failedSaveDoesNotDestroyThePreviousCache() throws Exception {
        File dir=Files.createTempDirectory("ezbpm-atomic").toFile();
        try{
            PcmSampleStore.save(dir,0,new PcmSample(new float[]{.1f},"valid"));
            Thread.currentThread().interrupt();
            try{PcmSampleStore.save(dir,0,new PcmSample(new float[]{.9f},"cancelled"));fail();}catch(java.io.InterruptedIOException expected){}
            finally{Thread.interrupted();}
            assertEquals("valid",PcmSampleStore.load(dir,0,"unused").name);
        }finally{deleteRecursively(dir);}
    }
    @Test public void concurrentWritesAreWholeFiles() throws Exception {
        File dir=Files.createTempDirectory("ezbpm-concurrent").toFile();
        java.util.concurrent.atomic.AtomicReference<Throwable> error=new java.util.concurrent.atomic.AtomicReference<>();
        try{
            Runnable writer=()->{try{for(int i=0;i<20;i++)PcmSampleStore.save(dir,0,new PcmSample(new float[]{.1f,.2f},Thread.currentThread().getName()));}catch(Throwable e){error.set(e);}};
            Thread a=new Thread(writer,"a"),b=new Thread(writer,"b");a.start();b.start();a.join();b.join();
            assertNull(error.get());assertEquals(2,PcmSampleStore.load(dir,0,"unknown").frameCount());
        }finally{deleteRecursively(dir);}
    }
    private static void deleteRecursively(File file) {
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) for (File child : children) deleteRecursively(child);
        }
        file.delete();
    }
}
