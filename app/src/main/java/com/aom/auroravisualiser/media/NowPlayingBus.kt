package com.aom.auroravisualiser.media

object NowPlayingBus {
    @Volatile
    var currentTrack: TrackInfo? = null

    @Volatile
    var listener: ((TrackInfo) -> Unit)? = null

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
}
