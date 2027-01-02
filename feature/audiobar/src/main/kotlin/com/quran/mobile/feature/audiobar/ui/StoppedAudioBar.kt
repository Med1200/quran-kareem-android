package com.quran.mobile.feature.audiobar.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.quran.labs.androidquran.common.ui.core.QuranIcons
import com.quran.labs.androidquran.common.ui.core.QuranTheme
import com.quran.mobile.feature.audiobar.state.AudioBarState
import com.quran.mobile.feature.audiobar.state.AudioBarUiEvent

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun StoppedAudioBar(
  state: AudioBarState.Stopped,
  eventSink: (AudioBarUiEvent.StoppedPlaybackEvent) -> Unit,
  modifier: Modifier = Modifier,
  onToggleReadingMode: () -> Unit = {},
  onToggleNightMode: () -> Unit = {},
  isVoiceRecitationMode: Boolean = false,
  isVoiceRecitationListening: Boolean = false,
  voiceRecitationStatus: String = "",
  onSelectSheikhMode: () -> Unit = {},
  onSelectVoiceRecitationMode: () -> Unit = {},
  onToggleVoiceRecitationListening: () -> Unit = {}
) {
  var showModeMenu by remember { mutableStateOf(false) }
  val density = LocalDensity.current

  CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
    Row(
      verticalAlignment = Alignment.Bottom,
      modifier = modifier.fillMaxWidth()
    ) {
      // Bottom-left white circular quick control: [⌃] (plus optional legacy Mic if enabled)
      Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
      ) {
        FloatingCircleIconButton(
          icon = QuranIcons.ExpandMore,
          rotateDegrees = 180f,
          onClick = { eventSink(AudioBarUiEvent.StoppedPlaybackEvent.ChangeQari) }
        )

        if (state.enableRecording) {
          FloatingCircleIconButton(
            icon = QuranIcons.Mic,
            onClick = { eventSink(AudioBarUiEvent.StoppedPlaybackEvent.Record) }
          )
        }
      }

      Spacer(modifier = Modifier.weight(1f))

      // Live listening status pill while user is reciting
      if (isVoiceRecitationMode && isVoiceRecitationListening) {
        VoiceRecitationStatusPill(
          statusText = voiceRecitationStatus.ifBlank { "جاري الاستماع..." },
          modifier = Modifier
            .padding(end = 10.dp, bottom = 10.dp)
            .widthIn(max = 195.dp)
        )
      }

      // Bottom-right main glowing FAB (Green Sheikh Play OR Red Voice Recitation Mic)
      // with corner switcher badge & long-press to open floating mode menu
      Box(contentAlignment = Alignment.Center) {
        if (showModeMenu) {
          val yOffsetPx = with(density) { -68.dp.roundToPx() }
          Popup(
            alignment = Alignment.BottomEnd,
            offset = IntOffset(0, yOffsetPx),
            onDismissRequest = { showModeMenu = false },
            properties = PopupProperties(focusable = true)
          ) {
            RecitationModeFloatingMenu(
              isVoiceRecitationMode = isVoiceRecitationMode,
              onSelectSheikh = {
                showModeMenu = false
                onSelectSheikhMode()
              },
              onSelectVoiceRecitation = {
                showModeMenu = false
                onSelectVoiceRecitationMode()
              }
            )
          }
        }

        if (isVoiceRecitationMode) {
          GlowingRedRecitationFab(
            isListening = isVoiceRecitationListening,
            onClick = onToggleVoiceRecitationListening,
            onLongClick = { showModeMenu = true }
          )
        } else {
          GlowingMintFab(
            icon = QuranIcons.PlayArrow,
            onClick = { eventSink(AudioBarUiEvent.StoppedPlaybackEvent.Play) },
            onLongClick = { showModeMenu = true }
          )
        }

        // Compact floating mode-switcher badge tucked at top-start rim of the FAB
        Surface(
          shape = CircleShape,
          color = MaterialTheme.colorScheme.surface,
          shadowElevation = 4.dp,
          border = BorderStroke(
            width = 1.dp,
            color = if (isVoiceRecitationMode) Color(0xFF5EE29E) else Color(0xFFEF4444)
          ),
          modifier = Modifier
            .align(Alignment.TopStart)
            .size(24.dp)
        ) {
          Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
              .clip(CircleShape)
              .clickable { showModeMenu = !showModeMenu }
          ) {
            Icon(
              imageVector = if (isVoiceRecitationMode) QuranIcons.PlayArrow else QuranIcons.Mic,
              contentDescription = null,
              tint = if (isVoiceRecitationMode) Color(0xFF16A34A) else Color(0xFFDC2626),
              modifier = Modifier.size(14.dp)
            )
          }
        }
      }
    }
  }
}

