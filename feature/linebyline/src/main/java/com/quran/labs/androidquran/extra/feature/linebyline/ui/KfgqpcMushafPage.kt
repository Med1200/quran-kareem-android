package com.quran.labs.androidquran.extra.feature.linebyline.ui

import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quran.data.model.SuraAyah
import com.quran.labs.androidquran.extra.feature.linebyline.kfgqpc.KfgqpcMushafRepository
import com.quran.labs.androidquran.extra.feature.linebyline.kfgqpc.KfgqpcVerse
import com.quran.labs.androidquran.extra.feature.linebyline.model.DisplaySettings
import com.quran.labs.androidquran.extra.feature.linebyline.model.DisplayText
import com.quran.labs.androidquran.extra.feature.linebyline.ui.modifier.pageGradient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.ln1p
import kotlin.math.max
import kotlin.math.min

private val KFGQPC_DIACRITICS = Regex("[\\u0610-\\u061A\\u064B-\\u065F\\u0670\\u06D6-\\u06ED\\u0640]")
private val TRAILING_SPACE_BEFORE_MARKER = Regex(" ([۝]?[0-9\\u0660-\\u0669]+)\\s*$")
private val KFGQPC_ALLAH_TARGETS = setOf(
  "الله", "والله", "فالله", "بالله", "تالله", "ابالله", "االله", "فبالله", "وبالله",
  "لله", "ولله", "فلله", "اللهم", "واللهم", "فاللهم"
)
private const val BASMALAH_TEXT = "بِسۡمِ ٱللَّهِ ٱلرَّحۡمَٰنِ ٱلرَّحِيمِ"

private fun isAllahWord(rawToken: String): Boolean {
  val norm = KFGQPC_DIACRITICS.replace(rawToken, "")
    .replace('ٱ', 'ا')
    .replace('آ', 'ا')
    .replace('أ', 'ا')
    .replace('إ', 'ا')
    .replace("ء", "")
  return norm in KFGQPC_ALLAH_TARGETS
}

private fun isMarkerToken(rawToken: String): Boolean {
  val stripped = KFGQPC_DIACRITICS.replace(rawToken, "")
  return stripped.isNotEmpty() && stripped.all { it.isDigit() || it in '\u0660'..'\u0669' || it == '۝' }
}

private fun isBasmalahText(rawText: String): Boolean {
  val norm = KFGQPC_DIACRITICS.replace(rawText, "")
    .replace('ٱ', 'ا')
    .replace('آ', 'ا')
    .replace('أ', 'ا')
    .replace('إ', 'ا')
    .replace('\u00A0', ' ')
    .trim()
  return norm.startsWith("بسم الله")
}

private fun isFatihahBasmalahVerse(verse: KfgqpcVerse): Boolean {
  return verse.sura == 1 && verse.ayah == 1 && isBasmalahText(verse.text)
}

private fun normalizeVerseText(raw: String): String {
  return TRAILING_SPACE_BEFORE_MARKER.replace(raw.trim(), "\u00A0$1")
}

private class MushafSubPart(
  val text: String,
  val isMarker: Boolean,
  val isAllah: Boolean,
  val wordIndexInVerse: Int,
  val totalWordsInVerse: Int
)

private class MushafWordUnit(
  val suraAyah: SuraAyah,
  val subParts: List<MushafSubPart>
)

private class MushafSectionSpec(
  val suraNum: Int,
  val verses: List<KfgqpcVerse>,
  val startsSura: Boolean,
  val showStandaloneBasmalah: Boolean,
  val dedicatedFirstLineUnits: List<MushafWordUnit>?,
  val bodyUnits: List<MushafWordUnit>,
  val targetTotalLines: Int
)

private class PositionedSubPart(
  val part: MushafSubPart,
  val suraAyah: SuraAyah,
  val left: Float,
  val right: Float
)

private class PositionedUnit(
  val suraAyah: SuraAyah,
  val left: Float,
  val right: Float,
  val subParts: List<PositionedSubPart>
)

private class PositionedMushafLine(
  val top: Float,
  val bottom: Float,
  val baselineY: Float,
  val units: List<PositionedUnit>
)

private class SolvedSectionLayout(
  val heightPx: Float,
  val lines: List<PositionedMushafLine>
)

private class SolvedMushafPageLayout(
  val fontSizePx: Float,
  val fontSizeSp: Float,
  val sections: List<SolvedSectionLayout>
)

