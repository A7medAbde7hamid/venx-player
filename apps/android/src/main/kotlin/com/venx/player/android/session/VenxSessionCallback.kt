package com.venx.player.android.session

import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import com.venx.player.model.PlaybackSession
import com.venx.player.model.Track
import com.venx.player.model.TrackId
import com.venx.player.playback.session.CallerIdentity
import com.venx.player.playback.session.ControllerPolicy
import com.venx.player.playback.session.Decision
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicInteger

/**
 * The session's decisions that are about *who* is asking, not about playback.
 *
 * Two of them:
 *
 * 1. **Authorisation, where the command executes** (SR-22, decision A-24). The connect-time
 *    command set is not narrowed: A-24 records that narrowing it is rejected by the media
 *    stack and took the legacy app down. So every controller connects to the same set, and
 *    an app-only command from the wrong caller is refused here, at the moment it runs, and
 *    counted in [refusals]. Identity is the platform's uid plus the platform's own
 *    media-notification flag - never a package name.
 *
 *    [onPlayerCommandRequest] is deprecated in Media3 1.4 in favour of narrowing the
 *    available commands per controller. It is still called on both the Media3 and the
 *    legacy controller paths (`MediaSessionStub` and `MediaSessionLegacyStub`), which is
 *    the property that makes it usable: the deprecation is a preference, the refusal is a
 *    control, and a control that is not called is not a control.
 *
 * 2. **Resumption** (FR-15, AC-21). The two-argument callback is the one the system uses
 *    after the process was killed: it asks what to play, not what was playing. The answer
 *    is the saved session, read off the main thread and completed on [Dispatchers.IO],
 *    because the store is file IO and this callback runs on the session's handler thread.
 *    A failed future is the answer when there is nothing saved: null is not a value this
 *    API accepts, and an empty playlist would be a claim that the queue is empty.
 */
@OptIn(UnstableApi::class)
class VenxSessionCallback(
    private val appUid: Int,
    private val scope: CoroutineScope,
    private val savedSession: suspend () -> PlaybackSession?,
    private val trackFor: (TrackId) -> Track?,
) : MediaSession.Callback {

    /** SR-22: a control that is not counted is a control nobody checks. */
    val refusals = AtomicInteger(0)

    override fun onConnect(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
    ): MediaSession.ConnectionResult =
        MediaSession.ConnectionResult.AcceptedResultBuilder(session).build()

    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun onPlayerCommandRequest(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
        playerCommand: Int,
    ): Int {
        val command = SessionCommands.classify(playerCommand) ?: return SessionResult.RESULT_SUCCESS
        val caller = CallerIdentity(
            uid = controller.uid,
            appUid = appUid,
            isMediaNotificationController = session.isMediaNotificationController(controller),
        )
        return when (ControllerPolicy.decide(command, caller)) {
            Decision.Allow -> SessionResult.RESULT_SUCCESS
            Decision.Refuse -> {
                refusals.incrementAndGet()
                Log.w(
                    TAG,
                    "refused $command from uid ${caller.uid} (notification controller: " +
                        "${caller.isMediaNotificationController})",
                )
                SessionResult.RESULT_ERROR_PERMISSION_DENIED
            }
        }
    }

    override fun onPlaybackResumption(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
    ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
        val future = SettableFuture.create<MediaSession.MediaItemsWithStartPosition>()
        scope.launch(Dispatchers.IO) {
            try {
                val saved = savedSession()
                if (saved == null || saved.state.queue.isEmpty()) {
                    future.setException(IllegalStateException("nothing saved to resume"))
                    return@launch
                }
                val items = saved.state.queue.map { SessionMediaItems.of(it, trackFor(it)) }
                val index = saved.state.index.value.coerceIn(0, items.lastIndex)
                future.set(
                    MediaSession.MediaItemsWithStartPosition(items, index, saved.position.value)
                )
            } catch (e: Exception) {
                future.setException(e)
            }
        }
        return future
    }

    private companion object {
        const val TAG = "VenxSession"
    }
}
