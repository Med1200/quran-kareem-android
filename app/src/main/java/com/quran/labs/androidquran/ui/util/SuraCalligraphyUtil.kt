package com.quran.labs.androidquran.ui.util

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ReplacementSpan
import android.util.TypedValue
import android.widget.TextView
import kotlin.math.ceil

object SuraCalligraphyUtil {
  @Volatile
  private var cachedTypeface: Typeface? = null

  fun typeface(context: Context): Typeface? {
    cachedTypeface?.let { return it }
    return try {
      Typeface.createFromAsset(context.applicationContext.assets, "quran_titles.ttf").also {
        cachedTypeface = it
      }
    } catch (_: Exception) {
      null
    }
  }

  fun suraGlyph(sura: Int): String {
    if (sura !in 1..114) return ""
    val i = sura - 1
    val codePoint = 0xFB8D + i + if (i >= 37) 0x21 else 0
    return String(Character.toChars(codePoint))
  }

  /**
   * Applies the surah calligraphy glyph with tight vertical metrics matching the actual
   * 114-surah ink bounds (+0.90x / -0.36x) instead of quran_titles.ttf's oversized
   * header metrics (+1.29x / -1.05x), eliminating excess vertical whitespace in cards.
   */
  fun applyCompact(textView: TextView, sura: Int, sizeSp: Float): Boolean {
    val tf = typeface(textView.context) ?: return false
    if (sura !in 1..114) return false
    val glyph = suraGlyph(sura)
    textView.setTypeface(tf, Typeface.NORMAL)
    textView.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
    textView.includeFontPadding = false
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      textView.isFallbackLineSpacing = false
    }
    val spannable = SpannableString(glyph)
    spannable.setSpan(
      CompactCalligraphySpan(),
      0,
      glyph.length,
      Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
    )
    textView.text = spannable
    return true
  }

  fun resetLineSpacing(textView: TextView) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      textView.isFallbackLineSpacing = true
    }
  }

  private class CompactCalligraphySpan : ReplacementSpan() {
    override fun getSize(
      paint: Paint,
      text: CharSequence,
      start: Int,
      end: Int,
      fm: Paint.FontMetricsInt?
    ): Int {
      val size = paint.textSize
      if (fm != null) {
        val tightAscent = -ceil(size * 0.90f).toInt()
        val tightDescent = ceil(size * 0.36f).toInt()
        fm.ascent = tightAscent
        fm.top = tightAscent
        fm.descent = tightDescent
        fm.bottom = tightDescent
        fm.leading = 0
      }
      val padX = ceil(size * 0.05f).toInt()
      val width = ceil(paint.measureText(text, start, end)).toInt()
      return width + padX * 2
    }

    override fun draw(
      canvas: Canvas,
      text: CharSequence,
      start: Int,
      end: Int,
      x: Float,
      top: Int,
      y: Int,
      bottom: Int,
      paint: Paint
    ) {
      val padX = ceil(paint.textSize * 0.05f)
      canvas.drawText(text, start, end, x + padX, y.toFloat(), paint)
    }
  }
}
