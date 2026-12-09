package com.aom.auroravisualiser.media

import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.service.notification.NotificationListenerService

data class TrackInfo(val title: String, val artist: String)

class NowPlayingListenerService : NotificationListenerService() {

    private var sessionManager: MediaSessionManager? = null
    private val activeCallbacks = mutableMapOf<String, MediaController.Callback>()

    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
        attachToControllers(controllers)
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        try {
            val mgr = getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
            sessionManager = mgr
            val cn = ComponentName(this, NowPlayingListenerService::class.java)
            mgr.addOnActiveSessionsChangedListener(sessionsListener, cn)
            attachToControllers(mgr.getActiveSessions(cn))
        } catch (_: Exception) {
        }
    }

    override fun onListenerDisconnected() {
        try {
            sessionManager?.removeOnActiveSessionsChangedListener(sessionsListener)
        } catch (_: Exception) {
        }
        super.onListenerDisconnected()
    }

    private fun attachToControllers(controllers: List<MediaController>?) {
        if (controllers.isNullOrEmpty()) return
        for (controller in controllers) {
            val pkg = controller.packageName ?: continue
            if (!activeCallbacks.containsKey(pkg)) {
                val cb = object : MediaController.Callback() {
                    override fun onMetadataChanged(metadata: MediaMetadata?) {
                        publishMetadata(metadata)
                    }

                    override fun onPlaybackStateChanged(state: PlaybackState?) {
                        if (state?.state == PlaybackState.STATE_PLAYING) {
                            publishMetadata(controller.metadata)
                        }
                    }
                }
                controller.registerCallback(cb)
                activeCallbacks[pkg] = cb
            }
            if (controller.playbackState?.state == PlaybackState.STATE_PLAYING || controller.metadata != null) {
                publishMetadata(controller.metadata)
            }
        }
    }

    private fun publishMetadata(metadata: MediaMetadata?) {
        if (metadata == null) return
        val title = metadata.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: metadata.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
            ?: return
        val artist = metadata.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: metadata.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: metadata.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
            ?: ""

        if (title.isNotBlank()) {
            NowPlayingBus.updateTrack(TrackInfo(title.trim(), artist.trim()))
        }
    }
}

object NowPlayingBus {
    @Volatile var currentTrack: TrackInfo? = null
    @Volatile var listener: ((TrackInfo) -> Unit)? = null

    fun updateTrack(track: TrackInfo) {
        if (track == currentTrack) return
        currentTrack = track
        listener?.invoke(track)
    }
}
