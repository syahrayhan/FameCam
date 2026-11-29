package com.example.famecam.data.imaging

import android.graphics.Bitmap
import android.graphics.BlendMode
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import com.example.famecam.domain.model.ComputedFilmGrade
import com.example.famecam.domain.model.FilmAspectRatio
import com.example.famecam.domain.model.OpticalGlass
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Stateless, thread-safe film renderer for still images.
 *
 * Pipeline (mirrors the Open Design viewfinder layer stack):
 * 1. [prepare]: rotate → mirror (front camera) → center-crop to [FilmAspectRatio] → downscale.
 * 2. [applyGrade]: CSS-equivalent color matrix (brightness → contrast → saturate → sepia →
 *    hue-rotate) → highlight bloom / halation → shadow fade lift → deterministic grain →
 *    radial vignette → optical glass glow.
 *
 * Every function returns a NEW bitmap and never recycles caller-provided inputs; all internal
 * intermediates are recycled before returning.
 */
class FilmImageProcessor {

    /** Rotates/mirrors/crops/downscales [source] into a new ARGB_8888 bitmap (ungraded). */
    suspend fun prepare(
        source: Bitmap,
        rotationDegrees: Int = 0,
        mirror: Boolean = false,
        aspectRatio: FilmAspectRatio? = null,
        maxLongEdge: Int = DEFAULT_MAX_LONG_EDGE
    ): Bitmap = withContext(Dispatchers.Default) {
        prepareBlocking(source, rotationDegrees, mirror, aspectRatio, maxLongEdge)
    }

    /** Applies the full film grade to [source] (already oriented/cropped). Returns a new bitmap. */
    suspend fun applyGrade(
        source: Bitmap,
        grade: ComputedFilmGrade,
        optics: OpticalGlass,
        grainSeed: Long = 0L
    ): Bitmap = withContext(Dispatchers.Default) {
        applyGradeBlocking(source, grade, optics, grainSeed)
    }

    /** Convenience: [prepare] + [applyGrade]. The intermediate prepared bitmap is recycled. */
    suspend fun process(
        source: Bitmap,
        grade: ComputedFilmGrade,
        optics: OpticalGlass,
        aspectRatio: FilmAspectRatio? = null,
        mirror: Boolean = false,
        rotationDegrees: Int = 0,
        grainSeed: Long = 0L,
        maxLongEdge: Int = DEFAULT_MAX_LONG_EDGE
    ): Bitmap = withContext(Dispatchers.Default) {
        val prepared = prepareBlocking(source, rotationDegrees, mirror, aspectRatio, maxLongEdge)
        try {
            applyGradeBlocking(prepared, grade, optics, grainSeed)
        } finally {
            if (prepared !== source) prepared.recycle()
        }
    }

    // region Geometry

    private fun prepareBlocking(
        source: Bitmap,
        rotationDegrees: Int,
        mirror: Boolean,
        aspectRatio: FilmAspectRatio?,
        maxLongEdge: Int
    ): Bitmap {
        val rotation = ((rotationDegrees % 360) + 360) % 360
        val swap = rotation == 90 || rotation == 270
        val orientedW = if (swap) source.height else source.width
        val orientedH = if (swap) source.width else source.height

        val (cropW, cropH) = computeCrop(orientedW, orientedH, aspectRatio)
        val scale = min(1f, maxLongEdge.toFloat() / max(cropW, cropH).toFloat())
        val outW = max(1, (cropW * scale).roundToInt())
        val outH = max(1, (cropH * scale).roundToInt())

        val matrix = Matrix().apply {
            postTranslate(-source.width / 2f, -source.height / 2f)
            if (rotation != 0) postRotate(rotation.toFloat())
            if (mirror) postScale(-1f, 1f)
            postScale(scale, scale)
            postTranslate(outW / 2f, outH / 2f)
        }

        val output = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        Canvas(output).drawBitmap(source, matrix, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        return output
    }

    /** Center crop size in oriented space. Ratio is applied along the image's long edge. */
    private fun computeCrop(w: Int, h: Int, aspectRatio: FilmAspectRatio?): Pair<Int, Int> {
        if (aspectRatio == null) return w to h
        val landscape = w >= h
        val target = if (landscape) aspectRatio.ratio else 1f / aspectRatio.ratio // width / height
        val current = w.toFloat() / h.toFloat()
        return if (current > target) {
            (h * target).roundToInt().coerceIn(1, w) to h
        } else {
            w to (w / target).roundToInt().coerceIn(1, h)
        }
    }

    // endregion

    // region Grade

    private fun applyGradeBlocking(
        source: Bitmap,
        grade: ComputedFilmGrade,
        optics: OpticalGlass,
        grainSeed: Long
    ): Bitmap {
        val w = source.width
        val h = source.height
        val output = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)

        // 1. Color grade.
        val gradePaint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(buildColorMatrixValues(grade))
        }
        canvas.drawBitmap(source, 0f, 0f, gradePaint)

