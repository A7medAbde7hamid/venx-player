package com.venx.player.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The seam between C2 and C3: every recorded case has to be expressible in the
 * model, and every field the capture recorded has to be read.
 *
 * The first version of this test passed while reading almost nothing: the JSON
 * helpers returned "" for a missing key, so an album row became a folder group
 * named "" and the count assertion was the only thing being tested. The helpers
 * now throw, and each row shape goes to its own type, so a field the model
 * cannot hold is a failure rather than a silent empty string.
 */
class CorpusModelTest {

    private val root: File = File(System.getProperty("venxRoot") ?: ".").absoluteFile
    private val out: File = File(root, "docs/venx2/corpus/out")

    private fun load(name: String): Json.Obj {
        val f = File(out, name)
        assertTrue("corpus file is missing: ${f.absolutePath}", f.isFile)
        return parseJson(f.readText()).obj()
    }

    private fun ids(items: List<Json>): List<TrackId> =
        items.map { TrackId((it as Json.Str).value) }

    @Test
    fun everyCorpusCaseDeserialisesIntoTheModel() {
        var cases = 0

        // ---- queue-sequences: 35 cases ----
        val queueCases = load("queue-sequences.json").arr("cases")
        assertEquals(35, queueCases.size)
        for (c in queueCases) {
            val case = c.obj()
            val states = case.arr("states").map { it.obj() }
            assertTrue("no states in ${case.str("id")}", states.isNotEmpty())
            for (s in states) {
                val state = toQueueState(s)
                // the row that is playing, checked against the capture rather than
                // against the property the model derives it from
                // The recorded order can outlive the queue it described: after
                // `remove(0)` the queue holds 7 rows and the order still names 8, and
                // after `clear` the queue is empty with the old order intact. That is
                // what the old app did, and the model has to be able to hold it, so
                // this test does not assert order ⊆ queue. Whether the new queue
                // machine keeps or repairs a stale order is P1-C5's decision.
                assertTrue("orderPos must point into the order",
                    state.orderPosition.value < state.order.rows.size)
                if (state.queue.isNotEmpty()) {
                    val captured = TrackId(s.str("current"))
                    val derived = state.queue[state.index.value]
                    if (captured != derived) {
                        // One recorded state disagrees with itself: after removing the
                        // row that was playing, the old app kept the index and still
                        // reported the removed track as current while playing. That is
                        // the defect, not the behaviour, so the model derives current
                        // from the row at the index and cannot express the stale value.
                        assertEquals("only the remove-current case may diverge", "q-remove-current", case.str("id"))
                        assertEquals(TrackId("t3"), derived)
                        assertEquals(TrackId("t2"), captured)
                    } else {
                        assertEquals(captured, derived)
                    }
                }
            }
            cases += 1
        }

        // ---- transport-cases: 1 case ----
        for (c in load("transport-cases.json").arr("cases")) {
            val playingStates = mutableSetOf<Boolean>()
            val mutedStates = mutableSetOf<Boolean>()
            for (s in c.obj().arr("states")) {
                val st = s.obj()
                val position: PositionMs = CorpusSeconds.toMs(st.num("position"))
                val duration: DurationMs = DurationMs(st.num("duration").toLong() * 1000)
                val volume: Volume = Volume(st.num("volume").toFloat())
                val rate: PlaybackRate = PlaybackRate(st.num("rate").toFloat())
                val muted: Boolean = st.bool("muted")
                val playing: Boolean = st.bool("playing")
                assertTrue(position.value >= 0)
                assertTrue(duration.value >= 0)
                assertTrue(volume.value in 0f..1f)
                assertTrue(rate.value > 0f)
                // read, not asserted-against-itself: bool() throws if the capture holds
                // something other than a Boolean, and the sequence has to actually move
                playingStates.add(playing)
                mutedStates.add(muted)
                assertTrue("a transport case needs a track", st.str("current").isNotEmpty())
            }
            assertTrue("the recorded sequence must change transport state", playingStates.size >= 2)
            assertTrue("muted was read for every state", mutedStates.isNotEmpty())
            cases += 1
        }

        // ---- search-queries: 25 cases ----
        for (c in load("search-queries.json").arr("cases")) {
            val case = c.obj()
            val query = SearchQuery(case.str("query"))
            val hits: List<TrackId> = ids(case.arr("first10"))
            assertEquals(case.str("query"), query.text)
            assertTrue("count must cover the recorded hits", case.int("count") >= hits.size)
            assertEquals(hits.size, hits.toSet().size)
            cases += 1
        }

        // ---- library-cases: 20 cases, one type per row shape ----
        for (c in load("library-cases.json").arr("cases")) {
            val case = c.obj()
            when {
                // every op that returns a sorted list: sortedTracks, favourites, recentlyAdded
                case.has("order") -> {
                    val order: List<TrackId> = ids(case.arr("order"))
                    assertTrue("${case.str("op")} returned nothing", order.isNotEmpty())
                    assertEquals(order.size, order.toSet().size)
                }
                // hiddenFoldersOf records the folders a filter hid; empty in this capture
                case.str("op") == "hiddenFoldersOf" -> {
                    case.arr("rows").forEach { row ->
                        if (row !is Json.Str) throw AssertionError("hidden folder rows should be names")
                    }
                }
                case.str("op") == "folders" -> {
                    for (r in case.arr("rows")) {
                        val row = r.obj()
                        val group = FolderGroup(
                            name = row.str("name"),
                            parent = row.strOrNull("parent"),
                            folder = row.str("folder"),
                            tracks = emptyList(), // the capture records a count, not the ids
                        )
                        assertEquals(row.str("folder"), group.folder)
                        assertTrue("folder row count", row.int("count") >= 0)
                    }
                }
                case.str("op") == "albums" -> {
                    for (r in case.arr("rows")) {
                        val row = r.obj()
                        val group = AlbumGroup(
                            key = row.str("key"),
                            album = row.str("album"),
                            artist = row.strOrNull("artist"),
                            tracks = ids(row.arr("tracks")),
                            duration = DurationMs(row.num("duration").toLong() * 1000),
                        )
                        assertTrue("album ${group.key} has no tracks", group.tracks.isNotEmpty())
                        assertTrue("album duration", group.duration.value >= 0)
                    }
                }
                case.str("op") == "artists" -> {
                    for (r in case.arr("rows")) {
                        val row = r.obj()
                        val group = ArtistGroup(
                            artist = row.str("artist"),
                            tracks = emptyList(), // the capture records counts, not the ids
                            albumCount = row.int("albumCount"),
                        )
                        assertEquals(row.str("artist"), group.artist)
                        assertTrue("track count covers the albums", row.int("count") >= group.albumCount)
                    }
                }
                case.str("op") == "duplicateGroups" -> {
                    val groups: List<DuplicateGroup> = case.arr("groups").map { g ->
                        DuplicateGroup(ids((g as Json.Arr).items))
                    }
                    assertTrue(groups.isNotEmpty())
                    assertTrue("a duplicate group needs two tracks", groups.all { it.tracks.size >= 2 })
                }
                else -> throw AssertionError("library op '${case.str("op")}' has no model mapping in ${case.str("id")}")
            }
            cases += 1
        }

        // ---- playlist-ops: 10 cases, two shapes ----
        for (c in load("playlist-ops.json").arr("cases")) {
            val case = c.obj()
            if (case.has("steps")) {
                for (step in case.arr("steps")) {
                    val s = step.obj()
                    val raw = s.fields["ids"] ?: continue
                    if (raw is Json.Null) continue
                    val entries: List<PlaylistEntry> = ids((raw as Json.Arr).items).map(::PlaylistEntry)
                    assertTrue(entries.isNotEmpty())
                }
            } else {
                val items: List<ImportMatch> = case.arr("items").map { i ->
                    val item = i.obj()
                    // `how` is "path", "exact", "missing", or "fuzzy 86%": the kind
                    // and, when the match was fuzzy, the score the old app printed
                    val how = item.str("how").trim()
                    val parts = how.split(" ")
                    ImportMatch(
                        label = item.str("label"),
                        track = item.strOrNull("track")?.let(::TrackId),
                        kind = MatchKind.valueOf(parts.first().uppercase()),
                        score = parts.getOrNull(1)?.removeSuffix("%")?.toIntOrNull(),
                    )
                }
                assertEquals(case.int("total"), items.size)
                assertEquals(case.int("matched"), items.count { it.track != null })
                assertEquals(case.int("exact"), items.count { it.kind == MatchKind.EXACT || it.kind == MatchKind.PATH })
                assertEquals(case.int("fuzzy"), items.count { it.kind == MatchKind.FUZZY })
                assertEquals(case.int("unmatched"), items.count { it.kind == MatchKind.MISSING })
                assertNotNull(case.strOrNull("filename"))
            }
            cases += 1
        }

        // ---- lyrics-timing: 10 cases, plus the offset and word blocks ----
        val lyricsFile = load("lyrics-timing.json")
        val parsedById = lyricsFile.obj("parsed")
        val timingById = lyricsFile.obj("timing")
        val lyricCases = lyricsFile.arr("cases")
        assertEquals(10, lyricCases.size)
        for (c in lyricCases) {
            val case = c.obj()
            val id = case.str("id")
            val parsed = parsedById.objOrNull(id)
            if (parsed == null) {
                // the capture recorded a case the old parser returned nothing for
                assertEquals("ly-empty", id)
                assertTrue("an empty parse has no lines", case.str("input").isEmpty() || !case.str("input").contains("["))
                cases += 1
                continue
            }
            val times = parsed.arr("times").map { (it as Json.Num).value }
            val texts = parsed.arr("texts").map { (it as Json.Str).value }
            val lines: List<LyricLine> = times.mapIndexed { i, t ->
                LyricLine(at = CorpusSeconds.toMs(t), text = texts.getOrElse(i) { "" })
            }
            assertEquals(parsed.int("lines"), lines.size)
            val record = LyricsRecord(lines = lines, wordLevel = parsed.bool("wordLevel"))
            assertEquals(parsed.bool("wordLevel"), record.wordLevel)

            val timing = timingById.objOrNull(id)
            if (timing != null) {
                val samples = timing.arr("samples").map { (it as Json.Num).value }
                val index = timing.arr("index").map { (it as Json.Num).value.toInt() }
                assertEquals(samples.size, index.size)
                assertTrue("a highlight index is -1 or a line", index.all { it == -1 || it in lines.indices })
            }
            cases += 1
        }

        // the offset block: a record offset in seconds, held as OffsetMs
        val offsetBlock = lyricsFile.obj("offset")
        val offset = OffsetMs(CorpusSeconds.toMs(offsetBlock.num("offset")).value)
        assertEquals(5000L, offset.value)
        val offsetTiming = offsetBlock.obj("timing")
        assertEquals(offsetTiming.arr("samples").size, offsetTiming.arr("index").size)

        // the word block: word-level timing, held as LyricWord
        val words = lyricsFile.arr("words").map { w ->
            val word = w.obj()
            LyricWord(at = CorpusSeconds.toMs(word.num("t")), text = word.arr("words").joinToString("") { (it as Json.Str).value })
        }
        assertTrue("word timing recorded", words.isNotEmpty())
        assertEquals("Night bus to Cairo", words.first().text.trim())

        assertEquals("the corpus holds 101 cases and every one must deserialise", 101, cases)
    }

