package br.drael.hugo.core

import android.app.Activity
import android.content.Context
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import java.util.Locale

/**
 * Voz v0.1: STT via SpeechRecognizer do Android (pt-BR) como ponte de uso imediato;
 * TTS do sistema em pt_BR. whisper.cpp/Piper assumem na Etapa 2 (P-03) mantendo esta fachada.
 */
class VoiceKit(private val ctx: Context) {
    private var tts: TextToSpeech? = null
    private var recognizer: SpeechRecognizer? = null
    var falaAtiva: Boolean = true
        private set

    private var pendingSpeech: String? = null
    private var ready = false

    fun iniciarTranscricao(activity: Activity, onTexto: (String) -> Unit) {
        pararTranscricao()
        val sr = SpeechRecognizer.createSpeechRecognizer(activity)
        recognizer = sr
        sr.setRecognitionListener(object : RecognitionListener {
            override fun onResults(res: Bundle) {
                res.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let(onTexto)
                pararTranscricao()
            }
            override fun onError(error: Int) = pararTranscricao()
            override fun onReadyForSpeech(p: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
            override fun onPartialResults(p: Bundle?) {
                p?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let(onTexto)
            }
        })
        val intent = android.content.Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra("language_model", "free_form")
            putExtra("language", "pt-BR")
        }
        sr.startListening(intent)
    }

    fun pararTranscricao() {
        try { recognizer?.stopListening() } catch (e: Exception) {}
        recognizer = null
    }

    fun falar(texto: String) {
        if (!falaAtiva || texto.isBlank()) return
        pendingSpeech = texto.take(1200)
        if (tts == null) {
            tts = TextToSpeech(ctx) { status ->
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    ready = status == TextToSpeech.SUCCESS
                    if (ready) {
                        tts?.language = Locale("pt", "BR")
                        speakPending()
                    } else {
                        tts?.shutdown()
                        tts = null
                    }
                }
            }
        } else if (ready) speakPending()
    }

    private fun speakPending() {
        val text = pendingSpeech ?: return
        pendingSpeech = null
        if (falaAtiva) tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "hugo-${System.currentTimeMillis()}")
    }

    fun alternarFala() { falaAtiva = !falaAtiva; if (!falaAtiva) tts?.stop() }
}
