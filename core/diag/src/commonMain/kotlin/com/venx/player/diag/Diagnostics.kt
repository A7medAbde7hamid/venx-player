package com.venx.player.diag

/**
 * What a person can send when something goes wrong, and what it deliberately does not contain.
 *
 * The rule the module is built to: a report names the app, the phone and the shape of the library,
 * and never a song, a file, a folder or a path. "The sound cuts out on the third track" is worth
 * less than a stack trace, and a stack trace with his music folder in it is worth less than either
 * because it is the one thing he cannot un-send.
 *
 * Everything here is a plain value and a pure function, so the scrubbing can be tested without a
 * phone.
 */
data class DiagnosticsFacts(
    val appVersion: String,
    val appBuild: String,
    val androidRelease: String,
    val androidSdk: Int,
    val device: String,
    val libraryTracks: Int,
    val libraryMissing: Int,
    val theme: String,
    val language: String,
    val motionReduced: Boolean,
    val lastErrorCode: String?,
    val lastCrash: String?,
    /** How many songs the app has already decided about. Null when nothing was counted. */
    val lyrics: String? = null,
)

/**
 * The report as text, with anything that could identify a file taken out.
 *
 * Two passes, because a stack trace is the one field nobody controls the shape of: paths in
 * exception messages, content URIs from the media store, and anything after `/storage/` or
 * `/data/` are replaced rather than trusted to be absent.
 */
fun renderDiagnostics(facts: DiagnosticsFacts): String = buildString {
    appendLine("Venx Player diagnostics")
    appendLine("app: ${facts.appVersion} (${facts.appBuild})")
    appendLine("android: ${facts.androidRelease} (SDK ${facts.androidSdk})")
    appendLine("device: ${facts.device}")
    // "0 missing" is a claim about a check the app has not made on this screen, so the clause
    // only appears when there is something to say. A report that volunteers a zero is a report
    // that will be read as "the library was verified" when it was not.
    val missing = if (facts.libraryMissing > 0) ", ${facts.libraryMissing} missing" else ""
    appendLine("library: ${facts.libraryTracks} tracks$missing")
    appendLine("theme: ${facts.theme} · language: ${facts.language} · motion: ${if (facts.motionReduced) "reduced" else "full"}")
    appendLine("last error: ${facts.lastErrorCode ?: "none"}")
    facts.lyrics?.let { appendLine(it) }
    val crash = facts.lastCrash?.trim()
    if (crash.isNullOrEmpty()) {
        appendLine("last crash: none recorded")
    } else {
        appendLine()
        appendLine("--- last crash ---")
        appendLine(scrub(crash))
    }
}

private val PATH_PATTERNS = listOf(
    Regex("""/storage/[^\s"']+"""),
    Regex("""/data/[^\s"']+"""),
    Regex("""content://[^\s"']+"""),
    Regex("""file://[^\s"']+"""),
)

/**
 * Removes what a report must not carry.
 *
 * A media path can contain a person's own folder names, and a content URI contains the media id
 * that leads back to the same file. Both are replaced with one marker rather than edited, so the
 * shape of the sentence survives and the identity does not.
 */
fun scrub(text: String): String {
    var out = text
    for (pattern in PATH_PATTERNS) {
        out = out.replace(pattern, "<path removed>")
    }
    return out
}
