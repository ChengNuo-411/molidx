package com.molidx.overlay

import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/** One optional, local-only Chinese TTS engine owned by the overlay service. */
internal class PetSpeech(private val view: JasmineView, private val unavailable: () -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    private var engine: TextToSpeech? = null
    private var ready = false
    private var generation = 0
    private var request = 0
    private var line = ""
    private var warned = false
    private val timeout = Runnable { fallback() }

    fun reply(text: String, aloud: Boolean) {
        stop()
        if (text.isBlank()) return
        if (!aloud) {
            view.say(text)
            return
        }
        line = text.take(240)
        main.postDelayed(timeout, 5000)
        if (ready) play() else if (engine == null) {
            val token = ++generation
            try {
                engine = TextToSpeech(view.context.applicationContext) { status ->
                    main.post { if (generation == token) initialize(status) }
                }
            } catch (_: RuntimeException) {
                fallback()
            }
        }
    }

    private fun initialize(status: Int) {
        val tts = engine ?: return
        ready = status == TextToSpeech.SUCCESS && runCatching {
            val voice = tts.voices.orEmpty().filter {
                it.locale.language == Locale.CHINESE.language && !it.isNetworkConnectionRequired &&
                    TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features.orEmpty()
            }.maxByOrNull { it.quality + if (it.locale.country == "CN") 1000 else 0 }
            voice != null && tts.setVoice(voice) == TextToSpeech.SUCCESS &&
                tts.setOnUtteranceProgressListener(listener) == TextToSpeech.SUCCESS
        }.getOrDefault(false)
        if (!ready) fallback() else if (line.isNotEmpty()) play()
    }

    private fun play() {
        val result = runCatching {
            engine?.speak(line, TextToSpeech.QUEUE_FLUSH, null, request.toString())
        }.getOrNull()
        if (result != TextToSpeech.SUCCESS) fallback()
    }

    // Callbacks arrive on binder threads. Ignore callbacks from interrupted replies.
    private val listener = object : UtteranceProgressListener() {
        private fun current(id: String, action: () -> Unit) {
            main.post { if (id == request.toString() && line.isNotEmpty()) action() }
        }

        override fun onStart(id: String) = current(id) {
            main.removeCallbacks(timeout)
            view.say(line, withVoice = true)
        }

        override fun onRangeStart(id: String, start: Int, end: Int, frame: Int) = current(id) {
            if (start in line.indices) view.say(line.substring(start), withVoice = true)
        }

        override fun onDone(id: String) = current(id) { stop() }
        override fun onStop(id: String, interrupted: Boolean) = current(id) { stop() }
        @Deprecated("Required by UtteranceProgressListener")
        override fun onError(id: String) = current(id) { fallback() }
    }

    private fun fallback() {
        val text = line
        release()
        if (text.isNotEmpty()) {
            view.say(text)
            if (!warned) unavailable()
            warned = true
        }
    }

    fun stop() {
        request++
        main.removeCallbacks(timeout)
        if (line.isNotEmpty()) runCatching { engine?.stop() }
        line = ""
        view.say("")
    }

    fun release() {
        stop()
        generation++
        ready = false
        runCatching { engine?.shutdown() }
        engine = null
    }
}
