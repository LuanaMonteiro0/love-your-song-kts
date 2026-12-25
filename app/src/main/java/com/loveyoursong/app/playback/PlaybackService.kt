package com.loveyoursong.app.playback

import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.loveyoursong.app.LoveYourSongApp

/**
 * Serviço de reprodução em segundo plano com notificação (Media3 MediaSessionService).
 * Usa o mesmo ExoPlayer do PlaybackEngine e expõe a fila própria nos comandos de
 * próximo/anterior, inclusive em fones de ouvido e na tela de bloqueio.
 */
class PlaybackService : MediaSessionService() {

    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val engine = (application as LoveYourSongApp).controller.engine
        session = MediaSession.Builder(this, QueuePlayer(engine)).build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val sessionPlayer = session?.player
        if (sessionPlayer == null || !sessionPlayer.playWhenReady || sessionPlayer.mediaItemCount == 0 || sessionPlayer.playbackState == Player.STATE_ENDED) {
            stopSelf()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        session?.release()
        session = null
        super.onDestroy()
    }

    /** Encaminha próximo/anterior para a fila do PlaybackEngine. */
    @OptIn(UnstableApi::class)
    private class QueuePlayer(private val engine: PlaybackEngine) : ForwardingPlayer(engine.player) {

        override fun getAvailableCommands(): Player.Commands {
            val builder = super.getAvailableCommands().buildUpon()
            if (engine.hasNext()) {
                builder.add(Player.COMMAND_SEEK_TO_NEXT)
                builder.add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
            }
            if (engine.hasPrevious()) {
                builder.add(Player.COMMAND_SEEK_TO_PREVIOUS)
                builder.add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
            }
            return builder.build()
        }

        override fun isCommandAvailable(command: Int): Boolean {
            if (command == Player.COMMAND_SEEK_TO_NEXT || command == Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM) {
                return engine.hasNext()
            }
            if (command == Player.COMMAND_SEEK_TO_PREVIOUS || command == Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM) {
                return engine.hasPrevious()
            }
            return super.isCommandAvailable(command)
        }

        override fun seekToNext() {
            engine.next(manual = true)
        }

        override fun seekToNextMediaItem() {
            engine.next(manual = true)
        }

        override fun seekToPrevious() {
            engine.previous()
        }

        override fun seekToPreviousMediaItem() {
            engine.previous()
        }
    }
}
