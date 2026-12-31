package com.venx.player.data

import com.venx.player.model.Playlist
import com.venx.player.model.PlaylistTrack
import kotlin.random.Random

/** Where playlists are kept. The file store and the SQL store are both held to this. */
interface PlaylistStore {
    suspend fun load(): List<Playlist>
    suspend fun save(playlists: List<Playlist>)
}

/** What the last destructive change took, and where it was. */
sealed interface PlaylistUndo {
    data class EntryRemoved(val playlistId: String, val index: Int, val entry: PlaylistTrack) : PlaylistUndo
    data class PlaylistDeleted(val at: Int, val playlist: Playlist) : PlaylistUndo
}

/**
 * The playlist operations, and the rules they keep.
 *
 * Every mutation writes the whole list through the store before it returns, so what is on
 * disk is never a partially applied edit and a caller never has to remember to save. The
 * write is small (a playlist file is names and ids), and doing it eagerly is what lets the
 * caller treat a returned `true` as "this is now true, including after a kill".
 *
 * [now] and [newId] are parameters rather than platform calls so the module stays
 * platform-free and a test can pin both.
 */
class PlaylistBook(
    private val store: PlaylistStore,
    private val now: () -> Long,
    private val newId: () -> String = { "pl-${Random.nextInt(1_000_000, 9_999_999)}" },
) {

    private var playlists: List<Playlist> = emptyList()

    /** Reads what is on disk. Call once, before anything else. */
    suspend fun restore(): List<Playlist> {
        playlists = store.load()
        return playlists
    }

    fun all(): List<Playlist> = playlists

    fun byId(id: String): Playlist? = playlists.firstOrNull { it.id == id }

    /**
     * A new, empty playlist. Null when the name is blank: a nameless playlist is
     * indistinguishable from the next one in a list, so it is refused at the door rather
     * than renamed later.
     */
    suspend fun create(name: String): Playlist? {
        val clean = name.trim()
        if (clean.isEmpty()) return null
        val at = now()
        val playlist = Playlist(
            id = newId(),
            name = clean,
            tracks = emptyList(),
            createdAtMs = at,
            updatedAtMs = at,
        )
        commit(playlists + playlist)
        return playlist
    }

    /**
     * A playlist from a backup, with the name and the order it had there.
     *
     * Separate from [create] + [add] because those stamp the moment they run: a restored playlist
     * that says it was made this morning, when it was made two years ago, is a playlist whose
     * dates lie. Nothing here checks for a duplicate name - the restore plan already decided what
     * is new, and a second check would be a second answer to the same question.
     */
    suspend fun import(
        name: String,
        entries: List<PlaylistTrack>,
        createdAtMs: Long,
        updatedAtMs: Long,
    ): Playlist? {
        val clean = name.trim()
        if (clean.isEmpty()) return null
        val playlist = Playlist(
            id = newId(),
            name = clean,
            tracks = entries,
            createdAtMs = createdAtMs,
            updatedAtMs = updatedAtMs,
        )
        commit(playlists + playlist)
        return playlist
    }

    /** Null when the name is blank or the playlist is gone; the list is unchanged. */
    suspend fun rename(id: String, name: String): Playlist? {
        val clean = name.trim()
        if (clean.isEmpty()) return null
        return update(id) { it.copy(name = clean) }
    }

    /**
     * Appends [tracks] to the end, or inserts them at [at] when it is given.
     *
     * [at] is clamped into the list rather than refused: a screen that computed an index
     * before a change elsewhere should still add the tracks somewhere sensible instead of
     * losing them. Duplicates are kept, in the order given.
     */
    suspend fun add(id: String, entries: List<PlaylistTrack>, at: Int? = null): Playlist? {
        if (entries.isEmpty()) return byId(id)
        return update(id) { playlist ->
            val index = (at ?: playlist.tracks.size).coerceIn(0, playlist.tracks.size)
            playlist.copy(tracks = playlist.tracks.take(index) + entries + playlist.tracks.drop(index))
        }
    }

    /** Removes one entry, by position, so one of two copies can go without the other. */
    suspend fun removeAt(id: String, index: Int): Playlist? {
        val playlist = byId(id) ?: return null
        if (index !in playlist.tracks.indices) return null
        val entry = playlist.tracks[index]
        val next = update(id) { it.copy(tracks = it.tracks.filterIndexed { i, _ -> i != index }) }
        if (next != null) undoable = PlaylistUndo.EntryRemoved(id, index, entry)
        return next
    }

    /** Moves the entry at [from] so that it sits at [to] once it has been taken out. */
    suspend fun move(id: String, from: Int, to: Int): Playlist? {
        val playlist = byId(id) ?: return null
        if (from !in playlist.tracks.indices) return null
        val target = to.coerceIn(0, playlist.tracks.lastIndex)
        if (from == target) return playlist
        return update(id) { it ->
            val moving = it.tracks.toMutableList()
            val entry = moving.removeAt(from)
            moving.add(target, entry)
            it.copy(tracks = moving)
        }
    }

    suspend fun delete(id: String): Boolean {
        val at = playlists.indexOfFirst { it.id == id }
        if (at < 0) return false
        val removed = playlists[at]
        commit(playlists.filterNot { it.id == id })
        undoable = PlaylistUndo.PlaylistDeleted(at, removed)
        return true
    }

    /**
     * What the last destructive change took, so a screen can offer it back.
     *
     * Kept beside the playlists rather than in the composable that made the change: a person who
     * removes an entry and closes the playlist has not lost it, and a snackbar that owned the
     * undo would make whether they keep their list depend on how fast they moved.
     */
    var undoable: PlaylistUndo? = null
        private set

    /**
     * Puts back what the last removal or delete took, in the place it left.
     *
     * An entry goes back at its index, not at the end: a playlist a person ordered by hand is the
     * one thing in this app whose order is entirely theirs. A deleted playlist goes back at its
     * position in the list of playlists, for the same reason.
     */
    suspend fun undo(): Boolean = when (val undo = undoable) {
        null -> false
        is PlaylistUndo.EntryRemoved -> {
            val restored = add(undo.playlistId, listOf(undo.entry), at = undo.index)
            undoable = null
            restored != null
        }
        is PlaylistUndo.PlaylistDeleted -> {
            if (playlists.any { it.id == undo.playlist.id }) return false
            val at = undo.at.coerceIn(0, playlists.size)
            commit(playlists.take(at) + undo.playlist + playlists.drop(at))
            undoable = null
            true
        }
    }

    private suspend fun update(id: String, change: (Playlist) -> Playlist): Playlist? {
        val current = byId(id) ?: return null
        val next = change(current).copy(updatedAtMs = now())
        commit(playlists.map { if (it.id == id) next else it })
        return next
    }

    private suspend fun commit(next: List<Playlist>) {
        playlists = next
        store.save(next)
    }
}
