package com.forkedlab.skysurf

import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.forkedlab.skysurf.core.Ears
import com.forkedlab.skysurf.core.Heard
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

/** Language for speech recognition and speech output. */
private const val LANG = "de-DE"

/** The phone's own microphone and speech recognizer. Everything here runs on the main thread. */
class Listener(
    private val ctx: Context, private val ears: Ears, private val onText: (String) -> Unit,
    private val onHeard: (Heard, Long) -> Unit, private val silentFor: () -> Long, private val onTrouble: (String) -> Unit,
) {
    private val ui = Handler(Looper.getMainLooper())
    private var rec: SpeechRecognizer? = null
    private var onPhone = Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(ctx)
    private var failures = 0
    private var muted = false
    private var session = 0
    private var began = 0L
    private var textAt = 0L
    private var leaving = false
    private var open = false
    private var notBefore = 0L
    private var voiceAt = 0L
    private var spokenAt = 0L
    private var tries = 0
    val mic = Mic()
    private var sound: ParcelFileDescriptor? = null
    var on = false; private set

    private val tick = object : Runnable {
        override fun run() {
            if (!on) return
            if (!muted) {
                val now = SystemClock.uptimeMillis()
                deliver(ears.poll(now, silentFor()))
                // The recognizer goes deaf when nobody speaks for 5 seconds, and it falls further behind the longer it listens.
                // So it only runs while somebody talks. The sound just before that is kept, so nothing is cut off.
                if (!on) return
                val quiet = silentFor()
                if (quiet < 80) { if (now - voiceAt > 1000) { spokenAt = now; tries = 0 }; voiceAt = now }
                if (!open && quiet < 80 && now >= notBefore) listen()
                // Now and then a session hears nothing at all. Then a new one gets the same sound again.
                else if (open && !leaving && tries < 3 && textAt == began && now - spokenAt > DEAF && now - began > DEAF - 300 && now - voiceAt < 3000) {
                    hearAgain()
                }
                else if (open && !leaving && silentFor() > 2000 && now - textAt > 1200 && now - began > 2500 && ears.tail.isEmpty()) leave()
            }
            if (on) ui.postDelayed(this, 20)
        }
    }

    fun start() {
        if (on) return
        if (!mic.start()) { onTrouble("Mikrofon lässt sich nicht öffnen"); return }
        on = true; failures = 0; ears.reset(); listen(); ui.post(tick)
    }
    fun stop() { on = false; session++; ui.removeCallbacks(tick); mic.stop(); rec?.destroy(); rec = null; ears.reset(); open = false; leaving = false }

    /** Deaf while the app itself is talking, so it doesn't obey its own voice. */
    fun mute(m: Boolean) {
        ui.post {
            if (muted == m) return@post
            muted = m; mic.deaf = m
            if (on) { if (m) { session++; open = false; mic.close(); rec?.cancel() } else restart() }
        }
    }

    /** Closes this session. The next one opens as soon as there is a voice. */
    private fun restart(delay: Long = 0) {
        ears.reset(); mic.pause(); session++; open = false; leaving = false
        sound?.let { runCatching { it.close() } }; sound = null
        rec?.destroy(); rec = null
        notBefore = SystemClock.uptimeMillis() + delay
    }

    /** A new session, with the last thing that was said once more. The service drops a session that starts right after another one ended. */
    private fun hearAgain() {
        if (BuildConfig.TESTS) Log.d("SkysurfMic", "nothing heard, again")
        tries++; restart(GAP * 2)
        val mine = session
        ui.postDelayed({ if (on && !muted && !open && mine == session) { mic.rewind(SystemClock.uptimeMillis() - spokenAt + 400); listen() } }, GAP)
    }

    /** Ends the session the polite way: the sound stops, the recognizer finishes by itself and [restart] follows. A hard cancel costs it the next words. */
    private fun leave() {
        leaving = true; mic.pause()
        val mine = session
        ui.postDelayed({ if (on && !muted && mine == session) restart() }, 1500)
    }

    private fun listen() {
        // A used recognizer sometimes hears nothing in its next session. A new one costs nothing noticeable.
        rec?.destroy()
        val r = (if (onPhone && Build.VERSION.SDK_INT >= 31) SpeechRecognizer.createOnDeviceSpeechRecognizer(ctx) else SpeechRecognizer.createSpeechRecognizer(ctx)).also { rec = it }
        val mine = ++session
        began = SystemClock.uptimeMillis(); textAt = began; leaving = false; open = true
        r.setRecognitionListener(object : RecognitionListener {
            private fun ok() = on && !muted && mine == session
            override fun onPartialResults(b: Bundle?) {
                if (BuildConfig.TESTS) Log.d("SkysurfMic", "text ok=${ok()} on=$on muted=$muted mine=$mine session=$session [${b?.let { text(it, SpeechRecognizer.RESULTS_RECOGNITION) + "|" + text(it, DRAFT) }}]")
                if (!ok() || b == null) return
                // The draft shows up about half a second before the confirmed text. That difference is most of our speed.
                val t = text(b, SpeechRecognizer.RESULTS_RECOGNITION) + text(b, DRAFT)
                if (t.isNotBlank()) { failures = 0; textAt = SystemClock.uptimeMillis(); onText(t.trim()) }
                deliver(ears.hear(t, SystemClock.uptimeMillis(), b.getBoolean("final_result")))
            }
            override fun onResults(b: Bundle?) {
                if (!ok()) return
                failures = 0
                val t = b?.let { text(it, SpeechRecognizer.RESULTS_RECOGNITION) }.orEmpty()
                if (t.isNotBlank() && !leaving) deliver(ears.hear(t, SystemClock.uptimeMillis(), true))
                if (ok()) restart()
            }
            override fun onError(e: Int) {
                if (BuildConfig.TESTS) Log.d("SkysurfMic", "error $e ok=${ok()} onPhone=$onPhone muted=$muted")
                if (!ok()) return
                val fatal = e == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS || e == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED || e == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE
                val now = SystemClock.uptimeMillis()
                if (!fatal && !leaving && textAt == began && now - voiceAt < 4000 && tries < 3) { hearAgain(); return }
                when (e) {
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> { stop(); onTrouble("Erlaube zuerst das Mikrofon in der App") }
                    SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ->
                        if (onPhone) { onPhone = false; rec?.destroy(); rec = null; restart(50) }
                        else { stop(); onTrouble("Deutsche Spracherkennung ist nicht installiert") }
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> restart(20)
                    else ->
                        if (++failures > 8) { stop(); onTrouble("Spracherkennung Fehler $e") }
                        else { rec?.destroy(); rec = null; restart(150L * failures) }
                }
            }
            override fun onReadyForSpeech(p: Bundle?) { if (ok()) mic.go(); if (BuildConfig.TESTS) Log.d("SkysurfMic", "ready after ${SystemClock.uptimeMillis() - began} ms") }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(v: Float) {}
            override fun onBufferReceived(b: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(t: Int, b: Bundle?) {}
        })
        sound?.let { runCatching { it.close() } }
        val sound = mic.open().also { sound = it }
        r.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, LANG)
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            // Very short words are easily thrown away as noise, so tell the recognizer to expect them.
            .putStringArrayListExtra("android.speech.extra.BIASING_STRINGS", arrayListOf("ok pixel", "okay pixel", "entsperren", "taschenlampe", "screenshot", "nachricht vorlesen", "antworten", "lauter", "leiser", "hoch", "runter", "links", "rechts", "stopp", "ja", "nein", "senden", "spielmodus", "spiel vorbei"))
            .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, sound)
            .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1)
            .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
            .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, Mic.RATE))
    }

    private fun text(b: Bundle, key: String) = b.getStringArrayList(key)?.firstOrNull().orEmpty()

    private fun deliver(hs: List<Heard>) {
        val at = minOf(ears.lastWordAt, SystemClock.uptimeMillis() - silentFor())
        hs.forEach { onHeard(it, at) }
    }

    private companion object { const val DRAFT = "android.speech.extra.UNSTABLE_TEXT"; const val DEAF = 1500L; const val GAP = 120L }
}

