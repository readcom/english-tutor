package eu.readcom.englishtutor.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Looper
import android.util.Log
import androidx.annotation.OptIn
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import eu.readcom.englishtutor.EnglishTutorApp
import eu.readcom.englishtutor.MainActivity
import eu.readcom.englishtutor.gemini.TutorPrompts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Foreground Service + Android Auto MediaLibraryService.
 * Na displeji Android Auto zobrazí seznam konverzačních témat a ovládání tlačítky na volantu:
 * - Play / Pause: Spustit / Ukončit a analyzovat lekci
 * - Previous: Vysvětli mi poslední chybu česky
 * - Next: Přepni na další podtéma
 */
@OptIn(UnstableApi::class)
class DriveAutoMediaService : MediaLibraryService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var mediaLibrarySession: MediaLibrarySession? = null
    private lateinit var bridgePlayer: TutorBridgePlayer

    private val controller: TutorSessionController
        get() = (application as EnglishTutorApp).sessionController

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()

        bridgePlayer = TutorBridgePlayer(Looper.getMainLooper(), controller)

        val callback = object : MediaLibrarySession.Callback {
            override fun onGetLibraryRoot(
                session: MediaLibrarySession,
                browser: MediaSession.ControllerInfo,
                params: LibraryParams?
            ): ListenableFuture<LibraryResult<MediaItem>> {
                val rootItem = MediaItem.Builder()
                    .setMediaId(ROOT_ID)
                    .setMediaMetadata(
                        MediaMetadata.Builder()
                            .setTitle("English Tutor")
                            .setIsBrowsable(true)
                            .setIsPlayable(false)
                            .build()
                    )
                    .build()
                return Futures.immediateFuture(LibraryResult.ofItem(rootItem, params))
            }

            override fun onGetChildren(
                session: MediaLibrarySession,
                browser: MediaSession.ControllerInfo,
                parentId: String,
                page: Int,
                pageSize: Int,
                params: LibraryParams?
            ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
                if (parentId != ROOT_ID) {
                    return Futures.immediateFuture(LibraryResult.ofItemList(ImmutableList.of(), params))
                }
                val items = TutorPrompts.DEFAULT_SCENARIOS.mapIndexed { idx, title ->
                    MediaItem.Builder()
                        .setMediaId("$SCENARIO_PREFIX$idx")
                        .setMediaMetadata(
                            MediaMetadata.Builder()
                                .setTitle(title)
                                .setArtist("English Tutor • Voice Coach")
                                .setIsBrowsable(false)
                                .setIsPlayable(true)
                                .build()
                        )
                        .build()
                }
                return Futures.immediateFuture(
                    LibraryResult.ofItemList(ImmutableList.copyOf(items), params)
                )
            }

            override fun onAddMediaItems(
                mediaSession: MediaSession,
                controllerInfo: MediaSession.ControllerInfo,
                mediaItems: MutableList<MediaItem>
            ): ListenableFuture<MutableList<MediaItem>> {
                val selectedId = mediaItems.firstOrNull()?.mediaId.orEmpty()
                if (selectedId.startsWith(SCENARIO_PREFIX)) {
                    val idx = selectedId.removePrefix(SCENARIO_PREFIX).toIntOrNull()
                    val scenario = idx?.let { TutorPrompts.DEFAULT_SCENARIOS.getOrNull(it) }
                    if (scenario != null) {
                        controller.startSession(overrideScenario = scenario)
                    }
                }
                return Futures.immediateFuture(mediaItems)
            }
        }

        mediaLibrarySession = MediaLibrarySession.Builder(this, bridgePlayer, callback).build()

        serviceScope.launch {
            controller.state.collect { uiState ->
                bridgePlayer.syncState(uiState)
                if (uiState.phase == SessionPhase.ACTIVE || uiState.phase == SessionPhase.CONNECTING) {
                    safeStartForeground(uiState)
                } else {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_START_FOREGROUND) {
            safeStartForeground(controller.state.value)
        }
        return super.onStartCommand(intent, flags, startId)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? {
        return mediaLibrarySession
    }

    override fun onDestroy() {
        val phase = controller.state.value.phase
        if (phase == SessionPhase.ACTIVE || phase == SessionPhase.CONNECTING) {
            controller.stopAndAnalyzeSession()
        }
        serviceScope.cancel()
        mediaLibrarySession?.release()
        mediaLibrarySession = null
        super.onDestroy()
    }

    private fun safeStartForeground(uiState: TutorUiState) {
        try {
            startForeground(NOTIFICATION_ID, buildNotification(uiState))
        } catch (e: Exception) {
            Log.e(TAG, "Unable to start foreground service", e)
        }
    }

    private fun ensureNotificationChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "English Tutor Hlasová lekce",
            NotificationManager.IMPORTANCE_LOW
        )
        nm.createNotificationChannel(channel)
    }

    private fun buildNotification(uiState: TutorUiState): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("English Tutor • ${uiState.scenario}")
            .setContentText(uiState.statusText)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .build()
    }

    /**
     * Most mezi Media3 / Android Auto ovládáním na volantu a TutorSessionControllerem.
     */
    private class TutorBridgePlayer(
        looper: Looper,
        private val controller: TutorSessionController
    ) : SimpleBasePlayer(looper) {

        private var latestUiState: TutorUiState = controller.state.value

        fun syncState(uiState: TutorUiState) {
            latestUiState = uiState
            invalidateState()
        }

        override fun getState(): State {
            val isPlaying = latestUiState.phase == SessionPhase.ACTIVE ||
                latestUiState.phase == SessionPhase.CONNECTING
            val commands = Player.Commands.Builder()
                .addAll(
                    Player.COMMAND_PLAY_PAUSE,
                    Player.COMMAND_STOP,
                    Player.COMMAND_PREPARE,
                    Player.COMMAND_SET_MEDIA_ITEM,
                    Player.COMMAND_CHANGE_MEDIA_ITEMS,
                    Player.COMMAND_SEEK_TO_NEXT,
                    Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                    Player.COMMAND_SEEK_TO_PREVIOUS,
                    Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
                    Player.COMMAND_GET_CURRENT_MEDIA_ITEM,
                    Player.COMMAND_GET_TIMELINE,
                    Player.COMMAND_GET_METADATA
                )
                .build()

            val prevActionItem = MediaItemData.Builder("action_prev")
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle("Vysvětlit chybu česky")
                        .setArtist("English Tutor")
                        .setIsPlayable(true)
                        .build()
                )
                .build()

            val currentItem = MediaItemData.Builder("current_session")
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(latestUiState.scenario)
                        .setArtist(latestUiState.statusText)
                        .setIsPlayable(true)
                        .build()
                )
                .build()

            val nextActionItem = MediaItemData.Builder("action_next")
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle("Další podtéma")
                        .setArtist("English Tutor")
                        .setIsPlayable(true)
                        .build()
                )
                .build()

            return State.Builder()
                .setAvailableCommands(commands)
                .setPlayWhenReady(isPlaying, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
                .setPlaybackState(if (isPlaying) Player.STATE_READY else Player.STATE_IDLE)
                .setPlaylist(listOf(prevActionItem, currentItem, nextActionItem))
                .setCurrentMediaItemIndex(1)
                .build()
        }

        override fun handlePrepare(): ListenableFuture<*> {
            return Futures.immediateVoidFuture()
        }

        override fun handleStop(): ListenableFuture<*> {
            controller.stopAndAnalyzeSession()
            invalidateState()
            return Futures.immediateVoidFuture()
        }

        override fun handleSetMediaItems(
            mediaItems: List<MediaItem>,
            startIndex: Int,
            startPositionMs: Long
        ): ListenableFuture<*> {
            val selectedId = mediaItems.firstOrNull()?.mediaId.orEmpty()
            if (selectedId.startsWith(SCENARIO_PREFIX)) {
                val idx = selectedId.removePrefix(SCENARIO_PREFIX).toIntOrNull()
                val scenario = idx?.let { TutorPrompts.DEFAULT_SCENARIOS.getOrNull(it) }
                if (scenario != null) {
                    controller.selectScenario(scenario)
                }
            }
            invalidateState()
            return Futures.immediateVoidFuture()
        }

        override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
            if (playWhenReady) {
                controller.startSession()
            } else {
                controller.stopAndAnalyzeSession()
            }
            invalidateState()
            return Futures.immediateVoidFuture()
        }

        override fun handleSeek(
            mediaItemIndex: Int,
            positionMs: Long,
            seekCommand: Int
        ): ListenableFuture<*> {
            when (seekCommand) {
                Player.COMMAND_SEEK_TO_PREVIOUS,
                Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM -> controller.requestExplainLastMistake()
                Player.COMMAND_SEEK_TO_NEXT,
                Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM -> controller.requestNextTopic()
                else -> {
                    if (mediaItemIndex == 0) {
                        controller.requestExplainLastMistake()
                    } else if (mediaItemIndex == 2) {
                        controller.requestNextTopic()
                    }
                }
            }
            invalidateState()
            return Futures.immediateVoidFuture()
        }
    }

    companion object {
        private const val TAG = "DriveAutoMediaService"
        private const val ROOT_ID = "englishtutor_root"
        private const val SCENARIO_PREFIX = "scenario_"
        private const val CHANNEL_ID = "englishtutor_voice_channel"
        private const val NOTIFICATION_ID = 4201
        private const val ACTION_START_FOREGROUND = "eu.readcom.englishtutor.START_FOREGROUND"

        fun startForegroundSession(context: Context) {
            val intent = Intent(context, DriveAutoMediaService::class.java).apply {
                action = ACTION_START_FOREGROUND
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ContextCompat.startForegroundService(context, intent)
            } else {
                context.startService(intent)
            }
        }
    }
}
