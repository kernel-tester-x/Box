package com.box.pureui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.util.Log
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import java.nio.ByteBuffer

/**
 * Zero-Compose hardware-accelerated Android View host for `box-pure-ui`
 * (`com.box.pureui`).
 *
 * Uses `android.view.View` + `onDraw` + `postInvalidateOnAnimation()` instead
 * of `SurfaceView.lockHardwareCanvas()`, eliminating SurfaceFlinger punch-hole
 * black screens, surface-lock crashes, and soft-keyboard Z-order conflicts while
 * running locked to the display's 120 Hz VSYNC via Android's RenderThread.
 */
class BoxPureSurfaceHost(
  context: Context,
  private val onHostActionJson: (String) -> Unit = {},
  private val onSurfaceReady: () -> Unit = {},
) : View(context) {

  private var sessionPtr: Long = 0L
  private var lastFrameNanos: Long = 0L
  private var directBuffer: ByteBuffer? = null
  private var blitBitmap: Bitmap? = null
  private var bufferWidth: Int = 0
  private var bufferHeight: Int = 0
  private var surfaceReadyNotified: Boolean = false
  private val destRect = Rect()
  private val blitPaint = Paint(Paint.FILTER_BITMAP_FLAG)
  private val fallbackTextPaint =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = Color.parseColor("#F5F5F4")
      textSize = 36f
    }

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
            postInvalidateOnAnimation()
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
            postInvalidateOnAnimation()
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
            postInvalidateOnAnimation()
          }
          return true
        }
      },
    )

  init {
    setBackgroundColor(Color.parseColor("#11100F"))
    isFocusable = true
    isFocusableInTouchMode = true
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

  private fun ensureSession(wPx: Int, hPx: Int) {
    if (!nativeLoaded || wPx <= 0 || hPx <= 0) return
    val density = resources.displayMetrics.density.coerceAtLeast(1.0f)
    val renderScale = computeRenderScale()
    if (sessionPtr == 0L) {
      sessionPtr = nativeCreate(wPx / density, hPx / density, renderScale)
      lastFrameNanos = 0L
    } else {
      nativeResize(sessionPtr, wPx / density, hPx / density, renderScale)
    }
    if (sessionPtr != 0L) {
      ensureBlitBuffers(nativeFrameWidth(sessionPtr), nativeFrameHeight(sessionPtr))
      if (!surfaceReadyNotified) {
        surfaceReadyNotified = true
        onSurfaceReady()
      }
    }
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
      postInvalidateOnAnimation()
    }
  }

  fun submitPrompt(prompt: String) {
    if (sessionPtr != 0L) {
      nativeSubmitPrompt(sessionPtr, prompt)
      drainHostActions()
      postInvalidateOnAnimation()
    }
  }

  fun appendToken(token: String) {
    post {
      if (sessionPtr != 0L) {
        nativeAppendToken(sessionPtr, token)
        postInvalidateOnAnimation()
      }
    }
  }

  fun finishReply() {
    post {
      if (sessionPtr != 0L) {
        nativeFinishReply(sessionPtr)
        postInvalidateOnAnimation()
      }
    }
  }

  fun registerLocalModel(name: String, filePath: String, sizeMb: Int) {
    post {
      if (sessionPtr != 0L) {
        nativeRegisterLocalModel(sessionPtr, name, filePath, sizeMb)
        postInvalidateOnAnimation()
      }
    }
  }

  override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
    super.onSizeChanged(w, h, oldw, oldh)
    ensureSession(w, h)
    postInvalidateOnAnimation()
  }

  override fun onDraw(canvas: Canvas) {
    super.onDraw(canvas)
    if (!nativeLoaded) {
      canvas.drawColor(Color.parseColor("#11100F"))
      canvas.drawText("Box Pure: native library failed to load", 48f, 180f, fallbackTextPaint)
      return
    }
    if (sessionPtr == 0L && width > 0 && height > 0) {
      ensureSession(width, height)
    }
    val ptr = sessionPtr
    if (ptr == 0L) return

    val nowNanos = System.nanoTime()
    val dtSec =
      if (lastFrameNanos == 0L) 1f / 120f
      else ((nowNanos - lastFrameNanos) / 1_000_000_000.0).toFloat().coerceIn(0.001f, 0.05f)
    lastFrameNanos = nowNanos

    nativeTickFrame(ptr, dtSec)
    val buf = directBuffer
    val bmp = blitBitmap
    if (buf != null && bmp != null) {
      val expectedBytes = bufferWidth * bufferHeight * 4
      val copied = nativeCopyFrameInto(ptr, buf)
      if (copied >= expectedBytes && expectedBytes > 0) {
        buf.rewind()
        bmp.copyPixelsFromBuffer(buf)
        destRect.set(0, 0, width, height)
        canvas.drawBitmap(bmp, null, destRect, blitPaint)
      }
    }
    postInvalidateOnAnimation()
  }

  override fun onDetachedFromWindow() {
    super.onDetachedFromWindow()
    if (sessionPtr != 0L) {
      nativeDestroy(sessionPtr)
      sessionPtr = 0L
    }
    blitBitmap?.recycle()
    blitBitmap = null
    directBuffer = null
    bufferWidth = 0
    bufferHeight = 0
    surfaceReadyNotified = false
  }

  override fun onTouchEvent(event: MotionEvent): Boolean =
    gestureDetector.onTouchEvent(event) || super.onTouchEvent(event)

  fun handleBackPress(): Boolean {
    val handled = sessionPtr != 0L && nativeOnBack(sessionPtr)
    if (handled) {
      postInvalidateOnAnimation()
    }
    return handled
  }

  companion object {
    private const val TAG = "BoxPureSurfaceHost"

    @Volatile private var nativeLoaded: Boolean = false

    init {
      nativeLoaded =
        try {
          System.loadLibrary("box_pure_ui")
          true
        } catch (t: Throwable) {
          Log.e(TAG, "Failed to load libbox_pure_ui.so", t)
          false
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
