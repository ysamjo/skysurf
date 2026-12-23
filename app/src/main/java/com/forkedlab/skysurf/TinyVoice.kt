package com.forkedlab.skysurf

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.k2fsa.sherpa.onnx.GeneratedAudio
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import java.io.File
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.atomic.AtomicInteger

/**
 * Speaking with the small German tiny-voca-de voice. The model (about 20 MB) and the eSpeak data
 * come with the app and are copied once. Every word stays on the phone.
 * If the model cannot start on this phone, [onFail] gets the waiting sentences for the system voice.
 */
class TinyVoice(
    private val ctx: Context, private val speaker: Int,
    private val onTalking: (Boolean) -> Unit, private val onFail: (List<String>) -> Unit,
) {
    @Volatile var failed = false; private set
    @Volatile private var closed = false
    private val queued = AtomicInteger()
    private val jobs = LinkedBlockingQueue<Pair<String, Int>>()
    @Volatile private var generation = 0
    @Volatile private var playing: AudioTrack? = null
    private val ui = Handler(Looper.getMainLooper())
    private val worker = Thread({ run() }, "skysurf-voice").apply { isDaemon = true; start() }

    fun say(t: String) {
        if (t.isBlank() || closed) return
        if (failed) { ui.post { onFail(listOf(t)) }; return }
        queued.incrementAndGet(); onTalking(true); jobs.add(t to generation)
    }

    fun stop() {
        generation++
        jobs.clear()
        queued.set(0); onTalking(false)
        playing?.let { runCatching { it.pause(); it.flush() } }
    }

    fun close() {
        closed = true; stop(); worker.interrupt()
    }

    private fun run() {
        var tts: OfflineTts? = null
        try {
            val dir = prepare()
            val config = OfflineTtsConfig(
                model = OfflineTtsModelConfig(
                    vits = OfflineTtsVitsModelConfig(
                        model = File(dir, "tiny-voca-de-sherpa.onnx").absolutePath,
                        tokens = File(dir, "tokens.txt").absolutePath,
                        dataDir = File(dir, "espeak-ng-data").absolutePath,
                    ),
                    numThreads = 2,
                ),
            )
            tts = OfflineTts(config = config)
            val voice = speaker.coerceIn(0, (tts.numSpeakers() - 1).coerceAtLeast(0))
            while (!closed) {
                val (text, gen) = try { jobs.take() } catch (e: InterruptedException) { break }
                if (gen != generation) continue
                val audio = try {
                    tts.generate(text = text, sid = voice, speed = 1.1f)
                } catch (e: Throwable) {
                    handOver(text, gen); return
                }
                play(audio, gen)
                if (gen == generation) done()
            }
        } catch (e: Throwable) {
            // No native library for this phone, no model files or not enough memory.
            handOver()
        } finally {
            runCatching { tts?.release() }
        }
    }

    /** This sentence and the waiting ones go to the phone's own voice. */
    private fun handOver(text: String? = null, gen: Int = -1) {
        failed = true
        val pending = ArrayList<String>()
        if (text != null && gen == generation) pending.add(text)
        while (true) { val j = jobs.poll() ?: break; if (j.second == generation) pending.add(j.first) }
        queued.set(0)
        ui.post { onFail(pending) }
    }

    private fun done() { if (queued.updateAndGet { (it - 1).coerceAtLeast(0) } == 0) onTalking(false) }

    private fun play(audio: GeneratedAudio, gen: Int) {
        val samples = audio.samples
        if (samples.isEmpty() || gen != generation || closed) return
        val rate = audio.sampleRate
        val min = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val track = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setBufferSizeInBytes((min * 2).coerceAtLeast(4096))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        playing = track
        try {
            val pcm = ShortArray(samples.size) { (samples[it].coerceIn(-1f, 1f) * 32767f).toInt().toShort() }
            track.play()
            var off = 0
            while (off < pcm.size && gen == generation && !closed) {
                val n = track.write(pcm, off, minOf(2048, pcm.size - off))
                if (n <= 0) break
                off += n
            }
            if (off == pcm.size && gen == generation && !closed) {
                val deadline = SystemClock.uptimeMillis() + 60_000L
                while (track.playbackHeadPosition < pcm.size && gen == generation && !closed && SystemClock.uptimeMillis() < deadline) Thread.sleep(15)
            }
        } catch (e: InterruptedException) {
            // Closed while playing.
        } finally {
            playing = null
            runCatching { track.pause(); track.flush() }
            runCatching { track.release() }
        }
    }

    /** Copies the voice files from the app once. A half finished copy is never used. */
    private fun prepare(): File {
        val dir = File(ctx.filesDir, "tinyvoca")
        if (File(dir, ".ready").exists()) return dir
        val tmp = File(ctx.filesDir, "tinyvoca.tmp")
        tmp.deleteRecursively()
        copy("tinyvoca", tmp)
        dir.deleteRecursively()
        if (!tmp.renameTo(dir)) { tmp.copyRecursively(dir, overwrite = true); tmp.deleteRecursively() }
        File(dir, ".ready").writeText("1")
        return dir
    }

    private fun copy(asset: String, to: File) {
        val kids = ctx.assets.list(asset).orEmpty()
        if (kids.isEmpty()) {
            to.parentFile?.mkdirs()
            ctx.assets.open(asset).use { i -> to.outputStream().use { o -> i.copyTo(o) } }
        } else {
            to.mkdirs()
            kids.forEach { copy("$asset/$it", File(to, it)) }
        }
    }
}
