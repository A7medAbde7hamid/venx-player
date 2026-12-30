package com.venx.player.data

import java.io.File
import java.io.FileOutputStream
import java.nio.channels.FileChannel
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption

/**
 * Writes a whole file so that a reader sees the old contents or the new ones, never a mixture,
 * and a power loss leaves one of them rather than an empty file with the right name.
 *
 * Three steps, and each one is a different guarantee:
 *
 * 1. the new text goes to `<file>.tmp`, and the file descriptor is flushed and synced before
 *    anything else happens. Without the sync the rename can land while the bytes are still in
 *    the page cache, which is how a crash produces a correctly named empty file - worse than
 *    the half-written one this is guarding against.
 * 2. the rename is atomic within a directory, so the name always points at a complete file.
 * 3. the directory is synced after the rename, so the rename itself is on the medium and not
 *    only in the cache. Some filesystems refuse to open a directory for reading; where that
 *    happens the rename is still atomic and only the ordering against a crash is weaker, which
 *    is the best this can do there.
 */
internal object AtomicFile {

    fun write(file: File, text: String) {
        val temp = File(file.path + ".tmp")
        FileOutputStream(temp).use { out ->
            out.write(text.toByteArray(Charsets.UTF_8))
            out.flush()
            out.fd.sync()
        }
        try {
            Files.move(
                temp.toPath(),
                file.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
        } catch (e: AtomicMoveNotSupportedException) {
            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
        syncDirectory(file.parentFile)
    }

    private fun syncDirectory(dir: File?) {
        if (dir == null) return
        try {
            FileChannel.open(dir.toPath(), StandardOpenOption.READ).use { it.force(true) }
        } catch (e: Exception) {
            // A directory that cannot be opened for reading (or a filesystem that will not
            // force one) leaves the rename atomic but not durable. There is nothing to fall
            // back to, and throwing here would fail a save that has already succeeded.
        }
    }
}
