package com.iqonli.ezbpm;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

record LoopSnapshot(List<LoopSnapshot.Card> cards, Card playMemory, Card waitMemory) {
    record Card(long id, boolean play, List<Integer> samples, boolean block, boolean vibration,
                String unit, String value, String numerator, String denominator) {
        Card { samples = Collections.unmodifiableList(new ArrayList<>(samples)); }
        static Card capture(MainActivity.CardItem item) {
            return item == null ? null : new Card(item.id, item.play, item.samples, item.block, item.vibration,
                    item.unit, item.value, item.numerator, item.denominator);
        }
        MainActivity.CardItem restore() {
            MainActivity.CardItem item = new MainActivity.CardItem(id, play);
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
