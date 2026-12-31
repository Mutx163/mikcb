package com.mutx163.qingyu.pages.statistics

import android.content.Context
import android.content.res.AssetManager
import android.graphics.BitmapFactory
import android.graphics.SurfaceTexture
import android.opengl.EGL14 as Egl
import android.opengl.EGLConfig
import android.opengl.GLES30 as Gl
import android.opengl.GLUtils
import android.os.Handler
import android.os.HandlerThread
import android.view.TextureView
import kotlin.math.cos
import kotlin.math.sin

internal class MedalTexture(context: Context) : TextureView(context), TextureView.SurfaceTextureListener {
    private var renderer: MedalRenderer? = null
    private var frame: MedalFrame? = null
    private var onLoaded: (MedalMesh) -> Unit = {}

    init {
        isOpaque = false
        surfaceTextureListener = this
    }

    fun show(id: String, locked: Boolean, pose: MedalPose?, pending: Boolean, loaded: (MedalMesh) -> Unit) {
        onLoaded = loaded
        // 切换时隐藏上一枚留在缓冲区的画面，首帧仍需让 TextureView 创建表面。
        alpha = if (pending && isAvailable) 0f else 1f
        val next = pose?.let { MedalFrame(id, locked, it.yaw, it.pitch, pending) }
        if (frame == next) return
        frame = next
        renderer?.request(next)
    }

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
        val session = MedalRenderer(context.assets, surface) { source, id, mesh ->
            post {
                if (renderer === source && frame?.id == id) onLoaded(mesh)
            }
        }
        renderer = session
        session.resize(width, height)
        session.request(frame)
    }

    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
        renderer?.resize(width, height)
    }

    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit

    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
        renderer?.close()
        renderer = null
        // 渲染线程在最后一次交换缓冲区之后释放 SurfaceTexture。
        return false
    }
}

private data class MedalFrame(
    val id: String,
    val locked: Boolean,
    val yaw: Float,
    val pitch: Float,
    val pending: Boolean,
)

private class MedalRenderer(
    private val assets: AssetManager,
    private val surface: SurfaceTexture,
    private val loaded: (MedalRenderer, String, MedalMesh) -> Unit,
) {
    private val thread = HandlerThread("MedalRenderer").apply { start() }
    private val handler = Handler(thread.looper)
    private lateinit var scene: MedalScene
    private var currentId: String? = null
    private lateinit var mesh: MedalMesh
    @Volatile private var latest: MedalFrame? = null
    private val draw = Runnable {
        val frame = latest ?: return@Runnable
        if (currentId != frame.id) {
            val model = MedalMesh(assets.open("medals/${frame.id}.mesh").use { it.readBytes() })
            scene.upload(model)
            currentId = frame.id
            mesh = model
        }
        val newest = latest ?: return@Runnable
        if (newest.id != currentId) return@Runnable
        scene.draw(newest, mesh.indexCount)
        if (newest.pending) loaded(this, newest.id, mesh)
    }

    init {
        handler.post { scene = MedalScene(assets, surface) }
    }

    fun resize(width: Int, height: Int) {
        handler.post { Gl.glViewport(0, 0, width, height) }
        request(latest)
    }

    fun request(frame: MedalFrame?) {
        latest = frame
        handler.removeCallbacks(draw)
        if (frame != null) handler.post(draw)
    }

    fun close() {
        request(null)
        handler.post {
            scene.release()
            surface.release()
            thread.quitSafely()
        }
    }
}

private class MedalScene(assets: AssetManager, surface: SurfaceTexture) {
    private val display = Egl.eglGetDisplay(Egl.EGL_DEFAULT_DISPLAY)
    private val context: android.opengl.EGLContext
    private val window: android.opengl.EGLSurface
    private val rotation: Int
    private val locked: Int

