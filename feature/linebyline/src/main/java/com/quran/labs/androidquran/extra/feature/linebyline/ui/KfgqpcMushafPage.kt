package com.quran.labs.androidquran.extra.feature.linebyline.ui

import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.quran.data.model.SuraAyah
import com.quran.labs.androidquran.extra.feature.linebyline.kfgqpc.KfgqpcLineToken
import com.quran.labs.androidquran.extra.feature.linebyline.kfgqpc.KfgqpcMushafRepository
import com.quran.labs.androidquran.extra.feature.linebyline.kfgqpc.KfgqpcPageLinePlanner
import com.quran.labs.androidquran.extra.feature.linebyline.kfgqpc.KfgqpcPageRow
import com.quran.labs.androidquran.extra.feature.linebyline.kfgqpc.KfgqpcVerse
import com.quran.labs.androidquran.extra.feature.linebyline.model.DisplaySettings
import com.quran.labs.androidquran.extra.feature.linebyline.model.DisplayText
import com.quran.labs.androidquran.extra.feature.linebyline.ui.modifier.pageGradient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.ln1p
import kotlin.math.min

private const val REF_FONT_PX = 100f
// Halfway between regular (0%) and Android fake-bold (~4.2%) for authentic medium-bold Mushaf ink
private const val MEDIUM_BOLD_STROKE_RATIO = 0.020f
private const val MARKER_STROKE_RATIO = 0.007f
private const val AYAH_ORNAMENT_ASPECT = 183f / 256f
private const val AYAH_ORNAMENT_HEIGHT_RATIO = 1.38f
private const val AYAH_ORNAMENT_WIDTH_RATIO = AYAH_ORNAMENT_HEIGHT_RATIO * AYAH_ORNAMENT_ASPECT
private const val AYAH_ORNAMENT_OVAL_CENTER_Y = 0.548f

private data class PositionedWord(
  val token: KfgqpcLineToken,
  val leftX: Float,
  val rightX: Float,
  val baselineY: Float
)

private sealed interface PositionedMushafRow {
  val topY: Float
  val bottomY: Float

  data class Header(
    val sura: Int,
    override val topY: Float,
    override val bottomY: Float
  ) : PositionedMushafRow

  data class Basmalah(
    val sura: Int,
    val words: List<PositionedWord>,
    override val topY: Float,
    override val bottomY: Float
  ) : PositionedMushafRow

  data class VerseLine(
    val lineNumber: Int,
    val words: List<PositionedWord>,
    override val topY: Float,
    override val bottomY: Float
  ) : PositionedMushafRow
}

private data class ComputedPageLayout(
  val fontPx: Float,
  val basmalahFontPx: Float,
  val rowHeightPx: Float,
  val rows: List<PositionedMushafRow>
)

