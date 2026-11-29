package com.example.famecam.data.media

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.provider.MediaStore
import com.example.famecam.domain.model.CapturedMedia
import com.example.famecam.domain.repository.MediaGalleryRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Android 10+ (minSdk 29) Scoped Storage implementation backed by [MediaStore].
 * Stores photos in Pictures/FameCam and videos in Movies/FameCam without requiring
 * legacy external storage permissions.
 */
class MediaStoreRepositoryImpl(
    private val context: Context
) : MediaGalleryRepository {

    override fun createPhotoContentValues(): ContentValues {
        val timestamp = formatTimestamp()
        return ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "FAMECAM_$timestamp")
            put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, PHOTO_RELATIVE_PATH)
        }
    }

    override fun createVideoContentValues(): ContentValues {
        val timestamp = formatTimestamp()
        return ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "FAMECAM_VID_$timestamp")
            put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, VIDEO_RELATIVE_PATH)
        }
    }

    override suspend fun getLatestCapturedMedia(): CapturedMedia? = withContext(Dispatchers.IO) {
        val latestPhoto = queryLatestFrom(
            collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            isVideo = false
        )
        val latestVideo = queryLatestFrom(
            collection = MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            isVideo = true
        )
        listOfNotNull(latestPhoto, latestVideo)
            .maxByOrNull { it.timestampMillis }
    }

    private fun queryLatestFrom(
        collection: android.net.Uri,
        isVideo: Boolean
    ): CapturedMedia? {
        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DATE_ADDED
        )
        val sortOrder = "${MediaStore.MediaColumns.DATE_ADDED} DESC"
        return runCatching {
            context.contentResolver.query(
                collection,
                projection,
                null,
                null,
                sortOrder
            )?.use { cursor ->
                if (!cursor.moveToFirst()) return@use null
                val idColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val dateColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
                val id = cursor.getLong(idColumn)
                val dateAddedSec = cursor.getLong(dateColumn)
                val contentUri = ContentUris.withAppendedId(collection, id)
                CapturedMedia(
                    uriString = contentUri.toString(),
                    isVideo = isVideo,
                    timestampMillis = dateAddedSec * 1_000L
                )
            }
        }.getOrNull()
    }

    private fun formatTimestamp(): String =
        SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())

    companion object {
        private const val PHOTO_RELATIVE_PATH = "Pictures/FameCam"
        private const val VIDEO_RELATIVE_PATH = "Movies/FameCam"
    }
}