        // 2. Bloom / halation (highlight glow + warm leak).
        if (grade.bloomAlpha > 0.001f) {
            drawHighlightBloom(canvas, output, grade)
            drawRadialOverlay(
                canvas, w, h,
                centerX = 0.62f, centerY = 0.34f, circle = true,
                colors = BLOOM_COLORS, stops = BLOOM_STOPS,
                alpha = grade.bloomAlpha * BLOOM_LEAK_STRENGTH,
                blendMode = BlendMode.SCREEN, mono = grade.isMono
            )
        }

        // 3. Shadow fade lift (bottom-up milky gradient, screen).
        if (grade.fadeAlpha > 0.001f) {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(0f, h.toFloat(), 0f, 0f, FADE_COLORS, FADE_STOPS, Shader.TileMode.CLAMP)
                alpha = alphaByte(grade.fadeAlpha)
                blendMode = BlendMode.SCREEN
            }
            canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
        }

        // 4. Film grain (deterministic, overlay blend, scaled to resolution).
        if (grade.grainAlpha > 0.001f) {
            drawGrain(canvas, w, h, grade.grainAlpha, grainSeed)
        }

        // 5. Vignette.
        if (grade.vignetteAlpha > 0.001f) {
            drawRadialOverlay(
                canvas, w, h,
                centerX = 0.5f, centerY = 0.5f, circle = false,
                colors = VIGNETTE_COLORS, stops = VIGNETTE_STOPS,
                alpha = grade.vignetteAlpha, blendMode = BlendMode.SRC_OVER, mono = false
            )
        }

        // 6. Optical glass glow.
        if (grade.opticsFxAlpha > 0.001f) {
            val spec = opticsSpec(optics)
            if (spec != null) {
                drawRadialOverlay(
                    canvas, w, h,
                    centerX = spec.centerX, centerY = spec.centerY, circle = spec.circle,
                    colors = spec.colors, stops = spec.stops,
                    alpha = grade.opticsFxAlpha * OPTICS_STILL_STRENGTH,
                    blendMode = BlendMode.SCREEN, mono = grade.isMono
                )
            }
        }

        return output
    }

    /**
     * Extracts highlights at low resolution, blurs them by successive bilinear rescaling and
     * screens them back with a warm (or neutral for mono) tint.
     */
    private fun drawHighlightBloom(canvas: Canvas, graded: Bitmap, grade: ComputedFilmGrade) {
        val w = graded.width
        val h = graded.height
        val midW = max(1, w / 4)
        val midH = max(1, h / 4)
        val smallW = max(1, w / 16)
        val smallH = max(1, h / 16)
        if (smallW < 2 || smallH < 2) return

        val filterPaint = Paint(Paint.FILTER_BITMAP_FLAG)
        val mid = Bitmap.createBitmap(midW, midH, Bitmap.Config.ARGB_8888)
        val small = Bitmap.createBitmap(smallW, smallH, Bitmap.Config.ARGB_8888)
        try {
            // Downscale + threshold highlights + warm tint in one pass.
            val threshold = Paint(Paint.FILTER_BITMAP_FLAG).apply {
                colorFilter = ColorMatrixColorFilter(highlightMatrix(grade.isMono))
            }
            Canvas(mid).drawBitmap(graded, null, android.graphics.Rect(0, 0, midW, midH), threshold)
            Canvas(small).drawBitmap(mid, null, android.graphics.Rect(0, 0, smallW, smallH), filterPaint)
            // Upscale back into mid (soft), then onto the full frame.
            val midCanvas = Canvas(mid)
            midCanvas.drawColor(0, android.graphics.PorterDuff.Mode.CLEAR)
            midCanvas.drawBitmap(small, null, android.graphics.Rect(0, 0, midW, midH), filterPaint)

            val screen = Paint(Paint.FILTER_BITMAP_FLAG).apply {
                alpha = alphaByte(grade.bloomAlpha * BLOOM_HIGHLIGHT_STRENGTH)
                blendMode = BlendMode.SCREEN
            }
            canvas.drawBitmap(mid, null, android.graphics.Rect(0, 0, w, h), screen)
        } finally {
            mid.recycle()
            small.recycle()
        }
    }

    private fun highlightMatrix(mono: Boolean): FloatArray {
        // Luma-weighted highlight key: (luma - 0.62) * 2.6, tinted.
        val k = 2.6f
        val offset = -0.62f * 255f * k
        val (tr, tg, tb) = if (mono) Triple(1f, 1f, 1f) else Triple(1f, 0.78f, 0.56f)
        val lr = 0.2126f * k
        val lg = 0.7152f * k
        val lb = 0.0722f * k
        return floatArrayOf(
            lr * tr, lg * tr, lb * tr, 0f, offset * tr,
            lr * tg, lg * tg, lb * tg, 0f, offset * tg,
            lr * tb, lg * tb, lb * tb, 0f, offset * tb,
            0f, 0f, 0f, 1f, 0f
        )
    }

    private fun drawGrain(canvas: Canvas, w: Int, h: Int, alpha: Float, seed: Long) {
        val tile = createGrainTile(seed)
        try {
            val scale = max(1f, min(w, h) / GRAIN_REFERENCE_SHORT_EDGE)
            val shader = BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT).apply {
                setLocalMatrix(Matrix().apply { setScale(scale, scale) })
            }
            val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
                this.shader = shader
                this.alpha = alphaByte(alpha)
                blendMode = BlendMode.OVERLAY
            }
            canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
        } finally {
            tile.recycle()
        }
    }

    private fun createGrainTile(seed: Long): Bitmap {
        val size = GRAIN_TILE_SIZE
        val random = Random(seed xor GRAIN_SEED_SALT)
        val pixels = IntArray(size * size)
        for (i in pixels.indices) {
            // Sum of two uniforms → soft triangular distribution around mid-grey.
            val n = (random.nextFloat() + random.nextFloat()) * 0.5f
            val v = (128f + (n - 0.5f) * 2f * 0.55f * 127f).roundToInt().coerceIn(0, 255)
            pixels[i] = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
        }
        return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
    }

    /**
     * Draws a CSS-like radial gradient overlay. When [circle] is false, an ellipse matching the
     * CSS `ellipse at center` (farthest-corner) geometry is produced.
     */
    private fun drawRadialOverlay(
        canvas: Canvas,
        w: Int,
        h: Int,
        centerX: Float,
        centerY: Float,
        circle: Boolean,
        colors: IntArray,
        stops: FloatArray,
        alpha: Float,
        blendMode: BlendMode,
        mono: Boolean
    ) {
        val cx = w * centerX
        val cy = h * centerY
        val farX = max(cx, w - cx)
        val farY = max(cy, h - cy)
        val resolvedColors = if (mono) IntArray(colors.size) { toGray(colors[it]) } else colors
        val shader = if (circle) {
            val radius = sqrt(farX * farX + farY * farY).coerceAtLeast(1f)
            RadialGradient(cx, cy, radius, resolvedColors, stops, Shader.TileMode.CLAMP)
        } else {
            val rx = (farX * SQRT2).coerceAtLeast(1f)
            val ry = (farY * SQRT2).coerceAtLeast(1f)
            RadialGradient(cx, cy, rx, resolvedColors, stops, Shader.TileMode.CLAMP).apply {
                setLocalMatrix(Matrix().apply { setScale(1f, ry / rx, cx, cy) })
            }
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.shader = shader
            this.alpha = alphaByte(alpha)
            this.blendMode = blendMode
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
    }

    // endregion

    companion object {
        const val DEFAULT_MAX_LONG_EDGE = 4032

        private const val SQRT2 = 1.4142135f
        private const val GRAIN_TILE_SIZE = 256
        private const val GRAIN_REFERENCE_SHORT_EDGE = 1400f
        private const val GRAIN_SEED_SALT = 0x5F3759DFL

        /** Overlay strengths for still output (viewfinder uses 1.0 on the gradient layers). */
        private const val BLOOM_HIGHLIGHT_STRENGTH = 0.75f
        private const val BLOOM_LEAK_STRENGTH = 0.35f
        private const val OPTICS_STILL_STRENGTH = 0.6f

        // Prototype CSS gradients (ARGB). Shared with Compose overlays in Wave 2.
        val BLOOM_COLORS = intArrayOf(0xEBFFD6AA.toInt(), 0x57FF9C7C, 0x00FF9C7C)
        val BLOOM_STOPS = floatArrayOf(0f, 0.28f, 0.64f)
        val FADE_COLORS = intArrayOf(0xEBFFF5EA.toInt(), 0x24FFF5EA, 0x00FFF5EA)
        val FADE_STOPS = floatArrayOf(0f, 0.72f, 1f)
        val VIGNETTE_COLORS = intArrayOf(0x00000000, 0x00000000, 0xD1000000.toInt())
        val VIGNETTE_STOPS = floatArrayOf(0f, 0.42f, 1f)

        data class OpticsOverlaySpec(
            val centerX: Float,
            val centerY: Float,
            val circle: Boolean,
            val colors: IntArray,
            val stops: FloatArray
        )

        fun opticsSpec(optics: OpticalGlass): OpticsOverlaySpec? = when (optics) {
            OpticalGlass.CLEAN -> null
            OpticalGlass.QUARTER_MIST -> OpticsOverlaySpec(
                0.5f, 0.5f, false,
                intArrayOf(0x8CFFF7EE.toInt(), 0x3DFFE8D2, 0x14FFFFFF), floatArrayOf(0f, 0.70f, 1f)
            )
            OpticalGlass.DREAMY_SOFT -> OpticsOverlaySpec(
                0.5f, 0.5f, false,
                intArrayOf(0x85FFFFFF.toInt(), 0x52FFE2D4, 0x29FFFFFF), floatArrayOf(0f, 0.64f, 1f)
            )
            OpticalGlass.WARM_HALATION -> OpticsOverlaySpec(
                0.68f, 0.38f, true,
                intArrayOf(0xA8FFB87A.toInt(), 0x42FF785C, 0x00FF785C), floatArrayOf(0f, 0.46f, 0.76f)
            )
        }

        private fun alphaByte(alpha: Float): Int = (alpha.coerceIn(0f, 1f) * 255f).roundToInt()

        private fun toGray(color: Int): Int {
            val a = (color ushr 24) and 0xFF
            val r = (color shr 16) and 0xFF
            val g = (color shr 8) and 0xFF
            val b = color and 0xFF
            val l = (0.2126f * r + 0.7152f * g + 0.0722f * b).roundToInt().coerceIn(0, 255)
            return (a shl 24) or (l shl 16) or (l shl 8) or l
        }

        /**
         * Builds the 4×5 row-major color matrix (offsets in 0..255 space, compatible with both
         * `android.graphics.ColorMatrix` and Compose `ColorMatrix`) equivalent to the CSS filter
         * chain `brightness() contrast() saturate() sepia() hue-rotate()`.
         */
        fun buildColorMatrixValues(grade: ComputedFilmGrade): FloatArray {
            var m = brightnessMatrix(grade.brightness)
            m = concat(contrastMatrix(grade.contrast), m)
            m = concat(saturateMatrix(if (grade.isMono) 0f else grade.saturation), m)
            m = concat(sepiaMatrix(grade.sepia), m)
            m = concat(hueRotateMatrix(grade.hueDegrees), m)
            return m
        }

        private fun brightnessMatrix(b: Float) = floatArrayOf(
            b, 0f, 0f, 0f, 0f,
            0f, b, 0f, 0f, 0f,
            0f, 0f, b, 0f, 0f,
            0f, 0f, 0f, 1f, 0f
        )

        private fun contrastMatrix(c: Float): FloatArray {
            val t = (0.5f - 0.5f * c) * 255f
            return floatArrayOf(
                c, 0f, 0f, 0f, t,
                0f, c, 0f, 0f, t,
                0f, 0f, c, 0f, t,
                0f, 0f, 0f, 1f, 0f
            )
        }

        private fun saturateMatrix(s: Float) = floatArrayOf(
            0.213f + 0.787f * s, 0.715f - 0.715f * s, 0.072f - 0.072f * s, 0f, 0f,
            0.213f - 0.213f * s, 0.715f + 0.285f * s, 0.072f - 0.072f * s, 0f, 0f,
            0.213f - 0.213f * s, 0.715f - 0.715f * s, 0.072f + 0.928f * s, 0f, 0f,
            0f, 0f, 0f, 1f, 0f
        )

        private fun sepiaMatrix(amount: Float): FloatArray {
            val a = amount.coerceIn(0f, 1f)
            val i = 1f - a
            return floatArrayOf(
                0.393f + 0.607f * i, 0.769f - 0.769f * i, 0.189f - 0.189f * i, 0f, 0f,
                0.349f - 0.349f * i, 0.686f + 0.314f * i, 0.168f - 0.168f * i, 0f, 0f,
                0.272f - 0.272f * i, 0.534f - 0.534f * i, 0.131f + 0.869f * i, 0f, 0f,
                0f, 0f, 0f, 1f, 0f
            )
        }

        private fun hueRotateMatrix(degrees: Float): FloatArray {
            val rad = degrees * PI.toFloat() / 180f
            val c = cos(rad)
            val s = sin(rad)
            return floatArrayOf(
                0.213f + c * 0.787f - s * 0.213f, 0.715f - c * 0.715f - s * 0.715f, 0.072f - c * 0.072f + s * 0.928f, 0f, 0f,
                0.213f - c * 0.213f + s * 0.143f, 0.715f + c * 0.285f + s * 0.140f, 0.072f - c * 0.072f - s * 0.283f, 0f, 0f,
                0.213f - c * 0.213f - s * 0.787f, 0.715f - c * 0.715f + s * 0.715f, 0.072f + c * 0.928f + s * 0.072f, 0f, 0f,
                0f, 0f, 0f, 1f, 0f
            )
        }

        /** Returns a ∘ b (apply [b] first, then [a]). */
        private fun concat(a: FloatArray, b: FloatArray): FloatArray {
            val out = FloatArray(20)
            for (row in 0 until 4) {
                for (col in 0 until 5) {
                    var sum = 0f
                    for (k in 0 until 4) sum += a[row * 5 + k] * b[k * 5 + col]
                    if (col == 4) sum += a[row * 5 + 4]
                    out[row * 5 + col] = sum
                }
            }
            return out
        }
    }
}
