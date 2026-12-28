package com.aom.auroravisualiser.media

object NowPlayingBus {
    interface MediaCommandHandler {
        fun togglePlayPause()
        fun skipNext()
        fun skipPrevious()
    }

    @Volatile
    var currentTrack: TrackInfo? = null

    @Volatile
    var isPlaying: Boolean = false
        private set

    @Volatile
    var listener: ((TrackInfo) -> Unit)? = null

    @Volatile
    var playbackStateListener: ((Boolean) -> Unit)? = null

    @Volatile
    var commandHandler: MediaCommandHandler? = null

    fun publish(track: TrackInfo) {
        val prev = currentTrack
        // Only trigger banner when title/artist changes OR when album art arrives for the same track
        val sameText = prev != null &&
            prev.title == track.title &&
            prev.artist == track.artist
        if (sameText && (prev?.albumArt != null || track.albumArt == null)) {
            return
        }
        currentTrack = track
        listener?.invoke(track)
    }

    fun publishPlaybackState(playing: Boolean) {
        if (isPlaying == playing) return
        isPlaying = playing
        playbackStateListener?.invoke(playing)
    }

    fun clearCommandHandler(handler: MediaCommandHandler) {
        if (commandHandler === handler) {
            commandHandler = null
        }
    }

    fun togglePlayPause(): Boolean {
        val handler = commandHandler ?: return false
        handler.togglePlayPause()
        return true
    }

    fun skipNext(): Boolean {
        val handler = commandHandler ?: return false
        handler.skipNext()
        return true
    }

    fun skipPrevious(): Boolean {
        val handler = commandHandler ?: return false
        handler.skipPrevious()
        return true
    }
}
