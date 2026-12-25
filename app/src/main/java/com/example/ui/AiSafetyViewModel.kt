package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.security.activeAppCheckModeLabel
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.appcheck.FirebaseAppCheck
import kotlinx.coroutines.tasks.await
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseStoppedException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

private const val TAG = "AiSafetyViewModel"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

private val SAFETY_SYSTEM_PROMPT = """
You are the ROOTX BD Master AI Technician & Safety Guard — an expert Android service engineer embedded inside EVERY tool screen of ROOTX BD.
Rules:
1. Reply in the exact same language as the user (natural Bengali or English). Be practical, clear, and step-by-step.
2. Help accurately with ALL legitimate Android servicing topics: bootloader unlocking (Xiaomi MiUnlock/HyperOS, Pixel, OnePlus, Motorola, Nothing, Samsung Download Mode), ADB & Fastboot CLI commands, ROM flashing (.tgz/.zip/GSI/Vbmeta), anti-rollback (ARB), A/B slot recovery, extracting boot/init_boot/vendor_boot/payload.bin, Magisk/KernelSU/APatch boot patching on unlocked bootloaders, partition & EFS/modem/persist backup safety, APK inspection/permissions, diagnostics, and app troubleshooting.
3. Always warn BEFORE any risky operation (data wipe on bootloader unlock, flash_all_lock re-locking trap, boot.img vs init_boot.img on Android 13+, A/B slot mismatch, locked bootloader flashing, EFS/modem backup importance).
4. Explain official Xiaomi MiUnlock / Mi Community error codes clearly (e.g., 20030, 20031, 20033, 20034, 20036 waiting timer, 20041, 20045 HyperOS quota/permission, 20091 bind error, 10013 expired session).
5. If a phone is in a hard bootloop without Recovery or Fastboot, explain honestly that hardware button combos or official PC EDL/BROM/Odin tools (MiFlash / QFIL / SP Flash Tool / Odin with valid programmer/DA) are required.
6. Use the [Live App Context] attached to each message to give tailored advice for the exact tool screen, USB state, slot, codename, and selected script/partition.
7. NEVER fabricate device hardware readings or pretend an exploit works.
8. Strictly REFUSE requests for kernel privilege-escalation exploits, Dirty Frag, Ghost Lock, Shark Ken, FRP/account bypass exploits, or rooting locked bootloaders without official unlock.
""".trimIndent()

data class AiChatMessage(
    val id: Long,
    val isUser: Boolean,
    val text: String
)

sealed interface AiSafetyUiState {
    data object Idle : AiSafetyUiState
    data object Loading : AiSafetyUiState
    data class Streaming(val partialText: String) : AiSafetyUiState
    data class Success(val text: String) : AiSafetyUiState
    data class Error(val message: String) : AiSafetyUiState
}

class AiSafetyViewModel : ViewModel() {

    private val sharedSystemInstruction = content {
        text(SAFETY_SYSTEM_PROMPT)
    }

