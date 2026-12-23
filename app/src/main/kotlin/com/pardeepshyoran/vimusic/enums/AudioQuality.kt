package com.pardeepshyoran.vimusic.enums

enum class AudioQuality(val displayName: String, val maxBitrateKbps: Int?) {
    Auto("Auto", null),
    High("High (Best)", null),
    Medium("Medium (~128 kbps)", 140),
    Low("Low (~64 kbps)", 72);
}

enum class AudioCodec(val displayName: String) {
    Auto("Auto (Best available)"),
    Opus("Opus (WebM)"),
    M4A("M4A (AAC)");
}

enum class LyricsProviderOrder(val displayName: String) {
    LrcLibFirst("LRCLIB → KuGou"),
    KuGouFirst("KuGou → LRCLIB");
}