@Composable
private fun RecitationModeFloatingMenu(
  isVoiceRecitationMode: Boolean,
  onSelectSheikh: () -> Unit,
  onSelectVoiceRecitation: () -> Unit
) {
  val isDark = isSystemInDarkTheme()
  val cardBg = if (isDark) Color(0xFF1E2228) else Color.White
  val borderColor = if (isDark) Color(0xFF333A45) else Color(0xFFE5E7EB)
  val titleColor = if (isDark) Color(0xFFF3F4F6) else Color(0xFF111827)
  val subtitleColor = if (isDark) Color(0xFF9CA3AF) else Color(0xFF6B7280)

  CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
    Surface(
      shape = RoundedCornerShape(18.dp),
      color = cardBg,
      shadowElevation = 10.dp,
      border = BorderStroke(1.dp, borderColor),
      modifier = Modifier.width(236.dp)
    ) {
      Column(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.padding(8.dp)
      ) {
        FloatingModeOptionRow(
          title = "الاستماع للشيخ",
          subtitle = "تشغيل تلاوة القارئ المختار",
          icon = QuranIcons.PlayArrow,
          badgeStartColor = Color(0xFF7CEEAD),
          badgeEndColor = Color(0xFF5EE29E),
          selected = !isVoiceRecitationMode,
          selectedBg = if (isDark) Color(0xFF152B21) else Color(0xFFE3F9ED),
          selectedBorder = if (isDark) Color(0xFF26533E) else Color(0xFFBFEBD5),
          titleColor = titleColor,
          subtitleColor = subtitleColor,
          onClick = onSelectSheikh
        )

        FloatingModeOptionRow(
          title = "التلاوة وتحديد الكلمات",
          subtitle = "اقرأ وسيتتبّع التطبيق كلماتك",
          icon = QuranIcons.Mic,
          badgeStartColor = Color(0xFFF87171),
          badgeEndColor = Color(0xFFDC2626),
          selected = isVoiceRecitationMode,
          selectedBg = if (isDark) Color(0xFF36171A) else Color(0xFFFEF2F2),
          selectedBorder = if (isDark) Color(0xFF7F1D1D) else Color(0xFFFECACA),
          titleColor = titleColor,
          subtitleColor = subtitleColor,
          onClick = onSelectVoiceRecitation
        )
      }
    }
  }
}

@Composable
private fun FloatingModeOptionRow(
  title: String,
  subtitle: String,
  icon: ImageVector,
  badgeStartColor: Color,
  badgeEndColor: Color,
  selected: Boolean,
  selectedBg: Color,
  selectedBorder: Color,
  titleColor: Color,
  subtitleColor: Color,
  onClick: () -> Unit
) {
  Surface(
    shape = RoundedCornerShape(12.dp),
    color = if (selected) selectedBg else Color.Transparent,
    border = if (selected) BorderStroke(1.dp, selectedBorder) else null,
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(12.dp))
      .clickable(onClick = onClick)
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp)
    ) {
      Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
          .size(34.dp)
          .clip(CircleShape)
          .background(
            brush = Brush.linearGradient(colors = listOf(badgeStartColor, badgeEndColor))
          )
      ) {
        Icon(
          imageVector = icon,
          contentDescription = null,
          tint = Color.White,
          modifier = Modifier.size(18.dp)
        )
      }

      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = title,
          color = titleColor,
          fontSize = 13.5.sp,
          fontWeight = FontWeight.Bold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
        Text(
          text = subtitle,
          color = subtitleColor,
          fontSize = 11.sp,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
      }
    }
  }
}

@Composable
private fun VoiceRecitationStatusPill(
  statusText: String,
  modifier: Modifier = Modifier
) {
  val isDark = isSystemInDarkTheme()
  val bg = if (isDark) Color(0xE636171A) else Color(0xF2FEF2F2)
  val border = if (isDark) Color(0xFF7F1D1D) else Color(0xFFFECACA)
  val textColor = if (isDark) Color(0xFFFECACA) else Color(0xFF991B1B)

  val pulse = rememberInfiniteTransition(label = "voiceDotPulse")
  val dotAlpha by pulse.animateFloat(
    initialValue = 0.35f,
    targetValue = 1.0f,
    animationSpec = infiniteRepeatable(
      animation = tween(durationMillis = 650, easing = FastOutSlowInEasing),
      repeatMode = RepeatMode.Reverse
    ),
    label = "voiceDotAlpha"
  )

  CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
    Surface(
      shape = RoundedCornerShape(20.dp),
      color = bg,
      border = BorderStroke(1.dp, border),
      shadowElevation = 4.dp,
      modifier = modifier
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
      ) {
        Box(
          modifier = Modifier
            .size(8.dp)
            .clip(CircleShape)
            .background(Color(0xFFEF4444).copy(alpha = dotAlpha))
        )
        Text(
          text = statusText,
          color = textColor,
          fontSize = 12.5.sp,
          fontWeight = FontWeight.SemiBold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
      }
    }
  }
}