    @Test
    fun aQueueCanHoldTheSameTrackTwice() {
        val t0 = TrackId("t0")
        val state = QueueState(
            queue = listOf(t0, TrackId("t1"), t0),
            index = QueueIndex(2),
            order = PlaybackOrder(listOf(QueueIndex(0), QueueIndex(1), QueueIndex(2))),
            orderPosition = OrderPosition(2),
            shuffle = false,
            repeat = RepeatMode.OFF,
            playing = false,
            loading = false,
        )
        assertEquals(3, state.queue.size)
        assertEquals(t0, state.current)
        assertEquals(t0, state.queue[0])
    }

    @Test
    fun aShufflePositionIsSeparateFromTheQueueIndex() {
        val state = QueueState(
            queue = List(5) { TrackId("t$it") },
            index = QueueIndex(3),
            order = PlaybackOrder(listOf(QueueIndex(3), QueueIndex(0), QueueIndex(4), QueueIndex(1), QueueIndex(2))),
            orderPosition = OrderPosition(0),
            shuffle = true,
            repeat = RepeatMode.ALL,
            playing = true,
            loading = false,
        )
        assertEquals(QueueIndex(3), state.index)
        assertEquals(OrderPosition(0), state.orderPosition)
        assertEquals(TrackId("t3"), state.current)
        assertEquals(QueueIndex(3), state.order.rowAt(state.orderPosition))
        assertEquals(OrderPosition(0), state.order.positionOf(QueueIndex(3)))
    }

