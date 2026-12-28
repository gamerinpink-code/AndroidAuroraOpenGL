package com.aom.auroravisualiser.media

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import java.net.URL
import java.util.concurrent.Executors

class NowPlayingListenerService : NotificationListenerService(), NowPlayingBus.MediaCommandHandler {

    private var sessionManager: MediaSessionManager? = null
    private var activeController: MediaController? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private val artExecutor = Executors.newSingleThreadExecutor()

    private val sessionListener = MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
        bindBestController(controllers)
    }

    private val controllerCallback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) {
            extractAndPublish(metadata)
        }

        override fun onPlaybackStateChanged(state: PlaybackState?) {
            publishPlaybackState(state)
            if (state?.state == PlaybackState.STATE_PLAYING) {
                extractAndPublish(activeController?.metadata)
            }
        }

        override fun onSessionDestroyed() {
            activeController = null
            NowPlayingBus.publishPlaybackState(false)
            rebindActiveSessions()
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        NowPlayingBus.commandHandler = this
        try {
            sessionManager = getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
            val cn = ComponentName(this, NowPlayingListenerService::class.java)
            sessionManager?.addOnActiveSessionsChangedListener(sessionListener, cn)
            bindBestController(sessionManager?.getActiveSessions(cn))
        } catch (_: Exception) {
        }
    }

    override fun onListenerDisconnected() {
        NowPlayingBus.clearCommandHandler(this)
        NowPlayingBus.publishPlaybackState(false)
        try {
            sessionManager?.removeOnActiveSessionsChangedListener(sessionListener)
            activeController?.unregisterCallback(controllerCallback)
        } catch (_: Exception) {
        }
        activeController = null
        super.onListenerDisconnected()
    }

    override fun onDestroy() {
        NowPlayingBus.clearCommandHandler(this)
        try {
            sessionManager?.removeOnActiveSessionsChangedListener(sessionListener)
            activeController?.unregisterCallback(controllerCallback)
        } catch (_: Exception) {
        }
        activeController = null
        artExecutor.shutdownNow()
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        // Re-check active sessions whenever a media notification updates (Spotify/Kodi/YouTube Music)
        rebindActiveSessions()
    }

    override fun togglePlayPause() {
        mainHandler.post {
            val controller = resolveController() ?: return@post
            try {
                val st = controller.playbackState?.state
                if (st == PlaybackState.STATE_PLAYING || st == PlaybackState.STATE_BUFFERING) {
                    controller.transportControls.pause()
                    NowPlayingBus.publishPlaybackState(false)
                } else {
                    controller.transportControls.play()
                    NowPlayingBus.publishPlaybackState(true)
                }
            } catch (_: Exception) {
            }
        }
    }

    override fun skipNext() {
        mainHandler.post {
            val controller = resolveController() ?: return@post
            try {
                controller.transportControls.skipToNext()
            } catch (_: Exception) {
            }
        }
    }

    override fun skipPrevious() {
        mainHandler.post {
            val controller = resolveController() ?: return@post
            try {
                controller.transportControls.skipToPrevious()
            } catch (_: Exception) {
            }
        }
    }

    private fun rebindActiveSessions() {
        try {
            val cn = ComponentName(this, NowPlayingListenerService::class.java)
            bindBestController(sessionManager?.getActiveSessions(cn))
        } catch (_: Exception) {
        }
    }

    private fun resolveController(): MediaController? {
        activeController?.let { return it }
        rebindActiveSessions()
        return activeController
    }

    private fun publishPlaybackState(state: PlaybackState?) {
        val s = state?.state
        val playing = s == PlaybackState.STATE_PLAYING || s == PlaybackState.STATE_BUFFERING
        NowPlayingBus.publishPlaybackState(playing)
    }

    private fun bindBestController(controllers: List<MediaController>?) {
        if (controllers.isNullOrEmpty()) {
            try {
                activeController?.unregisterCallback(controllerCallback)
            } catch (_: Exception) {
            }
            activeController = null
            NowPlayingBus.publishPlaybackState(false)
            return
        }
        val chosen = controllers.firstOrNull {
            it.playbackState?.state == PlaybackState.STATE_PLAYING
        } ?: controllers.first()

        if (activeController?.sessionToken != chosen.sessionToken) {
            try {
                activeController?.unregisterCallback(controllerCallback)
            } catch (_: Exception) {
            }
            activeController = chosen
            chosen.registerCallback(controllerCallback, mainHandler)
        }
        publishPlaybackState(chosen.playbackState)
        extractAndPublish(chosen.metadata)
    }

    private fun extractAndPublish(metadata: MediaMetadata?) {
        if (metadata == null) return
        val title = metadata.getString(MediaMetadata.METADATA_KEY_TITLE)?.trim().orEmpty()
        if (title.isBlank()) return

        val artist = (
            metadata.getString(MediaMetadata.METADATA_KEY_ARTIST)
                ?: metadata.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
                ?: metadata.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
        )?.trim().orEmpty()

        val album = metadata.getString(MediaMetadata.METADATA_KEY_ALBUM)?.trim().orEmpty()

        // 1. Direct embedded Bitmap (Spotify, Poweramp, local players)
        val rawBmp = metadata.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: metadata.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: metadata.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)

        if (rawBmp != null) {
            val scaled = scaleBitmap(rawBmp, 160)
            NowPlayingBus.publish(TrackInfo(title, artist, album, scaled))
            return
        }

        // Publish text immediately so there is zero delay while URI artwork loads
        NowPlayingBus.publish(TrackInfo(title, artist, album, null))

        // 2. Fallback URI artwork (Kodi, YouTube Music, Plex, streaming apps)
        val uriStr = metadata.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI)
            ?: metadata.getString(MediaMetadata.METADATA_KEY_ART_URI)
            ?: metadata.getString(MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI)

        if (!uriStr.isNullOrBlank()) {
            artExecutor.execute {
                val bmp = loadBitmapFromUri(uriStr)
                if (bmp != null) {
                    val scaled = scaleBitmap(bmp, 160)
                    mainHandler.post {
                        NowPlayingBus.publish(TrackInfo(title, artist, album, scaled))
                    }
                }
            }
        }
    }

    private fun loadBitmapFromUri(uriStr: String): Bitmap? {
        return try {
            val uri = Uri.parse(uriStr)
            when (uri.scheme?.lowercase()) {
                "content", "file" -> contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it)
                }
                "http", "https" -> URL(uriStr).openStream().use {
                    BitmapFactory.decodeStream(it)
                }
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun scaleBitmap(src: Bitmap, maxDim: Int): Bitmap {
        val w = src.width
        val h = src.height
        if (w <= maxDim && h <= maxDim) return src
        val scale = maxDim.toFloat() / maxOf(w, h)
        return Bitmap.createScaledBitmap(
            src,
            (w * scale).toInt().coerceAtLeast(1),
            (h * scale).toInt().coerceAtLeast(1),
            true
        )
    }
}