    init {
        check(Egl.eglInitialize(display, null, 0, null, 0))
        val config = checkNotNull(config(4) ?: config(0))
        context = Egl.eglCreateContext(
            display, config, Egl.EGL_NO_CONTEXT, intArrayOf(Egl.EGL_CONTEXT_CLIENT_VERSION, 3, Egl.EGL_NONE), 0,
        )
        window = Egl.eglCreateWindowSurface(display, config, surface, intArrayOf(Egl.EGL_NONE), 0)
        check(Egl.eglMakeCurrent(display, window, window, context))
        Gl.glEnable(Gl.GL_DEPTH_TEST)
        Gl.glEnable(Gl.GL_CULL_FACE)
        val program = Gl.glCreateProgram()
        fun attach(type: Int, path: String) {
            val shader = Gl.glCreateShader(type)
            Gl.glShaderSource(shader, assets.open(path).bufferedReader().use { it.readText() })
            Gl.glCompileShader(shader)
            Gl.glAttachShader(program, shader)
            Gl.glDeleteShader(shader)
        }
        attach(Gl.GL_VERTEX_SHADER, "medals/medal.vert")
        attach(Gl.GL_FRAGMENT_SHADER, "medals/medal.frag")
        Gl.glLinkProgram(program)
        val status = IntArray(1)
        Gl.glGetProgramiv(program, Gl.GL_LINK_STATUS, status, 0)
        check(status[0] == Gl.GL_TRUE) { Gl.glGetProgramInfoLog(program) }
        Gl.glUseProgram(program)
        rotation = Gl.glGetUniformLocation(program, "rotation")
        locked = Gl.glGetUniformLocation(program, "locked")
        Gl.glUniform1f(Gl.glGetUniformLocation(program, "perspective"), MedalMesh.Perspective)
        val buffers = IntArray(2)
        Gl.glGenBuffers(2, buffers, 0)
        Gl.glBindBuffer(Gl.GL_ARRAY_BUFFER, buffers[0])
        Gl.glBindBuffer(Gl.GL_ELEMENT_ARRAY_BUFFER, buffers[1])
        Gl.glEnableVertexAttribArray(0)
        Gl.glEnableVertexAttribArray(1)
        Gl.glVertexAttribPointer(0, 3, Gl.GL_FLOAT, false, MedalMesh.Stride, 0)
        Gl.glVertexAttribPointer(1, 4, Gl.GL_SHORT, false, MedalMesh.Stride, 12)
        val texture = IntArray(2)
        Gl.glGenTextures(2, texture, 0)
        Gl.glUniform1i(Gl.glGetUniformLocation(program, "materials"), 0)
        Gl.glUniform1i(Gl.glGetUniformLocation(program, "occlusion"), 1)
        Gl.glActiveTexture(Gl.GL_TEXTURE0)
        Gl.glBindTexture(Gl.GL_TEXTURE_2D, texture[0])
        Gl.glTexParameteri(Gl.GL_TEXTURE_2D, Gl.GL_TEXTURE_MIN_FILTER, Gl.GL_LINEAR)
        Gl.glActiveTexture(Gl.GL_TEXTURE1)
        Gl.glBindTexture(Gl.GL_TEXTURE_2D, texture[1])
        Gl.glTexParameteri(Gl.GL_TEXTURE_2D, Gl.GL_TEXTURE_MIN_FILTER, Gl.GL_LINEAR_MIPMAP_LINEAR)
        Gl.glTexParameteri(Gl.GL_TEXTURE_2D, Gl.GL_TEXTURE_WRAP_S, Gl.GL_CLAMP_TO_EDGE)
        Gl.glTexParameteri(Gl.GL_TEXTURE_2D, Gl.GL_TEXTURE_WRAP_T, Gl.GL_CLAMP_TO_EDGE)
    }

    private fun config(samples: Int): EGLConfig? {
        val attributes = intArrayOf(
            Egl.EGL_SURFACE_TYPE, Egl.EGL_WINDOW_BIT,
            Egl.EGL_RENDERABLE_TYPE, 0x40, // EGL_OPENGL_ES3_BIT
            Egl.EGL_RED_SIZE, 8, Egl.EGL_GREEN_SIZE, 8, Egl.EGL_BLUE_SIZE, 8, Egl.EGL_ALPHA_SIZE, 8,
            Egl.EGL_DEPTH_SIZE, 24, Egl.EGL_SAMPLES, samples, Egl.EGL_NONE,
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        Egl.eglChooseConfig(display, attributes, 0, configs, 0, 1, IntArray(1), 0)
        return configs[0]
    }

    fun upload(mesh: MedalMesh) {
        Gl.glBufferData(Gl.GL_ARRAY_BUFFER, mesh.vertices.capacity(), mesh.vertices, Gl.GL_STATIC_DRAW)
        Gl.glBufferData(Gl.GL_ELEMENT_ARRAY_BUFFER, mesh.indices.capacity(), mesh.indices, Gl.GL_STATIC_DRAW)
        val start = mesh.textureOffset
        val atlas = BitmapFactory.decodeByteArray(mesh.bytes, start, mesh.bytes.size - start)
        Gl.glActiveTexture(Gl.GL_TEXTURE0)
        GLUtils.texImage2D(Gl.GL_TEXTURE_2D, 0, atlas, 0)
        atlas.recycle()
        Gl.glActiveTexture(Gl.GL_TEXTURE1)
        Gl.glTexImage2D(
            Gl.GL_TEXTURE_2D, 0, Gl.GL_R8, MedalMesh.FaceSize, MedalMesh.FaceSize * 2, 0,
            Gl.GL_RED, Gl.GL_UNSIGNED_BYTE, mesh.decodeOcclusion(),
        )
        Gl.glGenerateMipmap(Gl.GL_TEXTURE_2D)
    }

    fun draw(frame: MedalFrame, count: Int) {
        Gl.glClear(Gl.GL_COLOR_BUFFER_BIT or Gl.GL_DEPTH_BUFFER_BIT)
        Gl.glUniform4f(rotation, sin(frame.yaw), cos(frame.yaw), sin(frame.pitch), cos(frame.pitch))
        Gl.glUniform1i(locked, if (frame.locked) 1 else 0)
        Gl.glDrawElements(Gl.GL_TRIANGLES, count, Gl.GL_UNSIGNED_SHORT, 0)
        Egl.eglSwapBuffers(display, window)
    }

    fun release() {
        Egl.eglMakeCurrent(display, Egl.EGL_NO_SURFACE, Egl.EGL_NO_SURFACE, Egl.EGL_NO_CONTEXT)
        Egl.eglDestroySurface(display, window)
        Egl.eglDestroyContext(display, context)
        Egl.eglReleaseThread()
        Egl.eglTerminate(display)
    }
}
