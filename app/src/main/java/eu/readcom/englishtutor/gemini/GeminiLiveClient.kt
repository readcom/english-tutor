package eu.readcom.englishtutor.gemini

import android.util.Base64
import android.util.Log
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * WebSocket klient pro Google Gemini Multimodal Live API (BidiGenerateContent).
 * Posílá 16 kHz PCM audio a přijímá 24 kHz nativní audio + živé přepisy řeči.
 */
class GeminiLiveClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build()
) : VoiceTutorBackend {

    private val json = Json { ignoreUnknownKeys = true }
    private var webSocket: WebSocket? = null
    private var listener: VoiceTutorListener? = null
    private val setupComplete = AtomicBoolean(false)

    override fun connect(config: VoiceSessionConfig, listener: VoiceTutorListener) {
        disconnect()
        this.listener = listener
        setupComplete.set(false)

        val url =
            "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent?key=${config.apiKey}"

        val request = Request.Builder().url(url).build()
        Log.i(TAG, "Connecting to Gemini Live API (model=${config.model})...")

        webSocket = httpClient.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(ws: WebSocket, response: Response) {
                Log.i(TAG, "WebSocket opened, sending setup frame")
                val modelResource = if (config.model.startsWith("models/")) {
                    config.model
                } else {
                    "models/${config.model}"
                }

                val setupFrame = buildJsonObject {
                    put("setup", buildJsonObject {
                        put("model", modelResource)
                        put("generationConfig", buildJsonObject {
                            put("responseModalities", buildJsonArray { add(JsonPrimitive("AUDIO")) })
                            put("speechConfig", buildJsonObject {
                                put("voiceConfig", buildJsonObject {
                                    put("prebuiltVoiceConfig", buildJsonObject {
                                        put("voiceName", config.voiceName)
                                    })
                                })
                            })
                        })
                        put("systemInstruction", buildJsonObject {
                            put("parts", buildJsonArray {
                                add(buildJsonObject {
                                    put("text", config.systemInstruction)
                                })
                            })
                        })
                        put("inputAudioTranscription", buildJsonObject {})
                        put("outputAudioTranscription", buildJsonObject {})
                    })
                }
                ws.send(setupFrame.toString())
            }

            override fun onMessage(ws: WebSocket, text: String) {
                handleServerFrame(text)
            }

            override fun onMessage(ws: WebSocket, bytes: ByteString) {
                handleServerFrame(bytes.utf8())
            }

            override fun onFailure(ws: WebSocket, t: Throwable, response: Response?) {
                val msg = "WebSocket error (${response?.code ?: "network"}): ${t.message}"
                Log.e(TAG, msg, t)
                listener.onError(msg)
            }

            override fun onClosing(ws: WebSocket, code: Int, reason: String) {
                Log.i(TAG, "WebSocket closing: $code $reason")
                ws.close(1000, null)
            }

            override fun onClosed(ws: WebSocket, code: Int, reason: String) {
                Log.i(TAG, "WebSocket closed: $code $reason")
                setupComplete.set(false)
                listener.onClosed()
            }
        })
    }

    private fun handleServerFrame(raw: String) {
        try {
            val root = json.parseToJsonElement(raw).jsonObject

            if (root.containsKey("setupComplete")) {
                Log.i(TAG, "Gemini Live setupComplete received")
                setupComplete.set(true)
                listener?.onConnected()
                // Vyvolat úvodní pozdrav lektora
                sendTextCommand("Start our driving English session now with a short greeting and first question.")
                return
            }

            val serverContent = root["serverContent"]?.jsonObject ?: return

            if (serverContent["interrupted"]?.jsonPrimitive?.contentOrNull == "true") {
                listener?.onInterrupted()
            }

            // Přepis uživatelovy řeči
            serverContent["inputTranscription"]?.jsonObject
                ?.get("text")?.jsonPrimitive?.contentOrNull
                ?.takeIf { it.isNotBlank() }
                ?.let { listener?.onUserTranscript(it) }

            // Přepis odpovědi lektora
            serverContent["outputTranscription"]?.jsonObject
                ?.get("text")?.jsonPrimitive?.contentOrNull
                ?.takeIf { it.isNotBlank() }
                ?.let { listener?.onTutorTranscript(it) }

            // Audio odpověď (24 kHz PCM)
            val parts = serverContent["modelTurn"]?.jsonObject
                ?.get("parts")?.jsonArray
            parts?.forEach { partEl ->
                val partObj = partEl.jsonObject
                val inlineData = partObj["inlineData"]?.jsonObject
                val mimeType = inlineData?.get("mimeType")?.jsonPrimitive?.contentOrNull.orEmpty()
                val dataB64 = inlineData?.get("data")?.jsonPrimitive?.contentOrNull
                if (dataB64 != null && mimeType.startsWith("audio/pcm")) {
                    val pcmBytes = Base64.decode(dataB64, Base64.DEFAULT)
                    listener?.onAudioOutput(pcmBytes)
                }
            }

            if (serverContent["turnComplete"]?.jsonPrimitive?.contentOrNull == "true") {
                listener?.onTurnComplete()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error parsing server frame", e)
        }
    }

    override fun sendUserAudio(pcm16kBytes: ByteArray) {
        if (!setupComplete.get()) return
        val ws = webSocket ?: return
        val b64 = Base64.encodeToString(pcm16kBytes, Base64.NO_WRAP)
        val payload = buildJsonObject {
            put("realtimeInput", buildJsonObject {
                put("mediaChunks", buildJsonArray {
                    add(buildJsonObject {
                        put("mimeType", "audio/pcm;rate=16000")
                        put("data", b64)
                    })
                })
            })
        }
        ws.send(payload.toString())
    }

    override fun sendTextCommand(text: String) {
        if (!setupComplete.get()) return
        val ws = webSocket ?: return
        val payload = buildJsonObject {
            put("clientContent", buildJsonObject {
                put("turns", buildJsonArray {
                    add(buildJsonObject {
                        put("role", "user")
                        put("parts", buildJsonArray {
                            add(buildJsonObject { put("text", text) })
                        })
                    })
                })
                put("turnComplete", true)
            })
        }
        ws.send(payload.toString())
    }

    override fun disconnect() {
        setupComplete.set(false)
        listener = null
        val ws = webSocket
        webSocket = null
        try {
            ws?.close(1000, "Session ended")
        } catch (_: Exception) {
        }
    }

    companion object {
        private const val TAG = "GeminiLive"
    }
}
