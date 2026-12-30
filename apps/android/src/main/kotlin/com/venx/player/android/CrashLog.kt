package com.venx.player.android

import android.content.Context
import java.io.File
import java.io.FileOutputStream
import java.io.PrintWriter
import java.io.StringWriter

/**
 * The last crash, kept on the phone so a person can hand it over instead of describing it.
 *
 * One crash is kept, not a history: the file is overwritten every time, because the useful
 * question is "what happened" and a directory that grows until somebody prunes it is how a
 * diagnostics feature becomes a storage complaint. The last one is the one that was still
 * happening when the phone was picked up.
 *
 * The write happens on the crashing thread, synchronously and fsynced, before the previous
 * handler is allowed to kill the process. An asynchronous write here is a write that loses the
 * race with `System.exit`, and a crash log that is usually empty is worse than none: it teaches
 * the person that sending it is pointless.
 */
object CrashLog {

    private const val DIRECTORY = "crash"
    private const val FILE = "last-crash.txt"

    /** Installs the handler. Idempotent enough: the second call wraps the first, harmlessly. */
    fun install(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            // runCatching, because a diagnostics write must never replace the real failure with
            // its own: if this throws, the original exception is still what gets reported.
            runCatching { write(app, thread, error) }
            previous?.uncaughtException(thread, error)
        }
    }

    /** The text of the last crash, or null when nothing has crashed since the app was installed. */
    fun last(context: Context): String? {
        val file = file(context) ?: return null
        return runCatching { file.takeIf { it.isFile }?.readText() }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    private fun write(context: Context, thread: Thread, error: Throwable) {
        val file = file(context) ?: return
        file.parentFile?.mkdirs()
        val trace = StringWriter().also { writer ->
            writer.appendLine("thread: ${thread.name}")
            error.printStackTrace(PrintWriter(writer))
        }.toString()
        FileOutputStream(file).use { out ->
            out.write(trace.toByteArray())
            out.flush()
            // The process is about to die. Without this the bytes can still be in the page cache
            // when it does, and the file the person is asked to send is the file that is empty.
            out.fd.sync()
        }
    }

    private fun file(context: Context): File? =
        runCatching { File(File(context.filesDir, DIRECTORY), FILE) }.getOrNull()
}
