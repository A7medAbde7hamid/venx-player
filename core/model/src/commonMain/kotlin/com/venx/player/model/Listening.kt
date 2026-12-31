package com.venx.player.model

/**
 * What the play counts add up to, as rules rather than as a screen.
 *
 * The screen is a list of names and numbers; the decisions are here, where they can be tested
 * without a phone: which rows count, how ties are broken, and what an artist's total means when
 * the same song was played on two days.
 */
object Listening {

    /** One track with what the play counts say about it. */
    data class PlayedRow(
        val track: Track,
        val plays: Int,
        val lastPlayedMs: Long?,
    )

    /** One artist, with every play of every one of their rows added up. */
    data class ArtistRow(
        val artist: String,
        val plays: Int,
        val trackCount: Int,
    )

    /**
     * The rows that have been played, most played first.
     *
     * A row with no plays is not in this list at all: statistics about a song nobody has heard
     * are not statistics, and a screen that listed the whole library with zeroes beside it would
     * be the library again with extra noise. Ties go to whatever was played most recently, so a
     * list of songs played once each reads as a history rather than as an arbitrary order.
     */
    fun played(tracks: List<Track>, stats: List<PlayStat>): List<PlayedRow> {
        val byId = stats.associateBy { it.trackId }
        return tracks.mapNotNull { track ->
            val stat = byId[track.id] ?: return@mapNotNull null
            if (stat.count <= 0) null else PlayedRow(track, stat.count, stat.lastPlayedMs)
        }.sortedWith(
            compareByDescending<PlayedRow> { it.plays }
                .thenByDescending { it.lastPlayedMs ?: Long.MIN_VALUE }
                .thenBy { it.track.title.lowercase() },
        )
    }

    /**
     * Artists by plays.
     *
     * A row with no artist tag contributes to no artist: the same rule the artist grouping keeps,
     * because "unknown artist" is a tag the file did not carry rather than a name to rank.
     */
    fun artists(rows: List<PlayedRow>): List<ArtistRow> {
        val byArtist = LinkedHashMap<String, Pair<Int, MutableSet<TrackId>>>()
        for (row in rows) {
            val artist = row.track.artist?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            val key = artist.lowercase()
            val current = byArtist[key]
            if (current == null) {
                byArtist[key] = row.plays to mutableSetOf(row.track.id)
            } else {
                val (plays, ids) = current
                ids += row.track.id
                byArtist[key] = (plays + row.plays) to ids
            }
        }
        return byArtist.map { (key, value) ->
            val (plays, ids) = value
            // The name as the file spells it, from the first row that carried it, rather than the
            // lowercased key the grouping used.
            val name = rows.firstOrNull { it.track.artist?.lowercase() == key }?.track?.artist ?: key
            ArtistRow(name, plays, ids.size)
        }.sortedWith(compareByDescending<ArtistRow> { it.plays }.thenBy { it.artist.lowercase() })
    }

    /** Every play in the library, which is the one number that says whether the counts work. */
    fun totalPlays(rows: List<PlayedRow>): Int = rows.sumOf { it.plays }
}