/** Speech output: the built-in tiny-voca-de voice, or the phone's own text-to-speech. */
class Mouth(private val ctx: Context, private val onTalking: (Boolean) -> Unit) {
    private val voice = Config(ctx).voice
    @Volatile private var busy = false
    @Volatile private var onSystem = !voice.startsWith("tiny")
    private var systemVoice: SystemVoice? = null
    private val tiny: TinyVoice? = if (onSystem) null else TinyVoice(ctx, if (voice == "tinym") 1 else 0, ::notify) { pending -> fallback(pending) }
    val talking get() = busy

    private fun system(): SystemVoice = systemVoice ?: SystemVoice(ctx, ::notify).also { systemVoice = it }
    private fun notify(t: Boolean) { busy = t; onTalking(t) }

    /** The model cannot run here: the waiting sentences go to the phone's own voice. */
    private fun fallback(pending: List<String>) {
        onSystem = true
        if (pending.isEmpty()) { if (busy) notify(false); return }
        val s = system()
        pending.forEach(s::say)
    }

    fun say(t: String) { if (onSystem) system().say(t) else tiny?.say(t) }
    fun stop() { if (onSystem) system().stop() else tiny?.stop() }
    fun close() { tiny?.close(); systemVoice?.close() }
}

/** The built-in Android text-to-speech voice, in German. */
private class SystemVoice(ctx: Context, private val notify: (Boolean) -> Unit) {
    private val queued = AtomicInteger()
    private val ui = Handler(Looper.getMainLooper())
    @Volatile private var ready = false
    @Volatile private var failed = false
    private val waiting = ArrayList<String>()
    private lateinit var tts: TextToSpeech

    init {
        tts = TextToSpeech(ctx) { status ->
            ui.post {
                if (status == TextToSpeech.SUCCESS) {
                    tts.language = Locale.GERMANY
                    tts.setSpeechRate(1.12f)
                    tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(id: String?) {}
                        override fun onDone(id: String?) = ended()
                        @Deprecated("Deprecated in Java") override fun onError(id: String?) = ended()
                        override fun onStop(id: String?, interrupted: Boolean) = ended()
                    })
                    ready = true
                    waiting.toList().forEach(::speakNow)
                    waiting.clear()
                } else {
                    failed = true
                    waiting.clear()
                    queued.set(0); notify(false)
                }
            }
        }
    }

    fun say(t: String) {
        if (t.isBlank()) return
        if (Looper.myLooper() != Looper.getMainLooper()) { ui.post { say(t) }; return }
        queued.incrementAndGet(); notify(true)
        if (ready) speakNow(t) else if (failed) ended() else waiting.add(t)
    }
    private fun speakNow(t: String) {
        if (tts.speak(t, TextToSpeech.QUEUE_ADD, null, "n${SystemClock.uptimeMillis()}") != TextToSpeech.SUCCESS) ended()
    }
    private fun ended() { if (queued.updateAndGet { (it - 1).coerceAtLeast(0) } == 0) notify(false) }
    fun stop() { if (ready) tts.stop(); if (queued.getAndSet(0) > 0) notify(false) }
    fun close() { if (::tts.isInitialized) tts.shutdown() }
}
