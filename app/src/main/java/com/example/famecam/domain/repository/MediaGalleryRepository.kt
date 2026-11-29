package com.example.famecam.domain.repository

import android.content.ContentValues
import com.example.famecam.domain.model.CapturedMedia

/**
 * Handles MediaStore output metadata creation and recent gallery item queries.
 */
interface MediaGalleryRepository {
    fun createPhotoContentValues(): ContentValues
    fun createVideoContentValues(): ContentValues
    suspend fun getLatestCapturedMedia(): CapturedMedia?
}
