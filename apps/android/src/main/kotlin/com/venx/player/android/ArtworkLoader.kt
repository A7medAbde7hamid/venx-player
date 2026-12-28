package com.venx.player.android

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.min

/**
 * Cover art out of the file's own tags.
 *
 * Every track the owner owns carries a picture frame already, so nothing here draws anything: it
 * reads the embedded picture through the platform's tag reader ([MediaMetadataRetriever]), decodes
 * it no larger than the place it will be drawn, and keeps the result in a small memory cache. A
 * file with no picture answers null, and the caller keeps the placeholder it always drew.
 */
object ArtworkLoader {

    /** Stands in for "this file has no cover", so a row does not reopen the file on every frame. */
    private val NO_ART: Bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ALPHA_8)

    private val cache = object : LruCache<String, Bitmap>(cacheBudgetBytes()) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    /** An eighth of the heap: covers are decorative, and the library has to fit beside them. */
    private fun cacheBudgetBytes(): Int =
        (Runtime.getRuntime().maxMemory() / 8).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()

    /**
     * Decoded art for [source] at roughly [targetPx] on its short side, or null when the file
     * carries no picture. The read and the decode happen off the main thread, and a second call for
     * the same row is a cache hit rather than another open.
     */
    suspend fun load(context: Context, source: String, targetPx: Int): Bitmap? {
        if (source.isBlank()) return null
        val key = key(source, targetPx)
        cache.get(key)?.let { return if (it === NO_ART) null else it }
        return withContext(Dispatchers.IO) {
            cache.get(key)?.let { return@withContext if (it === NO_ART) null else it }
            val bitmap = read(context.applicationContext, source, bucket(targetPx))
            cache.put(key, bitmap ?: NO_ART)
            bitmap
        }
    }

    /**
     * The embedded picture as bytes, for a consumer that needs data rather than a bitmap:
     * the media notification hands the artwork to the system, which will not take a bitmap
     * it did not decode itself.
     *
     * No decode happens here, so this is the cheap path - and the cap is the point. A
     * notification with a 4 MB cover is a binder transaction the system will drop, so an
     * oversized picture is treated as no picture rather than as a reason to fail.
     */
    suspend fun picture(context: Context, source: String, maxBytes: Int = 512 * 1024): ByteArray? {
        if (source.isBlank()) return null
        return withContext(Dispatchers.IO) {
            embeddedPicture(context.applicationContext, source)?.takeIf { it.size <= maxBytes }
        }
    }

    /**
     * A row draws at 44dp and the player panel at 280dp. Without bucketing the two would hold a
     * copy of every cover each; rounded up to a power of two, they share one decode.
     */
    private fun bucket(targetPx: Int): Int {
        var size = 96
        while (size < targetPx && size < 1024) size *= 2
        return size
    }

    private fun key(source: String, targetPx: Int): String = "$source@${bucket(targetPx)}"

    private fun read(context: Context, source: String, targetPx: Int): Bitmap? {
        val picture = embeddedPicture(context, source) ?: return null
        return decode(picture, targetPx)
    }

    private fun embeddedPicture(context: Context, source: String): ByteArray? {
        val retriever = MediaMetadataRetriever()
        return try {
            val uri = Uri.parse(source)
            if (uri.scheme == null) {
                retriever.setDataSource(source)
            } else {
                retriever.setDataSource(context, uri)
            }
            retriever.embeddedPicture
        } catch (t: Throwable) {
            // Unreadable is the same as absent as far as the screen is concerned: one bad file
            // must not take the list down with it.
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    /** Downscales on the way in rather than after: [targetPx] is a decode size, not a crop. */
    internal fun decode(picture: ByteArray, targetPx: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(picture, 0, picture.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, targetPx)
        }
        return BitmapFactory.decodeByteArray(picture, 0, picture.size, options)
    }

    /** The largest power of two that still leaves the short side at or above [targetPx]. */
    internal fun sampleSize(width: Int, height: Int, targetPx: Int): Int {
        if (targetPx <= 0) return 1
        val shortSide = min(width, height)
        var sample = 1
        while (shortSide / (sample * 2) >= targetPx) sample *= 2
        return sample
    }
}
