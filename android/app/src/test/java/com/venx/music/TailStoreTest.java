package com.venx.music;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Test;

/**
 * The wiring that decides whether a tail is appended: a fresh one lands, a superseded
 * one cannot, and a chunk is taken only when the timeline runs short.
 */
public class TailStoreTest {

    private static List<String> rows(int n) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < n; i++) out.add("row-" + i);
        return out;
    }

    @Test public void aFreshTailIsAppended() {
        TailStore<String> store = new TailStore<>();
        store.setGeneration(7);                 // the selection the page just made
        assertTrue(store.accept(rows(40), 7));
        assertEquals(40, store.remaining());
        assertEquals(Arrays.asList("row-0", "row-1"), store.take(0, 2));
        assertEquals(38, store.remaining());
    }

    @Test public void aSupersededTailNeverLands() {
        TailStore<String> store = new TailStore<>();
        store.setGeneration(8);                 // he has moved on
        assertFalse(store.accept(rows(40), 7));
        assertEquals(0, store.remaining());
        assertTrue(store.take(0, 20).isEmpty());
    }

    @Test public void aTailAcceptedBeforeTheSelectionChangesIsDroppedWhenTaken() {
        TailStore<String> store = new TailStore<>();
        store.setGeneration(3);
        assertTrue(store.accept(rows(10), 3));
        store.setGeneration(4);                 // a newer selection arrived afterwards
        assertEquals(0, store.remaining());
        assertTrue(store.take(0, 5).isEmpty());
    }

    @Test public void nothingIsTakenWhileTheTimelineIsLongEnough() {
        TailStore<String> store = new TailStore<>();
        store.setGeneration(1);
        store.accept(rows(10), 1);
        assertTrue(store.take(9, 20).isEmpty());
        assertEquals(10, store.remaining());
        assertEquals(10, store.take(5, 20).size());
    }

    @Test public void theTailRunsOutCleanly() {
        TailStore<String> store = new TailStore<>();
        store.setGeneration(1);
        store.accept(rows(3), 1);
        assertEquals(3, store.take(0, 20).size());
        assertTrue(store.take(0, 20).isEmpty());
    }
}
