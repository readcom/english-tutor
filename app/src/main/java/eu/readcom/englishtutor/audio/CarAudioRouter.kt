package eu.readcom.englishtutor.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.util.Log

/**
 * Řídí směrování zvuku v autě (Bluetooth HFP / SCO hands-free mikrofon a reproduktory)
 * a audio focus tak, aby se při zahájení lekce ztlumilo rádio/hudba v autě.
 */
class CarAudioRouter(context: Context) {

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var focusRequest: AudioFocusRequest? = null
    private var previousMode: Int = AudioManager.MODE_NORMAL
    private var routingActive: Boolean = false

    @Synchronized
    fun activateCarHandsFree(): Boolean {
        if (routingActive) return true
        return try {
            previousMode = audioManager.mode

            // 1. Získat audio focus pro hlasovou komunikaci (ztlumí rádio v Android Auto)
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
                .setAudioAttributes(attrs)
                .setAcceptsDelayedFocusGain(false)
                .setOnAudioFocusChangeListener { change ->
                    Log.d(TAG, "AudioFocus change: $change")
                }
                .build()
            focusRequest = req
            audioManager.requestAudioFocus(req)

            // 2. Přepnout do komunikačního režimu (aktivuje mikrofon v kabině auta přes HFP/SCO)
            audioManager.mode = AudioManager.MODE_IN_COMMUNICATION

            var btRouted = false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val devices = audioManager.availableCommunicationDevices
                val btDevice = devices.firstOrNull {
                    it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                        it.type == AudioDeviceInfo.TYPE_BLE_HEADSET
                }
                if (btDevice != null) {
                    btRouted = audioManager.setCommunicationDevice(btDevice)
                    Log.i(TAG, "Communication device set to Bluetooth (${btDevice.productName}): $btRouted")
                } else {
                    // Fallback: reproduktor telefonu (pokud nejsme v autě ani na sluchátkách)
                    val speaker = devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                    if (speaker != null) {
                        audioManager.setCommunicationDevice(speaker)
                    }
                    Log.i(TAG, "No BT SCO device found, using built-in speaker")
                }
            } else {
                @Suppress("DEPRECATION")
                if (audioManager.isBluetoothScoAvailableOffCall) {
                    audioManager.startBluetoothSco()
                    audioManager.isBluetoothScoOn = true
                    btRouted = true
                    Log.i(TAG, "Legacy Bluetooth SCO started")
                } else {
                    audioManager.isSpeakerphoneOn = true
                }
            }

            routingActive = true
            btRouted
        } catch (e: Exception) {
            Log.e(TAG, "Error activating car hands-free routing", e)
            false
        }
    }

    @Synchronized
    fun releaseCarHandsFree() {
        if (!routingActive) return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                audioManager.clearCommunicationDevice()
            } else {
                @Suppress("DEPRECATION")
                audioManager.stopBluetoothSco()
                @Suppress("DEPRECATION")
                audioManager.isBluetoothScoOn = false
                @Suppress("DEPRECATION")
                audioManager.isSpeakerphoneOn = false
            }
            audioManager.mode = previousMode
            focusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
            focusRequest = null
        } catch (e: Exception) {
            Log.e(TAG, "Error releasing car audio routing", e)
        } finally {
            routingActive = false
        }
    }

    companion object {
        private const val TAG = "CarAudio"
    }
}
