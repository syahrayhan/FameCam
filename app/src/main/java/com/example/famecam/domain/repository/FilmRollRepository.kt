package com.example.famecam.domain.repository

import android.graphics.Bitmap
import com.example.famecam.domain.model.ComputedFilmGrade
import com.example.famecam.domain.model.FilmPhoto
import com.example.famecam.domain.model.FilmRecipe
import com.example.famecam.domain.model.OpticalGlass
import kotlinx.coroutines.flow.StateFlow

/** Persistent Film Roll: graded JPEGs in MediaStore + ungraded originals for re-rendering. */
interface FilmRollRepository {

    /** Newest first. */
    val photos: StateFlow<List<FilmPhoto>>

    suspend fun loadPhotos()

    /**
     * Persists [gradedBitmap] to MediaStore and [originalBitmap] (downscaled) as the
     * non-destructive source. Does not recycle either bitmap.
     * [photoDraft]'s id/uri/path/size fields are filled in by the repository.
     */
    suspend fun saveCapturedBitmap(
        originalBitmap: Bitmap,
        gradedBitmap: Bitmap,
        photoDraft: FilmPhoto
    ): Result<FilmPhoto>

    /** Re-renders the photo from its original with a new recipe and overwrites the graded JPEG. */
    suspend fun updatePhotoRecipe(
        photoId: String,
        newRecipe: FilmRecipe,
        newFilmId: String,
        newPresetId: String?,
        newCode: String,
        grade: ComputedFilmGrade,
        optics: OpticalGlass
    ): Result<FilmPhoto>

    suspend fun toggleFavorite(photoId: String): Result<FilmPhoto>

    suspend fun deletePhoto(photoId: String): Result<Unit>

    suspend fun duplicatePhoto(photoId: String): Result<FilmPhoto>
}
