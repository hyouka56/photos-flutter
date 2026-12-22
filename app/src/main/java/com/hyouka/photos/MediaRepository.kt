package com.hyouka.photos

import android.content.ContentResolver
import android.content.ContentUris
import android.net.Uri
import android.provider.MediaStore
import android.provider.OpenableColumns

data class PhotoItem(
    val id: Long, val uri: Uri, val name: String, val album: String,
    val isVideo: Boolean, val date: Long = 0, val size: Long = 0
)

object MediaRepository {
    fun load(resolver: ContentResolver): List<PhotoItem> =
        (query(resolver, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, false) +
            query(resolver, MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true))
            .sortedWith(compareByDescending<PhotoItem> { it.date }.thenByDescending { it.id })

    private fun query(resolver: ContentResolver, collection: Uri, video: Boolean): List<PhotoItem> = runCatching {
        val columns = arrayOf("_id", "_display_name", "bucket_display_name", "datetaken", "date_added", "_size")
        resolver.query(collection, columns, null, null, null)?.use { c ->
            buildList {
                while (c.moveToNext()) {
                    val id = c.getLong(0)
                    val taken = c.getLong(3)
                    add(PhotoItem(
                        id, ContentUris.withAppendedId(collection, id),
                        c.getString(1) ?: "Media", c.getString(2) ?: "Other", video,
                        if (taken > 0) taken else c.getLong(4) * 1000, c.getLong(5)
                    ))
                }
            }
        } ?: emptyList()
    }.getOrDefault(emptyList())

    /** Returns the sibling list and start index for a file opened from another app. */
    fun resolveExternal(
        resolver: ContentResolver, uri: Uri, mimeHint: String?, permitted: Boolean
    ): Pair<List<PhotoItem>, Int> {
        var name = uri.lastPathSegment ?: "Media"
        var size = -1L
        runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use {
                if (it.moveToFirst()) {
                    name = it.getString(0) ?: name
                    size = it.getLong(1)
                }
            }
        }
        val mime = mimeHint ?: runCatching { resolver.getType(uri) }.getOrNull()
        val video = mime?.startsWith("video/") == true
        if (permitted) {
            val all = load(resolver)
            val mediaId = if (uri.authority == MediaStore.AUTHORITY) uri.lastPathSegment?.toLongOrNull() else null
            val match = all.firstOrNull { it.id == mediaId && it.isVideo == video }
                ?: all.firstOrNull { it.name == name && it.size == size }
            if (match != null) {
                val siblings = all.filter { it.album == match.album }
                return siblings to siblings.indexOf(match)
            }
        }
        return listOf(PhotoItem(-1, uri, name, "Other", video)) to 0
    }
}
