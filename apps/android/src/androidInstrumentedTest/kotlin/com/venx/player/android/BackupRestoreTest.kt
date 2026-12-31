package com.venx.player.android

import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.test.platform.app.InstrumentationRegistry
import com.venx.player.model.BackupRead
import com.venx.player.model.OldBackup
import com.venx.player.model.OldBackupRead
import com.venx.player.model.PlaylistTrack
import com.venx.player.model.TrackId
import com.venx.player.ui.screens.SettingsScreen
import com.venx.player.ui.settings.offeredLanguages
import com.venx.player.ui.theme.VenxTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test

/**
 * The backup, on the phone it was written on: out to a file, back in, with the row it names found
 * again by the library that is here.
 *
 * The two dialogs are the one thing this cannot drive - the save and open sheets belong to the
 * system, and a test that clicked through them would be testing Android. So the file's text is
 * taken from the app's own backup code and read back by its own reader, which is the whole of what
 * could be wrong; the frame is of the Settings section that offers both.
 */
class BackupRestoreTest {

    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    companion object {
        @BeforeClass
        @JvmStatic
        fun seedTheDevice() {
            DeviceAudio.seed()
        }
    }

    @Test
    fun aBackupComesBackAndTheRowItNamesIsFoundAgain() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val app = context.applicationContext as VenxApplication
        val session = PlayerSession(app.graph, app.scope)

        waitForLibrary()
        val row = app.graph.rows().firstOrNull { it.album != null }
            ?: error("no library row to back up")
        val playlistName = "Backup test ${System.nanoTime()}"

        app.graph.favourites.set(row.id, true)
        app.graph.playlists.create(playlistName)?.let { playlist ->
            app.graph.playlists.add(playlist.id, listOf(PlaylistTrack(row.id, row.title)))
        }
        // The phone is not fresh: other classes in this run play the same rows, so a count is
        // set above whatever is already there rather than at a number a test would like.
        val before = app.graph.playStats.stat(row.id)?.count ?: 0
        app.graph.playStats.set(row.id, before + 4, 1_000L)

        val text = session.backupText()
        assertTrue("the file says what it is", text.startsWith("venx-backup\t1"))
        assertTrue("the favourite is in it", text.contains("fav\t"))

        val read = BackupWork.parse(text)
        assertTrue("the backup reads back: $read", read is BackupRead.Read)
        val backup = (read as BackupRead.Read).backup
        assertTrue("the playlist is in it", backup.playlists.any { it.name == playlistName })
        assertEquals(
            "the play count is in it",
            before + 4,
            backup.plays.first { it.track.path == row.relPath }.count,
        )

        // Nothing to add, because everything in the file is already on this phone.
        assertTrue("a backup of this phone has nothing to restore", session.restorePlan(backup).isEmpty)

        // Take the favourite away, and the restore puts it back - that is the round trip.
        app.graph.favourites.set(row.id, false)
        val plan = session.restorePlan(backup)
        assertTrue("the missing favourite is in the plan", row.id in plan.favourites)
        session.applyRestore(plan)
        assertTrue("the favourite is back", app.graph.favourites.isFavourite(row.id))
        assertFalse(
            "the playlist was not duplicated",
            app.graph.playlists.all().count { it.name == playlistName } > 1,
        )
    }


    /**
     * The browser build's file, imported on this phone.
     *
     * Its rows are keyed by a path from another machine and carry no length, so the only thing
     * that can find them is the title and artist - which is the whole risk in this import, and
     * the reason the test asserts that a row from that file is ticked by the id this phone gave it.
     */
    @Test
    fun theOldAppsFileBringsItsPlaylistAcrossByName() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val app = context.applicationContext as VenxApplication
        val session = PlayerSession(app.graph, app.scope)

        waitForLibrary()
        // Not a row this class already ticked: the other test in here favourites one, and a
        // favourite that is already ticked is correctly left out of a restore plan - which made
        // this test fail for the wrong reason.
        val row = app.graph.rows().firstOrNull {
            it.title.isNotBlank() && !app.graph.favourites.isFavourite(it.id)
        } ?: error("no library row to import against")
        val playlistName = "Browser import ${System.nanoTime()}"
        // The title goes into a JSON string, so it is escaped for one: a file whose document is
        // malformed proves nothing about the importer.
        val title = row.title.replace("\\", "\\\\").replace("\"", "\\\"")
        val document = """
            {
              "app": "venx",
              "version": 1,
              "tracks": [
                {"key": "Music/old/$title.mp3", "title": "$title",
                 "artist": ${if (row.artist == null) "null" else "\"${row.artist}\""}, "fav": true, "playCount": 3}
              ],
              "playlists": [
                {"name": "$playlistName", "trackKeys": ["Music/old/$title.mp3"]}
              ]
            }
        """.trimIndent()

        val read = OldBackup.parse(document)
        assertTrue("the old file reads: $read", read is OldBackupRead.Read)
        val plan = session.restorePlan((read as OldBackupRead.Read).backup)
        assertTrue(
            "the row is found by name, not by the old path: title='$title' artist='${row.artist}' plan=${plan.favourites}",
            row.id in plan.favourites,
        )
        assertEquals("the playlist is new here", listOf(playlistName), plan.playlists.map { it.name })
        assertEquals("and its entry was placed", listOf(row.id), plan.playlists.single().entries)

        session.applyRestore(plan)
        assertTrue("the favourite landed", app.graph.favourites.isFavourite(row.id))
        val imported = app.graph.playlists.all().first { it.name == playlistName }
        assertEquals(listOf(row.id), imported.tracks.map { it.id })
    }

    @Test
    fun theSettingsSectionSaysWhatARestoreWillDo() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        compose.activity.setContent {
            VenxTheme(darkTheme = true) {
                SettingsScreen(
                    settings = com.venx.player.model.AppSettings(),
                    languages = offeredLanguages(context),
                    restoreSummary = "This will add 2 favourites, 1 playlist, 3 play counts. " +
                        "Nothing is removed.",
                )
            }
        }
        compose.waitForIdle()
        Thread.sleep(600)
        // The section is far down a scrolling screen, so waiting for its own heading would wait
        // for something that is not composed until it is scrolled to. Wait for the top of the
        // screen instead, then scroll the way a person does.
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodes(hasScrollAction()).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onAllNodes(hasScrollAction())[0].performScrollToNode(hasText("Back up"))
        compose.waitForIdle()
        compose.onNodeWithText("Back up").assertIsDisplayed()
        // The confirm block sits under the two rows, so the frame is of that: scroll to the one
        // word only it has, and check that both "Restore" texts are there - the row that opens
        // the picker and the button that applies the plan.
        compose.onAllNodes(hasScrollAction())[0].performScrollToNode(hasText("Cancel"))
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithText("Restore").fetchSemanticsNodes().size >= 2 &&
                compose.onAllNodesWithText("Cancel").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Cancel").assertIsDisplayed()
        Frames.capture("50-settings-data.png")
    }

    private fun waitForLibrary() {
        compose.waitUntil(timeoutMillis = 30_000) {
            compose.onAllNodes(hasScrollAction()).fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()
    }
}
