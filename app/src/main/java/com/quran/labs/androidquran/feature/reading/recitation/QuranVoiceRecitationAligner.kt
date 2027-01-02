package com.quran.labs.androidquran.feature.reading.recitation

import com.quran.labs.androidquran.extra.feature.linebyline.kfgqpc.KfgqpcPageLinePlanner
import com.quran.labs.androidquran.extra.feature.linebyline.kfgqpc.KfgqpcVerse
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Streaming Quranic Arabic word aligner that maps live SpeechRecognizer transcripts
 * (modern standard Arabic / imlaei) onto exact Uthmani word positions on a KFGQPC Mushaf page.
 *
 * Key properties:
 * - Normalizes Uthmani script (dagger alif, hamza variants, tah marbuta, alif maqsura, tashkeel)
 *   and computes consonant skeletons so e.g. ٱلصَّلَوٰةَ matches الصلاة and ٱلۡعَٰلَمِينَ matches العالمين.
 * - Aligns cumulative partial results from the start of the current utterance so repeated
 *   phrases (like الرحمن الرحيم or عليهم) never double-jump forward.
 * - Supports starting recitation from ANY ayah on the page, monotonic word-by-word progression,
 *   and automatic detection of page completion.
 */
class QuranVoiceRecitationAligner {

  data class PageWord(
    val globalIndex: Int,
    val page: Int,
    val sura: Int,
    val ayah: Int,
    val wordIndexInVerse: Int,
    val totalWordsInVerse: Int,
    val rawText: String,
    val normalized: String,
    val skeleton: String
  )

  data class AlignmentMatch(
    val word: PageWord,
    val isLastWordOfPage: Boolean
  )

  private var pageNumber: Int = 1
  private var pageWords: List<PageWord> = emptyList()
  private var utteranceBaseIndex: Int = -1
  private var currentCursorIndex: Int = -1

  fun loadPage(page: Int, verses: List<KfgqpcVerse>, initialSura: Int? = null, initialAyah: Int? = null) {
    pageNumber = page
    val list = ArrayList<PageWord>(verses.size * 10)
    var globalIdx = 0
    for (verse in verses) {
      val rawParts = verse.text
        .replace('\u00A0', ' ')
        .trim()
        .split(WHITESPACE)
        .filter { it.isNotEmpty() }
      if (rawParts.isEmpty()) continue
      val totalWords = rawParts.count { !KfgqpcPageLinePlanner.isAyahNumberOrMark(it) }
      var wordIdx = 0
      for (part in rawParts) {
        if (KfgqpcPageLinePlanner.isAyahNumberOrMark(part)) continue
        wordIdx++
        val norm = normalizeArabic(part)
        if (norm.isEmpty()) continue
        list.add(
          PageWord(
            globalIndex = globalIdx++,
            page = page,
            sura = verse.sura,
            ayah = verse.ayah,
            wordIndexInVerse = wordIdx,
            totalWordsInVerse = totalWords,
            rawText = part,
            normalized = norm,
            skeleton = consonantSkeleton(norm)
          )
        )
      }
    }
    pageWords = list
    currentCursorIndex = -1
    utteranceBaseIndex = -1

    if (initialSura != null && initialAyah != null) {
      val firstOfSelected = list.indexOfFirst { it.sura == initialSura && it.ayah == initialAyah }
      if (firstOfSelected > 0) {
        utteranceBaseIndex = firstOfSelected - 1
      }
    }
  }

  fun currentPage(): Int = pageNumber

  fun currentWord(): PageWord? = pageWords.getOrNull(currentCursorIndex)

  fun commitUtteranceBoundary() {
    if (currentCursorIndex >= 0) {
      utteranceBaseIndex = currentCursorIndex
    }
  }

