package com.example.famecam.data.media

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.MediaStore
import com.example.famecam.data.imaging.FilmImageProcessor
import com.example.famecam.data.storage.JsonMappers
import com.example.famecam.data.storage.JsonMappers.mapObjects
import com.example.famecam.data.storage.JsonMappers.toJson
import com.example.famecam.data.storage.JsonMappers.toJsonArray
import com.example.famecam.domain.model.ComputedFilmGrade
import com.example.famecam.domain.model.FilmPhoto
import com.example.famecam.domain.model.FilmRecipe
import com.example.famecam.domain.model.OpticalGlass
import com.example.famecam.domain.repository.FilmRollRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Film Roll persistence:
 * - Graded JPEG → MediaStore `Pictures/FameCam` (visible in the system gallery).
 * - Ungraded original (≤ 2048px long edge) → `filesDir/originals/{id}.jpg` for re-rendering.
 * - Metadata index → `filesDir/film_roll.json` (survives restarts).
 */
class FilmRollRepositoryImpl(
    context: Context,
    private val imageProcessor: FilmImageProcessor
) : FilmRollRepository {

    private val appContext = context.applicationContext
    private val resolver get() = appContext.contentResolver
    private val originalsDir: File get() = File(appContext.filesDir, ORIGINALS_DIR).apply { mkdirs() }
    private val indexFile: File get() = File(appContext.filesDir, INDEX_FILE)
    private val mutex = Mutex()

    private val _photos = MutableStateFlow<List<FilmPhoto>>(emptyList())
    override val photos: StateFlow<List<FilmPhoto>> = _photos.asStateFlow()

    @Volatile
    private var loaded = false

    override suspend fun loadPhotos() = withContext(Dispatchers.IO) {
        mutex.withLock {
            val stored = readIndex()
            val alive = stored.filter { mediaExists(it.renderedUri) }
            _photos.value = alive.sortedByDescending { it.timestampMillis }
            if (alive.size != stored.size) writeIndex(_photos.value)
            loaded = true
        }
    }

    override suspend fun saveCapturedBitmap(
        originalBitmap: Bitmap,
        gradedBitmap: Bitmap,
        photoDraft: FilmPhoto
    ): Result<FilmPhoto> = withContext(Dispatchers.IO) {
        runCatching {
            ensureLoaded()
            val id = photoDraft.id.ifBlank { newId() }
            val originalFile = File(originalsDir, "$id.jpg")
            writeOriginal(originalBitmap, originalFile)

            val uri = try {
                insertJpeg(gradedBitmap, displayName(photoDraft.timestampMillis, id))
            } catch (t: Throwable) {
                originalFile.delete()
                throw t
            }

            val photo = photoDraft.copy(
                id = id,
                title = photoDraft.title.ifBlank { "Frame ${_photos.value.size + 1}" },
                renderedUri = uri.toString(),
                originalPath = originalFile.absolutePath,
                width = gradedBitmap.width,
                height = gradedBitmap.height
            )
            mutate { listOf(photo) + it }
            photo
        }
    }

    override suspend fun updatePhotoRecipe(
        photoId: String,
        newRecipe: FilmRecipe,
        newFilmId: String,
        newPresetId: String?,
        newCode: String,
        grade: ComputedFilmGrade,
        optics: OpticalGlass
    ): Result<FilmPhoto> = withContext(Dispatchers.IO) {
        runCatching {
            ensureLoaded()
            val photo = findPhoto(photoId)
            val originalPath = photo.originalPath
                ?: throw IllegalStateException("Original image is unavailable for re-rendering.")
            val original = BitmapFactory.decodeFile(originalPath)
                ?: throw IOException("Unable to decode original image.")

            val rendered = try {
                imageProcessor.process(
                    source = original,
                    grade = grade,
                    optics = optics,
                    aspectRatio = null,
                    mirror = false,
                    grainSeed = photo.id.hashCode().toLong()
                )
            } finally {
                original.recycle()
            }

            try {
                val targetUri = overwriteOrInsert(photo, rendered)
                val updated = photo.copy(
                    renderedUri = targetUri.toString(),
                    recipe = newRecipe,
                    filmId = newFilmId,
                    presetId = newPresetId,
                    code = newCode,
                    optics = optics,
                    width = rendered.width,
                    height = rendered.height
                )
                mutate { list -> list.map { if (it.id == photoId) updated else it } }
                updated
            } finally {
                rendered.recycle()
            }
        }
    }

    override suspend fun toggleFavorite(photoId: String): Result<FilmPhoto> = withContext(Dispatchers.IO) {
        runCatching {
            ensureLoaded()
            val updated = findPhoto(photoId).let { it.copy(favorite = !it.favorite) }
            mutate { list -> list.map { if (it.id == photoId) updated else it } }
            updated
        }
    }

    override suspend fun deletePhoto(photoId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            ensureLoaded()
            val photo = findPhoto(photoId)
            // May throw RecoverableSecurityException if the app no longer owns the media item
            // (e.g. after reinstall); we still drop it from the roll.
            runCatching { resolver.delete(Uri.parse(photo.renderedUri), null, null) }
            photo.originalPath?.let { runCatching { File(it).delete() } }
            mutate { list -> list.filterNot { it.id == photoId } }
            Unit
        }
    }

    override suspend fun duplicatePhoto(photoId: String): Result<FilmPhoto> = withContext(Dispatchers.IO) {
        runCatching {
            ensureLoaded()
            val source = findPhoto(photoId)
            val newId = newId()
            val now = System.currentTimeMillis()

            val newOriginal = source.originalPath?.let { path ->
                val src = File(path)
                if (src.exists()) File(originalsDir, "$newId.jpg").also { src.copyTo(it, overwrite = true) } else null
            }

            val newUri = try {
                copyMedia(Uri.parse(source.renderedUri), displayName(now, newId))
            } catch (t: Throwable) {
                newOriginal?.delete()
                throw t
            }

            val copy = source.copy(
                id = newId,
                title = "${source.title} Copy",
                renderedUri = newUri.toString(),
                originalPath = newOriginal?.absolutePath,
                favorite = false,
                timestampMillis = now
            )
            mutate { list ->
                val index = list.indexOfFirst { it.id == photoId }
                if (index < 0) listOf(copy) + list else list.toMutableList().apply { add(index, copy) }
            }
            copy
        }
    }

    // region Internals

    private suspend fun ensureLoaded() {
        if (!loaded) loadPhotos()
    }

    private fun findPhoto(id: String): FilmPhoto =
        _photos.value.firstOrNull { it.id == id } ?: throw NoSuchElementException("Photo $id not found.")

    private suspend fun mutate(transform: (List<FilmPhoto>) -> List<FilmPhoto>) {
        mutex.withLock {
            val next = transform(_photos.value)
            _photos.value = next
            writeIndex(next)
        }
    }

    private fun readIndex(): List<FilmPhoto> {
        val file = indexFile
        if (!file.exists()) return emptyList()
        return runCatching { JSONArray(file.readText()).mapObjects(JsonMappers::photoFromJson) }.getOrElse { emptyList() }
    }

    /** Atomic write via temp file + rename. */
    private fun writeIndex(list: List<FilmPhoto>) {
        val json = list.toJsonArray { it.toJson() }.toString()
        val tmp = File(appContext.filesDir, "$INDEX_FILE.tmp")
        tmp.writeText(json)
        if (!tmp.renameTo(indexFile)) {
            indexFile.writeText(json)
            tmp.delete()
        }
    }

    private fun mediaExists(uriString: String): Boolean = runCatching {
        resolver.query(Uri.parse(uriString), arrayOf(MediaStore.MediaColumns._ID), null, null, null)
            ?.use { it.count > 0 } ?: false
    }.getOrDefault(true) // Keep entries when we cannot tell (e.g. permission edge cases).

    private fun writeOriginal(bitmap: Bitmap, file: File) {
        val longEdge = max(bitmap.width, bitmap.height)
        val scaled = if (longEdge > ORIGINAL_MAX_LONG_EDGE) {
            val s = ORIGINAL_MAX_LONG_EDGE.toFloat() / longEdge
            Bitmap.createScaledBitmap(
                bitmap,
                max(1, (bitmap.width * s).roundToInt()),
                max(1, (bitmap.height * s).roundToInt()),
                true
            )
        } else {
            bitmap
        }
        try {
            file.outputStream().use { out ->
                if (!scaled.compress(Bitmap.CompressFormat.JPEG, ORIGINAL_JPEG_QUALITY, out)) {
                    throw IOException("Failed to encode original image.")
                }
            }
        } finally {
            if (scaled !== bitmap) scaled.recycle()
        }
    }

    private fun newPendingValues(displayName: String) = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
        put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
        put(MediaStore.MediaColumns.RELATIVE_PATH, RELATIVE_PATH)
        put(MediaStore.MediaColumns.IS_PENDING, 1)
    }

    private fun insertJpeg(bitmap: Bitmap, displayName: String): Uri {
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, newPendingValues(displayName))
            ?: throw IOException("MediaStore insert failed.")
        try {
            resolver.openOutputStream(uri)?.use { out ->
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, RENDERED_JPEG_QUALITY, out)) {
                    throw IOException("Failed to encode graded image.")
                }
            } ?: throw IOException("Unable to open MediaStore output stream.")
            publish(uri)
            return uri
        } catch (t: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            throw t
        }
    }

    private fun copyMedia(source: Uri, displayName: String): Uri {
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, newPendingValues(displayName))
            ?: throw IOException("MediaStore insert failed.")
        try {
            val input = resolver.openInputStream(source) ?: throw IOException("Unable to read source photo.")
            input.use { inp ->
                resolver.openOutputStream(uri)?.use { out -> inp.copyTo(out) }
                    ?: throw IOException("Unable to open MediaStore output stream.")
            }
            publish(uri)
            return uri
        } catch (t: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            throw t
        }
    }

    /** Overwrites the existing MediaStore item; if it is gone or not ours, inserts a new one. */
    private fun overwriteOrInsert(photo: FilmPhoto, bitmap: Bitmap): Uri {
        val existing = Uri.parse(photo.renderedUri)
        val overwritten = runCatching {
            resolver.openOutputStream(existing, "wt")?.use { out ->
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, RENDERED_JPEG_QUALITY, out)) {
                    throw IOException("Failed to encode graded image.")
                }
            } ?: throw IOException("Unable to open MediaStore output stream.")
        }.isSuccess
        return if (overwritten) existing else insertJpeg(bitmap, displayName(System.currentTimeMillis(), photo.id))
    }

    private fun publish(uri: Uri) {
        resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
    }

    private fun displayName(timestamp: Long, id: String): String {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(timestamp))
        return "FAMECAM_${stamp}_${id.takeLast(6)}"
    }

    private fun newId(): String = "photo-" + UUID.randomUUID().toString()

    // endregion

    companion object {
        const val RELATIVE_PATH = "Pictures/FameCam"
        private const val ORIGINALS_DIR = "originals"
        private const val INDEX_FILE = "film_roll.json"
        private const val ORIGINAL_MAX_LONG_EDGE = 2048
        private const val ORIGINAL_JPEG_QUALITY = 92
        private const val RENDERED_JPEG_QUALITY = 95

        fun newPhotoId(): String = "photo-" + UUID.randomUUID().toString()
    }
}