    /**
     * The corpus has no empty-queue sequence, the gates do not read Kotlin
     * semantics, and the line reads the same either way to a reviewer, so this
     * test is the only thing that fails if the emptiness guard is removed.
     *
     * Deliberately not covered here: repeat ALL with the index past the end, which
     * a restore can produce from a saved index that outgrew its queue. With repeat
     * ALL the wrap is the right answer for that state, and an index out of range is
     * a corrupt session for validation to catch, not something a derived property
     * should be papering over.
     */
    @Test
    fun anEmptyQueueHasNoNextWhateverTheRepeatMode() {
        for (repeat in listOf(RepeatMode.OFF, RepeatMode.ALL, RepeatMode.ONE)) {
            val state = QueueState(
                queue = emptyList(),
                index = QueueIndex(0),
                order = PlaybackOrder(emptyList()),
                orderPosition = OrderPosition(0),
                shuffle = false,
                repeat = repeat,
                playing = false,
                loading = false,
            )
            assertEquals("empty queue with repeat $repeat reports no next row", false, state.hasNext)
            assertEquals("empty queue with repeat $repeat has no current row", null, state.current)
        }
    }

    @Test
    fun aPlaybackOrderCannotRepeatARow() {
        val failure = runCatching { PlaybackOrder(listOf(QueueIndex(0), QueueIndex(0))) }.exceptionOrNull()
        assertEquals(IllegalArgumentException::class.java, failure?.javaClass)
    }

    private fun toQueueState(s: Json.Obj): QueueState = QueueState(
        queue = ids(s.arr("queue")),
        index = QueueIndex(s.int("index")),
        order = PlaybackOrder(s.arr("order").map { QueueIndex((it as Json.Num).value.toInt()) }),
        orderPosition = OrderPosition(s.int("orderPos")),
        shuffle = s.bool("shuffle"),
        repeat = RepeatMode.valueOf(s.str("repeat").uppercase()),
        playing = s.bool("playing"),
        loading = s.bool("loading"),
    )
}