private fun buildUnitsForVerse(verse: KfgqpcVerse): List<MushafWordUnit> {
  val suraAyah = SuraAyah(verse.sura, verse.ayah)
  val clean = normalizeVerseText(verse.text)
  if (clean.isEmpty()) return emptyList()

  val rawClusters = clean.split(' ').filter { it.isNotEmpty() }
  var totalWords = 0
  for (cluster in rawClusters) {
    for (sub in cluster.split('\u00A0')) {
      if (sub.isNotEmpty() && !isMarkerToken(sub)) {
        totalWords++
      }
    }
  }

  var runningWordIdx = 0
  val units = ArrayList<MushafWordUnit>(rawClusters.size)
  for (cluster in rawClusters) {
    val rawSubs = cluster.split('\u00A0').filter { it.isNotEmpty() }
    val parts = ArrayList<MushafSubPart>(rawSubs.size)
    for (sub in rawSubs) {
      val marker = isMarkerToken(sub)
      val wIdx = if (!marker) {
        runningWordIdx++
        runningWordIdx
      } else {
        0
      }
      parts.add(
        MushafSubPart(
          text = sub,
          isMarker = marker,
          isAllah = !marker && isAllahWord(sub),
          wordIndexInVerse = wIdx,
          totalWordsInVerse = totalWords
        )
      )
    }
    if (parts.isNotEmpty()) {
      units.add(MushafWordUnit(suraAyah = suraAyah, subParts = parts))
    }
  }
  return units
}

private fun buildSectionSpecs(
  sections: List<Pair<Int, List<KfgqpcVerse>>>
): List<MushafSectionSpec> {
  return sections.map { (suraNum, suraVerses) ->
    val firstVerse = suraVerses.firstOrNull()
    val startsSura = firstVerse?.ayah == 1
    val hasFatihahBasmalahAyah =
      suraNum == 1 && firstVerse != null && isFatihahBasmalahVerse(firstVerse)
    val showStandaloneBasmalah = startsSura && suraNum != 9 && !hasFatihahBasmalahAyah

    val minLine = suraVerses.minOfOrNull { it.lineStart } ?: 1
    val maxLine = suraVerses.maxOfOrNull { it.lineEnd } ?: minLine
    val targetTotalLines = (maxLine - minLine + 1).coerceIn(1, 15)

    val dedicatedFirst: List<MushafWordUnit>?
    val bodyVerses: List<KfgqpcVerse>
    if (hasFatihahBasmalahAyah && suraVerses.size > 1) {
      dedicatedFirst = buildUnitsForVerse(suraVerses.first())
      bodyVerses = suraVerses.drop(1)
    } else {
      dedicatedFirst = null
      bodyVerses = suraVerses
    }

    val bodyUnits = ArrayList<MushafWordUnit>(bodyVerses.size * 10)
    for (v in bodyVerses) {
      bodyUnits.addAll(buildUnitsForVerse(v))
    }

    MushafSectionSpec(
      suraNum = suraNum,
      verses = suraVerses,
      startsSura = startsSura,
      showStandaloneBasmalah = showStandaloneBasmalah,
      dedicatedFirstLineUnits = dedicatedFirst,
      bodyUnits = bodyUnits,
      targetTotalLines = targetTotalLines
    )
  }
}

private fun measureUnitWidths(
  units: List<MushafWordUnit>,
  paint: Paint,
  nbspWidth: Float
): FloatArray {
  val out = FloatArray(units.size)
  for (i in units.indices) {
    val parts = units[i].subParts
    var w = 0f
    for (p in parts) {
      w += paint.measureText(p.text)
    }
    if (parts.size > 1) {
      w += (parts.size - 1) * nbspWidth
    }
    out[i] = w
  }
  return out
}

private fun greedyLineCount(
  unitWidths: FloatArray,
  spaceWidth: Float,
  maxWidthPx: Float
): Int {
  if (unitWidths.isEmpty()) return 0
  var lines = 1
  var cur = 0f
  for (w in unitWidths) {
    if (w > maxWidthPx) return Int.MAX_VALUE / 2
    val cand = if (cur == 0f) w else cur + spaceWidth + w
    if (cand <= maxWidthPx) {
      cur = cand
    } else {
      lines++
      cur = w
    }
  }
  return lines
}

/**
 * Balanced Dynamic Programming line breaker (Knuth-Plass style) that partitions [units]
 * into [targetLines] balanced lines within [maxWidthPx], avoiding single-word orphan
 * endings so every line — including the final ayah-ending line — fills cleanly across the Mushaf width.
 */
