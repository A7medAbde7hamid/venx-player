package com.venx.music;

import java.util.ArrayList;
import java.util.List;

/**
 * The rows the page handed over beyond the first window, and which selection they
 * belong to.
 *
 * The whole point is the generation check: a tail mapped while he was on one album
 * must never be appended behind another one. That check has to happen where the rows
 * are actually taken, not where they are sent, because the sending side cannot know
 * what landed in between. Plain Java, so the fresh-versus-superseded behaviour is
 * tested rather than argued about.
 */
public final class TailStore<T> {

    /** How many consumed rows to keep before the dropped prefix is freed. */
    private static final int TRIM_AT = 256;

    private final List<T> rows = new ArrayList<>();
    private int cursor = 0;
    private int generation = 0;      // the selection now playing
    private int tailGeneration = -1; // the selection these rows belong to
    // The selection whose whole queue is already in the timeline. Nothing is waiting for
    // it, and a tail that arrives afterwards is accepted as nothing to do rather than
    // appended a second time at the end of the queue.
    private int authoritativeGen = -1;
    // The selection whose continuation the page is appending itself. A tail that arrives
    // late for it - a call that timed out and then landed - must be refused, or the same
    // rows would be in the timeline twice, once from the page and once from the store.
    private int pageOwnedGen = -1;

    /** The selection now playing. Anything stamped with another generation is stale. */
    public synchronized void setGeneration(int gen) {
        generation = gen;
        // The mark belongs to one selection and is never inherited. A generation that
        // arrives again - a reloaded page reusing a counter - must start unowned, or every
        // tail for it would be refused for the rest of the session.
        pageOwnedGen = -1;
    }

    public synchronized int generation() { return generation; }

    /** The timeline now holds this selection's whole queue: the rows that were waiting
     *  are in it, so they are dropped, and a later tail is accepted as already done
     *  rather than refused - a refusal would make the page append the same rows itself. */
    public synchronized void markAuthoritative(int gen) {
        pageOwnedGen = -1;
        rows.clear();
        cursor = 0;
        tailGeneration = gen;
        authoritativeGen = gen;
    }

    public synchronized boolean isAuthoritative(int gen) { return gen == authoritativeGen; }

    /** Forget the page-owned mark: the append failed, or the page handed the tail back. */
    public synchronized void clearPageOwned(int gen) {
        if (pageOwnedGen == gen) pageOwnedGen = -1;
    }

    /** The page is appending this selection's continuation itself. */
    public synchronized void markPageOwned(int gen) {
        pageOwnedGen = gen;
        if (gen == tailGeneration) {
            rows.clear();
            cursor = 0;
        }
    }

    public synchronized boolean isPageOwned(int gen) { return gen == pageOwnedGen; }

    /** The first tail for a selection, or a drop if a newer selection has landed.
     *  Refused when the page owns this continuation: that is a hand-off that expired and
     *  landed late, and storing it would put the rows in the timeline twice. */
    public synchronized boolean accept(List<T> list, int gen) {
        if (gen != generation) return false;
        if (gen == authoritativeGen) return true;   // already in the timeline, nothing to add
        if (gen == pageOwnedGen) return false;      // the page owns these rows, not us
        return store(list, gen);
    }

    /** A replacement for the waiting rows - a shuffle or a repeat change. The page is
     *  handing the continuation back, so the page-owned mark is cleared; refusing this
     *  left the phone playing the order it had before the tap, with nothing on screen to
     *  say so. */
    public synchronized boolean replace(List<T> list, int gen) {
        if (gen != generation) return false;
        if (gen == authoritativeGen) return true;
        // It bypasses the page-owned check on purpose, and it does not clear the mark:
        // clearing it would let a setTail that expired and then landed store the
        // pre-shuffle rows behind the post-shuffle ones.
        return store(list, gen);
    }

    private boolean store(List<T> list, int gen) {
        rows.clear();
        if (list != null) rows.addAll(list);
        cursor = 0;
        tailGeneration = gen;
        return true;
    }

    /** More rows for the same selection, behind the ones already held. */
    public synchronized boolean append(List<T> list, int gen) {
        if (gen == pageOwnedGen && gen == generation) return false;
        if (gen == authoritativeGen && gen == generation) return true;
        if (gen != generation || tailGeneration != gen) return false;
        if (list != null) rows.addAll(list);
        return true;
    }

    /** Rows still held in memory, consumed ones included. The trim test measures this:
     *  a store that never frees its prefix keeps a whole queue for the session. */
    synchronized int heldRows() { return rows.size(); }

    public synchronized int remaining() {
        if (tailGeneration != generation) return 0;
        return Math.max(0, rows.size() - cursor);
    }

    /**
     * Take the next chunk to append, given how many rows are left ahead of the sound.
     * Returns an empty list when nothing should be appended - either the timeline is
     * long enough, the rows are stale, or there are none left.
     */
    public synchronized List<T> take(int ahead, int chunk) {
        if (tailGeneration != generation) return new ArrayList<>();
        int n = com.venx.music.playback.NativeQueue.tailChunk(ahead, rows.size() - cursor, chunk);
        if (n <= 0) return new ArrayList<>();
        List<T> out = new ArrayList<>(rows.subList(cursor, cursor + n));
        cursor += n;
        // A consumed prefix is kept only while it is small. A queue of thousands of rows
        // would otherwise stay in memory for the whole session, one MediaItem per track,
        // long after the sound has gone past it.
        if (cursor >= TRIM_AT) {
            rows.subList(0, cursor).clear();
            cursor = 0;
        }
        return out;
    }
}
