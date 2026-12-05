package com.example.model

enum class VideoStyle(
    val label: String,
    val tagline: String,
    val promptGuidance: String
) {
    CARTOON(
        label = "Cartoon",
        tagline = "Bold outlines & playful bounce",
        promptGuidance = "Vibrant 2D cartoon animation with expressive character motion, bold silhouettes, and cheerful saturated colors"
    ),
    REALISTIC(
        label = "Realistic",
        tagline = "Natural light & true depth",
        promptGuidance = "Photorealistic live-action look with natural lighting, realistic atmosphere, and grounded camera motion"
    ),
    ANIME(
        label = "Anime",
        tagline = "Dynamic speed lines & cel glow",
        promptGuidance = "High-energy modern anime style with dramatic lighting, cel shading, expressive wind and speed lines"
    ),
    CINEMATIC(
        label = "Cinematic",
        tagline = "Anamorphic framing & film tone",
        promptGuidance = "Widescreen cinema look with dramatic teal-and-amber grading, shallow depth feel, and sweeping camera movement"
    );

    companion object {
        fun fromRaw(raw: String): VideoStyle =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: CINEMATIC
    }
}

enum class VideoDuration(
    val seconds: Int,
    val label: String,
    val sceneCount: Int
) {
    FIVE(5, "5s", 3),
    TEN(10, "10s", 4),
    FIFTEEN(15, "15s", 5);

    companion object {
        fun fromSeconds(seconds: Int): VideoDuration =
            entries.firstOrNull { it.seconds == seconds } ?: FIVE
    }
}

enum class VideoAspectRatio(
    val label: String,
    val platformHint: String,
    val widthPx: Int,
    val heightPx: Int
) {
    RATIO_16_9("16:9", "YouTube", 768, 432),
    RATIO_9_16("9:16", "TikTok & Reels", 432, 768),
    RATIO_1_1("1:1", "Instagram", 576, 576);

    val ratioFloat: Float
        get() = widthPx.toFloat() / heightPx.toFloat()

    companion object {
        fun fromRaw(raw: String): VideoAspectRatio =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: RATIO_16_9
    }
}
