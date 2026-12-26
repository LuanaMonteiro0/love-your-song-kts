package com.loveyoursong.app.playback

import android.app.PendingIntent
import android.content.Intent
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.loveyoursong.app.LoveYourSongApp
import com.loveyoursong.app.MainActivity
import com.loveyoursong.app.R
import com.loveyoursong.app.ToastKind

/**
 * Serviço de reprodução em segundo plano com notificação (Media3 MediaSessionService).
 * Usa o mesmo ExoPlayer do PlaybackEngine e expõe a fila própria nos comandos de
 * próximo/anterior, inclusive em fones de ouvido e na tela de bloqueio.
 *
 * A notificação ganha duas ações extras: Favoritar (alterna a música atual) e Handsfree
 * (alterna o modo tela sempre ativa, que só vale com o app em primeiro plano).
 */
class PlaybackService : MediaSessionService() {

    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val app = application as LoveYourSongApp
        val engine = app.controller.engine
        session = MediaSession.Builder(this, QueuePlayer(engine))
            .setSessionActivity(openAppIntent())
            .setCallback(object : MediaSession.Callback {
                @OptIn(UnstableApi::class)
                override fun onConnect(
                    session: MediaSession,
                    controller: MediaSession.ControllerInfo,
                ): MediaSession.ConnectionResult {
                    val commands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
                        .add(SessionCommand(ACTION_FAVORITE, Bundle.EMPTY))
                        .add(SessionCommand(ACTION_HANDSFREE, Bundle.EMPTY))
                        .build()
                    return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                        .setAvailableSessionCommands(commands)
                        .setCustomLayout(buildNotificationButtons())
                        .build()
                }

                override fun onCustomCommand(
                    session: MediaSession,
                    controller: MediaSession.ControllerInfo,
                    customCommand: SessionCommand,
                    args: Bundle,
                ): ListenableFuture<SessionResult> {
                    val controller = (application as LoveYourSongApp).controller
                    when (customCommand.customAction) {
                        ACTION_FAVORITE -> {
                            val track = controller.engine.state.value.track
                            if (track != null) controller.toggleFavorite(track)
                            else controller.toast("Nada tocando no momento.", ToastKind.INFO)
                        }
                        ACTION_HANDSFREE -> controller.toggleHandsFree()
                    }
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }
            })
            .build()
    }

    /** Toque no corpo da notificação abre o app e leva ao player, como nos demais reprodutores. */
    private fun openAppIntent(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java).apply {
            action = MainActivity.ACTION_NOTIFICATION_OPEN
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        return PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun buildNotificationButtons(): List<CommandButton> = listOf(
        CommandButton.Builder()
            .setSessionCommand(SessionCommand(ACTION_FAVORITE, Bundle.EMPTY))
            .setIconResId(R.drawable.ic_notif_favorite)
            .setDisplayName("Favoritar")
            .build(),
        CommandButton.Builder()
            .setSessionCommand(SessionCommand(ACTION_HANDSFREE, Bundle.EMPTY))
            .setIconResId(R.drawable.ic_notif_handsfree)
            .setDisplayName("Handsfree")
            .build(),
    )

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

    companion object {
        private const val ACTION_FAVORITE = "com.loveyoursong.app.action.NOTIFICATION_FAVORITE"
        private const val ACTION_HANDSFREE = "com.loveyoursong.app.action.NOTIFICATION_HANDSFREE"
    }
}
