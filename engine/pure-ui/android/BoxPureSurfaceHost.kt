package com.box.gallery.pureui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.Choreographer
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import java.nio.ByteBuffer

/**
 * Minimal zero-Compose Android SurfaceView host for `box-pure-ui`.
 *
 * Drives the Rust 120 Hz spring/scroll state machine on Choreographer VSYNC,
 * forwards taps/drags/flings into the C-ABI bridge, and blits the RGBA8888
 * Liquid Glass framebuffer directly onto the hardware surface.
 */
class BoxPureSurfaceHost(context: Context) :
  SurfaceView(context),
  SurfaceHolder.Callback,
  Choreographer.FrameCallback {

  private var sessionPtr: Long = 0L
  private var lastFrameNanos: Long = 0L
  private var blitBitmap: Bitmap? = null
  private var running: Boolean = false

  private val gestureDetector =
    GestureDetector(
      context,
      object : GestureDetector.SimpleOnGestureListener() {
        override fun onSingleTapUp(e: MotionEvent): Boolean {
          if (sessionPtr != 0L) {
            nativeOnTap(sessionPtr, e.x, e.y)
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
            nativeOnScroll(sessionPtr, distanceY)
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
            nativeOnFling(sessionPtr, -velocityY)
          }
          return true
        }
      },
    )

  init {
    holder.addCallback(this)
  }

  override fun surfaceCreated(holder: SurfaceHolder) {
    val density = resources.displayMetrics.density
    val widthDp = width / density
    val heightDp = height / density
    sessionPtr = nativeCreate(widthDp, heightDp, density)
    blitBitmap = Bitmap.createBitmap(width.coerceAtLeast(1), height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
    running = true
    lastFrameNanos = 0L
    Choreographer.getInstance().postFrameCallback(this)
  }

  override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = Unit

  override fun surfaceDestroyed(holder: SurfaceHolder) {
    running = false
    Choreographer.getInstance().removeFrameCallback(this)
    if (sessionPtr != 0L) {
      nativeDestroy(sessionPtr)
      sessionPtr = 0L
    }
    blitBitmap?.recycle()
    blitBitmap = null
  }

  override fun doFrame(frameTimeNanos: Long) {
    if (!running || sessionPtr == 0L) return
    val dtSec =
      if (lastFrameNanos == 0L) 1f / 120f
      else ((frameTimeNanos - lastFrameNanos) / 1_000_000_000.0).toFloat().coerceIn(0.001f, 0.05f)
    lastFrameNanos = frameTimeNanos

    nativeTickFrame(sessionPtr, dtSec)
    val frameBuffer = nativeFrameBuffer(sessionPtr)
    val bmp = blitBitmap
    if (frameBuffer != null && bmp != null) {
      frameBuffer.rewind()
      bmp.copyPixelsFromBuffer(frameBuffer)
      val canvas: Canvas? = holder.lockHardwareCanvas()
      if (canvas != null) {
        try {
          canvas.drawBitmap(bmp, 0f, 0f, null)
        } finally {
          holder.unlockCanvasAndPost(canvas)
        }
      }
    }
    Choreographer.getInstance().postFrameCallback(this)
  }

  override fun onTouchEvent(event: MotionEvent): Boolean =
    gestureDetector.onTouchEvent(event) || super.onTouchEvent(event)

  fun handleBackPress(): Boolean = sessionPtr != 0L && nativeOnBack(sessionPtr)

  companion object {
    init {
      System.loadLibrary("box_pure_ui")
    }

    @JvmStatic private external fun nativeCreate(widthDp: Float, heightDp: Float, density: Float): Long
    @JvmStatic private external fun nativeTickFrame(ptr: Long, dtSec: Float): Int
    @JvmStatic private external fun nativeOnTap(ptr: Long, xPx: Float, yPx: Float): Boolean
    @JvmStatic private external fun nativeOnScroll(ptr: Long, deltaYPx: Float)
    @JvmStatic private external fun nativeOnFling(ptr: Long, velocityYPxSec: Float)
    @JvmStatic private external fun nativeOnBack(ptr: Long): Boolean
    @JvmStatic private external fun nativeFrameBuffer(ptr: Long): ByteBuffer?
    @JvmStatic private external fun nativeDestroy(ptr: Long)
  }
}
