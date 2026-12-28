package com.venx.player.android.session

import android.app.PendingIntent
import android.content.Intent
import android.os.Process
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.venx.player.android.MainActivity
import com.venx.player.android.R
import com.venx.player.android.VenxApplication

/**
 * The service the notification, the lock screen and the headset buttons reach.
 *
 * It owns the session and nothing else: the queue belongs to the machine, the player the
 * session reads is [VenxPlayer] (a view of that machine), and every command that survives
 * authorisation is forwarded to the controller. That is §5.2's rule - "the service never
 * owns the queue" - kept literally.
 *
 * The graph comes from [VenxApplication], not from an Activity: the system can start this
 * service in a process where no Activity has ever existed, which is exactly the case a
 * resume from the notification or a media button after a kill produces.
 *
 * `onTaskRemoved` deliberately does not stop playback. Swiping the app away while a track
 * plays should keep playing - that is what a music player is - and the session is what the
 * system keeps alive for it.
 */
@OptIn(UnstableApi::class)
class VenxSessionService : MediaSessionService() {

    private var session: MediaSession? = null

    private companion object {
        const val CHANNEL_ID = "playback"
        const val NOTIFICATION_ID = 1001
    }

    /** Exposed for the instrumented test that proves a refusal is counted (SR-22). */
    var callback: VenxSessionCallback? = null
        private set

    override fun onCreate() {
        super.onCreate()
        val app = application as VenxApplication
        val graph = app.graph

        // One channel, named for what it does, and the app's own small icon. Media3 builds the
        // card itself - the transport buttons, the artwork, the MediaStyle - so the platform's
        // layout is kept and only the identity is ours.
        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this)
                .setChannelId(CHANNEL_ID)
                .setChannelName(R.string.notification_channel_name)
                .setNotificationId(NOTIFICATION_ID)
                .build()
                .apply { setSmallIcon(R.drawable.ic_notification_venx) }
        )

        val player = VenxPlayer(graph, app.scope, applicationContext)
        val sessionCallback = VenxSessionCallback(
            appUid = Process.myUid(),
            scope = app.scope,
            savedSession = { graph.store.load() },
            trackFor = { id -> graph.track(id) },
        )
        callback = sessionCallback

        session = MediaSession.Builder(this, player)
            .setCallback(sessionCallback)
            .setSessionActivity(openAppIntent())
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Playing on purpose: see the class comment.
    }

    override fun onDestroy() {
        session?.run {
            player.release()
            release()
        }
        session = null
        callback = null
        super.onDestroy()
    }

    /** Tapping the notification's artwork or title opens the app, not a blank task. */
    private fun openAppIntent(): PendingIntent = PendingIntent.getActivity(
        this,
        0,
        Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        },
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
}
