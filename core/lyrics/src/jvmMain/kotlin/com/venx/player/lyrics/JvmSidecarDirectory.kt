package com.venx.player.lyrics

import java.io.IOException
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.nio.file.Files
import java.nio.file.Path

/**
 * A [SidecarDirectory] over one real folder. Read-only, and it opens nothing but files in that
 * folder.
 *
 * The unit's own code is in `commonMain` and touches no platform API; this class is the JVM
 * implementation the desktop app and the JVM tests use. An Android implementation supplies the same
 * two methods over SAF or MediaStore, and can reuse [JvmSidecarText] for decoding because it is
 * plain `java.*`.
 */
class JvmSidecarDirectory(private val directory: Path) : SidecarDirectory {

    override fun entries(): List<String> = try {
        Files.list(directory).use { stream -> stream.map { it.fileName.toString() }.toList() }
    } catch (e: IOException) {
        emptyList()
    }

    override fun readText(entryName: String): String? {
        if (entryName.isEmpty()) return null
        if (entryName.contains('/') || entryName.contains('\\')) return null
        val file = directory.resolve(entryName)
        if (file.parent?.normalize()?.equals(directory.normalize()) != true) return null
        return try {
            if (!Files.isRegularFile(file)) return null
            JvmSidecarText.decode(Files.readAllBytes(file))
        } catch (e: IOException) {
            null
        }
    }
}

/**
 * Decodes a sidecar's bytes the way lyric files in the wild are encoded: a byte-order mark first,
 * then UTF-8, then Windows-1256, which is what Arabic-tagged `.lrc` files are usually written in.
 * Returns null when neither encoding can read the bytes, so a binary file beside a track is not
 * mistaken for lyrics.
 */
object JvmSidecarText {

    private val UTF8: Charset = Charset.forName("UTF-8")
    private val CP1256: Charset = Charset.forName("windows-1256")
    private const val MAX_BYTES = 1 shl 20

    fun decode(bytes: ByteArray): String? {
        if (bytes.size > MAX_BYTES) return null
        if (bytes.isEmpty()) return ""

        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
            return strict(UTF8, bytes, 3)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            return strict(Charset.forName("UTF-16LE"), bytes, 2)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            return strict(Charset.forName("UTF-16BE"), bytes, 2)
        }

        strict(UTF8, bytes, 0)?.let { return it }
        return strict(CP1256, bytes, 0)
    }

    private fun strict(charset: Charset, bytes: ByteArray, offset: Int): String? = try {
        val decoder = charset.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        decoder.decode(java.nio.ByteBuffer.wrap(bytes, offset, bytes.size - offset)).toString()
    } catch (e: CharacterCodingException) {
        null
    }
}
