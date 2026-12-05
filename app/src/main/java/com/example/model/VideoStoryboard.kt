package com.example.model

import org.json.JSONArray
import org.json.JSONObject

enum class MotionType {
    ZOOM_IN,
    PAN_RIGHT,
    BOUNCE_GROOVE,
    ORBIT_GLOW,
    PULSE_SPEED;

    companion object {
        fun fromRaw(raw: String): MotionType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: ZOOM_IN
    }
}

enum class SubjectMotif {
    DANCING_CAT,
    CITY_SKYLINE,
    NATURE_HORIZON,
    COSMIC_PORTAL,
    ACTION_HERO,
    MUSIC_BEAT;

    companion object {
        fun fromRaw(raw: String): SubjectMotif =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: MUSIC_BEAT
    }
}

data class VideoScene(
    val caption: String,
    val visualCue: String,
    val narrationLine: String,
    val subjectMotif: SubjectMotif,
    val primaryColorHex: String,
    val secondaryColorHex: String,
    val accentColorHex: String,
    val motionType: MotionType,
    val locationLabel: String
)

data class VideoStoryboard(
    val title: String,
    val mood: String,
    val narrationScript: String,
    val scenes: List<VideoScene>
) {
    fun toJsonString(): String {
        val scenesArray = JSONArray()
        scenes.forEach { scene ->
            scenesArray.put(
                JSONObject().apply {
                    put("caption", scene.caption)
                    put("visualCue", scene.visualCue)
                    put("narrationLine", scene.narrationLine)
                    put("subjectMotif", scene.subjectMotif.name)
                    put("primaryColorHex", scene.primaryColorHex)
                    put("secondaryColorHex", scene.secondaryColorHex)
                    put("accentColorHex", scene.accentColorHex)
                    put("motionType", scene.motionType.name)
                    put("locationLabel", scene.locationLabel)
                }
            )
        }
        return JSONObject().apply {
            put("title", title)
            put("mood", mood)
            put("narrationScript", narrationScript)
            put("scenes", scenesArray)
        }.toString()
    }

    companion object {
        fun fromJsonString(jsonString: String): VideoStoryboard? {
            return try {
                val root = JSONObject(jsonString)
                val title = root.optString("title", "AI Video Clip").ifBlank { "AI Video Clip" }
                val mood = root.optString("mood", "Vibrant").ifBlank { "Vibrant" }
                val narrationScript = root.optString("narrationScript", "")
                val scenesArr = root.optJSONArray("scenes") ?: JSONArray()
                val scenes = (0 until scenesArr.length()).mapNotNull { idx ->
                    val obj = scenesArr.optJSONObject(idx) ?: return@mapNotNull null
                    VideoScene(
                        caption = obj.optString("caption", "Scene ${idx + 1}"),
                        visualCue = obj.optString("visualCue", "Dynamic motion frame"),
                        narrationLine = obj.optString("narrationLine", ""),
                        subjectMotif = SubjectMotif.fromRaw(obj.optString("subjectMotif", "MUSIC_BEAT")),
                        primaryColorHex = normalizeHex(obj.optString("primaryColorHex", "#0F172A"), "#0F172A"),
                        secondaryColorHex = normalizeHex(obj.optString("secondaryColorHex", "#1E1B4B"), "#1E1B4B"),
                        accentColorHex = normalizeHex(obj.optString("accentColorHex", "#22D3EE"), "#22D3EE"),
                        motionType = MotionType.fromRaw(obj.optString("motionType", "ZOOM_IN")),
                        locationLabel = obj.optString("locationLabel", "")
                    )
                }
                if (scenes.isEmpty()) return null
                VideoStoryboard(
                    title = title,
                    mood = mood,
                    narrationScript = narrationScript.ifBlank { scenes.joinToString(" ") { it.narrationLine } },
                    scenes = scenes
                )
            } catch (_: Exception) {
                null
            }
        }

        private fun normalizeHex(raw: String, fallback: String): String {
            val cleaned = raw.trim()
            return if (Regex("^#[0-9A-Fa-f]{6}$").matches(cleaned)) cleaned else fallback
        }
    }
}
