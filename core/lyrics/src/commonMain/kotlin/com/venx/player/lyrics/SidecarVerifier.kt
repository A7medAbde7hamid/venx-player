package com.venx.player.lyrics

import kotlin.math.abs
import kotlin.math.max

/**
 * Checks that a sidecar found beside a track really is about that track.
 *
 * The file name is what pairs the sidecar with the audio file, so this is the second opinion: an
 * LRC file states its own title, artist and length, and a file that contradicts the track is a
 * different recording (a live take, another artist's song of the same name, a file someone renamed).
 * Showing its words under this track would be the wrong lyrics, so the reader reports it instead.
 *
 * A field is only checked when both sides have it. A sidecar that declares nothing is accepted on
 * the strength of its name, which is the only evidence such a file offers.
 */
internal object SidecarVerifier {

    fun conflict(request: LyricsRequest, declared: DeclaredTags, policy: SidecarPolicy): SidecarConflict? {
        val declaredTitle = declared.title?.trim().orEmpty()
        val trackTitle = request.title?.trim().orEmpty()
        if (declaredTitle.isNotEmpty() && trackTitle.isNotEmpty()) {
            if (TextKeys.similarity(declaredTitle, trackTitle) < policy.minMetadataSimilarity) {
                return SidecarConflict(SidecarField.TITLE, declaredTitle, trackTitle)
            }
        }

        val declaredArtist = declared.artist?.trim().orEmpty()
        val trackArtist = request.artist?.trim().orEmpty()
        if (declaredArtist.isNotEmpty() && trackArtist.isNotEmpty()) {
            if (TextKeys.similarity(declaredArtist, trackArtist) < policy.minMetadataSimilarity) {
                return SidecarConflict(SidecarField.ARTIST, declaredArtist, trackArtist)
            }
        }

        val declaredLength = declared.lengthMs
        val trackDuration = request.durationMs
        if (declaredLength != null && declaredLength > 0L && trackDuration != null && trackDuration > 0L) {
            val tolerance = max(policy.durationToleranceMs, (declaredLength * policy.durationToleranceFraction).toLong())
            if (abs(declaredLength - trackDuration) > tolerance) {
                return SidecarConflict(SidecarField.DURATION, "$declaredLength ms", "$trackDuration ms")
            }
        }

        return null
    }
}
