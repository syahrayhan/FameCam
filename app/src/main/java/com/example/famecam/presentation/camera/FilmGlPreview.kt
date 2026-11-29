package com.example.famecam.presentation.camera

import android.content.Context
import android.graphics.SurfaceTexture
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.util.Log
import android.view.Surface
import androidx.camera.core.SurfaceRequest
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.abs

private const val TAG = "FilmGlPreview"

/**
 * Hoisted state for [FilmGlPreview]: exposes the exact view → camera-buffer mapping the renderer
 * used for the last drawn frame, so tap-to-focus lands on the pixel the user actually touched
 * (accounting for sensor rotation, front-camera mirroring and the center-crop).
 */
@Stable
class FilmGlPreviewState {
    @Volatile
    internal var mapping: ViewToSurfaceMapping? = null

    /**
     * Maps a point in the preview's own coordinate space ([viewSize] px) to the
     * [SurfaceRequest.getResolution] space expected by `SurfaceOrientedMeteringPointFactory`.
     */
    fun mapToSurface(point: Offset, viewSize: IntSize, request: SurfaceRequest): Offset? {
        if (viewSize.width <= 0 || viewSize.height <= 0) return null
        val res = request.resolution
        val m = mapping
        if (m == null || m.resolutionW != res.width || m.resolutionH != res.height) {
            // No frame drawn yet: plain proportional mapping.
            return Offset(
                (point.x / viewSize.width) * res.width,
                (point.y / viewSize.height) * res.height
            )
        }
        return m.map(point.x / viewSize.width, point.y / viewSize.height)
    }
}

@Composable
fun rememberFilmGlPreviewState(): FilmGlPreviewState = remember { FilmGlPreviewState() }

/** Immutable snapshot of the renderer's transform (texture matrix + crop scale). */
internal class ViewToSurfaceMapping(
    private val stMatrix: FloatArray,
    private val scaleX: Float,
    private val scaleY: Float,
    val resolutionW: Int,
    val resolutionH: Int
) {
    /** [nx], [ny] are normalized view coords, origin top-left. */
    fun map(nx: Float, ny: Float): Offset {
        // View → NDC → quad position (undo center-crop scale) → quad UV (origin bottom-left).
        val px = (nx * 2f - 1f) / scaleX
        val py = (1f - ny * 2f) / scaleY
        val u = (px + 1f) * 0.5f
        val v = (py + 1f) * 0.5f
        // Column-major 4x4 × (u, v, 0, 1). Resulting texture coords have origin at the first
        // (top) row of the camera buffer, matching the surface-oriented metering space.
        val tx = stMatrix[0] * u + stMatrix[4] * v + stMatrix[12]
        val ty = stMatrix[1] * u + stMatrix[5] * v + stMatrix[13]
        return Offset(
            tx.coerceIn(0f, 1f) * resolutionW,
            ty.coerceIn(0f, 1f) * resolutionH
        )
    }
}

/**
 * Live camera viewfinder rendered through OpenGL ES 2.0 so the film grade is visible in real time.
 *
 * The camera stream is consumed as a `GL_TEXTURE_EXTERNAL_OES` [SurfaceTexture] and every frame is
 * pushed through the same 4×5 Android `ColorMatrix` that [com.example.famecam.data.imaging.FilmImageProcessor]
 * bakes into the captured JPEG, so the viewfinder and the saved photo match.
 *
 * Output is always upright (via [SurfaceTexture.getTransformMatrix]), unstretched and center-cropped
 * (`ContentScale.Crop`) for both rear and front cameras.
 *
 * @param colorMatrix 20 floats, row-major Android `ColorMatrix` layout (offsets in 0‥255).
 */
@Composable
fun FilmGlPreview(
    surfaceRequest: SurfaceRequest?,
    colorMatrix: FloatArray,
    modifier: Modifier = Modifier,
    state: FilmGlPreviewState = rememberFilmGlPreviewState()
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val holder = remember { GlViewHolder() }

    AndroidView(
        modifier = modifier,
        factory = { context ->
            createGlView(context, state).also { holder.view = it }
        },
        update = { view ->
            val renderer = view.filmRenderer
            renderer.setColorMatrix(colorMatrix)
            if (surfaceRequest != null) renderer.submitRequest(surfaceRequest)
            view.requestRender()
        },
        onRelease = { view ->
            view.filmRenderer.release(view)
            holder.view = null
        }
    )

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            val view = holder.view ?: return@LifecycleEventObserver
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    view.onResume()
                    view.requestRender()
                }
                Lifecycle.Event.ON_PAUSE -> view.filmRenderer.pause(view)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
}

