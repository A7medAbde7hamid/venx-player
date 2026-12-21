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

    private final List<T> rows = new ArrayList<>();
    private int cursor = 0;
    private int generation = 0;      // the selection now playing
    private int tailGeneration = -1; // the selection these rows belong to

    /** The selection now playing. Anything stamped with another generation is stale. */
    public synchronized void setGeneration(int gen) {
        generation = gen;
    }

    public synchronized int generation() { return generation; }

    /** Accept rows for a selection, or drop them if a newer selection has landed. */
    public synchronized boolean accept(List<T> list, int gen) {
        if (gen != generation) return false;
        rows.clear();
        if (list != null) rows.addAll(list);
        cursor = 0;
        tailGeneration = gen;
        return true;
    }

    /** More rows for the same selection, behind the ones already held. */
    public synchronized boolean append(List<T> list, int gen) {
        if (gen != generation || tailGeneration != gen) return false;
        if (list != null) rows.addAll(list);
        return true;
    }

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
        return out;
    }
}