private fun dpPartitionIndices(
  unitWidths: FloatArray,
  spaceWidth: Float,
  maxWidthPx: Float,
  targetLines: Int,
  avoidSingleWordLastLine: Boolean
): List<IntRange>? {
  val n = unitWidths.size
  if (n == 0) return emptyList()
  val kTarget = targetLines.coerceIn(1, n)
  for (w in unitWidths) {
    if (w > maxWidthPx) return null
  }
  if (kTarget == 1) {
    val total = unitWidths.sum() + max(0, n - 1) * spaceWidth
    return if (total <= maxWidthPx) listOf(0 until n) else null
  }

  val pref = FloatArray(n + 1)
  for (i in 0 until n) {
    pref[i + 1] = pref[i] + unitWidths[i]
  }
  fun spanWidth(i: Int, j: Int): Float {
    return (pref[j] - pref[i]) + max(0, j - i - 1) * spaceWidth
  }

  val ideal = spanWidth(0, n) / kTarget.toFloat()
  val inf = 1e30
  val dp = Array(kTarget + 1) { DoubleArray(n + 1) { inf } }
  val parent = Array(kTarget + 1) { IntArray(n + 1) { -1 } }
  dp[0][0] = 0.0

  for (k in 1..kTarget) {
    val maxJ = n - (kTarget - k)
    for (j in k..maxJ) {
      var bestCost = inf
      var bestI = -1
      for (i in (j - 1) downTo (k - 1)) {
        val lw = spanWidth(i, j)
        if (lw > maxWidthPx) break
        if (avoidSingleWordLastLine && k == kTarget && (j - i) < 2 && n >= kTarget + 1) {
          continue
        }
        val diff = (lw - ideal).toDouble()
        val prev = dp[k - 1][i]
        if (prev < inf * 0.5) {
          val cost = prev + diff * diff
          if (cost < bestCost) {
            bestCost = cost
            bestI = i
          }
        }
      }
      dp[k][j] = bestCost
      parent[k][j] = bestI
    }
  }

  if (dp[kTarget][n] >= inf * 0.5) {
    if (avoidSingleWordLastLine) {
      return dpPartitionIndices(unitWidths, spaceWidth, maxWidthPx, kTarget, avoidSingleWordLastLine = false)
    }
    return null
  }

  val ranges = ArrayList<IntRange>(kTarget)
  var cur = n
  for (k in kTarget downTo 1) {
    val prev = parent[k][cur]
    if (prev < 0) return null
    ranges.add(prev until cur)
    cur = prev
  }
  ranges.reverse()
  return ranges
}

private fun greedyPartitionIndices(
  unitWidths: FloatArray,
  spaceWidth: Float,
  maxWidthPx: Float
): List<IntRange> {
  val n = unitWidths.size
  if (n == 0) return emptyList()
  val ranges = ArrayList<IntRange>()
  var start = 0
  var cur = 0f
  for (i in 0 until n) {
    val w = unitWidths[i]
    val cand = if (cur == 0f) w else cur + spaceWidth + w
    if (cand <= maxWidthPx || i == start) {
      cur = cand
    } else {
      ranges.add(start until i)
      start = i
      cur = w
    }
  }
  if (start < n) {
    ranges.add(start until n)
  }
  return ranges
}

