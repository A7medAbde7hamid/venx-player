package com.venx.player.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The seam between C2 and C3: every recorded case has to be expressible in the
 * model. If a queue cannot hold the same track twice, or a shuffle position
 * cannot be separate from the queue index, this is where it fails.
 *
 * The files are the recorded captures in docs/venx2/corpus/out/, extracted from
 * VENX_2.0_CORPUS.zip. Seconds in the file become milliseconds here, at one
 * named boundary, and nowhere else.
 */
class CorpusModelTest {

    private val root: File = File(System.getProperty("venxRoot") ?: ".").absoluteFile
    private val out: File = File(root, "docs/venx2/corpus/out")

    private fun load(name: String): Json.Obj {
        val f = File(out, name)
        assertTrue("corpus file is missing: ${f.absolutePath}", f.isFile)
        return parseJson(f.readText()).obj()
    }

    private fun secondsToMs(seconds: Double): PositionMs = CorpusSeconds.toMs(seconds)

    @Test
    fun everyCorpusCaseDeserialisesIntoTheModel() {
        var cases = 0

        // queue-sequences: 35 cases, each a list of states
        val queue = load("queue-sequences.json")
        val queueCases = queue.arr("cases")
        assertEquals(35, queueCases.size)
        for (c in queueCases) {
            val case = c.obj()
            val states = case.arr("states").map { s -> toQueueState(s.obj()) }
            assertTrue("a queue case has no states: ${case.str("id")}", states.isNotEmpty())
            for (s in states) {
                assertEquals(s.queue.getOrNull(s.index.value), s.current)
            }
            cases += 1
        }

        // transport-cases: 1 case of transport states
        val transport = load("transport-cases.json")
        val transportCases = transport.arr("cases")
        assertEquals(1, transportCases.size)
        for (c in transportCases) {
            for (s in c.obj().arr("states")) {
                val st = s.obj()
                val position: PositionMs = secondsToMs(st.num("position"))
                val duration: DurationMs = DurationMs(st.num("duration").toLong() * 1000)
                val volume: Volume = Volume(st.num("volume").toFloat())
                val rate: PlaybackRate = PlaybackRate(st.num("rate").toFloat())
                assertTrue(position.value >= 0)
                assertTrue(duration.value >= 0)
                assertTrue(volume.value in 0f..1f)
                assertTrue(rate.value > 0f)
            }
            cases += 1
        }

        // search-queries: 25 cases
        val search = load("search-queries.json")
        val searchCases = search.arr("cases")
        assertEquals(25, searchCases.size)
        for (c in searchCases) {
            val case = c.obj()
            val query: SearchQuery = SearchQuery(case.str("query"))
            val hits: List<TrackId> = case.arr("first10").map { TrackId((it as Json.Str).value) }
            assertEquals(case.str("query"), query.text)
            assertTrue("count must cover the recorded hits", case.int("count") >= hits.size)
            cases += 1
        }

        // library-cases: 20 cases
        val library = load("library-cases.json")
        val libraryCases = library.arr("cases")
        assertEquals(20, libraryCases.size)
        for (c in libraryCases) {
            val case = c.obj()
            if (case.fields.containsKey("order")) {
                val order: List<TrackId> = case.arr("order").map { TrackId((it as Json.Str).value) }
                assertTrue(order.isNotEmpty())
            }
            if (case.fields.containsKey("rows")) {
                val groups: List<FolderGroup> = case.arr("rows").map { r ->
                    val row = r.obj()
                    FolderGroup(
                        name = row.str("name"),
                        parent = row.strOrNull("parent"),
                        folder = row.strOrNull("folder") ?: row.str("name"),
                        tracks = row.arr("tracks").map { TrackId((it as Json.Str).value) },
                    )
                }
                assertNotNull(groups)
            }
            cases += 1
        }

        // playlist-ops: 10 cases, entries keep duplicates
        val playlists = load("playlist-ops.json")
        val playlistCases = playlists.arr("cases")
        assertEquals(10, playlistCases.size)
        for (c in playlistCases) {
            for (step in c.obj().arr("steps")) {
                val ids = step.obj().fields["ids"] ?: continue
                if (ids is Json.Null) continue
                val entries: List<PlaylistEntry> = (ids as Json.Arr).items.map { PlaylistEntry(TrackId((it as Json.Str).value)) }
                assertTrue(entries.isNotEmpty())
            }
            cases += 1
        }

        // lyrics-timing: 10 cases
        val lyrics = load("lyrics-timing.json")
        val lyricCases = lyrics.arr("cases")
        assertEquals(10, lyricCases.size)
        for (c in lyricCases) {
            val case = c.obj()
            val parsed = case.objOrNull("parsed")
            if (parsed != null) {
                val times = parsed.arr("times").map { (it as Json.Num).value }
                val texts = parsed.arr("texts").map { (it as Json.Str).value }
                val lines: List<LyricLine> = times.mapIndexed { i, t ->
                    LyricLine(at = CorpusSeconds.toMs(t), text = texts.getOrElse(i) { "" })
                }
                assertEquals(parsed.int("lines"), lines.size)
                // the capture records the word-level flag but not the words themselves,
                // so what the model has to hold here is the flag and the lines
                val record = LyricsRecord(lines = lines, wordLevel = parsed.bool("wordLevel"))
                assertEquals(parsed.bool("wordLevel"), record.wordLevel)
                assertEquals(lines.size, record.lines.size)
            }
            cases += 1
        }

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
        // Playing row 3 while standing at position 0 of the shuffled order.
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

    @Test
    fun aPlaybackOrderCannotRepeatARow() {
        val failure = runCatching { PlaybackOrder(listOf(QueueIndex(0), QueueIndex(0))) }.exceptionOrNull()
        assertEquals(IllegalArgumentException::class.java, failure?.javaClass)
    }

    private fun toQueueState(state: Json.Obj): QueueState {
        val queue = state.arr("queue").map { TrackId((it as Json.Str).value) }
        val order = state.arr("order").map { QueueIndex((it as Json.Num).value.toInt()) }
        return QueueState(
            queue = queue,
            index = QueueIndex(state.int("index")),
            order = PlaybackOrder(order),
            orderPosition = OrderPosition(state.int("orderPos")),
            shuffle = state.bool("shuffle"),
            repeat = RepeatMode.valueOf(state.str("repeat").uppercase()),
            playing = state.bool("playing"),
            loading = state.bool("loading"),
        )
    }
}
