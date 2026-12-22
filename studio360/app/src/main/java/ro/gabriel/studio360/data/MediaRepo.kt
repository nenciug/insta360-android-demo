package ro.gabriel.studio360.data

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore

data class LocalMedia(
    val id: Long,
    val uri: Uri,
    val name: String,
    val isVideo: Boolean,
    val durationMs: Long,
    val dateAddedSec: Long,
    val sizeBytes: Long
) {
    /** Files shot on a 360 camera usually carry .insv/.insp or VID_ names. */
    val looks360: Boolean
        get() = name.endsWith(".insv", true) || name.endsWith(".insp", true) ||
            name.contains("360", ignoreCase = true)
}

object MediaRepo {

    fun load(context: Context, limit: Int = 300): List<LocalMedia> {
        val items = mutableListOf<LocalMedia>()
        items += query(context, MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true, limit)
        items += query(context, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, false, limit)
        return items.sortedByDescending { it.dateAddedSec }.take(limit)
    }

    private fun query(context: Context, collection: Uri, isVideo: Boolean, limit: Int): List<LocalMedia> {
        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.DATE_ADDED,
            MediaStore.MediaColumns.SIZE
        ) + if (isVideo && Build.VERSION.SDK_INT >= 29) arrayOf(MediaStore.Video.Media.DURATION) else emptyArray()

        val out = mutableListOf<LocalMedia>()
        runCatching {
            context.contentResolver.query(
                collection, projection, null, null,
                "${MediaStore.MediaColumns.DATE_ADDED} DESC"
            )?.use { c ->
                val idCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val nameCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                val dateCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
                val sizeCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                val durCol = if (isVideo) c.getColumnIndex("duration") else -1
                while (c.moveToNext() && out.size < limit) {
                    val id = c.getLong(idCol)
                    out += LocalMedia(
                        id = id,
                        uri = ContentUris.withAppendedId(collection, id),
                        name = c.getString(nameCol) ?: "media-$id",
                        isVideo = isVideo,
                        durationMs = if (durCol >= 0) c.getLong(durCol) else 0L,
                        dateAddedSec = c.getLong(dateCol),
                        sizeBytes = c.getLong(sizeCol)
                    )
                }
            }
        }
        return out
    }
}

fun formatDuration(ms: Long): String {
    if (ms <= 0) return "--:--"
    val s = ms / 1000
    return "%d:%02d".format(s / 60, s % 60)
}

fun formatSize(bytes: Long): String = when {
    bytes >= 1_000_000_000 -> "%.1f GB".format(bytes / 1e9)
    bytes >= 1_000_000 -> "%.0f MB".format(bytes / 1e6)
    bytes >= 1_000 -> "%.0f KB".format(bytes / 1e3)
    else -> "$bytes B"
}
