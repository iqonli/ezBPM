package com.iqonli.ezbpm;

import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class ToastMessagesTest {
    @Test public void removesSpacesAtChineseEnglishAndNumberBoundaries() {
        assertEquals("已载入Sample1", ToastMessages.compact("已载入Sample 1"));
        assertEquals("Sample1已截取前15秒", ToastMessages.compact("Sample 1 已截取前 15 秒"));
        assertEquals("试听失败：File not found", ToastMessages.compact("试听失败： File not found"));
    }

    @Test public void preservesSpacesInsideEnglishPhrases() {
        assertEquals("Audio preview failed", ToastMessages.compact("Audio preview failed"));
        assertEquals("File not found", ToastMessages.compact("File not found"));
    }
}
