package com.venx.player.android

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import com.venx.player.diag.DiagnosticsFacts
import com.venx.player.diag.renderDiagnostics
import com.venx.player.model.AppSettings
import java.io.File

/**
 * The one screen's worth of work behind "Share diagnostics".
 *
 * What it does not do is the important half: it does not upload, it has no account, it keeps no
 * history and it sends nothing by itself. It writes one text file into the app's own cache and
 * opens the system's share sheet, and where that file goes is a choice the person makes in a
 * sheet they already know.
 *
 * The file is written into `cacheDir` rather than `filesDir` on purpose: the system may clear a
 * cache, and a diagnostics file nobody asked to keep is exactly what a cache is for. It is
 * overwritten on every share, so the sheet never offers a stale report from a week ago.
 */
object DiagnosticsExport {

    private const val DIRECTORY = "diagnostics"
    private const val FILE = "venx-diagnostics.txt"
    private const val AUTHORITY_SUFFIX = ".diagnostics"

    /**
     * What the app knows about itself, gathered at the moment the person asks.
     *
     * Read at share time rather than at launch: the theme, the language and the crash are only
     * worth reporting as they are now.
     */
    fun facts(
        context: Context,
        settings: AppSettings,
        libraryTracks: Int,
        libraryMissing: Int,
        lastErrorCode: String?,
        lyrics: String? = null,
    ): DiagnosticsFacts {
        val packageInfo = context.packageManager.getPackageInfo(context.packageName, 0)
        val versionName = packageInfo.versionName ?: "unknown"
        val versionCode = if (Build.VERSION.SDK_INT >= 28) {
            packageInfo.longVersionCode.toString()
        } else {
            @Suppress("DEPRECATION")
            packageInfo.versionCode.toString()
        }
        return DiagnosticsFacts(
            appVersion = versionName,
            appBuild = versionCode,
            androidRelease = Build.VERSION.RELEASE ?: "unknown",
            androidSdk = Build.VERSION.SDK_INT,
            device = listOf(Build.MANUFACTURER, Build.MODEL)
                .filter { it.isNotBlank() }
                .joinToString(" "),
            libraryTracks = libraryTracks,
            libraryMissing = libraryMissing,
            theme = settings.theme.name,
            language = settings.language.name,
            motionReduced = settings.reduceMotion,
            lastErrorCode = lastErrorCode,
            lyrics = lyrics,
            lastCrash = CrashLog.last(context),
        )
    }

    /** Writes the report and returns the file, which is what the tests read. */
    fun write(context: Context, facts: DiagnosticsFacts): File {
        val directory = File(context.cacheDir, DIRECTORY).apply { mkdirs() }
        val file = File(directory, FILE)
        file.writeText(renderDiagnostics(facts))
        return file
    }

    /**
     * Writes the report and opens the share sheet.
     *
     * `FileProvider`, because a `file://` URI has been refused by the platform since Android 7
     * and the alternative - making the cache world-readable - is the one way to leak the thing
     * this feature exists to keep private.
     */
    fun share(context: Context, facts: DiagnosticsFacts) {
        val file = write(context, facts)
        val uri: Uri = FileProvider.getUriForFile(
            context,
            context.packageName + AUTHORITY_SUFFIX,
            file,
        )
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.diagnostics_share_subject))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(send, context.getString(R.string.diagnostics_share_title))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(chooser)
    }
}
