package eu.readcom.englishtutor.gemini

import eu.readcom.englishtutor.data.AnalyzedSessionResult

/**
 * Abstrakce pro hlasový konverzační backend.
 * Výchozí implementace: GeminiLiveClient (Gemini Multimodal Live API).
 */
interface VoiceTutorBackend {
    fun connect(config: VoiceSessionConfig, listener: VoiceTutorListener)
    fun sendUserAudio(pcm16kBytes: ByteArray)
    fun sendTextCommand(text: String)
    fun disconnect()
}

data class VoiceSessionConfig(
    val apiKey: String,
    val model: String,
    val voiceName: String,
    val systemInstruction: String
)

interface VoiceTutorListener {
    fun onConnected()
    fun onAudioOutput(pcm24kBytes: ByteArray)
    fun onUserTranscript(partialText: String)
    fun onTutorTranscript(partialText: String)
    fun onTurnComplete()
    fun onInterrupted()
    fun onError(message: String)
    fun onClosed()
}

/**
 * Abstrakce pro post-session analýzu (Session Summary).
 * Výchozí implementace: GeminiSessionAnalyzer (REST generateContent).
 */
interface SessionAnalyzerBackend {
    suspend fun analyzeSession(
        apiKey: String,
        model: String,
        topic: String,
        transcript: String
    ): AnalyzedSessionResult
}