@Composable
internal fun FloatingCircleIconButton(
  icon: ImageVector,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  rotateDegrees: Float = 0f
) {
  Surface(
    shape = CircleShape,
    color = MaterialTheme.colorScheme.surface,
    shadowElevation = 5.dp,
    tonalElevation = 0.dp,
    modifier = modifier.size(42.dp)
  ) {
    Box(
      contentAlignment = Alignment.Center,
      modifier = Modifier
        .clip(CircleShape)
        .clickable(onClick = onClick)
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier
          .size(21.dp)
          .rotate(rotateDegrees)
      )
    }
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun GlowingMintFab(
  icon: ImageVector,
  onClick: () -> Unit,
  onLongClick: (() -> Unit)? = null,
  modifier: Modifier = Modifier
) {
  Box(
    contentAlignment = Alignment.Center,
    modifier = modifier.size(60.dp)
  ) {
    // Soft glowing mint-emerald outer halo
    Canvas(modifier = Modifier.size(60.dp)) {
      drawCircle(
        brush = Brush.radialGradient(
          colors = listOf(
            Color(0x886CE5A8),
            Color(0x386CE5A8),
            Color(0x006CE5A8)
          )
        ),
        radius = size.minDimension / 2f
      )
    }

    Box(
      contentAlignment = Alignment.Center,
      modifier = Modifier
        .size(48.dp)
        .clip(CircleShape)
        .background(
          brush = Brush.linearGradient(
            colors = listOf(
              Color(0xFF7CEEAD),
              Color(0xFF5EE29E)
            )
          )
        )
        .combinedClickable(
          onClick = onClick,
          onLongClick = onLongClick
        )
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = Color.White,
        modifier = Modifier.size(24.dp)
      )
    }
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun GlowingRedRecitationFab(
  isListening: Boolean,
  onClick: () -> Unit,
  onLongClick: (() -> Unit)? = null,
  modifier: Modifier = Modifier
) {
  val haloScale = if (isListening) {
    val transition = rememberInfiniteTransition(label = "redHaloPulse")
    val anim by transition.animateFloat(
      initialValue = 0.84f,
      targetValue = 1.0f,
      animationSpec = infiniteRepeatable(
        animation = tween(durationMillis = 750, easing = FastOutSlowInEasing),
        repeatMode = RepeatMode.Reverse
      ),
      label = "redHaloRadius"
    )
    anim
  } else {
    0.92f
  }

  Box(
    contentAlignment = Alignment.Center,
    modifier = modifier.size(60.dp)
  ) {
    // Soft glowing crimson-red outer halo (pulses smoothly while listening)
    Canvas(modifier = Modifier.size(60.dp)) {
      drawCircle(
        brush = Brush.radialGradient(
          colors = listOf(
            Color(if (isListening) 0xAAEF4444.toInt() else 0x80EF4444.toInt()),
            Color(0x38EF4444),
            Color(0x00EF4444)
          )
        ),
        radius = (size.minDimension / 2f) * haloScale
      )
    }

    Box(
      contentAlignment = Alignment.Center,
      modifier = Modifier
        .size(48.dp)
        .clip(CircleShape)
        .background(
          brush = Brush.linearGradient(
            colors = if (isListening) {
              listOf(Color(0xFFEF4444), Color(0xFFB91C1C))
            } else {
              listOf(Color(0xFFF87171), Color(0xFFDC2626))
            }
          )
        )
        .combinedClickable(
          onClick = onClick,
          onLongClick = onLongClick
        )
    ) {
      Icon(
        imageVector = if (isListening) QuranIcons.Stop else QuranIcons.Mic,
        contentDescription = null,
        tint = Color.White,
        modifier = Modifier.size(23.dp)
      )
    }
  }
}

@Preview
@Composable
private fun StoppedAudioBarPreview() {
  QuranTheme {
    StoppedAudioBar(
      state = AudioBarState.Stopped(
        qariNameResource = com.quran.labs.androidquran.common.audio.R.string.qari_dussary,
        enableRecording = false
      ),
      eventSink = {}
    )
  }
}
