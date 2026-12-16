package com.aom.auroravisualiser.media

import android.graphics.Bitmap

data class TrackInfo(
    val title: String,
    val artist: String,
    val album: String = "",
    val albumArt: Bitmap? = null
)
