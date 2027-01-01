package com.venx.player.data

import com.venx.player.model.TrackId

/**
 * Which tracks are favourites.
 *
 * A flag on the track in the behaviour spec's sense, and a set of ids here, because the library
 * is read from the device's media database on every scan and there is no row to put a column on
 * yet. When the library write path lands the flag becomes a column and this interface stays:
 * the same seam the playlists have, for the same reason.
 *
 * There is no marked-at time and no "recently favourited" order, on purpose. The favourites list
 * is the flagged tracks in library order, so a set is the whole truth about it and a timestamp
 * would only invent an order nothing asked for.
 */
interface FavouritesStore {
    suspend fun load(): Set<TrackId>
    suspend fun save(favourites: Set<TrackId>)
}

/**
 * The flag, and the one rule that matters about it: a change is on disk before the call returns.
 *
 * The file is a set of ids and is rewritten whole, which is small enough to do on every toggle
 * and means a `true` from [toggle] is true after a kill rather than true until the next save.
 */
class FavouritesBook(
    private val store: FavouritesStore,
) {

    private var favourites: Set<TrackId> = emptySet()

    suspend fun restore(): Set<TrackId> {
        favourites = store.load()
        return favourites
    }

    fun all(): Set<TrackId> = favourites

    fun isFavourite(id: TrackId): Boolean = id in favourites

    /** Flips the flag and returns what it now is, so a screen can render the answer it caused. */
    suspend fun toggle(id: TrackId): Boolean {
        val now = if (id in favourites) favourites - id else favourites + id
        commit(now)
        return id in now
    }

    suspend fun set(id: TrackId, favourite: Boolean) {
        if (favourite == (id in favourites)) return
        commit(if (favourite) favourites + id else favourites - id)
    }

    /**
     * The flag for many rows at once, in one write.
     *
     * A bulk action that wrote per row would leave half of a selection on disk if the process
     * died in the middle, and would rewrite the whole file once per row on the way. One commit
     * means the set is either all in or all out.
     */
    suspend fun setAll(ids: Collection<TrackId>, favourite: Boolean) {
        if (ids.isEmpty()) return
        val next = if (favourite) favourites + ids else favourites - ids.toSet()
        if (next == favourites) return
        commit(next)
    }

    private suspend fun commit(next: Set<TrackId>) {
        favourites = next
        store.save(next)
    }
}
