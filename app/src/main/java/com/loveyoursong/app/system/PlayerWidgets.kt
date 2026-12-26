package com.loveyoursong.app.system

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.widget.RemoteViews
import com.loveyoursong.app.AppController
import com.loveyoursong.app.LoveYourSongApp
import com.loveyoursong.app.MainActivity
import com.loveyoursong.app.R
import com.loveyoursong.app.core.Track

/**
 * Widgets de tela inicial: um compacto (4×1, capa + título + play/pause) e um médio
 * (4×2, capa + textos + anterior/play/próxima). Atualizam quando a faixa ou o estado de
 * reprodução mudam e usam transmissões explícitas para controlar o player.
 */
object PlayerWidgets {

    const val ACTION_TOGGLE = "com.loveyoursong.app.widget.TOGGLE"
    const val ACTION_NEXT = "com.loveyoursong.app.widget.NEXT"
    const val ACTION_PREVIOUS = "com.loveyoursong.app.widget.PREVIOUS"

    fun requestUpdate(context: Context, controller: AppController? = null) {
        val appContext = context.applicationContext
        val app = appContext as? LoveYourSongApp ?: return
        val ctrl = controller ?: app.controllerOrNull() ?: return
        val manager = AppWidgetManager.getInstance(appContext)
        val smallComponent = ComponentName(appContext, SmallPlayerWidgetProvider::class.java)
        val mediumComponent = ComponentName(appContext, MediumPlayerWidgetProvider::class.java)
        val smallIds = manager.getAppWidgetIds(smallComponent)
        val mediumIds = manager.getAppWidgetIds(mediumComponent)
        if (smallIds.isEmpty() && mediumIds.isEmpty()) return

        val state = ctrl.engine.state.value
        val track = state.track
        Thread {
            runCatching {
                val cover = track?.let { t ->
                    runCatching {
                        synchronized(ctrl.covers) { ctrl.covers.cover(t, 240) }
                    }.getOrNull()
                }
                if (smallIds.isNotEmpty()) {
                    manager.updateAppWidget(smallIds, buildViews(appContext, R.layout.widget_small, track, cover, state.isPlaying, medium = false))
                }
                if (mediumIds.isNotEmpty()) {
                    manager.updateAppWidget(mediumIds, buildViews(appContext, R.layout.widget_medium, track, cover, state.isPlaying, medium = true))
                }
            }
        }.start()
    }

    private fun buildViews(
        context: Context,
        layoutId: Int,
        track: Track?,
        cover: Bitmap?,
        isPlaying: Boolean,
        medium: Boolean,
    ): RemoteViews {
        val views = RemoteViews(context.packageName, layoutId)
        val openIntent = Intent(context, MainActivity::class.java).apply {
            action = MainActivity.ACTION_WIDGET_OPEN
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val openPending = PendingIntent.getActivity(
            context, 100, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val togglePending = actionPending(context, ACTION_TOGGLE, 201)
        views.setOnClickPendingIntent(R.id.widget_root, openPending)
        views.setOnClickPendingIntent(R.id.widget_play, togglePending)
        views.setImageViewResource(R.id.widget_play, if (isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play)

        if (cover != null) views.setImageViewBitmap(R.id.widget_cover, cover)
        else views.setImageViewResource(R.id.widget_cover, R.drawable.ic_widget_cover)

        if (track == null) {
            views.setTextViewText(R.id.widget_title, "Love Your Song")
            views.setTextViewText(R.id.widget_artist, "Escolha uma música no app")
        } else {
            views.setTextViewText(R.id.widget_title, track.title.ifBlank { track.fileNameFallback() })
            views.setTextViewText(R.id.widget_artist, track.artist.ifBlank { "Sem artista" })
        }
        if (medium) {
            views.setOnClickPendingIntent(R.id.widget_prev, actionPending(context, ACTION_PREVIOUS, 203))
            views.setOnClickPendingIntent(R.id.widget_next, actionPending(context, ACTION_NEXT, 202))
        }
        return views
    }

    private fun Track.fileNameFallback(): String = path.substringAfterLast('/').substringAfterLast(':').substringBeforeLast('.')

    private fun actionPending(context: Context, action: String, requestCode: Int): PendingIntent {
        val intent = Intent(context, SmallPlayerWidgetProvider::class.java).setAction(action)
        return PendingIntent.getBroadcast(
            context, requestCode, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}

/** Base dos dois widgets: trata os botões de controle e delega o desenho ao objeto PlayerWidgets. */
abstract class BasePlayerWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        PlayerWidgets.requestUpdate(context)
    }

    override fun onEnabled(context: Context) {
        PlayerWidgets.requestUpdate(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? LoveYourSongApp
        if (app != null) {
            when (intent.action) {
                PlayerWidgets.ACTION_TOGGLE -> app.controller.engine.togglePlayPause()
                PlayerWidgets.ACTION_NEXT -> app.controller.engine.next()
                PlayerWidgets.ACTION_PREVIOUS -> app.controller.engine.previous()
            }
            if (intent.action in setOf(PlayerWidgets.ACTION_TOGGLE, PlayerWidgets.ACTION_NEXT, PlayerWidgets.ACTION_PREVIOUS)) {
                PlayerWidgets.requestUpdate(context)
            }
        }
        super.onReceive(context, intent)
    }
}

class SmallPlayerWidgetProvider : BasePlayerWidgetProvider()

class MediumPlayerWidgetProvider : BasePlayerWidgetProvider()
