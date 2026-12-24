package com.chinesepoetry.tv.ui

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.util.TypedValue
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import kotlin.math.roundToInt

/** UI dimensions use a 1920 × 1080 landscape design canvas. */
internal fun Resources.applyDesignPoints(): Resources = apply {
    val scale = displayMetrics.widthPixels / 1920f
    if (scale > 0f) {
        // Android's pt conversion uses xdpi / 72 for both axes.
        displayMetrics.xdpi = scale * 72f
        displayMetrics.ydpi = scale * 72f
    }
}

open class DesignPointsActivity : AppCompatActivity() {
    override fun getResources(): Resources = super.getResources().applyDesignPoints()

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        resources.applyDesignPoints()
    }
}

internal fun Context.pt(value: Number): Int = ptFloat(value).roundToInt()

internal fun Context.ptFloat(value: Number): Float =
    TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_PT, value.toFloat(), resources.applyDesignPoints().displayMetrics)

internal var TextView.textSizePt: Float
    get() = textSize * 72f / resources.applyDesignPoints().displayMetrics.xdpi
    set(value) {
        resources.applyDesignPoints()
        setTextSize(TypedValue.COMPLEX_UNIT_PT, value)
    }
