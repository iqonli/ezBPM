package com.iqonli.ezbpm;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

record LoopSnapshot(List<LoopSnapshot.Card> cards, Card playMemory, Card waitMemory) {
    record Card(long id, boolean play, List<Integer> samples, boolean block, boolean vibration,
                String unit, String value, String numerator, String denominator, boolean set, String name, boolean slide, String min, String max, String step) {
        Card { samples = Collections.unmodifiableList(new ArrayList<>(samples)); }
        static Card capture(MainActivity.CardItem item) {
            return item == null ? null : new Card(item.id, item.play, item.samples, item.block, item.vibration,
                    item.unit, item.value, item.numerator, item.denominator, item.set, item.name, item.slide, item.min, item.max, item.step);
        }
        boolean sameContent(Card other) {
            if (other == null) return false;
            return new Card(0, play, samples, block, vibration, unit, value, numerator, denominator, set, name, slide, min, max, step)
                    .equals(new Card(0, other.play, other.samples, other.block, other.vibration,
                            other.unit, other.value, other.numerator, other.denominator, other.set, other.name, other.slide, other.min, other.max, other.step));
        }
        MainActivity.CardItem restore() {
            MainActivity.CardItem item = new MainActivity.CardItem(id, play);
            item.set = set; item.name = name; item.slide=slide; item.min=min; item.max=max; item.step=step;
            item.samples = new ArrayList<>(samples); item.block = block; item.vibration = vibration;
            item.unit = unit; item.value = value; item.numerator = numerator; item.denominator = denominator;
            return item;
        }
    }
    LoopSnapshot { cards = Collections.unmodifiableList(new ArrayList<>(cards)); }
    static LoopSnapshot capture(List<MainActivity.CardItem> cards, MainActivity.CardItem play, MainActivity.CardItem wait) {
        ArrayList<Card> saved = new ArrayList<>();
        for (MainActivity.CardItem card : cards) saved.add(Card.capture(card));
        return new LoopSnapshot(saved, Card.capture(play), Card.capture(wait));
    }
}
