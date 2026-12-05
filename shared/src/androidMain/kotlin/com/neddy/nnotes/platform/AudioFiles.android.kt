package com.neddy.nnotes.platform

import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import java.io.File

actual fun audioDurationMs(file: File): Int? {
    val retriever = MediaMetadataRetriever()
    val fromMeta = try {
        retriever.setDataSource(file.path)
        val hasAudio = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO)
        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
            ?.takeIf { hasAudio == null || hasAudio == "yes" }
    } catch (_: Exception) {
        null
    } finally {
        runCatching { retriever.release() }
    }
    if (fromMeta != null && fromMeta > 0) return fromMeta.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    val extractor = MediaExtractor()
    return try {
        extractor.setDataSource(file.path)
        (0 until extractor.trackCount).map { extractor.getTrackFormat(it) }
            .firstOrNull { it.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true && it.containsKey(MediaFormat.KEY_DURATION) }
            ?.getLong(MediaFormat.KEY_DURATION)?.let { (it / 1000L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt() }
    } catch (_: Exception) {
        null
    } finally {
        runCatching { extractor.release() }
    }
}
