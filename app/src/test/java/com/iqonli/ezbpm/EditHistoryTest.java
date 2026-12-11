package com.iqonli.ezbpm;
import org.junit.Test;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import static org.junit.Assert.*;

public class EditHistoryTest {
    @Test public void editAfterUndoDropsOnlyTheRedoBranch() {
        EditHistory<String> history = new EditHistory<>("initial", 100);
        history.record("add"); history.record("edit"); history.record("delete");
        assertEquals("edit", history.undo()); assertEquals("add", history.undo());
        assertTrue(history.canRedo());
        assertFalse(history.record("add")); assertTrue(history.canRedo());
        history.record("replacement"); assertFalse(history.canRedo());
        assertEquals("add", history.undo()); assertEquals("initial", history.undo());
        assertEquals("initial", history.undo());
        assertEquals("add", history.redo()); assertEquals("replacement", history.redo());
    }
    @Test public void retainsExactlyOneHundredUndoSteps() {
        EditHistory<Integer> history = new EditHistory<>(0, 100);
        for (int i = 1; i <= 150; i++) history.record(i);
        for (int i = 149; i >= 50; i--) assertEquals(Integer.valueOf(i), history.undo());
        assertFalse(history.canUndo());
        for (int i = 51; i <= 150; i++) assertEquals(Integer.valueOf(i), history.redo());
        assertFalse(history.canRedo());
    }
    @Test public void snapshotOwnsParametersOrderIdentityAndTypeMemories() {
        MainActivity.CardItem first = new MainActivity.CardItem(7, true);
        first.samples = new ArrayList<>(Arrays.asList(0, 2)); first.vibration = true;
        MainActivity.CardItem wait = new MainActivity.CardItem(9, false); wait.value = "174";
        LoopSnapshot initial = LoopSnapshot.capture(Arrays.asList(first, wait), first, wait);
        EditHistory<LoopSnapshot> history = new EditHistory<>(initial, 100);
        first.samples.clear(); wait.value = "120";
        history.record(LoopSnapshot.capture(Collections.singletonList(wait), first, wait));
        LoopSnapshot restored = history.undo();
        assertEquals(7, restored.cards().get(0).id());
        assertEquals(Arrays.asList(0, 2), restored.cards().get(0).samples());
        assertTrue(restored.playMemory().vibration()); assertEquals("174", restored.waitMemory().value());
        MainActivity.CardItem copy = restored.cards().get(0).restore(); copy.samples.clear();
        assertEquals(Arrays.asList(0, 2), restored.cards().get(0).samples());
        assertEquals(1, history.redo().cards().size());
    }
    @Test public void equivalentLoopEditorContentDoesNotRequireNewIdentities() {
        MainActivity.CardItem first = new MainActivity.CardItem(1, true);
        MainActivity.CardItem parsed = new MainActivity.CardItem(100, true);
        assertTrue(LoopSnapshot.Card.capture(first).sameContent(LoopSnapshot.Card.capture(parsed)));
        assertNotEquals(LoopSnapshot.Card.capture(first), LoopSnapshot.Card.capture(parsed));
        parsed.vibration = true;
        assertFalse(LoopSnapshot.Card.capture(first).sameContent(LoopSnapshot.Card.capture(parsed)));
    }
    @Test public void setSnapshotsPreserveTypeNameAndExpression() {
        MainActivity.CardItem set = new MainActivity.CardItem(25,false);
        set.set = true; set.name = "tempo"; set.value = "100 + 20";
        LoopSnapshot.Card before = LoopSnapshot.Card.capture(set);
        set.name = "other"; set.value = "80";
        MainActivity.CardItem restored = before.restore();
        assertTrue(restored.set); assertFalse(restored.play);
        assertEquals("tempo",restored.name); assertEquals("100 + 20",restored.value);
        assertFalse(before.sameContent(LoopSnapshot.Card.capture(set)));
    }
}