  /**
   * Aligns one or more N-best recognition hypotheses (partial or final) from SpeechRecognizer
   * and returns the updated matched PageWord if the cursor advanced or locked on.
   */
  fun processHypotheses(hypotheses: List<String>, isFinal: Boolean): AlignmentMatch? {
    if (pageWords.isEmpty() || hypotheses.isEmpty()) return null

    var bestEndIdx = -1
    var bestStartIdx = -1
    var bestScore = 0f
    var bestMatchedCount = 0

    for ((hypIdx, rawHyp) in hypotheses.withIndex()) {
      val spoken = tokenizeSpoken(rawHyp)
      if (spoken.isEmpty()) continue
      // Small preference for higher-ranked SpeechRecognizer hypotheses
      val rankBonus = if (hypIdx == 0) 0.08f else 0f

      val candidate = if (utteranceBaseIndex < 0 && currentCursorIndex < 0) {
        alignAnywhereOnPage(spoken)
      } else {
        val base = max(utteranceBaseIndex, -1)
        val local = alignFromAnchor(spoken, base + 1, maxStartSlack = 6)
        // If user clearly restarted an earlier ayah (3+ matched words), allow re-lock on final
        if (local != null && (local.matchedCount >= 1 && local.totalScore >= 0.72f)) {
          local
        } else if (spoken.size >= 3) {
          val anywhere = alignAnywhereOnPage(spoken)
          if (anywhere != null && anywhere.matchedCount >= 3 && anywhere.totalScore >= 2.4f) {
            anywhere
          } else {
            local
          }
        } else {
          local
        }
      }

      if (candidate != null) {
        val adjustedScore = candidate.totalScore + rankBonus
        if (adjustedScore > bestScore) {
          bestScore = adjustedScore
          bestEndIdx = candidate.endWordIdx
          bestStartIdx = candidate.startWordIdx
          bestMatchedCount = candidate.matchedCount
        }
      }
    }

    if (bestEndIdx < 0 || bestMatchedCount == 0) {
      if (isFinal) commitUtteranceBoundary()
      return null
    }

    // Lock base anchor on first lock so subsequent partial updates stay anchored to this utterance
    if (utteranceBaseIndex < 0 && bestStartIdx >= 0) {
      utteranceBaseIndex = bestStartIdx - 1
    }

    // Within a single utterance, only advance monotonically (never jitter backwards on partial flicker)
    val shouldUpdate = bestEndIdx > currentCursorIndex ||
      (currentCursorIndex < 0 && bestEndIdx >= 0) ||
      (bestMatchedCount >= 3 && bestEndIdx != currentCursorIndex)

    val result = if (shouldUpdate) {
      currentCursorIndex = bestEndIdx
      val matchedWord = pageWords[bestEndIdx]
      AlignmentMatch(
        word = matchedWord,
        isLastWordOfPage = bestEndIdx >= pageWords.lastIndex
      )
    } else {
      null
    }

    if (isFinal) {
      commitUtteranceBoundary()
    }
    return result
  }

  private data class AlignResult(
    val startWordIdx: Int,
    val endWordIdx: Int,
    val matchedCount: Int,
    val totalScore: Float
  )

  private fun alignAnywhereOnPage(spoken: List<String>): AlignResult? {
    var best: AlignResult? = null
    for (start in pageWords.indices) {
      val res = alignGreedyForward(spoken, start) ?: continue
      val minNeededMatches = if (spoken.size >= 2) 2 else 1
      val minScore = if (minNeededMatches == 1) 0.86f else 1.48f
      if (res.matchedCount >= minNeededMatches && res.totalScore >= minScore) {
        // Slightly prefer earlier occurrences on the page (e.g., ayah 1 before ayah 3)
        val tieAdjusted = res.totalScore - start * 0.002f
        val bestAdjusted = (best?.totalScore ?: -1f) - ((best?.startWordIdx ?: 0) * 0.002f)
        if (best == null || tieAdjusted > bestAdjusted) {
          best = res
        }
      }
    }
    return best
  }

  private fun alignFromAnchor(
    spoken: List<String>,
    expectedStartIdx: Int,
    maxStartSlack: Int
  ): AlignResult? {
    if (expectedStartIdx >= pageWords.size) return null
    var best: AlignResult? = null
    val startMin = max(0, expectedStartIdx - 1)
    val startMax = min(pageWords.lastIndex, expectedStartIdx + maxStartSlack)

    for (start in startMin..startMax) {
      val res = alignGreedyForward(spoken, start) ?: continue
      // Penalize skipping words ahead of expectedStartIdx so repeated short words don't jump
      val skipPenalty = max(0, start - expectedStartIdx) * 0.14f
      val adjusted = res.totalScore - skipPenalty
      if (adjusted >= 0.68f) {
        val prevBest = best
        if (prevBest == null || adjusted > prevBest.totalScore) {
          best = res.copy(totalScore = adjusted)
        }
      }
    }
    return best
  }

  private fun alignGreedyForward(spoken: List<String>, startWordIdx: Int): AlignResult? {
    var wordIdx = startWordIdx
    var spIdx = 0
    var matchedCount = 0
    var totalScore = 0f
    var firstMatched = -1
    var lastMatched = -1

    while (spIdx < spoken.size && wordIdx < pageWords.size) {
      val spTok = spoken[spIdx]
      val spSkel = consonantSkeleton(spTok)

      // Search a small forward lookahead (up to 4 words) for the best match
      var bestK = -1
      var bestSim = 0f
      var consumedSpoken = 1
      val lookaheadEnd = min(pageWords.lastIndex, wordIdx + 4)

      for (k in wordIdx..lookaheadEnd) {
        val pw = pageWords[k]
        val skipCost = (k - wordIdx) * 0.12f

        // 1. Single spoken token vs single mushaf word
        val sim1 = wordSimilarity(spTok, spSkel, pw.normalized, pw.skeleton) - skipCost
        if (sim1 > bestSim) {
          bestSim = sim1
          bestK = k
          consumedSpoken = 1
        }

        // 2. Two spoken tokens merged vs single mushaf word (e.g., "يا" + "آدم" -> "يادم", "و" + "الذين" -> "والذين")
        if (spIdx + 1 < spoken.size) {
          val mergedSp = spTok + spoken[spIdx + 1]
          val mergedSim = wordSimilarity(mergedSp, consonantSkeleton(mergedSp), pw.normalized, pw.skeleton) - skipCost + 0.05f
          if (mergedSim > bestSim) {
            bestSim = mergedSim
            bestK = k
            consumedSpoken = 2
          }
        }
      }

      if (bestK >= 0 && bestSim >= 0.66f) {
        if (firstMatched < 0) firstMatched = bestK
        lastMatched = bestK
        matchedCount++
        totalScore += bestSim
        wordIdx = bestK + 1
        spIdx += consumedSpoken
      } else {
        // Unmatched spoken filler / misrecognition: skip spoken token and keep going
        spIdx++
      }
    }

    if (matchedCount == 0 || firstMatched < 0 || lastMatched < 0) return null
    return AlignResult(
      startWordIdx = firstMatched,
      endWordIdx = lastMatched,
      matchedCount = matchedCount,
      totalScore = totalScore
    )
  }

