package com.olgun.tablotara

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.VibrationEffect
import android.os.Vibrator
import android.util.AtomicFile
import android.view.HapticFeedbackConstants
import android.view.View
import android.widget.TextView
import java.io.File

object TapFeedback {
    val BUTTON_BLUE = 0xFFBAE6FD.toInt()
    val ACTIVE_BLUE = 0xFF1E40AF.toInt()
    val SCAN = BUTTON_BLUE
    val COMPARE = BUTTON_BLUE
    val RED = 0xFFDC2626.toInt()
    private val LIGHT_BLUE = BUTTON_BLUE
    private val PRESSED_BLUE = 0xFF7DD3FC.toInt()
    private val INK = 0xFF1E293B.toInt()

    fun style(view: View, color: Int, radius: Int = 9, stroke: Int? = null, textColor: Int? = null) {
        fun shape(fill: Int) = GradientDrawable().apply {
            setColor(fill)
            cornerRadius = radius * view.resources.displayMetrics.density
            stroke?.let { setStroke(view.resources.displayMetrics.density.toInt().coerceAtLeast(1),it) }
        }
        view.background = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed),shape(if (color == BUTTON_BLUE) PRESSED_BLUE else LIGHT_BLUE))
            addState(intArrayOf(),shape(color))
        }
        if(view is TextView && textColor != null) {
            view.setTextColor(ColorStateList(arrayOf(intArrayOf(android.R.attr.state_pressed), intArrayOf()),intArrayOf(if (textColor == Color.BLACK) Color.BLACK else INK,textColor)))
        }
    }
    @Suppress("DEPRECATION")
    fun pulse(view: View) {
        if (!view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)) {
            runCatching {
                val vibrator = view.context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                if (vibrator?.hasVibrator() == true) vibrator.vibrate(VibrationEffect.createOneShot(22,VibrationEffect.DEFAULT_AMPLITUDE))
            }
        }
        view.isPressed = true
        view.postDelayed({ view.isPressed = false },130)
    }
    fun bind(view: View, action: () -> Unit) {
        view.isClickable = true
        view.isFocusable = true
        view.setOnClickListener { pulse(view); action() }
    }
}

/** Clearing either title invalidates both screens and the on-device draft. */
object SessionClear {
    var version: Long = 0
        private set
    fun reset(context: Context) {
        AtomicFile(File(context.filesDir,"table.json")).delete()
        version++
    }
}
