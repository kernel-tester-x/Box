package com.box.pureui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.util.Log
import android.view.Choreographer
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import java.nio.ByteBuffer

/**
 * Zero-Compose Android SurfaceView host for `box-pure-ui` (`com.box.pureui`).
 *
 * Drives the Rust 120 Hz spring/scroll state machine on Choreographer VSYNC,
 * forwards taps/drags/flings/text/tokens into the JNI bridge, drains
 * `HostAction` JSON commands back to `BoxPureActivity`, and blits the RGBA8888
 * Liquid Glass framebuffer via a reusable direct ByteBuffer (zero per-frame GC).
 */
class BoxPureSurfaceHost(
  context: Context,
  private val onHostActionJson: (String) -> Unit = {},
  private val onSurfaceReady: () -> Unit = {},
) :
  SurfaceView(context),
  SurfaceHolder.Callback,
  Choreographer.FrameCallback {

  private var sessionPtr: Long = 0L
  private var lastFrameNanos: Long = 0L
  private var directBuffer: ByteBuffer? = null
  private var blitBitmap: Bitmap? = null
  private var bufferWidth: Int = 0
  private var bufferHeight: Int = 0
  private var running: Boolean = false
  private val destRect = Rect()
  private val blitPaint = Paint(Paint.FILTER_BITMAP_FLAG)

  private fun mapX(viewX: Float): Float =
    if (width > 0 && bufferWidth > 0) viewX * (bufferWidth.toFloat() / width.toFloat()) else viewX

  private fun mapY(viewY: Float): Float =
    if (height > 0 && bufferHeight > 0) viewY * (bufferHeight.toFloat() / height.toFloat()) else viewY

  private fun computeRenderScale(): Float {
    val density = resources.displayMetrics.density.coerceAtLeast(1.0f)
    return (density * 0.65f).coerceIn(1.0f, 1.5f)
  }

  private val gestureDetector =
    GestureDetector(
      context,
      object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent): Boolean = true

        override fun onSingleTapUp(e: MotionEvent): Boolean {
          if (sessionPtr != 0L) {
            nativeOnTap(sessionPtr, mapX(e.x), mapY(e.y))
            drainHostActions()
          }
          return true
        }

        override fun onScroll(
          e1: MotionEvent?,
          e2: MotionEvent,
          distanceX: Float,
          distanceY: Float,
        ): Boolean {
          if (sessionPtr != 0L) {
            nativeOnScroll(sessionPtr, mapY(distanceY))
          }
          return true
        }

        override fun onFling(
          e1: MotionEvent?,
          e2: MotionEvent,
          velocityX: Float,
          velocityY: Float,
        ): Boolean {
          if (sessionPtr != 0L) {
            nativeOnFling(sessionPtr, -mapY(velocityY))
          }
          return true
        }
      },
    )

  init {
    holder.addCallback(this)
  }

  private fun ensureBlitBuffers(w: Int, h: Int) {
    val safeW = w.coerceAtLeast(1)
    val safeH = h.coerceAtLeast(1)
    if (safeW == bufferWidth && safeH == bufferHeight && directBuffer != null && blitBitmap != null) {
      return
    }
    blitBitmap?.recycle()
    directBuffer = ByteBuffer.allocateDirect(safeW * safeH * 4)
    blitBitmap = Bitmap.createBitmap(safeW, safeH, Bitmap.Config.ARGB_8888)
    bufferWidth = safeW
    bufferHeight = safeH
  }

  private fun drainHostActions() {
    val ptr = sessionPtr
    if (ptr == 0L) return
    while (true) {
      val json = nativePollHostActionJson(ptr) ?: break
      onHostActionJson(json)
    }
  }

  fun setDraft(draft: String) {
    if (sessionPtr != 0L) {
      nativeSetDraft(sessionPtr, draft)
    }
  }

  fun submitPrompt(prompt: String) {
    if (sessionPtr != 0L) {
      nativeSubmitPrompt(sessionPtr, prompt)
      drainHostActions()
    }
  }

  fun appendToken(token: String) {
    post {
      if (sessionPtr != 0L) {
        nativeAppendToken(sessionPtr, token)
      }
    }
  }

  fun finishReply() {
    post {
      if (sessionPtr != 0L) {
        nativeFinishReply(sessionPtr)
      }
    }
  }

  fun registerLocalModel(name: String, filePath: String, sizeMb: Int) {
    post {
      if (sessionPtr != 0L) {
        nativeRegisterLocalModel(sessionPtr, name, filePath, sizeMb)
      }
    }
  }

  override fun surfaceCreated(holder: SurfaceHolder) {
    val dm = resources.displayMetrics
    val density = dm.density.coerceAtLeast(1.0f)
    val wPx = if (width > 0) width else dm.widthPixels.coerceAtLeast(360)
    val hPx = if (height > 0) height else dm.heightPixels.coerceAtLeast(640)
    val renderScale = computeRenderScale()
    sessionPtr = nativeCreate(wPx / density, hPx / density, renderScale)
    ensureBlitBuffers(nativeFrameWidth(sessionPtr), nativeFrameHeight(sessionPtr))
    running = true
    lastFrameNanos = 0L
    onSurfaceReady()
    Choreographer.getInstance().postFrameCallback(this)
  }

  override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
    if (sessionPtr == 0L || width <= 0 || height <= 0) return
    val density = resources.displayMetrics.density.coerceAtLeast(1.0f)
    val renderScale = computeRenderScale()
    nativeResize(sessionPtr, width / density, height / density, renderScale)
    ensureBlitBuffers(nativeFrameWidth(sessionPtr), nativeFrameHeight(sessionPtr))
  }

  override fun surfaceDestroyed(holder: SurfaceHolder) {
    running = false
    Choreographer.getInstance().removeFrameCallback(this)
    if (sessionPtr != 0L) {
      nativeDestroy(sessionPtr)
      sessionPtr = 0L
    }
    blitBitmap?.recycle()
    blitBitmap = null
    directBuffer = null
    bufferWidth = 0
    bufferHeight = 0
  }

  override fun doFrame(frameTimeNanos: Long) {
    if (!running || sessionPtr == 0L) return
    val dtSec =
      if (lastFrameNanos == 0L) 1f / 120f
      else ((frameTimeNanos - lastFrameNanos) / 1_000_000_000.0).toFloat().coerceIn(0.001f, 0.05f)
    lastFrameNanos = frameTimeNanos

    nativeTickFrame(sessionPtr, dtSec)
    val buf = directBuffer
    val bmp = blitBitmap
    if (buf != null && bmp != null) {
      val copied = nativeCopyFrameInto(sessionPtr, buf)
      if (copied >= bufferWidth * bufferHeight * 4) {
        buf.rewind()
        bmp.copyPixelsFromBuffer(buf)
        val canvas: Canvas? =
          runCatching { holder.lockHardwareCanvas() }.getOrNull() ?: holder.lockCanvas()
        if (canvas != null) {
          try {
            destRect.set(0, 0, canvas.width, canvas.height)
            canvas.drawBitmap(bmp, null, destRect, blitPaint)
          } finally {
            holder.unlockCanvasAndPost(canvas)
          }
        }
      }
    }
    Choreographer.getInstance().postFrameCallback(this)
  }

  override fun onTouchEvent(event: MotionEvent): Boolean =
    gestureDetector.onTouchEvent(event) || super.onTouchEvent(event)

  fun handleBackPress(): Boolean = sessionPtr != 0L && nativeOnBack(sessionPtr)

  companion object {
    private const val TAG = "BoxPureSurfaceHost"

    init {
      try {
        System.loadLibrary("box_pure_ui")
      } catch (t: UnsatisfiedLinkError) {
        Log.e(TAG, "Failed to load libbox_pure_ui.so", t)
      }
    }

    @JvmStatic private external fun nativeCreate(widthDp: Float, heightDp: Float, density: Float): Long
    @JvmStatic private external fun nativeResize(ptr: Long, widthDp: Float, heightDp: Float, density: Float)
    @JvmStatic private external fun nativeTickFrame(ptr: Long, dtSec: Float): Int
    @JvmStatic private external fun nativeOnTap(ptr: Long, xPx: Float, yPx: Float): Boolean
    @JvmStatic private external fun nativeOnScroll(ptr: Long, deltaYPx: Float)
    @JvmStatic private external fun nativeOnFling(ptr: Long, velocityYPxSec: Float)
    @JvmStatic private external fun nativeOnBack(ptr: Long): Boolean
    @JvmStatic private external fun nativeSetDraft(ptr: Long, draft: String)
    @JvmStatic private external fun nativeSubmitPrompt(ptr: Long, prompt: String)
    @JvmStatic private external fun nativeAppendToken(ptr: Long, token: String)
    @JvmStatic private external fun nativeFinishReply(ptr: Long)
    @JvmStatic private external fun nativeRegisterLocalModel(ptr: Long, name: String, path: String, sizeMb: Int)
    @JvmStatic private external fun nativePollHostActionJson(ptr: Long): String?
    @JvmStatic private external fun nativeFrameWidth(ptr: Long): Int
    @JvmStatic private external fun nativeFrameHeight(ptr: Long): Int
    @JvmStatic private external fun nativeCopyFrameInto(ptr: Long, directBuffer: ByteBuffer): Int
    @JvmStatic private external fun nativeDestroy(ptr: Long)
  }
}
