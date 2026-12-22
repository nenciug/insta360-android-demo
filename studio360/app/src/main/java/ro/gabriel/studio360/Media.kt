package ro.gabriel.studio360

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore

data class MediaItem(
    val id: Long,
    val uri: Uri,
    val name: String,
    val isVideo: Boolean,
    val durationMs: Long,
    val dateAddedSec: Long
) {
    val looks360: Boolean
        get() {
            val n = name.lowercase()
            return n.contains("360") || n.startsWith("vid_") && n.endsWith(".insv") ||
                n.endsWith(".insv") || n.endsWith(".insp")
        }
}

/** Reads the device gallery through MediaStore. Everything stays on-device. */
object MediaRepo {

    fun load(context: Context): List<MediaItem> {
        val items = mutableListOf<MediaItem>()
        items += query(
            context,
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            isVideo = true
        )
        items += query(
            context,
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            isVideo = false
        )
        return items.sortedByDescending { it.dateAddedSec }
    }

    private fun query(context: Context, collection: Uri, isVideo: Boolean): List<MediaItem> {
        val projection = if (isVideo) {
            arrayOf(
                MediaStore.MediaColumns._ID,
                MediaStore.MediaColumns.DISPLAY_NAME,
                MediaStore.MediaColumns.DATE_ADDED,
                MediaStore.Video.Media.DURATION
            )
        } else {
            arrayOf(
                MediaStore.MediaColumns._ID,
                MediaStore.MediaColumns.DISPLAY_NAME,
                MediaStore.MediaColumns.DATE_ADDED
            )
        }
        val result = mutableListOf<MediaItem>()
        try {
            context.contentResolver.query(
                collection,
                projection,
                null,
                null,
                MediaStore.MediaColumns.DATE_ADDED + " DESC"
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                val dateCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
                val durCol = if (isVideo) {
                    cursor.getColumnIndex(MediaStore.Video.Media.DURATION)
                } else -1
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    result += MediaItem(
                        id = id,
                        uri = ContentUris.withAppendedId(collection, id),
                        name = cursor.getString(nameCol) ?: "media-$id",
                        isVideo = isVideo,
                        durationMs = if (durCol >= 0) cursor.getLong(durCol) else 0L,
                        dateAddedSec = cursor.getLong(dateCol)
                    )
                }
            }
        } catch (e: SecurityException) {
            // Permission not granted yet; caller shows the permission prompt.
            return emptyList()
        }
        return result
    }
}

fun formatDuration(ms: Long): String {
    if (ms <= 0) return "--:--"
    val totalSec = ms / 1000
    val m = totalSec / 60
    val s = totalSec % 60
    return "%d:%02d".format(m, s)
}

/** Copies a local file into the public gallery (Movies/Pictures /360Studio). */
fun saveFileToGallery(context: Context, src: java.io.File, isVideo: Boolean): String? {
    return try {
        val name = src.name
        val collection = if (isVideo) {
            android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        } else {
            android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        }
        val values = android.content.ContentValues().apply {
            put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(
                android.provider.MediaStore.MediaColumns.MIME_TYPE,
                if (isVideo) "video/mp4" else "image/jpeg"
            )
            put(
                android.provider.MediaStore.MediaColumns.RELATIVE_PATH,
                if (isVideo) "Movies/360Studio" else "Pictures/360Studio"
            )
        }
        val uri = context.contentResolver.insert(collection, values) ?: return null
        context.contentResolver.openOutputStream(uri)?.use { out ->
            src.inputStream().use { it.copyTo(out) }
        } ?: return null
        if (isVideo) "Movies/360Studio/$name" else "Pictures/360Studio/$name"
    } catch (e: Exception) {
        null
    }
}
