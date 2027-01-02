package com.quran.labs.androidquran.extra.feature.linebyline.kfgqpc

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class KfgqpcLineToken(
  val text: String,
  val sura: Int,
  val ayah: Int,
  val wordIndexInVerse: Int,
  val totalWordsInVerse: Int,
  val isAyahMarker: Boolean,
  val isAllahWord: Boolean
)

sealed interface KfgqpcPageRow {
  data class SuraHeaderRow(val sura: Int) : KfgqpcPageRow
  data class BasmalahRow(val sura: Int, val text: String) : KfgqpcPageRow
  data class VerseTextRow(
    val lineNumber: Int,
    val tokens: List<KfgqpcLineToken>,
    val isCentered: Boolean
  ) : KfgqpcPageRow
}

/**
 * Plans every Mushaf page into its exact canonical line grid:
 * - Pages 1..2: 8 centered lines (including Surah header & Basmalah slots).
 * - Pages 3..604: 15 exact Mushaf lines ending cleanly on line 15 with the final ayah.
 *
 * Uses verse lineStart..lineEnd metadata from the official KFGQPC datasets combined
 * with width-balanced constrained dynamic programming so multi-line verses break at
 * authentic Madinah Mushaf line boundaries and ayah numbers never detach from their word.
 */
object KfgqpcPageLinePlanner {
  const val STANDARD_MUSHAF_LINES = 15
  const val OPENING_MUSHAF_LINES = 8
  const val MARKER_GAP_WEIGHT = 0.65f
  const val BASMALAH_TEXT = "بِسۡمِ ٱللَّهِ ٱلرَّحۡمَٰنِ ٱلرَّحِيمِ"

  private val DIACRITICS = Regex("[\\u0610-\\u061A\\u064B-\\u065F\\u0670\\u06D6-\\u06ED\\u0640]")
  private val WHITESPACE = Regex("[\\s\\u00A0]+")
  private val ALLAH_TARGETS = setOf(
    "الله", "والله", "فالله", "بالله", "تالله", "ابالله", "االله", "فبالله", "وبالله",
    "لله", "ولله", "فلله", "اللهم", "واللهم", "فاللهم"
  )

  fun targetLineCount(page: Int): Int =
    if (page <= 2) OPENING_MUSHAF_LINES else STANDARD_MUSHAF_LINES

  fun isAllahWord(rawToken: String): Boolean {
    val norm = DIACRITICS.replace(rawToken, "")
      .replace('ٱ', 'ا')
      .replace('آ', 'ا')
      .replace('أ', 'ا')
      .replace('إ', 'ا')
      .replace("ء", "")
    return norm in ALLAH_TARGETS
  }

  fun isBasmalahText(rawText: String): Boolean {
    val norm = DIACRITICS.replace(rawText, "")
      .replace('ٱ', 'ا')
      .replace('آ', 'ا')
      .replace('أ', 'ا')
      .replace('إ', 'ا')
      .replace('\u00A0', ' ')
      .trim()
    return norm.startsWith("بسم الله")
  }

  fun isAyahNumberOrMark(rawToken: String): Boolean {
    val stripped = DIACRITICS.replace(rawToken, "").trim()
    if (stripped.isEmpty()) return false
    return stripped.all { it.isDigit() || it in '\u0660'..'\u0669' || it == '۝' }
  }

  private data class MutableVerseSlot(
    val sura: Int,
    val ayah: Int,
    var lineStart: Int,
    var lineEnd: Int,
    val text: String
  )

  private data class SectionPlan(
    val sura: Int,
    val hasHeader: Boolean,
    val hasStandaloneBasmalah: Boolean,
    val verses: List<MutableVerseSlot>
  )

  private data class DpUnit(
    val subTokens: List<KfgqpcLineToken>,
    val width: Float,
    val minLine: Int,
    val maxLine: Int
  )

