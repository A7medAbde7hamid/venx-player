package com.venx.player.android

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * The process, and the one graph in it.
 *
 * A `MediaSessionService` can be created by the system in a process where no Activity has ever
 * existed - a media button after the app was killed, a resume from the notification - so the
 * graph cannot be something the Activity builds and the service reads. It is created on first
 * use, by whoever asks first, and every later caller gets the same instance:
 *
 * - `by lazy(SYNCHRONIZED)` is the guard. Two threads asking at once (an Activity binding while
 *   the service starts) serialise on the lock and the initialiser runs once, so a double create
 *   is not possible by construction rather than by a null check somebody has to remember.
 * - the initialiser starts the graph's launch order (subscribe, restore, persist) on the process
 *   scope, so the restore happens whether the Activity or the service woke the process.
 * - nothing in the initialiser needs an Activity, a window or the main thread to have been
 *   laid out: it builds the machine, the engine, the store and the persister and returns.
 *
 * `MainActivity` asks this for the graph; so will the session service. Nothing else constructs
 * an `AppGraph`.
 */
class VenxApplication : Application() {

    /** Process-scoped, so work started here outlives any one screen. */
    val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreate() {
        super.onCreate()
        // Installed before anything else runs, so a crash during the graph's own start-up is
        // recorded too: the first launch after an update is exactly when a crash is most likely
        // and least explainable.
        CrashLog.install(this)
    }

    val graph: AppGraph by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        AppGraph(this, scope).also { graph ->
            scope.launch { graph.start() }
        }
    }
}
