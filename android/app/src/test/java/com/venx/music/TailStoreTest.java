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

    @Test public void moreRowsForTheSameSelectionAreAppendedBehindTheOnesHeld() {
        TailStore<String> store = new TailStore<>();
        store.setGeneration(3);
        store.accept(rows(2), 3);
        assertEquals(2, store.remaining());
        assertTrue(store.append(rows(2), 3));
        assertEquals(4, store.remaining());
        assertEquals("the first chunk covers both batches", 4, store.take(0, 20).size());
        assertFalse("a stale generation cannot add rows", store.append(rows(2), 2));
    }

    @Test public void aNewOrderReplacesWhatIsStillWaiting() {
        TailStore<String> store = new TailStore<>();
        store.setGeneration(4);
        store.accept(rows(3), 4);
        store.take(0, 1);                       // one row already went into the timeline
        assertTrue(store.accept(rows(2), 4));   // the rest is replaced with the new order
        assertEquals(2, store.remaining());
    }

    // ---- VX-044: the full queue and the tail must not both own the same rows ----

    @Test public void aTailIsNotAppendedAfterTheWholeQueueLanded() {
        TailStore<String> store = new TailStore<>();
        store.setGeneration(9);
        assertTrue(store.accept(rows(4), 9));   // a tail was handed over first
        assertEquals(4, store.remaining());
        // Then the full queue landed: the timeline is the queue, so those four rows are
        // already in it. Before this, nothing said so and they were appended again at the
        // end of the queue, which is a duplicate track rather than an error.
        store.markAuthoritative(9);
        assertEquals(0, store.remaining());
        assertTrue(store.take(0, 20).isEmpty());
        assertTrue(store.isAuthoritative(9));
    }

    @Test public void aLateTailForAnAuthoritativeSelectionIsAcceptedAsNothingToDo() {
        TailStore<String> store = new TailStore<>();
        store.setGeneration(9);
        store.markAuthoritative(9);
        // Accepted, not refused: a refusal would make the page append the rows itself,
        // which is the same duplicate from the other side.
        assertTrue(store.accept(rows(4), 9));
        assertTrue(store.append(rows(2), 9));
        assertEquals(0, store.remaining());
        assertTrue(store.take(0, 20).isEmpty());
    }

    @Test public void aTailThatLandsAfterThePageTookOverIsRefused() {
        TailStore<String> store = new TailStore<>();
        store.setGeneration(12);
        // The page's call expired, it took the continuation back and appended the rows
        // itself. The call then landed late: storing those rows too would put every one
        // of them in the timeline twice.
        store.markPageOwned(12);
        assertFalse(store.accept(rows(5), 12));
        assertFalse(store.append(rows(5), 12));
        assertEquals(0, store.remaining());
        assertTrue(store.isPageOwned(12));
    }

    @Test public void aReHandAfterThePageAppendedTakesOwnershipBack() {
        TailStore<String> store = new TailStore<>();
        store.setGeneration(14);
        assertTrue(store.accept(rows(6), 14));
        store.markPageOwned(14);            // a top-up ran, so the page is appending
        assertFalse("new rows for the same continuation are refused",
                store.append(rows(2), 14));
        // A shuffle or a repeat change sends a replacement, and that is the page handing
        // the continuation back. Refusing it left the phone playing the old order with
        // nothing on screen to say so - the regression this test exists for.
        assertTrue(store.replace(rows(4), 14));
        assertEquals(4, store.remaining());
        // The mark stays: a setTail that expired and then landed must still be refused,
        // or the pre-shuffle rows would be appended behind the post-shuffle ones.
        assertTrue(store.isPageOwned(14));
        assertFalse(store.accept(rows(5), 14));
    }

    @Test public void aGenerationThatComesRoundAgainIsNotStillPageOwned() {
        TailStore<String> store = new TailStore<>();
        store.setGeneration(15);
        store.markPageOwned(15);
        store.setGeneration(15);            // a reloaded page reusing the counter
        assertFalse(store.isPageOwned(15));
        assertTrue(store.accept(rows(3), 15));
        assertEquals(3, store.remaining());
    }

    @Test public void aFailedAppendReleasesThePageOwnedMark() {
        TailStore<String> store = new TailStore<>();
        store.setGeneration(16);
        store.markPageOwned(16);
        store.clearPageOwned(16);           // addMediaItems threw: nothing was appended
        assertTrue(store.accept(rows(3), 16));
        assertEquals(3, store.remaining());
    }

    @Test public void thePageOwningOneSelectionDoesNotAffectTheNext() {
        TailStore<String> store = new TailStore<>();
        store.setGeneration(12);
        store.markPageOwned(12);
        store.setGeneration(13);
        assertTrue(store.accept(rows(3), 13));
        assertEquals(3, store.remaining());
    }

    @Test public void aNewSelectionIsNotAuthoritative() {
        TailStore<String> store = new TailStore<>();
        store.setGeneration(9);
        store.markAuthoritative(9);
        store.setGeneration(10);
        assertFalse(store.isAuthoritative(10));
        assertTrue(store.accept(rows(3), 10));
        assertEquals(3, store.remaining());
    }

    // ---- VX-045: a consumed prefix must not be kept for the session ----

    @Test public void theConsumedPrefixIsFreedOnceItIsWorthFreeing() {
        TailStore<String> store = new TailStore<>();
        store.setGeneration(2);
        store.accept(rows(600), 2);
        int taken = 0;
        while (taken < 600) {
            List<String> chunk = store.take(0, 20);
            assertFalse("the store ran out early", chunk.isEmpty());
            taken += chunk.size();
        }
        assertEquals(0, store.remaining());
        // A trim must not move the cursor wrongly: what was taken plus what is left must
        // still add up to the 600 rows that were accepted.
        assertEquals(600, taken + store.remaining());
        // Every row has gone into the timeline. At 0.2.263 all 600 were still held, one
        // MediaItem each, for the rest of the session; the consumed prefix is now freed
        // once it is worth freeing.
        assertTrue("held " + store.heldRows() + " rows after consuming all 600",
                store.heldRows() <= 256);
        // And what is left is still the right rows in order.
        TailStore<String> ordered = new TailStore<>();
        ordered.setGeneration(3);
        ordered.accept(rows(300), 3);
        for (int i = 0; i < 280; i += 20) ordered.take(0, 20);
        assertEquals(Arrays.asList("row-280", "row-281"), ordered.take(0, 2));
    }
}