  fun planPage(
    page: Int,
    verses: List<KfgqpcVerse>,
    measureTokenWidth: (String) -> Float,
    spaceWidth: Float
  ): List<KfgqpcPageRow> {
    if (verses.isEmpty()) return emptyList()

    val targetSlots = targetLineCount(page)
    val isCenteredPage = page <= 2

    val slots = verses.map { v ->
      val fixedEnd = if (v.lineEnd < v.lineStart) targetSlots else v.lineEnd
      MutableVerseSlot(
        sura = v.sura,
        ayah = v.ayah,
        lineStart = v.lineStart.coerceIn(1, targetSlots),
        lineEnd = fixedEnd.coerceIn(1, targetSlots),
        text = v.text
      )
    }

    // Group contiguous verses by Surah
    val sections = ArrayList<SectionPlan>(4)
    var curSura = -1
    var curList = ArrayList<MutableVerseSlot>()
    for (slot in slots) {
      if (slot.sura != curSura) {
        if (curList.isNotEmpty()) {
          sections.add(buildSectionPlan(curSura, curList))
        }
        curSura = slot.sura
        curList = ArrayList()
      }
      curList.add(slot)
    }
    if (curList.isNotEmpty()) {
      sections.add(buildSectionPlan(curSura, curList))
    }

    normalizeSectionLineBounds(sections, targetSlots)

    val rows = ArrayList<KfgqpcPageRow>(targetSlots)
    for (section in sections) {
      if (section.hasHeader) {
        rows.add(KfgqpcPageRow.SuraHeaderRow(section.sura))
      }
      if (section.hasStandaloneBasmalah) {
        rows.add(KfgqpcPageRow.BasmalahRow(section.sura, BASMALAH_TEXT))
      }
      rows.addAll(
        partitionSectionLines(
          page = page,
          sectionVerses = section.verses,
          isCentered = isCenteredPage,
          measureTokenWidth = measureTokenWidth,
          spaceWidth = spaceWidth
        )
      )
    }
    return rows
  }

  private fun buildSectionPlan(
    sura: Int,
    verses: List<MutableVerseSlot>
  ): SectionPlan {
    val startsSura = verses.first().ayah == 1
    val hasFatihahBasmalahAyah =
      sura == 1 && startsSura && isBasmalahText(verses.first().text)
    val hasStandaloneBasmalah = startsSura && sura != 9 && !hasFatihahBasmalahAyah
    return SectionPlan(
      sura = sura,
      hasHeader = startsSura,
      hasStandaloneBasmalah = hasStandaloneBasmalah,
      verses = verses
    )
  }

  private fun normalizeSectionLineBounds(
    sections: List<SectionPlan>,
    targetSlots: Int
  ) {
    var cursor = 1
    var consistent = true
    for (section in sections) {
      val headerCount = (if (section.hasHeader) 1 else 0) +
        (if (section.hasStandaloneBasmalah) 1 else 0)
      val expectedFirst = cursor + headerCount
      val vs = section.verses
      if (vs.first().lineStart != expectedFirst) {
        consistent = false
        break
      }
      for (i in vs.indices) {
        if (vs[i].lineEnd < vs[i].lineStart) {
          consistent = false
          break
        }
        if (i > 0) {
          val diff = vs[i].lineStart - vs[i - 1].lineEnd
          if (diff < 0 || diff > 1) {
            consistent = false
            break
          }
        }
      }
      if (!consistent) break
      cursor = vs.last().lineEnd + 1
    }
    if (consistent && cursor - 1 == targetSlots) {
      return
    }

    // Proportional remap for the few boundary pages in non-Hafs Qira'at
    val totalHeaders = sections.sumOf {
      (if (it.hasHeader) 1 else 0) + (if (it.hasStandaloneBasmalah) 1 else 0)
    }
    val totalAvailTextLines = (targetSlots - totalHeaders).coerceAtLeast(sections.size)
    val rawSpans = sections.map { sec ->
      (sec.verses.last().lineEnd - sec.verses.first().lineStart + 1).coerceAtLeast(1)
    }
    val rawTotal = rawSpans.sum().coerceAtLeast(1)

    val allocated = IntArray(sections.size)
    var assigned = 0
    for (i in sections.indices) {
      val lines = if (i == sections.lastIndex) {
        (totalAvailTextLines - assigned).coerceAtLeast(1)
      } else {
        ((rawSpans[i].toFloat() / rawTotal.toFloat()) * totalAvailTextLines)
          .roundToInt()
          .coerceAtLeast(1)
      }
      allocated[i] = lines
      assigned += lines
    }

    var lineCursor = 1
    for (sIdx in sections.indices) {
      val sec = sections[sIdx]
      lineCursor += (if (sec.hasHeader) 1 else 0) + (if (sec.hasStandaloneBasmalah) 1 else 0)
      val secLines = allocated[sIdx]
      val secStart = lineCursor
      val secEnd = (secStart + secLines - 1).coerceAtMost(targetSlots)
      val vs = sec.verses
      val origMin = vs.first().lineStart
      val origMax = max(origMin, vs.last().lineEnd)
      val origSpan = (origMax - origMin + 1).coerceAtLeast(1)
      val targetSpan = (secEnd - secStart + 1).coerceAtLeast(1)

      for (v in vs) {
        val relS = (v.lineStart - origMin).toFloat() / origSpan.toFloat()
        val relE = (v.lineEnd - origMin + 1).toFloat() / origSpan.toFloat()
        val nls = (secStart + (relS * targetSpan).roundToInt()).coerceIn(secStart, secEnd)
        val nle = (secStart + max(1, (relE * targetSpan).roundToInt()) - 1).coerceIn(nls, secEnd)
        v.lineStart = nls
        v.lineEnd = nle
      }
      vs.first().lineStart = secStart
      vs.last().lineEnd = secEnd
      for (k in 1 until vs.size) {
        if (vs[k].lineStart < vs[k - 1].lineEnd) {
          vs[k].lineStart = vs[k - 1].lineEnd
        } else if (vs[k].lineStart > vs[k - 1].lineEnd + 1) {
          vs[k].lineStart = vs[k - 1].lineEnd + 1
        }
        if (vs[k].lineEnd < vs[k].lineStart) {
          vs[k].lineEnd = vs[k].lineStart
        }
      }
      lineCursor = secEnd + 1
    }
  }