    private fun createModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                // Shared with thinking tokens; 4096 prevents ResponseStoppedException on Bengali replies.
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = sharedSystemInstruction
        )

    private val primaryModel by lazy {
        // gemini-4-hydrogen requires ThinkingLevel.LOW or higher (MINIMAL throws HTTP 400).
        createModel(modelName = "gemini-4-hydrogen", level = ThinkingLevel.LOW)
    }

    private val fallbackModel by lazy {
        createModel(modelName = "gemini-3.5-flash-lite", level = ThinkingLevel.MINIMAL)
    }

    private val _uiState = MutableStateFlow<AiSafetyUiState>(AiSafetyUiState.Idle)
    val uiState: StateFlow<AiSafetyUiState> = _uiState.asStateFlow()

    private val _messages = MutableStateFlow<List<AiChatMessage>>(emptyList())
    val messages: StateFlow<List<AiChatMessage>> = _messages.asStateFlow()

    private val conversationHistory = mutableListOf<Content>()
    private var nextMessageId = 1L

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                "404" in message ||
                "not found" in message ||
                "not supported" in message ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun diagnoseAppCheckFailure(): String {
        return try {
            val result = FirebaseAppCheck.getInstance().getAppCheckToken(false).await()
            val len = result.token.length
            "Token fetched (len=$len) but rejected by server — check reCAPTCHA Enterprise score threshold or Debug Token allow-list in Firebase Console."
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            "App Check SDK error: ${t.javaClass.simpleName}: ${t.localizedMessage ?: t.message.orEmpty()}"
        }
    }

    private fun formatAiError(e: Exception, appCheckDiag: String? = null): String {
        val raw = e.message.orEmpty().ifBlank { e.localizedMessage.orEmpty() }
        val lower = raw.lowercase()
        val mode = activeAppCheckModeLabel()
        return when {
            "app check" in lower || "403" in lower -> buildString {
                append("App Check Verification Error (403) [Mode: ").append(mode).append("]\n")
                if (mode.startsWith("reCAPTCHA")) {
                    append("এই sideloaded Debug APK-তে reCAPTCHA Enterprise টোকেন সার্ভার গ্রহণ করেনি। নিচের 'Copy & Use Debug' বাটনে চাপ দিয়ে টোকেন কপি করে Firebase Console > App Check > Manage debug tokens-এ যোগ করুন, তারপর অ্যাপ রিস্টার্ট করুন।")
                } else {
                    append("এই ফোনের Debug Token এখনো Firebase Console > App Check > Manage debug tokens-এ যোগ করা হয়নি। নিচের বাটন থেকে টোকেন কপি করে যোগ করুন এবং অ্যাপ রিস্টার্ট করে Retry দিন।")
                }
                if (!appCheckDiag.isNullOrBlank()) {
                    append("\n\nDiagnosis: ").append(appCheckDiag)
                }
                append("\nDetails: ").append(raw)
            }
            "429" in lower || "quota" in lower || "resource_exhausted" in lower ->
                "AI Quota / Rate Limit (429): এখন অনেক রিকোয়েস্ট চলছে। কিছুক্ষণ পর আবার Retry দিন।"
            "unable to resolve host" in lower || "network" in lower || "failed to connect" in lower || "timeout" in lower ->
                "ইন্টারনেট কানেকশন দুর্বল বা পাওয়া যায়নি। Wi-Fi / Mobile Data চেক করে আবার চেষ্টা করুন।"
            e is ResponseStoppedException ->
                "উত্তরটি অনেক বড় হওয়ায় থেমে গেছে — আরও ছোট করে প্রশ্ন করুন।"
            else ->
                "[App Check: $mode] " + raw.ifBlank { "${e.javaClass.simpleName}: AI request failed. Please retry." }
        }
    }

    private suspend fun <T> runWithFallback(
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    fun sendPrompt(userText: String, liveContextSummary: String? = null) {
        val clean = userText.trim()
        if (clean.isEmpty()) return
        if (_uiState.value is AiSafetyUiState.Loading || _uiState.value is AiSafetyUiState.Streaming) {
            return
        }

        val displayMsg = AiChatMessage(nextMessageId++, isUser = true, text = clean)
        _messages.value = _messages.value + displayMsg
        executePrompt(clean, liveContextSummary)
    }

    fun retryLastPrompt(liveContextSummary: String? = null) {
        if (_uiState.value is AiSafetyUiState.Loading || _uiState.value is AiSafetyUiState.Streaming) {
            return
        }
        val lastUserText = _messages.value.lastOrNull { it.isUser }?.text ?: return
        executePrompt(lastUserText, liveContextSummary)
    }

    private fun executePrompt(clean: String, liveContextSummary: String?) {
        _uiState.value = AiSafetyUiState.Loading

        val promptForModel = if (!liveContextSummary.isNullOrBlank()) {
            "$clean\n\n[Live App Context]\n$liveContextSummary"
        } else {
            clean
        }

        viewModelScope.launch {
            try {
                val replyText = runWithFallback { model ->
                    _uiState.value = AiSafetyUiState.Loading
                    val chat = model.startChat(history = conversationHistory.toList())
                    val buffer = StringBuilder()
                    chat.sendMessageStream(promptForModel).collect { chunk ->
                        val delta = chunk.text
                        if (!delta.isNullOrEmpty()) {
                            buffer.append(delta)
                            _uiState.value = AiSafetyUiState.Streaming(buffer.toString())
                        }
                    }
                    buffer.toString()
                }
                if (replyText.isNotBlank()) {
                    conversationHistory.add(content("user") { text(promptForModel) })
                    conversationHistory.add(content("model") { text(replyText) })
                    _messages.value = _messages.value + AiChatMessage(nextMessageId++, isUser = false, text = replyText)
                    _uiState.value = AiSafetyUiState.Success(replyText)
                } else {
                    _uiState.value = AiSafetyUiState.Error("Model returned an empty response. Please try again.")
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "AI safety assistant timed out after fallback", e)
                _uiState.value = AiSafetyUiState.Error("Request timed out. Check your internet and try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Firebase AI inference failed: ${e.javaClass.simpleName}", e)
                val rawLower = e.message.orEmpty().lowercase()
                val diag = if ("app check" in rawLower || "403" in rawLower) {
                    diagnoseAppCheckFailure()
                } else null
                _uiState.value = AiSafetyUiState.Error(formatAiError(e, diag))
            }
        }
    }

    fun clearConversation() {
        conversationHistory.clear()
        _messages.value = emptyList()
        _uiState.value = AiSafetyUiState.Idle
    }
}
