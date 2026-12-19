package com.localplayer

import android.app.Activity
import android.content.Context
import android.graphics.Typeface
import android.os.Build
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.widget.TextView

/**
 * The looks' fonts on Android 4.0, which has only Roboto Regular and Bold and cannot read
 * android:fontFamily. Layouts and styles repeat it as legacyFont; the missing fonts come with
 * the app, trimmed to Latin letters.
 */
object Fonts {
    private val cache = HashMap<String, Typeface>()

    val needed get() = Build.VERSION.SDK_INT < 16

    /** Like Typeface.create(family, style), on every Android. */
    fun create(context: Context, family: String, style: Int): Typeface {
        if (!needed) return Typeface.create(family, style)
        val bold = style and Typeface.BOLD != 0
        val file = when (family) {
            "sans-serif-light" -> if (bold) null else "Roboto-Light"
            "sans-serif-medium" -> if (bold) null else "Roboto-Medium"
            "sans-serif-black" -> "Roboto-Black"
            "sans-serif-condensed" -> if (bold) "RobotoCondensed-Bold" else "RobotoCondensed-Regular"
            else -> null
        } ?: return Typeface.defaultFromStyle(style)
        return cache.getOrPut(file) { Typeface.createFromAsset(context.assets, "fonts/$file.ttf") }
    }

    /** Has every text view this screen inflates wear its style's font. Call before setContentView. */
    fun install(activity: Activity) {
        if (!needed) return
        val inflater = activity.layoutInflater
        inflater.factory = LayoutInflater.Factory { name, context, attrs ->
            val view = make(LayoutInflater.from(context), name, attrs)
            if (view is TextView) wear(view, context, attrs)
            view
        }
    }

    private fun make(inflater: LayoutInflater, name: String, attrs: AttributeSet): View? {
        if ('.' in name) return inflater.createView(name, null, attrs)
        for (prefix in listOf("android.widget.", "android.view.", "android.webkit.")) {
            try {
                return inflater.createView(name, prefix, attrs)
            } catch (_: ClassNotFoundException) {
            }
        }
        return null
    }

    private fun wear(view: TextView, context: Context, attrs: AttributeSet) {
        val a = context.obtainStyledAttributes(attrs, R.styleable.LegacyFont)
        val family = a.getString(R.styleable.LegacyFont_legacyFont)
        val style = a.getInt(R.styleable.LegacyFont_android_textStyle, Typeface.NORMAL)
        a.recycle()
        if (family != null && family != "sans-serif") view.typeface = create(context, family, style)
    }
}
