package com.primeadfrost.app

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.TextView

class FrostOverlayManager(
    private val context: Context,
    private val onToggleViewAd: () -> Unit
) {
    private val windowManager =
        context.getSystemService(Context.WINDOW_SERVICE) as WindowManager

    private var frostView: View? = null
    private var frostParams: WindowManager.LayoutParams? = null
    private var timerTextView: TextView? = null

    private var peekPillView: View? = null
    private var isFrostShown = false
    private var isPeekPillShown = false
    private var lastOpacityPct = -1
    private var lastBlurRadius = -1

    fun canDrawOverlay(): Boolean = Settings.canDrawOverlays(context)

    fun showFrost(timerText: String, opacityPct: Int, blurRadius: Int) {
        if (!canDrawOverlay()) return
        hidePeekPill()

        val clampedOpacity = opacityPct.coerceIn(75, 100)
        val clampedBlur = blurRadius.coerceIn(20, 120)

        if (frostView == null) {
            val view = LayoutInflater.from(context).inflate(R.layout.overlay_frost, null)
            timerTextView = view.findViewById(R.id.tvAdTimer)
            val btnViewAd = view.findViewById<Button>(R.id.btnViewAd)
            btnViewAd.setOnClickListener { onToggleViewAd() }

            val params = buildFullScreenParams(clampedBlur)
            frostView = view
            frostParams = params
        }

        if (clampedOpacity != lastOpacityPct) {
            val alpha = ((clampedOpacity / 100f) * 255f).toInt().coerceIn(0, 255)
            frostView?.background = buildHeavyGreyVeil(alpha)
            lastOpacityPct = clampedOpacity
        }

        timerTextView?.text = if (timerText.isNotBlank()) timerText else "--:--"

        val params = frostParams ?: return

        if (!isFrostShown) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                params.blurBehindRadius = clampedBlur
            }
            lastBlurRadius = clampedBlur
            try {
                windowManager.addView(frostView, params)
                isFrostShown = true
            } catch (_: Exception) {
                isFrostShown = false
            }
        } else if (clampedBlur != lastBlurRadius) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                params.blurBehindRadius = clampedBlur
            }
            lastBlurRadius = clampedBlur
            try {
                windowManager.updateViewLayout(frostView, params)
            } catch (_: Exception) {
                // Ignore if detached
            }
        }
    }

    fun showPeekPill() {
        if (!canDrawOverlay()) return
        hideFrost()

        if (peekPillView == null) {
            val view = LayoutInflater.from(context).inflate(R.layout.overlay_peek_pill, null)
            view.findViewById<Button>(R.id.btnReFrost).setOnClickListener { onToggleViewAd() }
            peekPillView = view
        }

        if (!isPeekPillShown) {
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.END
                x = dpToPx(16)
                y = dpToPx(24)
            }

            try {
                windowManager.addView(peekPillView, params)
                isPeekPillShown = true
            } catch (_: Exception) {
                isPeekPillShown = false
            }
        }
    }

    fun hideFrost() {
        if (isFrostShown && frostView != null) {
            try {
                windowManager.removeView(frostView)
            } catch (_: Exception) {
                // Already removed
            }
            isFrostShown = false
        }
    }

    fun hidePeekPill() {
        if (isPeekPillShown && peekPillView != null) {
            try {
                windowManager.removeView(peekPillView)
            } catch (_: Exception) {
                // Already removed
            }
            isPeekPillShown = false
        }
    }

    fun hideAll() {
        hideFrost()
        hidePeekPill()
    }

    private fun buildFullScreenParams(blurRadius: Int): WindowManager.LayoutParams {
        var flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            flags = flags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND
        }

        return WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            flags,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                this.blurBehindRadius = blurRadius.coerceIn(20, 120)
            }
        }
    }

    private fun buildHeavyGreyVeil(alpha: Int): GradientDrawable {
        val top = Color.argb(alpha, 50, 55, 64)
        val mid = Color.argb(alpha, 38, 42, 50)
        val bottom = Color.argb(alpha, 28, 32, 38)
        return GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(top, mid, bottom)
        )
    }

    private fun dpToPx(dp: Int): Int =
        (dp * context.resources.displayMetrics.density).toInt()
}
