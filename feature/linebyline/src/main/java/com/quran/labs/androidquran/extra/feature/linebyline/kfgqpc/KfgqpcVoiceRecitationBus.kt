package com.quran.labs.androidquran.extra.feature.linebyline.kfgqpc

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Represents the user's live voice-tracked recitation position on a KFGQPC Mushaf page.
 */
data class KfgqpcVoiceCursor(
  val page: Int,
  val sura: Int,
  val ayah: Int,
  val wordIndex: Int,
  val isListening: Boolean = true
)

/**
 * Lightweight reactive bus broadcasting the user's live voice recitation highlight
 * from PagerActivity's speech controller to the currently visible KfgqpcMushafPage.
 */
object KfgqpcVoiceRecitationBus {
  private val _cursorFlow = MutableStateFlow<KfgqpcVoiceCursor?>(null)
  val cursorFlow: StateFlow<KfgqpcVoiceCursor?> = _cursorFlow.asStateFlow()

  fun update(cursor: KfgqpcVoiceCursor) {
    _cursorFlow.value = cursor
  }

  fun clear() {
    _cursorFlow.value = null
  }
}