  companion object {
    private val WHITESPACE = Regex("[\\s\\u00A0]+")
    private val DIACRITICS_AND_MARKS = Regex(
      "[\\u0610-\\u061A\\u064B-\\u065F\\u0670\\u06D6-\\u06ED\\u0640\\u0653-\\u0655\\u06E5\\u06E6]"
    )
    private val NON_ARABIC_LETTER = Regex("[^\\u0621-\\u064A]")

    fun normalizeArabic(raw: String): String {
      val stripped = DIACRITICS_AND_MARKS.replace(raw, "")
      val sb = StringBuilder(stripped.length)
      for (ch in stripped) {
        val mapped = when (ch) {
          'ٱ', 'أ', 'إ', 'آ' -> 'ا'
          'ى' -> 'ي'
          'ة' -> 'ه'
          'ؤ' -> 'و'
          'ئ' -> 'ي'
          else -> ch
        }
        if (mapped in '\u0621'..'\u064A') {
          sb.append(mapped)
        }
      }
      return NON_ARABIC_LETTER.replace(sb.toString(), "")
    }

    /**
     * Consonant skeleton strips long-vowel letters (ا, و, ي, ء) that frequently differ between
     * Uthmani orthography (e.g. الصلوة, العلمين, الصرط, ملك) and modern ASR output
     * (الصلاة, العالمين, الصراط, مالك).
     */
    fun consonantSkeleton(normalized: String): String {
      if (normalized.length <= 2) return normalized
      val sb = StringBuilder(normalized.length)
      for (i in normalized.indices) {
        val c = normalized[i]
        if (c != 'ا' && c != 'و' && c != 'ي' && c != 'ء') {
          sb.append(c)
        }
      }
      return if (sb.isEmpty()) normalized else sb.toString()
    }

    fun tokenizeSpoken(transcript: String): List<String> {
      return transcript
        .trim()
        .split(WHITESPACE)
        .map { normalizeArabic(it) }
        .filter { it.isNotEmpty() }
    }

    fun wordSimilarity(
      spokenNorm: String,
      spokenSkel: String,
      mushafNorm: String,
      mushafSkel: String
    ): Float {
      if (spokenNorm == mushafNorm) return 1.0f
      if (spokenNorm.isEmpty() || mushafNorm.isEmpty()) return 0f

      // Exact consonant skeleton match handles Uthmani dagger alif & waw/alif spelling differences
      if (spokenSkel.length >= 2 && spokenSkel == mushafSkel) {
        val lenDiff = abs(spokenNorm.length - mushafNorm.length)
        if (lenDiff <= 2) return 0.92f
      }

      // Handle leading 'ال' vs 'ل' or 'و' slight drop in short words
      val maxLen = max(spokenNorm.length, mushafNorm.length)
      val dist = levenshtein(spokenNorm, mushafNorm)
      val normRatio = 1f - (dist.toFloat() / maxLen.toFloat())

      val skelMax = max(spokenSkel.length, mushafSkel.length).coerceAtLeast(1)
      val skelDist = levenshtein(spokenSkel, mushafSkel)
      val skelRatio = if (skelMax >= 3) 1f - (skelDist.toFloat() / skelMax.toFloat()) else 0f

      val combined = max(normRatio, skelRatio * 0.90f)
      return if (combined >= 0.65f) combined else 0f
    }

    private fun levenshtein(a: String, b: String): Int {
      if (a == b) return 0
      if (a.isEmpty()) return b.length
      if (b.isEmpty()) return a.length
      var prev = IntArray(b.length + 1) { it }
      var curr = IntArray(b.length + 1)
      for (i in a.indices) {
        curr[0] = i + 1
        for (j in b.indices) {
          val cost = if (a[i] == b[j]) 0 else 1
          curr[j + 1] = min(
            min(curr[j] + 1, prev[j + 1] + 1),
            prev[j] + cost
          )
        }
        val tmp = prev
        prev = curr
        curr = tmp
      }
      return prev[b.length]
    }
  }
}
