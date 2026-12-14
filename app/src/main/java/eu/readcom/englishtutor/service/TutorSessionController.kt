package eu.readcom.englishtutor.service

import android.content.Context
import android.util.Log
import eu.readcom.englishtutor.audio.CarAudioRouter
import eu.readcom.englishtutor.audio.PcmAudioEngine
import eu.readcom.englishtutor.data.AppDatabase
import eu.readcom.englishtutor.data.MistakeEntity
import eu.readcom.englishtutor.data.SecurePrefs
import eu.readcom.englishtutor.data.SessionEntity
import eu.readcom.englishtutor.data.WeakWordEntity
import eu.readcom.englishtutor.gemini.GeminiLiveClient
import eu.readcom.englishtutor.gemini.GeminiSessionAnalyzer
import eu.readcom.englishtutor.gemini.SessionAnalyzerBackend
import eu.readcom.englishtutor.gemini.TutorPrompts
import eu.readcom.englishtutor.gemini.VoiceSessionConfig
import eu.readcom.englishtutor.gemini.VoiceTutorBackend
import eu.readcom.englishtutor.gemini.VoiceTutorListener
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class SessionPhase {
    IDLE,
    CONNECTING,
    ACTIVE,
    ANALYZING
}

data class TranscriptLine(
    val speaker: String, // "USER" or "TUTOR"
    val text: String
)

data class TutorUiState(
    val phase: SessionPhase = SessionPhase.IDLE,
    val scenario: String = TutorPrompts.DEFAULT_SCENARIOS.first(),
    val isMuted: Boolean = false,
    val isBluetoothHandsFree: Boolean = false,
    val statusText: String = "Připraveno k jízdě",
    val errorText: String? = null,
    val transcript: List<TranscriptLine> = emptyList()
)