private class GlViewHolder {
    var view: FilmGlSurfaceView? = null
}

private class FilmGlSurfaceView(context: Context, val filmRenderer: FilmGlRenderer) : GLSurfaceView(context)

private fun createGlView(context: Context, state: FilmGlPreviewState): FilmGlSurfaceView {
    val renderer = FilmGlRenderer(ContextCompat.getMainExecutor(context), state)
    return FilmGlSurfaceView(context, renderer).apply {
        setEGLContextClientVersion(2)
        preserveEGLContextOnPause = true
        setRenderer(renderer)
        renderMode = GLSurfaceView.RENDERMODE_WHEN_DIRTY
        renderer.attach(this)
    }
}

/**
 * One SurfaceRequest ↔ SurfaceTexture binding. The SurfaceTexture is released only after BOTH the
 * camera has finished with the Surface (provideSurface result) AND the renderer has dropped it.
 */
private class Binding(
    val request: SurfaceRequest,
    val surfaceTexture: SurfaceTexture,
    val surface: Surface,
    var textureId: Int
) {
    private val refs = AtomicInteger(2)
    @Volatile var rendererDropped = false
        private set

    fun dropFromRenderer() {
        if (rendererDropped) return
        rendererDropped = true
        unref()
    }

    fun onProviderDone() = unref()

    private fun unref() {
        if (refs.decrementAndGet() == 0) surfaceTexture.release()
    }
}