private fun solveMushafPageLayout(
  page: Int,
  specs: List<MushafSectionSpec>,
  typeface: Typeface,
  availWidthPx: Int,
  availHeightPx: Int,
  densityScale: Float,
  fontScale: Float,
  bannerHeightPx: Int,
  smallGapPx: Int,
  basmalahPadPx: Int,
  sectionBottomPx: Int
): SolvedMushafPageLayout {
  val spToPx = densityScale * fontScale
  val maxWidthF = availWidthPx.toFloat()
  if (specs.isEmpty()) {
    val fallbackPx = 20f * spToPx
    return SolvedMushafPageLayout(fallbackPx, 20f, emptyList())
  }

  val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    this.typeface = typeface
  }
  val basmalahPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    this.typeface = typeface
  }

  val minFontSp = 12.5f
  val maxFontSp = if (page <= 2) 24.5f else 24.0f
  val minFontPx = minFontSp * spToPx
  val maxFontPx = maxFontSp * spToPx
  val isCenteredPage = page <= 2

  fun fixedChromeHeightPx(fontPx: Float): Float {
    var fixed = 0f
    for (spec in specs) {
      if (spec.startsSura) {
        fixed += smallGapPx + bannerHeightPx
        if (spec.showStandaloneBasmalah) {
          basmalahPaint.textSize = fontPx * 0.92f
          val bfm = basmalahPaint.fontMetrics
          val basBox = (bfm.descent - bfm.ascent).coerceAtLeast(fontPx * 1.3f)
          fixed += basBox + basmalahPadPx
        } else {
          fixed += smallGapPx
        }
      }
      fixed += sectionBottomPx
    }
    return fixed
  }

  fun fitsAtFontPx(fontPx: Float): Boolean {
    paint.textSize = fontPx
    val spaceW = paint.measureText(" ")
    val nbspW = paint.measureText("\u00A0")
    val fm = paint.fontMetrics
    val minSlotH = (fm.descent - fm.ascent) * 0.86f

    var totalLines = 0
    for (spec in specs) {
      if (spec.showStandaloneBasmalah) {
        basmalahPaint.textSize = fontPx * 0.92f
        if (basmalahPaint.measureText(BASMALAH_TEXT) > maxWidthF) {
          return false
        }
      }
      if (spec.dedicatedFirstLineUnits != null) {
        val dedWidths = measureUnitWidths(spec.dedicatedFirstLineUnits, paint, nbspW)
        val dedTotal = dedWidths.sum() + max(0, dedWidths.size - 1) * spaceW
        if (dedTotal > maxWidthF) return false
        totalLines += 1
      }
      val bodyTarget = (spec.targetTotalLines - (if (spec.dedicatedFirstLineUnits != null) 1 else 0)).coerceAtLeast(1)
      if (spec.bodyUnits.isNotEmpty()) {
        val unitW = measureUnitWidths(spec.bodyUnits, paint, nbspW)
        val needed = greedyLineCount(unitW, spaceW, maxWidthF)
        val cap = bodyTarget.coerceAtMost(spec.bodyUnits.size)
        if (needed > cap) return false
        totalLines += cap
      }
    }

    val availVerseH = availHeightPx - fixedChromeHeightPx(fontPx)
    return totalLines * minSlotH <= availVerseH
  }

  var lo = minFontPx
  var hi = maxFontPx
  if (fitsAtFontPx(lo)) {
    repeat(12) {
      val mid = (lo + hi) * 0.5f
      if (fitsAtFontPx(mid)) {
        lo = mid
      } else {
        hi = mid
      }
    }
  }
  val bestFontPx = lo
  val bestFontSp = bestFontPx / spToPx.coerceAtLeast(0.01f)

  // Partition every section with balanced DP line breaking and distribute vertical space cleanly
  paint.textSize = bestFontPx
  val spaceW = paint.measureText(" ")
  val nbspW = paint.measureText("\u00A0")
  val fm = paint.fontMetrics
  val glyphBoxH = (fm.descent - fm.ascent).coerceAtLeast(bestFontPx)

  val rawSectionLineGroups = ArrayList<List<List<MushafWordUnit>>>(specs.size)
  var totalPageVerseLines = 0

  for (spec in specs) {
    val linesForSection = ArrayList<List<MushafWordUnit>>()
    if (spec.dedicatedFirstLineUnits != null) {
      linesForSection.add(spec.dedicatedFirstLineUnits)
    }
    if (spec.bodyUnits.isNotEmpty()) {
      val unitW = measureUnitWidths(spec.bodyUnits, paint, nbspW)
      val desiredK = (spec.targetTotalLines - (if (spec.dedicatedFirstLineUnits != null) 1 else 0))
        .coerceIn(1, spec.bodyUnits.size)
      val dpRanges = dpPartitionIndices(
        unitWidths = unitW,
        spaceWidth = spaceW,
        maxWidthPx = maxWidthF,
        targetLines = desiredK,
        avoidSingleWordLastLine = !isCenteredPage
      ) ?: run {
        val minNeeded = greedyLineCount(unitW, spaceW, maxWidthF)
        if (minNeeded <= spec.bodyUnits.size) {
          dpPartitionIndices(unitW, spaceW, maxWidthF, minNeeded, avoidSingleWordLastLine = false)
        } else {
          null
        }
      } ?: greedyPartitionIndices(unitW, spaceW, maxWidthF)

      for (range in dpRanges) {
        linesForSection.add(spec.bodyUnits.subList(range.first, range.last + 1))
      }
    }
    rawSectionLineGroups.add(linesForSection)
    totalPageVerseLines += linesForSection.size
  }

  val availVerseH = (availHeightPx - fixedChromeHeightPx(bestFontPx)).coerceAtLeast(glyphBoxH)
  val lineSlotH = if (totalPageVerseLines > 0) {
    val rawSlot = (availVerseH / totalPageVerseLines.toFloat()).coerceAtLeast(glyphBoxH * 0.86f)
    if (isCenteredPage) rawSlot.coerceAtMost(bestFontPx * 1.85f) else rawSlot
  } else {
    glyphBoxH
  }

  val solvedSections = ArrayList<SolvedSectionLayout>(specs.size)
  for (lineGroups in rawSectionLineGroups) {
    val positionedLines = ArrayList<PositionedMushafLine>(lineGroups.size)
    for (lineIdx in lineGroups.indices) {
      val lineUnits = lineGroups[lineIdx]
      val lineTop = lineIdx * lineSlotH
      val lineBottom = lineTop + lineSlotH
      val baselineY = lineTop + (lineSlotH - glyphBoxH) * 0.5f - fm.ascent

      val unitWidths = measureUnitWidths(lineUnits, paint, nbspW)
      val sumUnitW = unitWidths.sum()
      val naturalW = sumUnitW + max(0, lineUnits.size - 1) * spaceW

      // Pages 3..604: full-width justify EVERY multi-word line (including the final line of each
      // surah and page) so every surah and every page ends flush at the left margin on the ayah marker.
      val justifyFullWidth = !isCenteredPage && lineUnits.size >= 2 && naturalW <= maxWidthF * 1.02f
      val gapPx: Float
      var cursorRight: Float
      if (justifyFullWidth) {
        gapPx = ((maxWidthF - sumUnitW) / (lineUnits.size - 1).toFloat()).coerceAtLeast(0f)
        cursorRight = maxWidthF
      } else if (isCenteredPage || lineUnits.size == 1) {
        gapPx = spaceW
        cursorRight = ((maxWidthF + naturalW) * 0.5f).coerceAtMost(maxWidthF)
      } else {
        gapPx = spaceW
        cursorRight = maxWidthF
      }

      val posUnits = ArrayList<PositionedUnit>(lineUnits.size)
      for (uIdx in lineUnits.indices) {
        val unit = lineUnits[uIdx]
        val uW = unitWidths[uIdx]
        val uRight = cursorRight
        val uLeft = if (justifyFullWidth && uIdx == lineUnits.lastIndex) {
          0f
        } else {
          uRight - uW
        }

        var subRight = uRight
        val posSubs = ArrayList<PositionedSubPart>(unit.subParts.size)
        for (sIdx in unit.subParts.indices) {
          val sp = unit.subParts[sIdx]
          val spW = paint.measureText(sp.text)
          val spLeft = if (sIdx == unit.subParts.lastIndex) uLeft else (subRight - spW)
          posSubs.add(
            PositionedSubPart(
              part = sp,
              suraAyah = unit.suraAyah,
              left = spLeft,
              right = subRight
            )
          )
          subRight = spLeft - nbspW
        }

        posUnits.add(
          PositionedUnit(
            suraAyah = unit.suraAyah,
            left = uLeft,
            right = uRight,
            subParts = posSubs
          )
        )
        cursorRight = uLeft - gapPx
      }

      positionedLines.add(
        PositionedMushafLine(
          top = lineTop,
          bottom = lineBottom,
          baselineY = baselineY,
          units = posUnits
        )
      )
    }
    solvedSections.add(
      SolvedSectionLayout(
        heightPx = lineGroups.size * lineSlotH,
        lines = positionedLines
      )
    )
  }

  return SolvedMushafPageLayout(
    fontSizePx = bestFontPx,
    fontSizeSp = bestFontSp,
    sections = solvedSections
  )
}

