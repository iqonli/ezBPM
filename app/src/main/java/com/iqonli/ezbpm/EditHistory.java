package com.iqonli.ezbpm;
import java.util.ArrayList;
import java.util.Objects;

/** Each immutable snapshot is one complete edit. */
final class EditHistory<T> {
    private final ArrayList<T> states = new ArrayList<>();
    private final int limit;
    private int cursor;
    EditHistory(T initial, int limit) {
        if (limit < 1) throw new IllegalArgumentException("History limit must be positive");
        this.limit = limit; states.add(Objects.requireNonNull(initial));
    }
    T current() { return states.get(cursor); }
    boolean canUndo() { return cursor > 0; }
    boolean canRedo() { return cursor + 1 < states.size(); }
    boolean record(T state) {
        Objects.requireNonNull(state);
        if (state.equals(current())) return false;
        states.subList(cursor + 1, states.size()).clear(); states.add(state); cursor++;
        if (states.size() > limit + 1) { states.remove(0); cursor--; }
        return true;
    }
    T undo() { if (canUndo()) cursor--; return current(); }
    T redo() { if (canRedo()) cursor++; return current(); }
}