/**
 * Full-screen authentic 15-line Mushaf renderer powered by the 8 official KFGQPC Qira'at
 * Sheikh Uthman Taha TTF fonts and verified 604-page Uthmani datasets.
 *
 * Every standard page (3..604) renders on an exact 15-line non-scrolling Mushaf grid
 * with full right-to-left line justification so every line and every page ends cleanly
 * at the left margin with the verse and its ayah marker.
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
  voiceCursor: com.quran.labs.androidquran.extra.feature.linebyline.kfgqpc.KfgqpcVoiceCursor? = null,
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
  val voiceWordTextColor = if (isNightMode) Color(0xFFFCA5A5) else Color(0xFFB91C1C)
  val voiceWordBg = if (isNightMode) Color(0x52F87171) else Color(0x38EF4444)
  val voiceTrailBg = if (isNightMode) Color(0x26F87171) else Color(0x18EF4444)
  val voiceAyahBg = if (isNightMode) Color(0x1AF87171) else Color(0x0FEC4848)
  val selectedAyahBg = if (isNightMode) Color(0x455EE5A3) else Color(0x3D6BA38A)
  val bookmarkedAyahBg = if (isNightMode) Color(0x2628C77E) else Color(0x1C1FA868)

  val editionTypeface = remember(editionId) { KfgqpcMushafRepository.getTypeface(context, editionId) }
  val suraTitleTypeface = remember { KfgqpcMushafRepository.getSuraTitleTypeface(context) }
  val suraTitleFont = remember { KfgqpcMushafRepository.getSuraTitleFontFamily(context) }
  val ornateBoldFont = remember { KfgqpcMushafRepository.getOrnateBoldFontFamily(context) }
  val ayahOrnamentBitmap = remember { KfgqpcMushafRepository.getAyahOrnamentBitmap(context) }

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
  // top/bottom bars never stretches or shrinks the 15-line Mushaf page layout.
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

  val plannedRows = remember(verses, editionTypeface, page) {
    if (verses.isEmpty()) {
      emptyList()
    } else {
      val refPaint = createTextPaint(editionTypeface, REF_FONT_PX)
      val spaceW = refPaint.measureText(" ").coerceAtLeast(1f)
      val widthCache = HashMap<String, Float>(256)
      KfgqpcPageLinePlanner.planPage(
        page = page,
        verses = verses,
        measureTokenWidth = { tok -> widthCache.getOrPut(tok) { refPaint.measureText(tok) } },
        spaceWidth = spaceW
      )
    }
  }

  val nightBannerFilter = remember(isNightMode) {
    if (isNightMode) {
      ColorMatrixColorFilter(
        floatArrayOf(
          0.86f, 0f, 0f, 0f, 12f,
          0f, 0.94f, 0f, 0f, 18f,
          0f, 0f, 0.86f, 0f, 12f,
          0f, 0f, 0f, 0.92f, 0f
        )
      )
    } else {
      null
    }
  }
  val nightOrnamentFilter = remember(isNightMode) {
    if (isNightMode) {
      ColorMatrixColorFilter(
        floatArrayOf(
          0.88f, 0f, 0f, 0f, 0f,
          0f, 0.90f, 0f, 0f, 0f,
          0f, 0f, 0.88f, 0f, 0f,
          0f, 0f, 0f, 0.95f, 0f
        )
      )
    } else {
      null
    }
  }

  CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
    Column(
      modifier = bgModifier
        .fillMaxSize()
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

      // Main 15-Line Mushaf Body: fills 100% of height between top header and bottom page number
      BoxWithConstraints(
        modifier = Modifier
          .fillMaxWidth()
          .weight(1f)
          .padding(horizontal = 14.dp, vertical = 2.dp)
      ) {
        val availWidthPx = constraints.maxWidth.coerceAtLeast(1)
        val availHeightPx = constraints.maxHeight.coerceAtLeast(1)
        val markerHitSlopPx = with(density) { 8.dp.toPx() }
        val highlightPadXPx = with(density) { 3.dp.toPx() }
        val highlightCornerPx = with(density) { 6.dp.toPx() }

        val computedLayout = remember(
          plannedRows,
          editionTypeface,
          page,
          availWidthPx,
          availHeightPx,
          ayahOrnamentBitmap
        ) {
          computeMushafPageLayout(
            page = page,
            rows = plannedRows,
            typeface = editionTypeface,
            availWidthPx = availWidthPx.toFloat(),
            availHeightPx = availHeightPx.toFloat(),
            hasAyahOrnament = ayahOrnamentBitmap != null
          )
        }

        val textArgb = textColor.toArgb()
        val allahRedArgb = allahRedColor.toArgb()
        val activeWordGreenArgb = activeWordGreen.toArgb()
        val activeWordBgArgb = activeWordBg.toArgb()
        val activeAyahBgArgb = activeAyahBg.toArgb()
        val selectedAyahBgArgb = selectedAyahBg.toArgb()
        val bookmarkedAyahBgArgb = bookmarkedAyahBg.toArgb()
        val voiceWordTextArgb = voiceWordTextColor.toArgb()
        val voiceWordBgArgb = voiceWordBg.toArgb()
        val voiceTrailBgArgb = voiceTrailBg.toArgb()
        val voiceAyahBgArgb = voiceAyahBg.toArgb()

        val versePaint = remember(editionTypeface, computedLayout.fontPx) {
          createTextPaint(editionTypeface, computedLayout.fontPx, strokeRatio = MEDIUM_BOLD_STROKE_RATIO)
        }
        val markerPaint = remember(editionTypeface, computedLayout.fontPx) {
          createTextPaint(editionTypeface, computedLayout.fontPx, strokeRatio = MARKER_STROKE_RATIO)
        }
        val basmalahPaint = remember(editionTypeface, computedLayout.basmalahFontPx) {
          createTextPaint(editionTypeface, computedLayout.basmalahFontPx, strokeRatio = MEDIUM_BOLD_STROKE_RATIO)
        }
        val bgPaint = remember {
          Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        }
        val bannerPaint = remember(nightBannerFilter) {
          Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = nightBannerFilter
          }
        }
        val ornamentPaint = remember(nightOrnamentFilter) {
          Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = nightOrnamentFilter
          }
        }
        val ayahNumberPaint = remember {
          Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            typeface = Typeface.DEFAULT_BOLD
            style = Paint.Style.FILL
            textAlign = Paint.Align.LEFT
            color = 0xFF111827.toInt()
          }
        }
        val titlePaint = remember(suraTitleTypeface) {
          suraTitleTypeface?.let { tf ->
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
              typeface = tf
              textAlign = Paint.Align.LEFT
            }
          }
        }
        val headerAndroidBitmap = remember(suraHeaderBitmap) { suraHeaderBitmap.asAndroidBitmap() }
        val srcRect = remember(headerAndroidBitmap) {
          Rect(0, 0, headerAndroidBitmap.width, headerAndroidBitmap.height)
        }
        val ornSrcRect = remember(ayahOrnamentBitmap) {
          ayahOrnamentBitmap?.let { Rect(0, 0, it.width, it.height) }
        }
        val dstRect = remember { RectF() }
        val ornDstRect = remember { RectF() }
        val titleBounds = remember { Rect() }
        val numBounds = remember { Rect() }
        val bgRect = remember { RectF() }

        Canvas(
          modifier = Modifier
            .fillMaxSize()
            .pointerInput(computedLayout, selectedAyah) {
              detectTapGestures(
                onLongPress = { offset ->
                  val target = findAyahAtOffset(computedLayout, offset.x, offset.y)
                  if (target != null) {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onAyahSelected(target)
                  }
                },
                onTap = { offset ->
                  val markerTarget = if (selectedAyah == null) {
                    findMarkerAtOffset(computedLayout, offset.x, offset.y, markerHitSlopPx)
                  } else {
                    null
                  }
                  if (markerTarget != null) {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onAyahSelected(markerTarget)
                  } else {
                    onClick()
                  }
                }
              )
            }
        ) {
          if (computedLayout.rows.isEmpty()) return@Canvas

          drawIntoCanvas { composeCanvas ->
            val nativeCanvas = composeCanvas.nativeCanvas
            val canvasWidth = size.width

            for (row in computedLayout.rows) {
              when (row) {
                is PositionedMushafRow.Header -> {
                  val slotH = row.bottomY - row.topY
                  val vInset = slotH * 0.04f
                  dstRect.set(0f, row.topY + vInset, canvasWidth, row.bottomY - vInset)
                  nativeCanvas.drawBitmap(headerAndroidBitmap, srcRect, dstRect, bannerPaint)

                  if (titlePaint != null && row.sura in 1..114) {
                    val glyph = KfgqpcMushafRepository.suraCalligraphyGlyph(row.sura)
                    val bannerH = dstRect.height()
                    if (canvasWidth > 0f && bannerH > 0f && glyph.isNotEmpty()) {
                      titlePaint.color = textArgb
                      titlePaint.textSize = bannerH * 0.72f
                      titlePaint.getTextBounds(glyph, 0, glyph.length, titleBounds)
                      val inkW = titleBounds.width().toFloat().coerceAtLeast(1f)
                      val inkH = titleBounds.height().toFloat().coerceAtLeast(1f)
                      val safeW = canvasWidth * 0.39f
                      val safeH = bannerH * 0.56f
                      val scale = min(safeW / inkW, safeH / inkH)
                      titlePaint.textSize = (titlePaint.textSize * scale).coerceAtMost(bannerH * 0.85f)
                      titlePaint.getTextBounds(glyph, 0, glyph.length, titleBounds)
                      val centerX = canvasWidth * 0.515f
                      val centerY = dstRect.centerY()
                      val drawX = centerX - (titleBounds.left + titleBounds.right) * 0.5f
                      val drawY = centerY - (titleBounds.top + titleBounds.bottom) * 0.5f
                      nativeCanvas.drawText(glyph, drawX, drawY, titlePaint)
                    }
                  }
                }

                is PositionedMushafRow.Basmalah -> {
                  for (pw in row.words) {
                    basmalahPaint.color = if (pw.token.isAllahWord) allahRedArgb else textArgb
                    nativeCanvas.drawText(pw.token.text, pw.leftX, pw.baselineY, basmalahPaint)
                  }
                }

                is PositionedMushafRow.VerseLine -> {
                  val words = row.words
                  if (words.isEmpty()) continue
                  val rowInsetY = (row.bottomY - row.topY) * 0.05f
                  val bandTop = row.topY + rowInsetY
                  val bandBottom = row.bottomY - rowInsetY

                  // 1. Draw continuous per-ayah background highlights across contiguous spans on this line
                  val activeVoiceAyah = voiceCursor?.takeIf { it.page == page }
                  var idx = 0
                  while (idx < words.size) {
                    val tok = words[idx].token
                    val isVoiceAyah = activeVoiceAyah != null &&
                      activeVoiceAyah.sura == tok.sura &&
                      activeVoiceAyah.ayah == tok.ayah
                    val ayahBgArgb = if (isVoiceAyah) {
                      voiceAyahBgArgb
                    } else {
                      resolveAyahBgArgb(
                        sura = tok.sura,
                        ayah = tok.ayah,
                        selectedAyah = selectedAyah,
                        activeAudioAyah = activeAudioAyah,
                        bookmarkedAyahs = bookmarkedAyahs,
                        selectedBg = selectedAyahBgArgb,
                        activeBg = activeAyahBgArgb,
                        bookmarkedBg = bookmarkedAyahBgArgb
                      )
                    }
                    var endIdx = idx + 1
                    while (
                      endIdx < words.size &&
                      words[endIdx].token.sura == tok.sura &&
                      words[endIdx].token.ayah == tok.ayah
                    ) {
                      endIdx++
                    }
                    if (ayahBgArgb != 0) {
                      // Words are ordered RTL (index 0 on right, endIdx-1 on left)
                      val spanRight = words[idx].rightX + highlightPadXPx
                      val spanLeft = words[endIdx - 1].leftX - highlightPadXPx
                      bgPaint.color = ayahBgArgb
                      bgRect.set(spanLeft, bandTop, spanRight, bandBottom)
                      nativeCanvas.drawRoundRect(bgRect, highlightCornerPx, highlightCornerPx, bgPaint)
                    }
                    idx = endIdx
                  }

                  // 2. Draw active word pill & crisp shaped Arabic words
                  for (pw in words) {
                    val tok = pw.token
                    val isPlayingThisAyah = activeAudioAyah != null &&
                      activeAudioAyah.sura == tok.sura &&
                      activeAudioAyah.ayah == tok.ayah
                    val clampedTargetWord = if (
                      isPlayingThisAyah &&
                      activeAudioWord != null &&
                      activeAudioWord > 0 &&
                      tok.totalWordsInVerse > 0
                    ) {
                      activeAudioWord.coerceIn(1, tok.totalWordsInVerse)
                    } else {
                      null
                    }
                    val isActiveWord = !tok.isAyahMarker &&
                      clampedTargetWord != null &&
                      tok.wordIndexInVerse == clampedTargetWord

                    val isVoiceThisAyah = activeVoiceAyah != null &&
                      activeVoiceAyah.sura == tok.sura &&
                      activeVoiceAyah.ayah == tok.ayah &&
                      !tok.isAyahMarker &&
                      tok.totalWordsInVerse > 0
                    val voiceTargetWord = if (isVoiceThisAyah && activeVoiceAyah != null && activeVoiceAyah.wordIndex > 0) {
                      activeVoiceAyah.wordIndex.coerceIn(1, tok.totalWordsInVerse)
                    } else {
                      null
                    }
                    val isActiveVoiceWord = voiceTargetWord != null && tok.wordIndexInVerse == voiceTargetWord
                    val isRecitedTrailWord = voiceTargetWord != null && tok.wordIndexInVerse < voiceTargetWord

                    if (isActiveVoiceWord) {
                      bgPaint.color = voiceWordBgArgb
                      bgRect.set(
                        pw.leftX - highlightPadXPx * 1.5f,
                        bandTop,
                        pw.rightX + highlightPadXPx * 1.5f,
                        bandBottom
                      )
                      nativeCanvas.drawRoundRect(bgRect, highlightCornerPx, highlightCornerPx, bgPaint)
                    } else if (isRecitedTrailWord) {
                      bgPaint.color = voiceTrailBgArgb
                      bgRect.set(
                        pw.leftX - highlightPadXPx * 0.9f,
                        bandTop,
                        pw.rightX + highlightPadXPx * 0.9f,
                        bandBottom
                      )
                      nativeCanvas.drawRoundRect(bgRect, highlightCornerPx, highlightCornerPx, bgPaint)
                    } else if (isActiveWord) {
                      bgPaint.color = activeWordBgArgb
                      bgRect.set(
                        pw.leftX - highlightPadXPx * 1.4f,
                        bandTop,
                        pw.rightX + highlightPadXPx * 1.4f,
                        bandBottom
                      )
                      nativeCanvas.drawRoundRect(bgRect, highlightCornerPx, highlightCornerPx, bgPaint)
                    }

                    if (tok.isAyahMarker && ayahOrnamentBitmap != null && ornSrcRect != null) {
                      val slotH = (row.bottomY - row.topY).coerceAtLeast(1f)
                      val tokenW = (pw.rightX - pw.leftX).coerceAtLeast(1f)
                      val ornH = min(tokenW / AYAH_ORNAMENT_ASPECT, slotH * 0.90f)
                      val ornW = ornH * AYAH_ORNAMENT_ASPECT
                      val centerX = (pw.leftX + pw.rightX) * 0.5f
                      val visualMidY = (row.topY + row.bottomY) * 0.50f
                      val ornTop = (visualMidY - ornH * AYAH_ORNAMENT_OVAL_CENTER_Y)
                        .coerceIn(row.topY, (row.bottomY - ornH).coerceAtLeast(row.topY))
                      ornDstRect.set(
                        centerX - ornW * 0.5f,
                        ornTop,
                        centerX + ornW * 0.5f,
                        ornTop + ornH
                      )
                      nativeCanvas.drawBitmap(ayahOrnamentBitmap, ornSrcRect, ornDstRect, ornamentPaint)

                      val numStr = toArabicIndicDigits(tok.ayah)
                      ayahNumberPaint.textSize = (ornH * 0.29f).coerceAtLeast(8f)
                      ayahNumberPaint.getTextBounds(numStr, 0, numStr.length, numBounds)
                      val inkW = numBounds.width().toFloat().coerceAtLeast(1f)
                      val inkH = numBounds.height().toFloat().coerceAtLeast(1f)
                      val safeW = ornW * 0.66f
                      val safeH = ornH * 0.29f
                      val fitScale = min(1f, min(safeW / inkW, safeH / inkH))
                      if (fitScale < 1f) {
                        ayahNumberPaint.textSize = (ayahNumberPaint.textSize * fitScale).coerceAtLeast(7f)
                        ayahNumberPaint.getTextBounds(numStr, 0, numStr.length, numBounds)
                      }
                      val ovalCenterX = ornDstRect.centerX()
                      val ovalCenterY = ornDstRect.top + ornDstRect.height() * AYAH_ORNAMENT_OVAL_CENTER_Y
                      val drawX = ovalCenterX - (numBounds.left + numBounds.right) * 0.5f
                      val drawY = ovalCenterY - (numBounds.top + numBounds.bottom) * 0.5f
                      nativeCanvas.drawText(numStr, drawX, drawY, ayahNumberPaint)
                    } else {
                      val activePaint = if (tok.isAyahMarker) markerPaint else versePaint
                      activePaint.color = when {
                        tok.isAllahWord -> allahRedArgb
                        isActiveVoiceWord -> voiceWordTextArgb
                        isActiveWord -> activeWordGreenArgb
                        else -> textArgb
                      }
                      nativeCanvas.drawText(tok.text, pw.leftX, pw.baselineY, activePaint)
                    }
                  }
                }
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

private fun createTextPaint(
  typeface: Typeface,
  textSizePx: Float,
  strokeRatio: Float = 0f
): Paint {
  return Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
    this.typeface = typeface
    this.textSize = textSizePx
    this.textAlign = Paint.Align.LEFT
    if (strokeRatio > 0f) {
      this.style = Paint.Style.FILL_AND_STROKE
      this.strokeWidth = textSizePx * strokeRatio
      this.strokeJoin = Paint.Join.ROUND
      this.strokeCap = Paint.Cap.ROUND
    } else {
      this.style = Paint.Style.FILL
    }
  }
}

private fun resolveAyahBgArgb(
  sura: Int,
  ayah: Int,
  selectedAyah: SuraAyah?,
  activeAudioAyah: SuraAyah?,
  bookmarkedAyahs: Set<SuraAyah>,
  selectedBg: Int,
  activeBg: Int,
  bookmarkedBg: Int
): Int {
  return when {
    selectedAyah != null && selectedAyah.sura == sura && selectedAyah.ayah == ayah -> selectedBg
    activeAudioAyah != null && activeAudioAyah.sura == sura && activeAudioAyah.ayah == ayah -> activeBg
    SuraAyah(sura, ayah) in bookmarkedAyahs -> bookmarkedBg
    else -> 0
  }
}

private fun measureMushafTokenWidth(
  tok: KfgqpcLineToken,
  paint: Paint,
  hasAyahOrnament: Boolean
): Float {
  return if (hasAyahOrnament && tok.isAyahMarker) {
    paint.textSize * AYAH_ORNAMENT_WIDTH_RATIO
  } else {
    paint.measureText(tok.text)
  }
}

private fun toArabicIndicDigits(number: Int): String {
  val digits = number.toString()
  val sb = StringBuilder(digits.length)
  for (ch in digits) {
    sb.append(if (ch in '0'..'9') ('\u0660' + (ch - '0')) else ch)
  }
  return sb.toString()
}

private fun computeMushafPageLayout(
  page: Int,
  rows: List<KfgqpcPageRow>,
  typeface: Typeface,
  availWidthPx: Float,
  availHeightPx: Float,
  hasAyahOrnament: Boolean
): ComputedPageLayout {
  if (rows.isEmpty()) {
    return ComputedPageLayout(
      fontPx = 40f,
      basmalahFontPx = 37f,
      rowHeightPx = availHeightPx / 15f,
      rows = emptyList()
    )
  }

  val isOpeningPage = page <= 2
  val boardHeightPx = if (isOpeningPage) {
    min(availHeightPx * 0.76f, availWidthPx * 1.18f)
  } else {
    availHeightPx
  }
  val topOffsetPx = if (isOpeningPage) (availHeightPx - boardHeightPx) * 0.5f else 0f
  val rowHeightPx = boardHeightPx / rows.size.toFloat()

  // 1. Measure required horizontal span at reference 100px to guarantee 100% single-line fit
  val refPaint = createTextPaint(typeface, REF_FONT_PX)
  val spaceAt100 = refPaint.measureText(" ").coerceAtLeast(1f)
  val fm100 = refPaint.fontMetrics
  val glyphSpan100 = (-fm100.ascent + fm100.descent).coerceAtLeast(120f)

  var maxRequiredAt100 = 1f
  for (row in rows) {
    when (row) {
      is KfgqpcPageRow.SuraHeaderRow -> Unit
      is KfgqpcPageRow.BasmalahRow -> {
        val parts = row.text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val wordsW = parts.sumOf { refPaint.measureText(it).toDouble() }.toFloat()
        val basReq = (wordsW + (parts.size - 1).coerceAtLeast(0) * spaceAt100 * 0.85f) * 0.94f
        if (basReq > maxRequiredAt100) maxRequiredAt100 = basReq
      }
      is KfgqpcPageRow.VerseTextRow -> {
        if (row.tokens.isNotEmpty()) {
          var wordsW = 0f
          var gapWeights = 0f
          row.tokens.forEachIndexed { idx, tok ->
            wordsW += measureMushafTokenWidth(tok, refPaint, hasAyahOrnament)
            if (idx > 0) {
              gapWeights += if (tok.isAyahMarker) KfgqpcPageLinePlanner.MARKER_GAP_WEIGHT else 1f
            }
          }
          val minGapFactor = if (row.isCentered) 0.90f else 0.44f
          val req = wordsW + gapWeights * spaceAt100 * minGapFactor
          if (req > maxRequiredAt100) maxRequiredAt100 = req
        }
      }
    }
  }

  val fitWidthFontPx = REF_FONT_PX * (availWidthPx * if (isOpeningPage) 0.97f else 0.996f) / maxRequiredAt100
  val verticalCapPx = if (isOpeningPage) {
    rowHeightPx * min(0.58f, (REF_FONT_PX / glyphSpan100) * 1.00f)
  } else {
    rowHeightPx * min(0.66f, (REF_FONT_PX / glyphSpan100) * 1.12f)
  }
  val canonicalWidthCapPx = if (isOpeningPage) {
    availWidthPx / 12.6f
  } else {
    availWidthPx / 16.0f
  }

  val fontPx = min(fitWidthFontPx, min(verticalCapPx, canonicalWidthCapPx)).coerceAtLeast(12f)
  val basmalahFontPx = fontPx * 0.94f

  val versePaint = createTextPaint(typeface, fontPx)
  val verseFm = versePaint.fontMetrics
  val verseSpacePx = versePaint.measureText(" ").coerceAtLeast(1f)

  val basPaint = createTextPaint(typeface, basmalahFontPx)
  val basFm = basPaint.fontMetrics
  val basSpacePx = basPaint.measureText(" ").coerceAtLeast(1f)

  val positionedRows = ArrayList<PositionedMushafRow>(rows.size)
  rows.forEachIndexed { rowIdx, row ->
    val topY = topOffsetPx + rowIdx * rowHeightPx
    val bottomY = topY + rowHeightPx
    val centerY = (topY + bottomY) * 0.5f

    when (row) {
      is KfgqpcPageRow.SuraHeaderRow -> {
        positionedRows.add(
          PositionedMushafRow.Header(
            sura = row.sura,
            topY = topY,
            bottomY = bottomY
          )
        )
      }

      is KfgqpcPageRow.BasmalahRow -> {
        val parts = row.text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val widths = FloatArray(parts.size) { basPaint.measureText(parts[it]) }
        val gap = basSpacePx * 0.95f
        val totalW = widths.sum() + (parts.size - 1).coerceAtLeast(0) * gap
        val baselineY = centerY - (basFm.ascent + basFm.descent) * 0.5f
        var cursorRight = (availWidthPx + totalW) * 0.5f
        val words = ArrayList<PositionedWord>(parts.size)
        for (i in parts.indices) {
          if (i > 0) cursorRight -= gap
          val rightX = cursorRight
          val leftX = rightX - widths[i]
          val tok = KfgqpcLineToken(
            text = parts[i],
            sura = row.sura,
            ayah = 1,
            wordIndexInVerse = 0,
            totalWordsInVerse = 0,
            isAyahMarker = false,
            isAllahWord = KfgqpcPageLinePlanner.isAllahWord(parts[i])
          )
          words.add(PositionedWord(tok, leftX, rightX, baselineY))
          cursorRight = leftX
        }
        positionedRows.add(
          PositionedMushafRow.Basmalah(
            sura = row.sura,
            words = words,
            topY = topY,
            bottomY = bottomY
          )
        )
      }

      is KfgqpcPageRow.VerseTextRow -> {
        val tokens = row.tokens
        val k = tokens.size
        val baselineY = centerY - (verseFm.ascent + verseFm.descent) * 0.5f
        if (k == 0) {
          positionedRows.add(PositionedMushafRow.VerseLine(row.lineNumber, emptyList(), topY, bottomY))
        } else {
          val widths = FloatArray(k) { measureMushafTokenWidth(tokens[it], versePaint, hasAyahOrnament) }
          val wordsW = widths.sum()
          val words = ArrayList<PositionedWord>(k)

          if (row.isCentered || k == 1) {
            val gaps = FloatArray(k) { idx ->
              if (idx == 0) {
                0f
              } else {
                verseSpacePx * 0.90f * if (tokens[idx].isAyahMarker) {
                  KfgqpcPageLinePlanner.MARKER_GAP_WEIGHT
                } else {
                  1f
                }
              }
            }
            val gapsSum = gaps.sum()
            val gapScale = if (gapsSum > 0f && wordsW + gapsSum > availWidthPx) {
              ((availWidthPx - wordsW).coerceAtLeast(0f) / gapsSum).coerceIn(0f, 1f)
            } else {
              1f
            }
            val totalW = wordsW + gapsSum * gapScale
            var cursorRight = (availWidthPx + totalW) * 0.5f
            for (i in 0 until k) {
              if (i > 0) cursorRight -= gaps[i] * gapScale
              val rightX = cursorRight
              val leftX = rightX - widths[i]
              words.add(PositionedWord(tokens[i], leftX, rightX, baselineY))
              cursorRight = leftX
            }
          } else {
            // Full right-to-left Mushaf justification: first word flush right (availWidthPx),
            // final word / ayah marker flush left (0f).
            val weights = FloatArray(k) { idx ->
              if (idx == 0) {
                0f
              } else if (tokens[idx].isAyahMarker) {
                KfgqpcPageLinePlanner.MARKER_GAP_WEIGHT
              } else {
                1f
              }
            }
            val totalWeight = weights.sum().coerceAtLeast(0.001f)
            val extraSpace = (availWidthPx - wordsW).coerceAtLeast(0f)
            val unitGap = extraSpace / totalWeight
            var cursorRight = availWidthPx
            for (i in 0 until k) {
              if (i > 0) cursorRight -= unitGap * weights[i]
              if (i == k - 1) {
                val leftX = 0f
                val rightX = widths[i]
                words.add(PositionedWord(tokens[i], leftX, rightX, baselineY))
                cursorRight = leftX
              } else {
                val rightX = cursorRight
                val leftX = rightX - widths[i]
                words.add(PositionedWord(tokens[i], leftX, rightX, baselineY))
                cursorRight = leftX
              }
            }
          }

          positionedRows.add(
            PositionedMushafRow.VerseLine(
              lineNumber = row.lineNumber,
              words = words,
              topY = topY,
              bottomY = bottomY
            )
          )
        }
      }
    }
  }

  return ComputedPageLayout(
    fontPx = fontPx,
    basmalahFontPx = basmalahFontPx,
    rowHeightPx = rowHeightPx,
    rows = positionedRows
  )
}

private fun findMarkerAtOffset(
  layout: ComputedPageLayout,
  x: Float,
  y: Float,
  slopPx: Float
): SuraAyah? {
  val row = layout.rows.firstOrNull { y >= it.topY && y <= it.bottomY } ?: return null
  if (row !is PositionedMushafRow.VerseLine) return null
  val hit = row.words.firstOrNull { pw ->
    pw.token.isAyahMarker && x >= (pw.leftX - slopPx) && x <= (pw.rightX + slopPx)
  } ?: return null
  return SuraAyah(hit.token.sura, hit.token.ayah)
}

private fun findAyahAtOffset(
  layout: ComputedPageLayout,
  x: Float,
  y: Float
): SuraAyah? {
  if (layout.rows.isEmpty()) return null
  val row = layout.rows.firstOrNull { y >= it.topY && y <= it.bottomY }
    ?: layout.rows.minByOrNull { min(abs(y - it.topY), abs(y - it.bottomY)) }
    ?: return null

  return when (row) {
    is PositionedMushafRow.Header -> SuraAyah(row.sura, 1)
    is PositionedMushafRow.Basmalah -> SuraAyah(row.sura, 1)
    is PositionedMushafRow.VerseLine -> {
      if (row.words.isEmpty()) return null
      val direct = row.words.firstOrNull { x >= it.leftX && x <= it.rightX }
      val nearest = direct ?: row.words.minByOrNull { pw ->
        when {
          x < pw.leftX -> pw.leftX - x
          x > pw.rightX -> x - pw.rightX
          else -> 0f
        }
      }
      nearest?.let { SuraAyah(it.token.sura, it.token.ayah) }
    }
  }
}
