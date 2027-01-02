package com.quran.labs.androidquran.feature.reading.recitation

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.quran.labs.androidquran.extra.feature.linebyline.kfgqpc.KfgqpcMushafRepository
import com.quran.labs.androidquran.extra.feature.linebyline.kfgqpc.KfgqpcVoiceCursor
import com.quran.labs.androidquran.extra.feature.linebyline.kfgqpc.KfgqpcVoiceRecitationBus
import timber.log.Timber

/**
 * Manages continuous Arabic speech recognition via Android's built-in SpeechRecognizer
 * and streams live word-by-word highlights to KfgqpcVoiceRecitationBus as the user recites.
 */
class QuranVoiceRecitationController(
  private val context: Context,
  private val onStateChanged: (isListening: Boolean, statusText: String) -> Unit,
  private val onRequestNextPage: (nextPage: Int) -> Unit,
  private val onErrorMessage: (message: String) -> Unit
) {
  private val mainHandler = Handler(Looper.getMainLooper())
  private val aligner = QuranVoiceRecitationAligner()

  private var speechRecognizer: SpeechRecognizer? = null
  private var isListeningActive: Boolean = false
  private var activeEditionId: String = "hafs"
  private var activePage: Int = 1
  private var consecutiveErrors: Int = 0
  private var pendingNextPageTurn: Boolean = false

  private val restartRunnable = Runnable {
    if (isListeningActive) {
      startRecognizerTurn()
    }
  }

  private val pageTurnRunnable = Runnable {
    pendingNextPageTurn = false
    if (isListeningActive && activePage < 604) {
      onRequestNextPage(activePage + 1)
    }
  }

  fun isListening(): Boolean = isListeningActive

  fun start(page: Int, editionId: String, initialSura: Int? = null, initialAyah: Int? = null): Boolean {
    if (!SpeechRecognizer.isRecognitionAvailable(context)) {
      onErrorMessage("خدمة التعرّف الصوتي غير متوفرة على هذا الجهاز")
      return false
    }

    activePage = page
    activeEditionId = editionId
    consecutiveErrors = 0
    pendingNextPageTurn = false

    val verses = KfgqpcMushafRepository.getVersesForPage(context, editionId, page)
    aligner.loadPage(page, verses, initialSura, initialAyah)

    isListeningActive = true
    onStateChanged(true, "جاري الاستماع... اقرأ الآن")
    startRecognizerTurn()
    return true
  }

  fun onPageChanged(page: Int, editionId: String) {
    activePage = page
    activeEditionId = editionId
    if (!isListeningActive) return

    mainHandler.removeCallbacks(pageTurnRunnable)
    pendingNextPageTurn = false

    val verses = KfgqpcMushafRepository.getVersesForPage(context, editionId, page)
    aligner.loadPage(page, verses)
    KfgqpcVoiceRecitationBus.clear()
    onStateChanged(true, "جاري الاستماع... اقرأ الآن")
  }

  fun stop() {
    isListeningActive = false
    pendingNextPageTurn = false
    mainHandler.removeCallbacks(restartRunnable)
    mainHandler.removeCallbacks(pageTurnRunnable)
    releaseRecognizer()
    KfgqpcVoiceRecitationBus.clear()
    onStateChanged(false, "")
  }

  fun destroy() {
    stop()
  }

  private fun startRecognizerTurn() {
    if (!isListeningActive) return
    mainHandler.removeCallbacks(restartRunnable)

    try {
      releaseRecognizer()
      val recognizer = SpeechRecognizer.createSpeechRecognizer(context.applicationContext)
      recognizer.setRecognitionListener(recognitionListener)
      speechRecognizer = recognizer

      val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ar-SA")
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "ar-SA")
        putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, true)
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 4000L)
        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 3000L)
      }
      recognizer.startListening(intent)
    } catch (e: Exception) {
      Timber.e(e, "Failed to start Quran voice SpeechRecognizer")
      stop()
      onErrorMessage("تعذر تشغيل الميكروفون للاستماع للتلاوة")
    }
  }

  private fun releaseRecognizer() {
    speechRecognizer?.let { rec ->
      runCatching { rec.cancel() }
      runCatching { rec.destroy() }
    }
    speechRecognizer = null
  }

  private fun scheduleRestart(delayMs: Long) {
    if (!isListeningActive) return
    mainHandler.removeCallbacks(restartRunnable)
    mainHandler.postDelayed(restartRunnable, delayMs)
  }

  private fun handleHypotheses(results: Bundle?, isFinal: Boolean) {
    if (!isListeningActive || results == null) return
    val matches = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
    if (matches.isNullOrEmpty()) return

    val match = aligner.processHypotheses(matches, isFinal)
    if (match != null) {
      consecutiveErrors = 0
      val w = match.word
      KfgqpcVoiceRecitationBus.update(
        KfgqpcVoiceCursor(
          page = w.page,
          sura = w.sura,
          ayah = w.ayah,
          wordIndex = w.wordIndexInVerse,
          isListening = true
        )
      )
      onStateChanged(true, w.rawText)

      if (match.isLastWordOfPage && activePage < 604 && !pendingNextPageTurn) {
        pendingNextPageTurn = true
        mainHandler.removeCallbacks(pageTurnRunnable)
        mainHandler.postDelayed(pageTurnRunnable, 550L)
      }
    }
  }

  private val recognitionListener = object : RecognitionListener {
    override fun onReadyForSpeech(params: Bundle?) {
      consecutiveErrors = 0
    }

    override fun onBeginningOfSpeech() = Unit
    override fun onRmsChanged(rmsdB: Float) = Unit
    override fun onBufferReceived(buffer: ByteArray?) = Unit
    override fun onEndOfSpeech() = Unit

    override fun onError(error: Int) {
      if (!isListeningActive) return
      Timber.d("QuranVoiceRecitation SpeechRecognizer error=%d", error)
      when (error) {
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
          stop()
          onErrorMessage("يرجى السماح بصلاحية الميكروفون للاستماع لتلاوتك")
        }
        SpeechRecognizer.ERROR_NETWORK,
        SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> {
          consecutiveErrors++
          if (consecutiveErrors >= 3) {
            stop()
            onErrorMessage("تعذر الاتصال بخدمة التعرّف الصوتي، تحقق من الإنترنت أو حزمة اللغة العربية")
          } else {
            scheduleRestart(500L)
          }
        }
        SpeechRecognizer.ERROR_NO_MATCH,
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
        SpeechRecognizer.ERROR_CLIENT,
        SpeechRecognizer.ERROR_AUDIO -> {
          aligner.commitUtteranceBoundary()
          scheduleRestart(180L)
        }
        else -> {
          aligner.commitUtteranceBoundary()
          scheduleRestart(350L)
        }
      }
    }

    override fun onResults(results: Bundle?) {
      handleHypotheses(results, isFinal = true)
      if (isListeningActive) {
        scheduleRestart(120L)
      }
    }

    override fun onPartialResults(partialResults: Bundle?) {
      handleHypotheses(partialResults, isFinal = false)
    }

    override fun onEvent(eventType: Int, params: Bundle?) = Unit
  }
}