  private fun partitionSectionLines(
    page: Int,
    sectionVerses: List<MutableVerseSlot>,
    isCentered: Boolean,
    measureTokenWidth: (String) -> Float,
    spaceWidth: Float
  ): List<KfgqpcPageRow.VerseTextRow> {
    val firstLine = sectionVerses.first().lineStart
    val lastLine = sectionVerses.last().lineEnd
    val numLines = (lastLine - firstLine + 1).coerceAtLeast(1)

    val units = ArrayList<DpUnit>(sectionVerses.size * 10)
    for (verse in sectionVerses) {
      val rawParts = verse.text
        .replace('\u00A0', ' ')
        .trim()
        .split(WHITESPACE)
        .filter { it.isNotEmpty() }
      if (rawParts.isEmpty()) continue

      val totalWords = rawParts.count { !isAyahNumberOrMark(it) }
      val spanLines = (verse.lineEnd - verse.lineStart + 1).coerceAtLeast(1)
      val canGlueMarker = (rawParts.size - 1) >= spanLines

      val verseSubLists = ArrayList<MutableList<KfgqpcLineToken>>(rawParts.size)
      var wordIdx = 0
      for (part in rawParts) {
        val isMark = isAyahNumberOrMark(part)
        if (!isMark) {
          wordIdx++
        }
        val token = KfgqpcLineToken(
          text = part,
          sura = verse.sura,
          ayah = verse.ayah,
          wordIndexInVerse = if (isMark) 0 else wordIdx,
          totalWordsInVerse = totalWords,
          isAyahMarker = isMark,
          isAllahWord = !isMark && isAllahWord(part)
        )
        if (isMark && canGlueMarker && verseSubLists.isNotEmpty()) {
          // Keep ayah end marker glued to the final word of the ayah so it never wraps alone
          verseSubLists.last().add(token)
        } else {
          verseSubLists.add(mutableListOf(token))
        }
      }

      val n = verseSubLists.size
      for (idx in 0 until n) {
        val sub = verseSubLists[idx]
        val (lo, hi) = if (n >= spanLines) {
          when (idx) {
            0 -> verse.lineStart to verse.lineStart
            n - 1 -> verse.lineEnd to verse.lineEnd
            else -> max(verse.lineStart, verse.lineEnd - (n - 1 - idx)) to
              min(verse.lineEnd, verse.lineStart + idx)
          }
        } else {
          verse.lineStart to verse.lineEnd
        }

        var unitW = 0f
        for (sIdx in sub.indices) {
          unitW += measureTokenWidth(sub[sIdx].text)
          if (sIdx > 0) {
            unitW += spaceWidth * if (sub[sIdx].isAyahMarker) MARKER_GAP_WEIGHT else 1f
          }
        }
        units.add(DpUnit(subTokens = sub, width = unitW, minLine = lo, maxLine = hi))
      }
    }

    if (units.isEmpty()) {
      return (0 until numLines).map { offset ->
        KfgqpcPageRow.VerseTextRow(firstLine + offset, emptyList(), isCentered)
      }
    }

    val chosenSlices = solveConstrainedDp(page, units, firstLine, numLines, spaceWidth, strict = true)
      ?: solveConstrainedDp(page, units, firstLine, numLines, spaceWidth, strict = false)

    if (chosenSlices == null) {
      // Ultimate safe even partition fallback
      val fallback = ArrayList<KfgqpcPageRow.VerseTextRow>(numLines)
      for (l in 0 until numLines) {
        val s = (l * units.size) / numLines
        val e = ((l + 1) * units.size) / numLines
        val lineTokens = units.subList(s, e).flatMap { it.subTokens }
        fallback.add(KfgqpcPageRow.VerseTextRow(firstLine + l, lineTokens, isCentered))
      }
      return fallback
    }

    return chosenSlices.mapIndexed { l, (startIdx, endIdx) ->
      val lineTokens = ArrayList<KfgqpcLineToken>((endIdx - startIdx) * 2)
      for (uIdx in startIdx until endIdx) {
        lineTokens.addAll(units[uIdx].subTokens)
      }
      KfgqpcPageRow.VerseTextRow(
        lineNumber = firstLine + l,
        tokens = lineTokens,
        isCentered = isCentered
      )
    }
  }