/**
 * Full-screen authentic 15-line Mushaf renderer powered by the 8 official KFGQPC Qira'at
 * Sheikh Uthman Taha TTF fonts and verified 604-page Uthmani datasets.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun KfgqpcMushafPage(
  page: Int,
  editionId: String,
  displayText: DisplayText,
  displaySettings: DisplaySettings,
  suraHeaderBitmap: ImageBitmap,
  activeAudioAyah: SuraAyah?,
  activeAudioWord: Int?,
  selectedAyah: SuraAyah? = null,
  bookmarkedAyahs: Set<SuraAyah> = emptySet(),
  onClick: () -> Unit,
  onAyahSelected: (SuraAyah) -> Unit = {}
) {
  val context = LocalContext.current
  val density = LocalDensity.current
  val haptic = LocalHapticFeedback.current
  val isNightMode = displaySettings.isNightMode
  val bgBrightness = displaySettings.nightModeBackgroundBrightness
  val adjustedBrightness = (50 * ln1p(bgBrightness.toDouble()) + displaySettings.textBrightness).toInt()
  val textAlpha = min(adjustedBrightness.toFloat(), 255f) / 255f

  val textColor = if (isNightMode) Color.White.copy(alpha = textAlpha) else Color(0xFF111827)
  val headerFooterColor = if (isNightMode) Color(0xFFD1D5DB) else Color(0xFF1F2328)
  val allahRedColor = if (isNightMode) Color(0xFFF87171) else Color(0xFFDC2626)
  val activeWordGreen = if (isNightMode) Color(0xFF5EE5A3) else Color(0xFF15803D)
  val activeWordBg = if (isNightMode) Color(0x455EE5A3) else Color(0x3616A34A)
  val activeAyahBg = if (isNightMode) Color(0x185EE5A3) else Color(0x1216A34A)
  val selectedAyahBg = if (isNightMode) Color(0x455EE5A3) else Color(0x3D6BA38A)
  val bookmarkedAyahBg = if (isNightMode) Color(0x2628C77E) else Color(0x1C1FA868)

  val kfgqpcTypeface = remember(editionId) { KfgqpcMushafRepository.getTypeface(context, editionId) }
  val fontFamily = remember(editionId) { KfgqpcMushafRepository.getFontFamily(context, editionId) }
  val suraTitleTypeface = remember { KfgqpcMushafRepository.getSuraTitleTypeface(context) }
  val suraTitleFont = remember { KfgqpcMushafRepository.getSuraTitleFontFamily(context) }
  val ornateBoldFont = remember { KfgqpcMushafRepository.getOrnateBoldFontFamily(context) }

  val verses = produceState<List<KfgqpcVerse>>(initialValue = emptyList(), key1 = editionId, key2 = page) {
    value = withContext(Dispatchers.IO) {
      KfgqpcMushafRepository.getVersesForPage(context, editionId, page)
    }
  }.value

  val bgModifier = if (isNightMode) {
    Modifier.background(Color(bgBrightness, bgBrightness, bgBrightness))
  } else {
    Modifier.pageGradient(page % 2 == 0)
  }

  // Lock system bar insets independent of immersive bar visibility so toggling
  // top/bottom bars never stretches or shrinks the Mushaf page layout.
  val orientation = LocalConfiguration.current.orientation
  val rawTopInset = WindowInsets.statusBarsIgnoringVisibility
    .union(WindowInsets.displayCutout)
    .asPaddingValues()
    .calculateTopPadding()
  val rawBottomInset = WindowInsets.navigationBarsIgnoringVisibility
    .asPaddingValues()
    .calculateBottomPadding()
  var lockedTopInset by remember(orientation) { mutableStateOf(rawTopInset) }
  var lockedBottomInset by remember(orientation) { mutableStateOf(rawBottomInset) }
  if (rawTopInset > lockedTopInset) lockedTopInset = rawTopInset
  if (rawBottomInset > lockedBottomInset) lockedBottomInset = rawBottomInset
  val topInset = lockedTopInset
  val bottomInset = lockedBottomInset

  val sections = remember(verses) {
    val list = mutableListOf<Pair<Int, List<KfgqpcVerse>>>()
    var curSura = -1
    var curList = mutableListOf<KfgqpcVerse>()
    for (v in verses) {
      if (v.sura != curSura) {
        if (curList.isNotEmpty()) list.add(curSura to curList)
        curSura = v.sura
        curList = mutableListOf(v)
      } else {
        curList.add(v)
      }
    }
    if (curList.isNotEmpty()) list.add(curSura to curList)
    list
  }

  val sectionSpecs = remember(sections) { buildSectionSpecs(sections) }

  val basmalahAnnotated = remember(allahRedColor) {
    buildBasmalahAnnotated(BASMALAH_TEXT, allahRedColor)
  }

  val headerColorFilter = if (isNightMode) {
    ColorFilter.colorMatrix(
      ColorMatrix(
        floatArrayOf(
          0.86f, 0f, 0f, 0f, 12f,
          0.00f, 0.94f, 0f, 0f, 18f,
          0.00f, 0f, 0.86f, 0f, 12f,
          0.00f, 0f, 0f, 0.92f, 0f
        )
      )
    )
  } else {
    null
  }

  CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
    Column(
      modifier = bgModifier
        .fillMaxSize()
        .clickable(
          interactionSource = remember { MutableInteractionSource() },
          indication = null,
          onClick = onClick
        )
        .padding(top = topInset + 4.dp, bottom = bottomInset + 4.dp)
    ) {
      // Top Mushaf Header (always fixed & protected)
      if (displaySettings.showHeaderFooter) {
        val headerSuraNum = verses.firstOrNull()?.sura ?: -1
        val useCalligraphy = suraTitleFont != null && headerSuraNum in 1..114
        QuranHeaderFooter(
          left = displayText.juzAreaText,
          right = if (useCalligraphy) {
            KfgqpcMushafRepository.suraCalligraphyGlyph(headerSuraNum)
          } else {
            displayText.suraText
          },
          color = headerFooterColor,
          leftFontFamily = ornateBoldFont,
          rightFontFamily = if (useCalligraphy) suraTitleFont else ornateBoldFont,
          leftFontScale = 1.15f,
          rightFontScale = if (useCalligraphy) 1.55f else 1.15f,
          modifier = Modifier.padding(horizontal = 14.dp, vertical = 2.dp)
        )
      }

      // Main Mushaf Body: fills 100% of available height between top header and bottom page number
      BoxWithConstraints(
        modifier = Modifier
          .fillMaxWidth()
          .weight(1f)
          .padding(horizontal = 14.dp, vertical = 2.dp)
      ) {
        val availWidthPx = constraints.maxWidth.coerceAtLeast(1)
        val availHeightPx = constraints.maxHeight.coerceAtLeast(1)
        val bannerHeightDp = 44.dp
        val bannerHeightPx = with(density) { bannerHeightDp.roundToPx() }
        val smallGapPx = with(density) { 3.dp.roundToPx() }
        val basmalahPadPx = with(density) { 5.dp.roundToPx() }
        val sectionBottomPx = with(density) { 3.dp.roundToPx() }
        val markerTouchSlopPx = with(density) { 12.dp.toPx() }
        val highlightCornerPx = with(density) { 6.dp.toPx() }
        val highlightPadXPx = with(density) { 3.dp.toPx() }
        val highlightPadYPx = with(density) { 2.dp.toPx() }

        val solvedPage = remember(
          sectionSpecs,
          editionId,
          page,
          availWidthPx,
          availHeightPx,
          density.density,
          density.fontScale
        ) {
          solveMushafPageLayout(
            page = page,
            specs = sectionSpecs,
            typeface = kfgqpcTypeface,
            availWidthPx = availWidthPx,
            availHeightPx = availHeightPx,
            densityScale = density.density,
            fontScale = density.fontScale,
            bannerHeightPx = bannerHeightPx,
            smallGapPx = smallGapPx,
            basmalahPadPx = basmalahPadPx,
            sectionBottomPx = sectionBottomPx
          )
        }

        val textColorArgb = textColor.toArgb()
        val allahRedArgb = allahRedColor.toArgb()
        val activeWordGreenArgb = activeWordGreen.toArgb()
        val activeWordBgArgb = activeWordBg.toArgb()
        val activeAyahBgArgb = activeAyahBg.toArgb()
        val selectedAyahBgArgb = selectedAyahBg.toArgb()
        val bookmarkedAyahBgArgb = bookmarkedAyahBg.toArgb()

        Column(
          modifier = Modifier.fillMaxSize(),
          verticalArrangement = if (page <= 2) Arrangement.Center else Arrangement.SpaceBetween
        ) {
          sectionSpecs.forEachIndexed { idx, spec ->
            val solvedSection = solvedPage.sections.getOrNull(idx)
            Column(modifier = Modifier.fillMaxWidth()) {
              if (spec.startsSura) {
                Spacer(modifier = Modifier.height(3.dp))
                Box(
                  modifier = Modifier
                    .fillMaxWidth()
                    .height(bannerHeightDp)
                    .pointerInput(spec.suraNum) {
                      detectTapGestures(
                        onLongPress = {
                          haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                          onAyahSelected(SuraAyah(spec.suraNum, 1))
                        },
                        onTap = { onClick() }
                      )
                    },
                  contentAlignment = Alignment.Center
                ) {
                  Image(
                    bitmap = suraHeaderBitmap,
                    contentDescription = null,
                    contentScale = ContentScale.FillBounds,
                    colorFilter = headerColorFilter,
                    modifier = Modifier.fillMaxSize()
                  )
                  if (suraTitleTypeface != null && spec.suraNum in 1..114) {
                    val glyph = remember(spec.suraNum) {
                      KfgqpcMushafRepository.suraCalligraphyGlyph(spec.suraNum)
                    }
                    Canvas(modifier = Modifier.fillMaxSize()) {
                      val w = size.width
                      val h = size.height
                      if (w > 0f && h > 0f && glyph.isNotEmpty()) {
                        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                          typeface = suraTitleTypeface
                          color = textColorArgb
                          textSize = h * 0.72f
                          textAlign = Paint.Align.LEFT
                        }
                        val bounds = Rect()
                        paint.getTextBounds(glyph, 0, glyph.length, bounds)
                        val inkW = bounds.width().toFloat().coerceAtLeast(1f)
                        val inkH = bounds.height().toFloat().coerceAtLeast(1f)
                        val safeW = w * 0.39f
                        val safeH = h * 0.56f
                        val scale = min(safeW / inkW, safeH / inkH)
                        paint.textSize = (paint.textSize * scale).coerceAtMost(h * 0.85f)
                        paint.getTextBounds(glyph, 0, glyph.length, bounds)
                        val centerX = w * 0.515f
                        val centerY = h * 0.500f
                        val drawX = centerX - (bounds.left + bounds.right) * 0.5f
                        val drawY = centerY - (bounds.top + bounds.bottom) * 0.5f
                        drawIntoCanvas { canvas ->
                          canvas.nativeCanvas.drawText(glyph, drawX, drawY, paint)
                        }
                      }
                    }
                  }
                }

                if (spec.showStandaloneBasmalah) {
                  Text(
                    text = basmalahAnnotated,
                    style = TextStyle(
                      fontFamily = fontFamily,
                      fontSize = (solvedPage.fontSizeSp * 0.92f).sp,
                      lineHeight = (solvedPage.fontSizeSp * 1.32f).sp,
                      color = textColor,
                      textAlign = TextAlign.Center
                    ),
                    modifier = Modifier
                      .fillMaxWidth()
                      .padding(top = 2.dp, bottom = 3.dp)
                  )
                } else {
                  Spacer(modifier = Modifier.height(3.dp))
                }
              }

              if (solvedSection != null && solvedSection.lines.isNotEmpty()) {
                val sectionHeightDp = with(density) { solvedSection.heightPx.toDp() }
                Canvas(
                  modifier = Modifier
                    .fillMaxWidth()
                    .height(sectionHeightDp)
                    .pointerInput(solvedSection, selectedAyah) {
                      detectTapGestures(
                        onLongPress = { offset ->
                          val tappedLine = solvedSection.lines.firstOrNull {
                            offset.y in it.top..it.bottom
                          } ?: solvedSection.lines.minByOrNull {
                            abs((it.top + it.bottom) * 0.5f - offset.y)
                          }
                          val tappedUnit = tappedLine?.units?.firstOrNull {
                            offset.x in (it.left - markerTouchSlopPx)..(it.right + markerTouchSlopPx)
                          } ?: tappedLine?.units?.minByOrNull {
                            abs((it.left + it.right) * 0.5f - offset.x)
                          }
                          val target = tappedUnit?.suraAyah
                            ?: spec.verses.firstOrNull()?.let { SuraAyah(it.sura, it.ayah) }
                          if (target != null) {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onAyahSelected(target)
                          }
                        },
                        onTap = { offset ->
                          var markerHit: SuraAyah? = null
                          if (selectedAyah == null) {
                            val tappedLine = solvedSection.lines.firstOrNull {
                              offset.y in (it.top - markerTouchSlopPx)..(it.bottom + markerTouchSlopPx)
                            }
                            if (tappedLine != null) {
                              for (u in tappedLine.units) {
                                for (sp in u.subParts) {
                                  if (sp.part.isMarker &&
                                    offset.x in (sp.left - markerTouchSlopPx)..(sp.right + markerTouchSlopPx)
                                  ) {
                                    markerHit = sp.suraAyah
                                    break
                                  }
                                }
                                if (markerHit != null) break
                              }
                            }
                          }
                          if (markerHit != null) {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onAyahSelected(markerHit)
                          } else {
                            onClick()
                          }
                        }
                      )
                    }
                ) {
                  val drawTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    typeface = kfgqpcTypeface
                    textSize = solvedPage.fontSizePx
                    textAlign = Paint.Align.LEFT
                  }
                  val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.FILL
                  }
                  val rectF = RectF()

                  fun ayahBgArgbFor(sa: SuraAyah): Int? {
                    return when {
                      selectedAyah != null && selectedAyah.sura == sa.sura && selectedAyah.ayah == sa.ayah ->
                        selectedAyahBgArgb
                      activeAudioAyah != null && activeAudioAyah.sura == sa.sura && activeAudioAyah.ayah == sa.ayah ->
                        activeAyahBgArgb
                      sa in bookmarkedAyahs -> bookmarkedAyahBgArgb
                      else -> null
                    }
                  }

                  drawIntoCanvas { canvas ->
                    val nc = canvas.nativeCanvas
                    for (line in solvedSection.lines) {
                      val units = line.units
                      // 1. Continuous ayah background highlight across contiguous units of the same ayah
                      var i = 0
                      while (i < units.size) {
                        val sa = units[i].suraAyah
                        val bgArgb = ayahBgArgbFor(sa)
                        var j = i + 1
                        if (bgArgb != null) {
                          while (j < units.size && units[j].suraAyah == sa) {
                            j++
                          }
                          val segRight = units[i].right + highlightPadXPx
                          val segLeft = units[j - 1].left - highlightPadXPx
                          bgPaint.color = bgArgb
                          rectF.set(
                            segLeft,
                            line.top + highlightPadYPx,
                            segRight,
                            line.bottom - highlightPadYPx
                          )
                          nc.drawRoundRect(rectF, highlightCornerPx, highlightCornerPx, bgPaint)
                        }
                        i = j
                      }

                      // 2. Word & ayah-marker glyphs with Lafz al-Jalalah red and active audio word highlight
                      for (unit in units) {
                        val isPlayingAyah = activeAudioAyah != null &&
                          activeAudioAyah.sura == unit.suraAyah.sura &&
                          activeAudioAyah.ayah == unit.suraAyah.ayah
                        for (sp in unit.subParts) {
                          val clampedWord = if (isPlayingAyah &&
                            activeAudioWord != null &&
                            activeAudioWord > 0 &&
                            sp.part.totalWordsInVerse > 0
                          ) {
                            activeAudioWord.coerceIn(1, sp.part.totalWordsInVerse)
                          } else {
                            null
                          }
                          val isActiveWord = clampedWord != null &&
                            !sp.part.isMarker &&
                            sp.part.wordIndexInVerse == clampedWord

                          if (isActiveWord) {
                            bgPaint.color = activeWordBgArgb
                            rectF.set(
                              sp.left - highlightPadXPx,
                              line.top + highlightPadYPx,
                              sp.right + highlightPadXPx,
                              line.bottom - highlightPadYPx
                            )
                            nc.drawRoundRect(rectF, highlightCornerPx, highlightCornerPx, bgPaint)
                          }

                          drawTextPaint.color = when {
                            sp.part.isAllah -> allahRedArgb
                            isActiveWord -> activeWordGreenArgb
                            else -> textColorArgb
                          }
                          nc.drawText(sp.part.text, sp.left, line.baselineY, drawTextPaint)
                        }
                      }
                    }
                  }
                }
                Spacer(modifier = Modifier.height(3.dp))
              }
            }
          }
        }
      }

      // Bottom Mushaf Page Number Footer
      if (displaySettings.showHeaderFooter) {
        val (leftText, rightText) = if (page % 2 == 0) {
          displayText.localizedPageText to ""
        } else {
          "" to displayText.localizedPageText
        }
        QuranHeaderFooter(
          left = leftText,
          right = rightText,
          color = headerFooterColor,
          leftFontFamily = ornateBoldFont,
          rightFontFamily = ornateBoldFont,
          leftFontScale = 1.15f,
          rightFontScale = 1.15f,
          modifier = Modifier.padding(horizontal = 14.dp, vertical = 2.dp)
        )
      }
    }
  }
}

private fun buildBasmalahAnnotated(text: String, allahRedColor: Color): AnnotatedString {
  return buildAnnotatedString {
    append(text)
    var i = 0
    val n = text.length
    while (i < n) {
      while (i < n && text[i].isWhitespace()) i++
      val s = i
      while (i < n && !text[i].isWhitespace()) i++
      if (i > s && isAllahWord(text.substring(s, i))) {
        addStyle(SpanStyle(color = allahRedColor), s, i)
      }
    }
  }
}
