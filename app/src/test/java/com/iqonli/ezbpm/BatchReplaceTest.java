package com.iqonli.ezbpm;

import org.junit.Test;
import java.util.Arrays;
import static org.junit.Assert.*;

public class BatchReplaceTest {
    @Test public void playSampleSetIsOneExactState() {
        MainActivity.CardItem card = new MainActivity.CardItem(1, true);
        card.samples.clear();
        card.samples.addAll(Arrays.asList(0, 2));
        MainActivity.BatchSpec match = new MainActivity.BatchSpec();
        match.samples.addAll(Arrays.asList(2, 0));
        assertTrue(MainActivity.matchesBatch(card, match));
        match.samples.clear();
        match.samples.add(0);
        assertFalse(MainActivity.matchesBatch(card, match));
        match.samples.clear();
        assertTrue(MainActivity.matchesBatch(card, match));
    }

    @Test public void playModeAndVibrationFiltersAreIndependentTriStateFields() {
        MainActivity.CardItem card = new MainActivity.CardItem(1, true);
        card.block = true;
        card.vibration = true;
        MainActivity.BatchSpec match = new MainActivity.BatchSpec();
        assertTrue(MainActivity.matchesBatch(card, match));
        match.mode = 0;
        assertFalse(MainActivity.matchesBatch(card, match));
        match.mode = 1;
        assertTrue(MainActivity.matchesBatch(card, match));
        match.vibrationEnabled = true;
        match.vibrationValue = false;
        assertFalse(MainActivity.matchesBatch(card, match));
        match.vibrationValue = true;
        assertTrue(MainActivity.matchesBatch(card, match));
    }

    @Test public void playReplacementLeavesEmptyFieldsUntouched() {
        MainActivity.CardItem card = new MainActivity.CardItem(1, true);
        card.samples.clear();
        card.samples.addAll(Arrays.asList(0, 2));
        card.block = false;
        card.vibration = false;
        MainActivity.BatchSpec replacement = new MainActivity.BatchSpec();
        assertFalse(MainActivity.applyBatchReplacement(card, replacement));
        assertEquals(Arrays.asList(0, 2), card.samples);
        assertFalse(card.block);
        assertFalse(card.vibration);
        replacement.samples.addAll(Arrays.asList(1, 3));
        replacement.mode = 1;
        replacement.vibrationEnabled = true;
        replacement.vibrationValue = true;
        assertTrue(MainActivity.applyBatchReplacement(card, replacement));
        assertEquals(Arrays.asList(1, 3), card.samples);
        assertTrue(card.block);
        assertTrue(card.vibration);
    }

    @Test public void waitMatchingUsesNumericEqualityAndReplacementPreservesEmptyFields() {
        MainActivity.CardItem card = new MainActivity.CardItem(2, false);
        card.value = "120.0";
        card.unit = "BPM";
        card.numerator = "2";
        card.denominator = "4";
        MainActivity.BatchSpec match = new MainActivity.BatchSpec();
        match.play = false;
        match.value = "120";
        match.unit = "bpm";
        match.numerator = "2.00";
        match.denominator = "4.0";
        assertTrue(MainActivity.matchesBatch(card, match));
        match.value = "121";
        assertFalse(MainActivity.matchesBatch(card, match));

        MainActivity.BatchSpec replacement = new MainActivity.BatchSpec();
        replacement.play = false;
        replacement.value = "174";
        replacement.unit = "ms";
        replacement.denominator = "3";
        assertTrue(MainActivity.applyBatchReplacement(card, replacement));
        assertEquals("174", card.value);
        assertEquals("ms", card.unit);
        assertEquals("2", card.numerator);
        assertEquals("3", card.denominator);
    }

    @Test public void batchSpecNeverMatchesOrReplacesTheOtherCardType() {
        MainActivity.CardItem play = new MainActivity.CardItem(1, true);
        MainActivity.BatchSpec wait = new MainActivity.BatchSpec();
        wait.play = false;
        assertFalse(MainActivity.matchesBatch(play, wait));
        assertFalse(MainActivity.applyBatchReplacement(play, wait));
    }
}