private class FilmGlRenderer(
    private val mainExecutor: Executor,
    private val state: FilmGlPreviewState
) : GLSurfaceView.Renderer {

    companion object {
        /** Requests already handed a Surface by ANY renderer instance (never provide twice). */
        private val providedRequests: MutableSet<SurfaceRequest> =
            Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))

        private val QUAD_POS = floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)
        private val QUAD_UV = floatArrayOf(0f, 0f, 1f, 0f, 0f, 1f, 1f, 1f)

        private const val VERTEX_SHADER = """
            attribute vec4 aPosition;
            attribute vec4 aTexCoord;
            uniform mat4 uTexMatrix;
            uniform vec2 uScale;
            varying vec2 vTexCoord;
            void main() {
                gl_Position = vec4(aPosition.xy * uScale, 0.0, 1.0);
                vTexCoord = (uTexMatrix * vec4(aTexCoord.xy, 0.0, 1.0)).xy;
            }
        """

        private const val FRAGMENT_SHADER = """
            #extension GL_OES_EGL_image_external : require
            precision mediump float;
            uniform samplerExternalOES uTexture;
            uniform vec4 uRowR;
            uniform vec4 uRowG;
            uniform vec4 uRowB;
            uniform vec3 uOffset;
            varying vec2 vTexCoord;
            void main() {
                vec4 c = texture2D(uTexture, vTexCoord);
                vec3 rgb = vec3(
                    dot(c, uRowR) + uOffset.r,
                    dot(c, uRowG) + uOffset.g,
                    dot(c, uRowB) + uOffset.b
                );
                gl_FragColor = vec4(clamp(rgb, 0.0, 1.0), 1.0);
            }
        """

        private fun identityColorMatrix() = floatArrayOf(
            1f, 0f, 0f, 0f, 0f,
            0f, 1f, 0f, 0f, 0f,
            0f, 0f, 1f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f
        )

        private fun floatBuffer(values: FloatArray): FloatBuffer =
            ByteBuffer.allocateDirect(values.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
                .apply { put(values); position(0) }
    }

    @Volatile private var view: GLSurfaceView? = null
    @Volatile private var released = false

    private val colorMatrix = AtomicReference(identityColorMatrix())
    private val pendingRequest = AtomicReference<SurfaceRequest?>(null)

    /** Read/written on the GL thread only (released from main only after the GL thread is paused). */
    @Volatile private var current: Binding? = null

    // GL-thread state
    private var program = 0
    private var aPosition = 0
    private var aTexCoord = 0
    private var uTexMatrix = 0
    private var uScale = 0
    private var uTexture = 0
    private var uRowR = 0
    private var uRowG = 0
    private var uRowB = 0
    private var uOffset = 0
    private var viewW = 0
    private var viewH = 0
    private val stMatrix = FloatArray(16)
    private val posBuffer = floatBuffer(QUAD_POS)
    private val uvBuffer = floatBuffer(QUAD_UV)

    fun attach(glView: GLSurfaceView) {
        view = glView
    }

    // ── Main thread API ─────────────────────────────────────────────────────────────────────

    fun setColorMatrix(values: FloatArray) {
        if (values.size < 20) return
        if (values.contentEquals(colorMatrix.get())) return
        colorMatrix.set(values.copyOf(20))
    }

    fun submitRequest(request: SurfaceRequest) {
        if (released) return
        if (current?.request === request || pendingRequest.get() === request) return
        if (providedRequests.contains(request)) {
            // Handed out by a previous (now disposed) preview: ask CameraX for a fresh request.
            request.invalidate()
            return
        }
        pendingRequest.set(request)
        request.addRequestCancellationListener(mainExecutor) {
            pendingRequest.compareAndSet(request, null)
        }
        view?.queueEvent { bindPendingRequest() }
    }

    /** Detaches the camera texture from the EGL context, then pauses the GL thread. */
    fun pause(glView: GLSurfaceView) {
        glView.queueEvent { detachTexture() }
        glView.onPause()
    }

    fun release(glView: GLSurfaceView) {
        if (released) return
        released = true
        glView.queueEvent { detachTexture() }
        glView.onPause() // blocks until the GL thread has stopped drawing
        pendingRequest.set(null)
        val binding = current
        current = null
        state.mapping = null
        if (binding != null) {
            // The composable is leaving while the camera is still streaming into our Surface:
            // invalidate so CameraX issues a fresh SurfaceRequest to the next preview.
            binding.request.invalidate()
            binding.dropFromRenderer()
        }
        view = null
    }

    // ── GL thread ───────────────────────────────────────────────────────────────────────────

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        program = buildProgram()
        aPosition = GLES20.glGetAttribLocation(program, "aPosition")
        aTexCoord = GLES20.glGetAttribLocation(program, "aTexCoord")
        uTexMatrix = GLES20.glGetUniformLocation(program, "uTexMatrix")
        uScale = GLES20.glGetUniformLocation(program, "uScale")
        uTexture = GLES20.glGetUniformLocation(program, "uTexture")
        uRowR = GLES20.glGetUniformLocation(program, "uRowR")
        uRowG = GLES20.glGetUniformLocation(program, "uRowG")
        uRowB = GLES20.glGetUniformLocation(program, "uRowB")
        uOffset = GLES20.glGetUniformLocation(program, "uOffset")

        // A fresh context: a binding still attached to the old (lost) context can't be re-attached.
        val binding = current
        if (binding != null && binding.textureId != 0) {
            Log.w(TAG, "EGL context lost while attached; requesting a new camera surface")
            current = null
            binding.request.invalidate()
            binding.dropFromRenderer()
        }
        bindPendingRequest()
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewW = width
        viewH = height
        GLES20.glViewport(0, 0, width, height)
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClearColor(0f, 0f, 0f, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        if (released) return
        bindPendingRequest()
        val binding = current ?: return
        if (!ensureAttached(binding)) return

        val st = binding.surfaceTexture
        try {
            st.updateTexImage()
        } catch (e: RuntimeException) {
            // Abandoned / released by the producer — wait for the next request.
            return
        }
        st.getTransformMatrix(stMatrix)

        // Display-oriented buffer size: the transform swaps axes for 90°/270° sensor rotation.
        val res = binding.request.resolution
        val swapped = abs(stMatrix[1]) > abs(stMatrix[0])
        val contentW = (if (swapped) res.height else res.width).toFloat()
        val contentH = (if (swapped) res.width else res.height).toFloat()
        if (viewW == 0 || viewH == 0 || contentW <= 0f || contentH <= 0f) return
        val contentAspect = contentW / contentH
        val viewAspect = viewW.toFloat() / viewH.toFloat()
        val scaleX: Float
        val scaleY: Float
        if (contentAspect > viewAspect) {
            scaleX = contentAspect / viewAspect
            scaleY = 1f
        } else {
            scaleX = 1f
            scaleY = viewAspect / contentAspect
        }
        state.mapping = ViewToSurfaceMapping(stMatrix.copyOf(), scaleX, scaleY, res.width, res.height)

        val m = colorMatrix.get()
        GLES20.glUseProgram(program)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, binding.textureId)
        GLES20.glUniform1i(uTexture, 0)
        GLES20.glUniformMatrix4fv(uTexMatrix, 1, false, stMatrix, 0)
        GLES20.glUniform2f(uScale, scaleX, scaleY)
        GLES20.glUniform4f(uRowR, m[0], m[1], m[2], m[3])
        GLES20.glUniform4f(uRowG, m[5], m[6], m[7], m[8])
        GLES20.glUniform4f(uRowB, m[10], m[11], m[12], m[13])
        GLES20.glUniform3f(uOffset, m[4] / 255f, m[9] / 255f, m[14] / 255f)

        GLES20.glEnableVertexAttribArray(aPosition)
        GLES20.glVertexAttribPointer(aPosition, 2, GLES20.GL_FLOAT, false, 0, posBuffer)
        GLES20.glEnableVertexAttribArray(aTexCoord)
        GLES20.glVertexAttribPointer(aTexCoord, 2, GLES20.GL_FLOAT, false, 0, uvBuffer)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(aPosition)
        GLES20.glDisableVertexAttribArray(aTexCoord)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, 0)
    }

    private fun bindPendingRequest() {
        if (released || program == 0) return
        val request = pendingRequest.getAndSet(null) ?: return
        if (!providedRequests.add(request)) return // already provided elsewhere

        current?.let {
            current = null
            if (it.textureId != 0) {
                runCatching { it.surfaceTexture.detachFromGLContext() }
                it.textureId = 0
            }
            it.dropFromRenderer()
        }

        val texId = createExternalTexture()
        val st = SurfaceTexture(texId)
        st.setDefaultBufferSize(request.resolution.width, request.resolution.height)
        st.setOnFrameAvailableListener { view?.requestRender() }
        val surface = Surface(st)
        val binding = Binding(request, st, surface, texId)
        current = binding
        state.mapping = null

        request.provideSurface(surface, mainExecutor) {
            surface.release()
            binding.onProviderDone()
        }
    }

    /** Re-attaches a texture detached on pause. Returns false if the binding was dropped. */
    private fun ensureAttached(binding: Binding): Boolean {
        if (binding.textureId != 0) return true
        val texId = createExternalTexture()
        return try {
            binding.surfaceTexture.attachToGLContext(texId)
            binding.textureId = texId
            true
        } catch (e: RuntimeException) {
            Log.w(TAG, "attachToGLContext failed; requesting a new camera surface", e)
            GLES20.glDeleteTextures(1, intArrayOf(texId), 0)
            current = null
            binding.request.invalidate()
            binding.dropFromRenderer()
            false
        }
    }

    private fun detachTexture() {
        val binding = current ?: return
        if (binding.textureId == 0) return
        runCatching { binding.surfaceTexture.detachFromGLContext() } // also deletes the GL texture
        binding.textureId = 0
    }

    private fun createExternalTexture(): Int {
        val ids = IntArray(1)
        GLES20.glGenTextures(1, ids, 0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, ids[0])
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, 0)
        return ids[0]
    }

    private fun buildProgram(): Int {
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, VERTEX_SHADER.trimIndent())
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, FRAGMENT_SHADER.trimIndent())
        val prog = GLES20.glCreateProgram()
        GLES20.glAttachShader(prog, vs)
        GLES20.glAttachShader(prog, fs)
        GLES20.glLinkProgram(prog)
        val status = IntArray(1)
        GLES20.glGetProgramiv(prog, GLES20.GL_LINK_STATUS, status, 0)
        GLES20.glDeleteShader(vs)
        GLES20.glDeleteShader(fs)
        if (status[0] == 0) {
            val log = GLES20.glGetProgramInfoLog(prog)
            GLES20.glDeleteProgram(prog)
            error("Film preview program link failed: $log")
        }
        return prog
    }

    private fun compileShader(type: Int, source: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, source)
        GLES20.glCompileShader(shader)
        val status = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            val log = GLES20.glGetShaderInfoLog(shader)
            GLES20.glDeleteShader(shader)
            error("Film preview shader compile failed: $log")
        }
        return shader
    }
}
