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
        if (savedInstanceState == null) handleViewIntent(intent)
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
        handleViewIntent(intent)
    }

    private fun handleViewIntent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_VIEW) return
        val data = intent.data ?: return
        controller.handleOpenWith(data)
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
    }
}
