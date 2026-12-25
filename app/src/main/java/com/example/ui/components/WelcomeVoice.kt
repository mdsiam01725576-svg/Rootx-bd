package com.example.ui.components

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale

class WelcomeVoiceSpeaker(context: Context) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var tts: TextToSpeech? = null
    private var activeTrack: AudioTrack? = null
    private var isReady = false
    private var pendingPhrase: String? = null
    private var lastSynthesizedPhrase = "Welcome to Rootx BD"

    init {
        tts = TextToSpeech(appContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val engine = tts ?: return@TextToSpeech
                engine.language = Locale.US
                selectBestFemaleVoice(engine)?.let { engine.voice = it }
                engine.setPitch(1.20f)
                engine.setSpeechRate(0.94f)
                engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) = Unit
                    override fun onError(utteranceId: String?) {
                        if (utteranceId == UTTERANCE_ECHO_FILE) {
                            runCatching {
                                engine.speak(lastSynthesizedPhrase, TextToSpeech.QUEUE_FLUSH, null, UTTERANCE_FALLBACK)
                            }
                        }
                    }

                    override fun onDone(utteranceId: String?) {
                        if (utteranceId == UTTERANCE_ECHO_FILE) {
                            val wavFile = File(appContext.cacheDir, WAV_FILE_NAME)
                            scope.launch { playWavWithEcho(wavFile) }
                        }
                    }
                })
                isReady = true
                val phrase = pendingPhrase
                pendingPhrase = null
                if (!phrase.isNullOrBlank()) {
                    speakWithEcho(phrase)
                }
            }
        }
    }

    fun speak(phrase: String = "Welcome to Rootx BD") {
        if (isReady) {
            speakWithEcho(phrase)
        } else {
            pendingPhrase = phrase
        }
    }

    private fun speakWithEcho(phrase: String) {
        val engine = tts ?: return
        lastSynthesizedPhrase = phrase
        val wavFile = File(appContext.cacheDir, WAV_FILE_NAME)
        runCatching { if (wavFile.exists()) wavFile.delete() }
        val res = runCatching {
            engine.synthesizeToFile(phrase, null, wavFile, UTTERANCE_ECHO_FILE)
        }.getOrDefault(TextToSpeech.ERROR)
        if (res != TextToSpeech.SUCCESS) {
            runCatching {
                engine.speak(phrase, TextToSpeech.QUEUE_FLUSH, null, UTTERANCE_FALLBACK)
            }
        }
    }

    private fun playWavWithEcho(wavFile: File) {
        try {
            if (!wavFile.exists() || wavFile.length() < 44L) {
                playDirectFallback()
                return
            }
            val bytes = wavFile.readBytes()
            val parsed = parsePcm16Wav(bytes)
            if (parsed == null) {
                playDirectFallback()
                return
            }
            val (sampleRate, channels, samples) = parsed
            val echoed = applyStudioEcho(samples, sampleRate, channels)
            val pcmBytes = shortsToLittleEndianBytes(echoed)

            val channelMask = if (channels >= 2) AudioFormat.CHANNEL_OUT_STEREO else AudioFormat.CHANNEL_OUT_MONO
            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(channelMask)
                        .build()
                )
                .setBufferSizeInBytes(pcmBytes.size.coerceAtLeast(2048))
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()

            runCatching { activeTrack?.release() }
            activeTrack = track
            track.write(pcmBytes, 0, pcmBytes.size)
            track.play()
        } catch (_: Throwable) {
            playDirectFallback()
        } finally {
            runCatching { wavFile.delete() }
        }
    }

    private fun playDirectFallback() {
        runCatching {
            tts?.speak(lastSynthesizedPhrase, TextToSpeech.QUEUE_FLUSH, null, UTTERANCE_FALLBACK)
        }
    }

    private data class WavData(val sampleRate: Int, val channels: Int, val samples: ShortArray)

    private fun parsePcm16Wav(bytes: ByteArray): WavData? {
        if (bytes.size < 44) return null
        val riff = String(bytes, 0, 4, Charsets.US_ASCII)
        val wave = String(bytes, 8, 4, Charsets.US_ASCII)
        if (riff != "RIFF" || wave != "WAVE") return null

        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        var pos = 12
        var channels = 1
        var sampleRate = 22050
        var bitsPerSample = 16
        var dataStart = -1
        var dataSize = 0

        while (pos + 8 <= bytes.size) {
            val chunkId = String(bytes, pos, 4, Charsets.US_ASCII)
            val chunkSize = bb.getInt(pos + 4)
            if (chunkSize < 0) return null
            val bodyStart = pos + 8
            if (chunkId == "fmt " && bodyStart + 16 <= bytes.size) {
                channels = bb.getShort(bodyStart + 2).toInt().coerceAtLeast(1)
                sampleRate = bb.getInt(bodyStart + 4).coerceIn(8000, 48000)
                bitsPerSample = bb.getShort(bodyStart + 14).toInt()
            } else if (chunkId == "data") {
                dataStart = bodyStart
                dataSize = minOf(chunkSize, bytes.size - bodyStart)
                break
            }
            pos = bodyStart + chunkSize + (chunkSize and 1)
        }

        if (dataStart < 0 || bitsPerSample != 16 || dataSize < 2) return null
        val sampleCount = dataSize / 2
        val samples = ShortArray(sampleCount)
        for (i in 0 until sampleCount) {
            samples[i] = bb.getShort(dataStart + i * 2)
        }
        return WavData(sampleRate, channels, samples)
    }

    /**
     * Adds a warm, smooth 3-tap studio echo tail so the welcome voice sounds rich and spacious.
     */
    private fun applyStudioEcho(input: ShortArray, sampleRate: Int, channels: Int): ShortArray {
        val d1 = (sampleRate * 0.160).toInt() * channels
        val d2 = (sampleRate * 0.320).toInt() * channels
        val d3 = (sampleRate * 0.480).toInt() * channels
        val tailSamples = (sampleRate * 0.65).toInt() * channels
        val out = FloatArray(input.size + tailSamples)

        for (i in input.indices) {
            val dry = input[i].toFloat()
            out[i] += dry * 1.0f
            if (i + d1 < out.size) out[i + d1] += dry * 0.36f
            if (i + d2 < out.size) out[i + d2] += dry * 0.19f
            if (i + d3 < out.size) out[i + d3] += dry * 0.09f
        }

        // Peak-normalize quiet TTS output so the voice is loud and clear without clipping
        var peak = 1f
        for (v in out) {
            val a = kotlin.math.abs(v)
            if (a > peak) peak = a
        }
        val targetPeak = 30800f
        val gain = (targetPeak / peak).coerceAtMost(6.0f)
        return ShortArray(out.size) { i ->
            val normalized = (out[i] * gain) / 32767f
            val softLimited = kotlin.math.tanh(normalized.toDouble() * 1.15) / kotlin.math.tanh(1.15)
            (softLimited * 31600.0).toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                .toShort()
        }
    }

    private fun shortsToLittleEndianBytes(samples: ShortArray): ByteArray {
        val bb = ByteBuffer.allocate(samples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (s in samples) bb.putShort(s)
        return bb.array()
    }

    fun shutdown() {
        scope.cancel()
        runCatching {
            activeTrack?.stop()
            activeTrack?.release()
        }
        activeTrack = null
        runCatching {
            tts?.stop()
            tts?.shutdown()
        }
        tts = null
        isReady = false
    }

    private fun selectBestFemaleVoice(engine: TextToSpeech): Voice? {
        val voices = runCatching { engine.voices }.getOrNull().orEmpty()
        val englishVoices = voices.filter {
            it.locale.language.equals("en", ignoreCase = true) && !it.isNetworkConnectionRequired
        }.ifEmpty {
            voices.filter { it.locale.language.equals("en", ignoreCase = true) }
        }
        if (englishVoices.isEmpty()) return null

        val femaleHints = listOf("female", "woman", "sfg", "tpf", "tpc", "iol", "iob", "rjs", "f00", "-f-")
        val maleHints = listOf("male", "man", "iom", "tpd", "sfb", "m00", "-m-")

        return englishVoices.firstOrNull { v ->
            val n = v.name.lowercase(Locale.US)
            femaleHints.any { n.contains(it) } && maleHints.none { n.contains(it) && !n.contains("female") }
        } ?: englishVoices.firstOrNull { v ->
            val n = v.name.lowercase(Locale.US)
            !n.contains("male") || n.contains("female")
        }
    }

    companion object {
        private const val UTTERANCE_ECHO_FILE = "rootx_welcome_wav"
        private const val UTTERANCE_FALLBACK = "rootx_welcome_fb"
        private const val WAV_FILE_NAME = "rootx_welcome_tts.wav"
    }
}