class TutorSessionController(
    context: Context,
    private val prefs: SecurePrefs,
    private val db: AppDatabase,
    private val voiceBackend: VoiceTutorBackend = GeminiLiveClient(),
    private val analyzerBackend: SessionAnalyzerBackend = GeminiSessionAnalyzer()
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val audioRouter = CarAudioRouter(appContext)
    private val audioEngine = PcmAudioEngine()

    private val _state = MutableStateFlow(
        TutorUiState(scenario = prefs.selectedScenario)
    )
    val state: StateFlow<TutorUiState> = _state.asStateFlow()

    private var sessionStartedAtMillis: Long = 0L
    private var connectJob: Job? = null
    private val userTurnBuffer = StringBuilder()
    private val tutorTurnBuffer = StringBuilder()

    fun selectScenario(scenario: String) {
        prefs.selectedScenario = scenario
        _state.update { it.copy(scenario = scenario) }
    }

    fun startSession(overrideScenario: String? = null) {
        val currentPhase = _state.value.phase
        if (currentPhase == SessionPhase.CONNECTING || currentPhase == SessionPhase.ACTIVE) {
            if (overrideScenario != null && overrideScenario != _state.value.scenario) {
                cleanupAudioAndSocket()
            } else {
                return
            }
        }
        val apiKey = prefs.geminiApiKey
        if (apiKey.isBlank()) {
            _state.update {
                it.copy(
                    errorText = "Nejdříve zadej Gemini API klíč v Nastavení.",
                    statusText = "Chybí API klíč"
                )
            }
            return
        }

        val scenario = overrideScenario ?: prefs.selectedScenario
        prefs.selectedScenario = scenario

        userTurnBuffer.clear()
        tutorTurnBuffer.clear()
        sessionStartedAtMillis = System.currentTimeMillis()

        _state.update {
            it.copy(
                phase = SessionPhase.CONNECTING,
                scenario = scenario,
                isMuted = false,
                errorText = null,
                transcript = emptyList(),
                statusText = "Připojuji Gemini Live..."
            )
        }

        // Spustit Foreground Service pro stabilní běh v autě i při vypnutém displeji
        DriveAutoMediaService.startForegroundSession(appContext)

        connectJob?.cancel()
        connectJob = scope.launch(Dispatchers.IO) {
            val recentWeakWords = db.weakWordDao().getRecentWeakWords(10).map { it.phrase }
            if (!isActive || _state.value.phase != SessionPhase.CONNECTING) return@launch

            val systemPrompt = TutorPrompts.buildLiveSystemPrompt(
                cefrLevel = prefs.cefrLevel,
                scenario = scenario,
                immediateCorrections = prefs.immediateCorrections,
                weakWords = recentWeakWords
            )

            val btActive = audioRouter.activateCarHandsFree()
            if (!isActive || _state.value.phase != SessionPhase.CONNECTING) {
                audioRouter.releaseCarHandsFree()
                return@launch
            }
            _state.update { it.copy(isBluetoothHandsFree = btActive) }

            val config = VoiceSessionConfig(
                apiKey = apiKey,
                model = prefs.liveModel,
                voiceName = prefs.voiceName,
                systemInstruction = systemPrompt
            )

            voiceBackend.connect(config, object : VoiceTutorListener {
                override fun onConnected() {
                    if (_state.value.phase != SessionPhase.CONNECTING) {
                        cleanupAudioAndSocket()
                        return
                    }
                    try {
                        audioEngine.start(scope) { pcmChunk ->
                            voiceBackend.sendUserAudio(pcmChunk)
                        }
                        _state.update {
                            it.copy(
                                phase = SessionPhase.ACTIVE,
                                statusText = if (it.isBluetoothHandsFree) {
                                    "Živě přes hands-free auta"
                                } else {
                                    "Živě přes mikrofon telefonu"
                                }
                            )
                        }
                    } catch (e: Exception) {
                        Log.e(TAG, "Failed to start audio engine", e)
                        cleanupAudioAndSocket()
                        _state.update {
                            it.copy(
                                phase = SessionPhase.IDLE,
                                errorText = "Chyba audia/mikrofonu: ${e.message}",
                                statusText = "Chyba audia"
                            )
                        }
                    }
                }

                override fun onAudioOutput(pcm24kBytes: ByteArray) {
                    audioEngine.enqueuePlayback(pcm24kBytes)
                }

                override fun onUserTranscript(partialText: String) {
                    flushTutorBuffer()
                    userTurnBuffer.append(partialText)
                    updateLivePreview("USER", userTurnBuffer.toString())
                }

                override fun onTutorTranscript(partialText: String) {
                    flushUserBuffer()
                    tutorTurnBuffer.append(partialText)
                    updateLivePreview("TUTOR", tutorTurnBuffer.toString())
                }

                override fun onTurnComplete() {
                    flushUserBuffer()
                    flushTutorBuffer()
                }

                override fun onInterrupted() {
                    audioEngine.flushPlayback()
                    flushTutorBuffer()
                }

                override fun onError(message: String) {
                    Log.e(TAG, "Voice error: $message")
                    cleanupAudioAndSocket()
                    _state.update {
                        it.copy(
                            phase = SessionPhase.IDLE,
                            errorText = message,
                            statusText = "Chyba spojení"
                        )
                    }
                }

                override fun onClosed() {
                    if (_state.value.phase == SessionPhase.ACTIVE || _state.value.phase == SessionPhase.CONNECTING) {
                        cleanupAudioAndSocket()
                        _state.update {
                            it.copy(
                                phase = SessionPhase.IDLE,
                                statusText = "Spojení ukončeno"
                            )
                        }
                    }
                }
            })
        }
    }

    fun toggleMute() {
        val next = !_state.value.isMuted
        audioEngine.setMuted(next)
        _state.update { it.copy(isMuted = next) }
    }

    fun requestExplainLastMistake() {
        if (_state.value.phase != SessionPhase.ACTIVE) return
        audioEngine.flushPlayback()
        voiceBackend.sendTextCommand(
            "Please explain my last English mistake briefly in Czech and tell me the natural native English phrasing."
        )
    }

    fun requestNextTopic() {
        if (_state.value.phase != SessionPhase.ACTIVE) return
        audioEngine.flushPlayback()
        voiceBackend.sendTextCommand(
            "Let's smoothly switch to a fresh interesting sub-topic or question within our scenario."
        )
    }

    fun stopAndAnalyzeSession() {
        val currentPhase = _state.value.phase
        if (currentPhase == SessionPhase.IDLE || currentPhase == SessionPhase.ANALYZING) {
            cleanupAudioAndSocket()
            return
        }

        flushUserBuffer()
        flushTutorBuffer()
        cleanupAudioAndSocket()

        val durationSec = ((System.currentTimeMillis() - sessionStartedAtMillis) / 1000L).toInt().coerceAtLeast(1)
        val lines = _state.value.transcript
        val fullTranscript = lines.joinToString("\n") { "${it.speaker}: ${it.text}" }
        val scenario = _state.value.scenario

        if (lines.size < 2) {
            _state.update {
                it.copy(
                    phase = SessionPhase.IDLE,
                    statusText = "Lekce ukončena (příliš krátká na rozbor)"
                )
            }
            return
        }

        _state.update {
            it.copy(
                phase = SessionPhase.ANALYZING,
                statusText = "Vyhodnocuji jízdu a ukládám chyby..."
            )
        }

        scope.launch(Dispatchers.IO) {
            try {
                val result = analyzerBackend.analyzeSession(
                    apiKey = prefs.geminiApiKey,
                    model = prefs.analysisModel,
                    topic = scenario,
                    transcript = fullTranscript
                )

                val sessionId = db.sessionDao().insertSession(
                    SessionEntity(
                        startedAtMillis = sessionStartedAtMillis,
                        durationSeconds = durationSec,
                        topic = scenario,
                        transcript = fullTranscript,
                        fluencyScore = result.fluencyScore,
                        grammarScore = result.grammarScore,
                        vocabularyScore = result.vocabularyScore,
                        summaryCz = result.summaryCz
                    )
                )

                if (result.mistakes.isNotEmpty()) {
                    db.sessionDao().insertMistakes(
                        result.mistakes.map { m ->
                            MistakeEntity(
                                sessionId = sessionId,
                                userSaid = m.userSaid,
                                nativeSuggestion = m.nativeSuggestion,
                                explanationCz = m.explanationCz,
                                severity = m.severity
                            )
                        }
                    )
                }

                if (result.weakWords.isNotEmpty()) {
                    val now = System.currentTimeMillis()
                    db.weakWordDao().upsertAll(
                        result.weakWords
                            .filter { it.phrase.isNotBlank() }
                            .map { w ->
                                WeakWordEntity(
                                    phrase = w.phrase.trim(),
                                    meaningCz = w.meaningCz.trim(),
                                    practiceCount = 0,
                                    lastSeenMillis = now
                                )
                            }
                    )
                }

                _state.update {
                    it.copy(
                        phase = SessionPhase.IDLE,
                        statusText = "Rozbor uložen (Fluency ${result.fluencyScore}/100)"
                    )
                }
            } catch (e: Exception) {
                Log.e(TAG, "Session analysis failed", e)
                // Uložit alespoň samotný přepis, aby se neztratil
                db.sessionDao().insertSession(
                    SessionEntity(
                        startedAtMillis = sessionStartedAtMillis,
                        durationSeconds = durationSec,
                        topic = scenario,
                        transcript = fullTranscript,
                        fluencyScore = 0,
                        grammarScore = 0,
                        vocabularyScore = 0,
                        summaryCz = "Automatický rozbor se nepodařil: ${e.message}"
                    )
                )
                _state.update {
                    it.copy(
                        phase = SessionPhase.IDLE,
                        errorText = "Rozbor selhal: ${e.message}",
                        statusText = "Přepis uložen bez rozboru"
                    )
                }
            }
        }
    }

    private fun flushUserBuffer() {
        val text = userTurnBuffer.toString().trim()
        if (text.isNotEmpty()) {
            userTurnBuffer.clear()
            commitTranscriptLine("USER", text)
        }
    }

    private fun flushTutorBuffer() {
        val text = tutorTurnBuffer.toString().trim()
        if (text.isNotEmpty()) {
            tutorTurnBuffer.clear()
            commitTranscriptLine("TUTOR", text)
        }
    }

    private fun updateLivePreview(speaker: String, text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        _state.update { current ->
            val list = current.transcript.toMutableList()
            if (list.isNotEmpty() && list.last().speaker == speaker) {
                list[list.lastIndex] = TranscriptLine(speaker, trimmed)
            } else {
                list.add(TranscriptLine(speaker, trimmed))
            }
            current.copy(transcript = list)
        }
    }

    private fun commitTranscriptLine(speaker: String, text: String) {
        updateLivePreview(speaker, text)
    }

    fun deleteSession(sessionId: Long) {
        scope.launch(Dispatchers.IO) {
            db.sessionDao().deleteSession(sessionId)
        }
    }

    fun reanalyzeSession(session: SessionEntity, onComplete: (String) -> Unit = {}) {
        val apiKey = prefs.geminiApiKey
        if (apiKey.isBlank()) {
            onComplete("Chybí Gemini API klíč v Nastavení.")
            return
        }
        scope.launch(Dispatchers.IO) {
            try {
                val result = analyzerBackend.analyzeSession(
                    apiKey = apiKey,
                    model = prefs.analysisModel,
                    topic = session.topic,
                    transcript = session.transcript
                )
                db.sessionDao().updateSession(
                    session.copy(
                        fluencyScore = result.fluencyScore,
                        grammarScore = result.grammarScore,
                        vocabularyScore = result.vocabularyScore,
                        summaryCz = result.summaryCz
                    )
                )
                db.sessionDao().deleteMistakesForSession(session.id)
                if (result.mistakes.isNotEmpty()) {
                    db.sessionDao().insertMistakes(
                        result.mistakes.map { m ->
                            MistakeEntity(
                                sessionId = session.id,
                                userSaid = m.userSaid,
                                nativeSuggestion = m.nativeSuggestion,
                                explanationCz = m.explanationCz,
                                severity = m.severity
                            )
                        }
                    )
                }
                if (result.weakWords.isNotEmpty()) {
                    val now = System.currentTimeMillis()
                    db.weakWordDao().upsertAll(
                        result.weakWords.filter { it.phrase.isNotBlank() }.map { w ->
                            WeakWordEntity(
                                phrase = w.phrase.trim(),
                                meaningCz = w.meaningCz.trim(),
                                practiceCount = 0,
                                lastSeenMillis = now
                            )
                        }
                    )
                }
                kotlinx.coroutines.withContext(Dispatchers.Main) {
                    onComplete("Rozbor hotový (Fluency ${result.fluencyScore}/100)")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Re-analysis failed", e)
                kotlinx.coroutines.withContext(Dispatchers.Main) {
                    onComplete("Rozbor selhal: ${e.message}")
                }
            }
        }
    }

    @Synchronized
    private fun cleanupAudioAndSocket() {
        connectJob?.cancel()
        connectJob = null
        audioEngine.stop()
        voiceBackend.disconnect()
        audioRouter.releaseCarHandsFree()
    }

    companion object {
        private const val TAG = "EnglishTutor"
    }
}
