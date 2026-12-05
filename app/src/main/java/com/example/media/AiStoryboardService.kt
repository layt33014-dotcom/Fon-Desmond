package com.example.media

import android.util.Log
import com.example.model.MotionType
import com.example.model.SubjectMotif
import com.example.model.VideoAspectRatio
import com.example.model.VideoDuration
import com.example.model.VideoScene
import com.example.model.VideoStoryboard
import com.example.model.VideoStyle
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "AiStoryboardService"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

class AiStoryboardService {

    private val sceneSchema = Schema.obj(
        properties = mapOf(
            "caption" to Schema.string(description = "Short punchy on-screen caption under 48 characters"),
            "visualCue" to Schema.string(description = "Brief visual action description for this scene"),
            "narrationLine" to Schema.string(description = "Natural 1-sentence voiceover line for this scene"),
            "subjectMotif" to Schema.enumeration(
                values = SubjectMotif.entries.map { it.name },
                description = "Primary animated visual motif matching the scene subject"
            ),
            "primaryColorHex" to Schema.string(description = "6-digit hex background color like #1A103D"),
            "secondaryColorHex" to Schema.string(description = "6-digit hex secondary gradient color like #3B0764"),
            "accentColorHex" to Schema.string(description = "6-digit hex bright accent color like #22D3EE"),
            "motionType" to Schema.enumeration(
                values = MotionType.entries.map { it.name },
                description = "Camera and subject motion preset"
            ),
            "locationLabel" to Schema.string(description = "Optional short location or setting tag like Bamenda or Tokyo, empty if none")
        ),
        optionalProperties = listOf("locationLabel")
    )

    private val storyboardSchema = Schema.obj(
        properties = mapOf(
            "title" to Schema.string(description = "Catchy 2-5 word title for the video"),
            "mood" to Schema.string(description = "1-2 word mood label like Joyful Groove or Neon Noir"),
            "narrationScript" to Schema.string(description = "Combined smooth voiceover script across all scenes"),
            "scenes" to Schema.array(
                items = sceneSchema,
                description = "Ordered list of visual storyboard scenes"
            )
        )
    )

    private fun storyboardConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = storyboardSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = storyboardConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = storyboardConfig(ThinkingLevel.MINIMAL)
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    suspend fun generateStoryboard(
        userPrompt: String,
        style: VideoStyle,
        duration: VideoDuration,
        aspectRatio: VideoAspectRatio,
        onStreamChunk: (Int) -> Unit = {}
    ): VideoStoryboard {
        val cleanPrompt = userPrompt.trim()
        val sceneCount = duration.sceneCount
        val directorPrompt = buildString {
            appendLine("You are an award-winning short-form AI video director.")
            appendLine("Create a vivid $sceneCount-scene animated video storyboard for this idea:")
            appendLine("Idea: \"$cleanPrompt\"")
            appendLine("Visual Style: ${style.label} (${style.promptGuidance})")
            appendLine("Target Length: ${duration.seconds} seconds ($sceneCount scenes)")
            appendLine("Aspect Ratio: ${aspectRatio.label} (${aspectRatio.platformHint})")
            appendLine()
            appendLine("Rules:")
            appendLine("- Generate exactly $sceneCount scenes.")
            appendLine("- Choose subjectMotif accurately from: DANCING_CAT, CITY_SKYLINE, NATURE_HORIZON, COSMIC_PORTAL, ACTION_HERO, MUSIC_BEAT.")
            appendLine("- If the idea mentions a cat or animal dancing, use DANCING_CAT for the hero scenes.")
            appendLine("- If the idea mentions a place name (like Bamenda, Tokyo, Lagos, Paris), include it in locationLabel.")
            appendLine("- Keep each caption concise (under 48 chars) and each narrationLine natural to speak in ~${(duration.seconds / sceneCount).coerceAtLeast(2)}s.")
            appendLine("- Use rich, high-contrast 6-digit hex colors (#RRGGBB) suited to ${style.label} style.")
        }

        val jsonText = runWithFallback { model ->
            val buffer = StringBuilder()
            var chunkCount = 0
            model.generateContentStream(directorPrompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    chunkCount++
                    onStreamChunk(chunkCount)
                }
            }
            buffer.toString()
        }

        if (jsonText.isBlank()) {
            throw IllegalStateException("AI director returned an empty storyboard response.")
        }

        return parseStoryboardJson(jsonText, cleanPrompt, style, duration)
    }

    private fun parseStoryboardJson(
        jsonString: String,
        fallbackPrompt: String,
        style: VideoStyle,
        duration: VideoDuration
    ): VideoStoryboard {
        val root = JSONObject(jsonString)
        val title = root.optString("title", "").trim().ifBlank {
            fallbackPrompt.split(" ").take(4).joinToString(" ").replaceFirstChar { it.uppercase() }
        }
        val mood = root.optString("mood", style.label).trim().ifBlank { style.label }
        val rawScript = root.optString("narrationScript", "").trim()
        val scenesArray = root.optJSONArray("scenes")
            ?: throw IllegalStateException("Storyboard JSON missing scenes array.")

        val parsedScenes = (0 until scenesArray.length()).mapNotNull { idx ->
            val obj = scenesArray.optJSONObject(idx) ?: return@mapNotNull null
            VideoScene(
                caption = obj.optString("caption", "Scene ${idx + 1}").trim().take(60),
                visualCue = obj.optString("visualCue", fallbackPrompt).trim(),
                narrationLine = obj.optString("narrationLine", "").trim(),
                subjectMotif = SubjectMotif.fromRaw(obj.optString("subjectMotif", "MUSIC_BEAT")),
                primaryColorHex = normalizeHex(obj.optString("primaryColorHex", "#10142A"), "#10142A"),
                secondaryColorHex = normalizeHex(obj.optString("secondaryColorHex", "#251447"), "#251447"),
                accentColorHex = normalizeHex(obj.optString("accentColorHex", "#22D3EE"), "#22D3EE"),
                motionType = MotionType.fromRaw(obj.optString("motionType", "ZOOM_IN")),
                locationLabel = obj.optString("locationLabel", "").trim().take(32)
            )
        }

        if (parsedScenes.isEmpty()) {
            throw IllegalStateException("AI director produced 0 scenes.")
        }

        val normalizedScenes = parsedScenes.take(duration.sceneCount)
        val combinedScript = rawScript.ifBlank {
            normalizedScenes.joinToString(" ") { it.narrationLine }.trim().ifBlank { fallbackPrompt }
        }

        return VideoStoryboard(
            title = title.take(120),
            mood = mood,
            narrationScript = combinedScript.take(2000),
            scenes = normalizedScenes
        )
    }

    private fun normalizeHex(raw: String, fallback: String): String {
        val trimmed = raw.trim()
        return if (Regex("^#[0-9A-Fa-f]{6}$").matches(trimmed)) trimmed else fallback
    }
}
