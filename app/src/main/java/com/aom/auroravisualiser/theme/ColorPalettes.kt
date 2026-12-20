package com.aom.auroravisualiser.theme

data class NeonPalette(
    val id: String,
    val name: String,
    val primary: FloatArray,    // RGB 0..1
    val secondary: FloatArray,  // RGB 0..1
    val accent: FloatArray      // RGB 0..1
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is NeonPalette) return false
        return id == other.id &&
            name == other.name &&
            primary.contentEquals(other.primary) &&
            secondary.contentEquals(other.secondary) &&
            accent.contentEquals(other.accent)
    }

    override fun hashCode(): Int {
        var result = id.hashCode()
        result = 31 * result + name.hashCode()
        result = 31 * result + primary.contentHashCode()
        result = 31 * result + secondary.contentHashCode()
        result = 31 * result + accent.contentHashCode()
        return result
    }
}

/**
 * 20 OLED-friendly neon colour palettes designed for pure #000000 black backgrounds.
 * All monochrome / black & white presets have been removed.
 */
object ColorPalettes {

    private fun hex(rgb: Int): FloatArray = floatArrayOf(
        ((rgb shr 16) and 0xFF) / 255f,
        ((rgb shr 8) and 0xFF) / 255f,
        (rgb and 0xFF) / 255f
    )

    val ALL: List<NeonPalette> = listOf(
        NeonPalette("cyber_violet",     "Cyber Violet",      hex(0x9D00FF), hex(0xFF007F), hex(0x00F0FF)),
        NeonPalette("acid_emerald",     "Acid Emerald",      hex(0x00FF66), hex(0x00E5FF), hex(0x00B894)),
        NeonPalette("solar_flare",      "Solar Flare",       hex(0xFF3D00), hex(0xFFB300), hex(0xFF0055)),
        NeonPalette("ice_nova",         "Ice Nova",          hex(0x00BFFF), hex(0x4D4DFF), hex(0x00FFEA)),
        NeonPalette("vaporwave",        "Vaporwave",         hex(0xFF71CE), hex(0x01CDFE), hex(0xB967FF)),
        NeonPalette("toxic_lime",       "Toxic Lime",        hex(0xCCFF00), hex(0x7A00FF), hex(0x00FFAA)),
        NeonPalette("blood_moon",       "Blood Moon",        hex(0xFF002B), hex(0x8B0000), hex(0xFF6A00)),
        NeonPalette("deep_ocean",       "Deep Ocean",        hex(0x0044FF), hex(0x00FFE5), hex(0x6A00F4)),
        NeonPalette("ultraviolet_gold", "Ultraviolet Gold",  hex(0x8A2BE2), hex(0xFFD700), hex(0xFF1493)),
        NeonPalette("plasma_berry",     "Plasma Berry",      hex(0xFF0099), hex(0x8E2DE2), hex(0xFF5E00)),
        NeonPalette("miami_sunset",     "Miami Sunset",      hex(0xFF2E63), hex(0xFF9A00), hex(0x08D9D6)),
        NeonPalette("neon_lotus",       "Neon Lotus",        hex(0xFF66C4), hex(0x5271FF), hex(0xCB6CE6)),
        NeonPalette("radioactive_mint", "Radioactive Mint",  hex(0x39FF14), hex(0x00FFD5), hex(0x008CFF)),
        NeonPalette("magma_core",       "Magma Core",        hex(0xFF1E00), hex(0xFF7B00), hex(0xFFE600)),
        NeonPalette("hyper_indigo",     "Hyper Indigo",      hex(0x5A00FF), hex(0xFF00C8), hex(0x00B7FF)),
        NeonPalette("cosmic_orchid",    "Cosmic Orchid",     hex(0xDA00FF), hex(0xFF4D8D), hex(0x4DFFFF)),
        NeonPalette("electric_peach",   "Electric Peach",    hex(0xFF6B6B), hex(0xFFA502), hex(0xA29BFE)),
        NeonPalette("laser_jade",       "Laser Jade",        hex(0x00FFA3), hex(0x00B8FF), hex(0x7000FF)),
        NeonPalette("cyber_cherry",     "Cyber Cherry",      hex(0xFF005C), hex(0xFF4D00), hex(0xB400FF)),
        NeonPalette("synth_lagoon",     "Synth Lagoon",      hex(0x00F5D4), hex(0x00BBF9), hex(0xF15BB5))
    )
}
