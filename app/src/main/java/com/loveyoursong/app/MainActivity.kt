package com.loveyoursong.app

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.loveyoursong.app.playback.PlaybackEngine
import com.loveyoursong.app.playback.PlaybackService
import com.loveyoursong.app.ui.AppRoot
import com.loveyoursong.app.ui.AppTheme
import com.loveyoursong.app.ui.C
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val controller: AppController get() = (application as LoveYourSongApp).controller
    private var mediaControllerFuture: ListenableFuture<MediaController>? = null
    private var mediaController: MediaController? = null
    private var askedNotifications = false

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        setContent {
            AppTheme {
                Box(Modifier.fillMaxSize().background(C.Bg)) {
                    Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                        AppRoot(controller)
                    }
                }
            }
        }
        if (savedInstanceState == null) handleIncomingIntent(intent)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                controller.engine.events.collect { event ->
                    if (event is PlaybackEngine.PlaybackStartedEvent) maybeAskNotificationPermission()
                }
            }
        }
        // Modo handsfree: a flag de "manter tela acesa" só existe enquanto a Activity
        // está em primeiro plano (RESUMED). Ao sair do app, ela é removida na hora.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                try {
                    controller.handsFree.collect { enabled -> applyKeepScreenOn(enabled) }
                } finally {
                    applyKeepScreenOn(false)
                }
            }
        }
    }

    /** FLAG_KEEP_SCREEN_ON vale só para a janela do app; não altera o tempo de tela do celular. */
    private fun applyKeepScreenOn(enabled: Boolean) {
        if (enabled) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    override fun onPause() {
        super.onPause()
        // Garantia extra: ao deixar o primeiro plano, o celular volta ao comportamento normal.
        applyKeepScreenOn(false)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        when (intent.action) {
            Intent.ACTION_VIEW -> {
                val data = intent.data ?: return
                if (looksLikeLrc(data, intent.type)) controller.handleOpenLrc(data)
                else controller.handleOpenWith(data)
            }
            Intent.ACTION_SEND -> {
                val uris = streamUris(intent)
                if (uris.size > 1) controller.handleOpenMultiple(uris)
                else uris.firstOrNull()?.let { controller.handleOpenWith(it) }
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val uris = streamUris(intent)
                if (uris.isNotEmpty()) controller.handleOpenMultiple(uris)
            }
            ACTION_SHUFFLE -> controller.playShuffleAll()
            ACTION_FAVORITES -> controller.goFavorites()
            ACTION_NOTIFICATION_OPEN -> controller.openNowPlayingFromNotification()
            ACTION_NOW_PLAYING, ACTION_WIDGET_OPEN -> controller.openNowPlayingFromShortcut()
        }
    }

    private fun looksLikeLrc(uri: android.net.Uri, mime: String?): Boolean {
        val path = uri.lastPathSegment.orEmpty()
        if (path.endsWith(".lrc", ignoreCase = true)) return true
        val display = runCatching {
            contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull().orEmpty()
        if (display.endsWith(".lrc", ignoreCase = true)) return true
        return mime in setOf("text/x-lrc", "application/x-lrc", "audio/x-lrc")
    }

    @Suppress("DEPRECATION")
    private fun streamUris(intent: Intent): List<android.net.Uri> {
        val list = ArrayList<android.net.Uri>()
        if (intent.action == Intent.ACTION_SEND_MULTIPLE) {
            intent.getParcelableArrayListExtra<android.net.Uri>(Intent.EXTRA_STREAM)?.let { list.addAll(it) }
        } else {
            intent.getParcelableExtra<android.net.Uri>(Intent.EXTRA_STREAM)?.let { list.add(it) }
        }
        if (list.isEmpty()) {
            val clip = intent.clipData
            if (clip != null) {
                for (i in 0 until clip.itemCount) clip.getItemAt(i).uri?.let { list.add(it) }
            }
        }
        if (list.isEmpty()) intent.data?.let { list.add(it) }
        return list.filterNotNull()
    }

    override fun onStart() {
        super.onStart()
        connectMediaController()
    }

    /** Mantém uma sessão de controle ligada ao PlaybackService (notificação e fones). */
    private fun connectMediaController() {
        if (mediaControllerFuture != null) return
        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        val future = MediaController.Builder(this, token).buildAsync()
        mediaControllerFuture = future
        future.addListener(
            {
                val connected = runCatching { future.get() }.getOrNull()
                if (connected == null) return@addListener
                if (mediaControllerFuture === future) {
                    mediaController = connected
                } else {
                    // A Activity já tinha parado enquanto conectava: descarta.
                    runCatching { connected.release() }
                }
            },
            ContextCompat.getMainExecutor(this),
        )
    }

    private fun maybeAskNotificationPermission() {
        if (Build.VERSION.SDK_INT < 33 || askedNotifications) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return
        askedNotifications = true
        runCatching { requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQUEST_NOTIFICATIONS) }
    }

    override fun onStop() {
        super.onStop()
        controller.flush()
        val pending = mediaControllerFuture
        mediaControllerFuture = null
        if (pending != null && !pending.isDone) runCatching { pending.cancel(true) }
        mediaController?.release()
        mediaController = null
    }

    companion object {
        private const val REQUEST_NOTIFICATIONS = 1001
        const val ACTION_SHUFFLE = "com.loveyoursong.app.action.SHUFFLE"
        const val ACTION_FAVORITES = "com.loveyoursong.app.action.FAVORITES"
        const val ACTION_NOW_PLAYING = "com.loveyoursong.app.action.NOW_PLAYING"
        const val ACTION_WIDGET_OPEN = "com.loveyoursong.app.action.WIDGET_OPEN"
        const val ACTION_NOTIFICATION_OPEN = "com.loveyoursong.app.action.NOTIFICATION_OPEN"
    }
}