  /**
   * Canonical circular/medallion line-width profile for the two opening pages
   * of the Madinah Mushaf (Al-Fatihah on page 1 and opening of Al-Baqarah on page 2),
   * narrower at top and bottom and fullest across the middle lines.
   */
  private fun openingLineTargetWeight(page: Int, lineNumber: Int): Float = when (page) {
    1 -> when (lineNumber) {
      2 -> 0.72f
      3 -> 0.80f
      4, 5, 6 -> 1.00f
      7 -> 0.76f
      8 -> 0.42f
      else -> 1.00f
    }
    2 -> when (lineNumber) {
      3 -> 0.78f
      4, 5, 6 -> 1.00f
      7 -> 0.78f
      8 -> 0.52f
      else -> 1.00f
    }
    else -> 1.00f
  }

  private fun solveConstrainedDp(
    page: Int,
    units: List<DpUnit>,
    firstLine: Int,
    numLines: Int,
    spaceWidth: Float,
    strict: Boolean
  ): List<Pair<Int, Int>>? {
    val m = units.size
    if (m < numLines) return null

    val prefix = FloatArray(m + 1)
    for (i in 0 until m) {
      prefix[i + 1] = prefix[i] + units[i].width
    }
    fun lineWidth(i: Int, j: Int): Float {
      return (prefix[j] - prefix[i]) + max(0, j - i - 1) * spaceWidth
    }

    val totalW = prefix[m] + max(0, m - numLines) * spaceWidth
    val lineTargets = FloatArray(numLines)
    if (page <= 2) {
      val weights = FloatArray(numLines) { l -> openingLineTargetWeight(page, firstLine + l) }
      val weightSum = weights.sum().coerceAtLeast(0.001f)
      for (l in 0 until numLines) {
        lineTargets[l] = totalW * (weights[l] / weightSum)
      }
    } else {
      val uniformTarget = totalW / numLines.toFloat()
      lineTargets.fill(uniformTarget)
    }

    val inf = Float.POSITIVE_INFINITY
    val dp = Array(numLines + 1) { FloatArray(m + 1) { inf } }
    val parent = Array(numLines + 1) { IntArray(m + 1) { -1 } }
    dp[0][0] = 0f

    for (l in 0 until numLines) {
      val actualLine = firstLine + l
      val targetW = lineTargets[l]
      for (i in 0 until m) {
        val baseCost = dp[l][i]
        if (!baseCost.isFinite()) continue
        for (j in (i + 1)..m) {
          if (strict) {
            val u = units[j - 1]
            if (actualLine < u.minLine || actualLine > u.maxLine) {
              break
            }
          }
          val diff = lineWidth(i, j) - targetW
          val cand = baseCost + diff * diff
          if (cand < dp[l + 1][j]) {
            dp[l + 1][j] = cand
            parent[l + 1][j] = i
          }
        }
      }
    }

    if (!dp[numLines][m].isFinite()) return null

    val slices = ArrayList<Pair<Int, Int>>(numLines)
    var cur = m
    for (l in numLines downTo 1) {
      val prev = parent[l][cur]
      if (prev < 0) return null
      slices.add(prev to cur)
      cur = prev
    }
    slices.reverse()
    return slices
  }
}
