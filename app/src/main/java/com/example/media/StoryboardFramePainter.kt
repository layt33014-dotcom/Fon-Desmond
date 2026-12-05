package com.example.media

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import com.example.model.MotionType
import com.example.model.SubjectMotif
import com.example.model.VideoScene
import com.example.model.VideoStoryboard
import com.example.model.VideoStyle
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

object StoryboardFramePainter {

    fun drawFrame(
        canvas: Canvas,
        width: Int,
        height: Int,
        storyboard: VideoStoryboard,
        style: VideoStyle,
        elapsedSec: Float,
        totalSec: Float
    ) {
        val scenes = storyboard.scenes
        if (scenes.isEmpty() || width <= 0 || height <= 0) return

        val safeTotal = totalSec.coerceAtLeast(1f)
        val clampedElapsed = elapsedSec.coerceIn(0f, safeTotal)
        val sceneDuration = safeTotal / scenes.size
        val rawIndex = (clampedElapsed / sceneDuration).toInt().coerceIn(0, scenes.lastIndex)
        val localProgress = ((clampedElapsed - rawIndex * sceneDuration) / sceneDuration).coerceIn(0f, 1f)
        val scene = scenes[rawIndex]
        val nextScene = scenes[(rawIndex + 1).coerceAtMost(scenes.lastIndex)]

        val primaryColor = parseColorSafe(scene.primaryColorHex, Color.rgb(16, 20, 42))
        val secondaryColor = parseColorSafe(scene.secondaryColorHex, Color.rgb(42, 20, 74))
        val accentColor = parseColorSafe(scene.accentColorHex, Color.rgb(34, 211, 238))

        val w = width.toFloat()
        val h = height.toFloat()
        val minDim = min(w, h)

        // 1. Background sky/gradient with smooth temporal drift
        val drift = sin(clampedElapsed * 1.4f) * 0.12f
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f,
                h * drift,
                w,
                h * (1f - drift),
                intArrayOf(primaryColor, secondaryColor, darken(primaryColor, 0.45f)),
                floatArrayOf(0f, 0.58f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w, h, bgPaint)

        // 2. Ambient volumetric radial glow
        val glowCenterX = w * (0.5f + 0.16f * cos(clampedElapsed * 1.1f))
        val glowCenterY = h * (0.42f + 0.08f * sin(clampedElapsed * 0.9f))
        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                glowCenterX,
                glowCenterY,
                minDim * 0.72f,
                intArrayOf(withAlpha(accentColor, 105), withAlpha(accentColor, 0)),
                null,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(glowCenterX, glowCenterY, minDim * 0.72f, glowPaint)

        // 3. Apply motion transform for subject layer
        canvas.save()
        applyMotionTransform(canvas, w, h, scene.motionType, localProgress, clampedElapsed)

        // 4. Style-specific atmosphere layer (speed lines, bokeh, comic clouds, cinema shafts)
        drawStyleBackdrop(canvas, w, h, style, accentColor, clampedElapsed)

        // 5. Animated Hero Subject Motif
        drawMotif(
            canvas = canvas,
            w = w,
            h = h,
            motif = scene.subjectMotif,
            style = style,
            accentColor = accentColor,
            secondaryColor = secondaryColor,
            timeSec = clampedElapsed
        )
        canvas.restore()

        // 6. Cross-fade flash at scene transition
        if (rawIndex < scenes.lastIndex && localProgress > 0.9f) {
            val fadeAlpha = (((localProgress - 0.9f) / 0.1f) * 90).toInt().coerceIn(0, 90)
            val nextAccent = parseColorSafe(nextScene.accentColorHex, accentColor)
            val flashPaint = Paint().apply { color = withAlpha(nextAccent, fadeAlpha) }
            canvas.drawRect(0f, 0f, w, h, flashPaint)
        }

        // 7. Style-specific foreground framing (Cinematic letterbox, Anime frame, Cartoon border)
        drawStyleForegroundFrame(canvas, w, h, style, accentColor, clampedElapsed)

        // 8. Top metadata pills (Style + Location if present)
        drawTopBadges(canvas, w, h, minDim, style, scene, accentColor)

        // 9. Crisp lower-third caption pill & scene progress dots
        drawCaptionOverlay(canvas, w, h, minDim, scene, rawIndex, scenes.size, localProgress, accentColor)
    }

    private fun applyMotionTransform(
        canvas: Canvas,
        w: Float,
        h: Float,
        motionType: MotionType,
        localProgress: Float,
        elapsedSec: Float
    ) {
        val cx = w * 0.5f
        val cy = h * 0.45f
        when (motionType) {
            MotionType.ZOOM_IN -> {
                val scale = 0.96f + localProgress * 0.14f
                canvas.scale(scale, scale, cx, cy)
            }
            MotionType.PAN_RIGHT -> {
                val tx = (localProgress - 0.5f) * w * 0.08f
                canvas.translate(tx, 0f)
                canvas.scale(1.06f, 1.06f, cx, cy)
            }
            MotionType.BOUNCE_GROOVE -> {
                val bounce = abs(sin(elapsedSec * 5.2f))
                val ty = -bounce * h * 0.035f
                canvas.translate(0f, ty)
            }
            MotionType.ORBIT_GLOW -> {
                val angle = sin(elapsedSec * 1.8f) * 3.5f
                canvas.rotate(angle, cx, cy)
            }
            MotionType.PULSE_SPEED -> {
                val pulse = 1.0f + 0.05f * sin(elapsedSec * 6.5f)
                canvas.scale(pulse, pulse, cx, cy)
            }
        }
    }

    private fun drawStyleBackdrop(
        canvas: Canvas,
        w: Float,
        h: Float,
        style: VideoStyle,
        accentColor: Int,
        timeSec: Float
    ) {
        val minDim = min(w, h)
        when (style) {
            VideoStyle.ANIME -> {
                // High-energy diagonal & radial speed lines
                val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = withAlpha(Color.WHITE, 55)
                    strokeWidth = (minDim * 0.005f).coerceAtLeast(1.5f)
                }
                val cx = w * 0.5f
                val cy = h * 0.45f
                for (i in 0 until 24) {
                    val angle = (i * (2.0 * PI / 24.0)) + timeSec * 0.45
                    val rStart = minDim * (0.28f + 0.08f * sin(timeSec * 4f + i).toFloat())
                    val rEnd = minDim * 0.85f
                    canvas.drawLine(
                        cx + cos(angle).toFloat() * rStart,
                        cy + sin(angle).toFloat() * rStart,
                        cx + cos(angle).toFloat() * rEnd,
                        cy + sin(angle).toFloat() * rEnd,
                        linePaint
                    )
                }
            }
            VideoStyle.CARTOON -> {
                // Playful floating confetti stars & rings
                val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
                for (i in 0 until 14) {
                    val px = ((i * 137.5f + timeSec * 42f) % (w * 1.1f)) - w * 0.05f
                    val py = h * (0.15f + 0.65f * ((i * 0.29f) % 1f)) + sin(timeSec * 3f + i) * minDim * 0.03f
                    dotPaint.color = withAlpha(if (i % 2 == 0) accentColor else Color.rgb(251, 191, 36), 130)
                    canvas.drawCircle(px, py, minDim * (0.014f + (i % 3) * 0.006f), dotPaint)
                }
            }
            VideoStyle.REALISTIC -> {
                // Soft drifting atmospheric bokeh orbs
                val bokehPaint = Paint(Paint.ANTI_ALIAS_FLAG)
                for (i in 0 until 12) {
                    val bx = w * ((i * 0.17f + timeSec * 0.025f) % 1f)
                    val by = h * (0.18f + ((i * 0.23f) % 0.65f))
                    val br = minDim * (0.03f + (i % 4) * 0.015f)
                    bokehPaint.color = withAlpha(accentColor, 34)
                    canvas.drawCircle(bx, by, br, bokehPaint)
                    bokehPaint.color = withAlpha(Color.WHITE, 26)
                    canvas.drawCircle(bx, by, br * 0.55f, bokehPaint)
                }
            }
            VideoStyle.CINEMATIC -> {
                // Diagonal volumetric light beams + subtle starlight particles
                val beamPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        0f, 0f, w * 0.7f, h,
                        intArrayOf(withAlpha(accentColor, 65), withAlpha(accentColor, 0)),
                        null,
                        Shader.TileMode.CLAMP
                    )
                }
                val beamPath = Path().apply {
                    moveTo(w * 0.1f, 0f)
                    lineTo(w * 0.36f, 0f)
                    lineTo(w * 0.78f, h)
                    lineTo(w * 0.42f, h)
                    close()
                }
                canvas.drawPath(beamPath, beamPaint)
            }
        }
    }

    private fun drawMotif(
        canvas: Canvas,
        w: Float,
        h: Float,
        motif: SubjectMotif,
        style: VideoStyle,
        accentColor: Int,
        secondaryColor: Int,
        timeSec: Float
    ) {
        val cx = w * 0.5f
        val cy = h * 0.44f
        val r = min(w, h) * 0.2f
        val outlineWidth = if (style == VideoStyle.CARTOON || style == VideoStyle.ANIME) {
            (r * 0.06f).coerceAtLeast(3f)
        } else {
            (r * 0.025f).coerceAtLeast(1.5f)
        }

        // Ground stage / glow disc
        val stagePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(accentColor, 55)
        }
        canvas.drawOval(
            RectF(cx - r * 1.25f, cy + r * 0.72f, cx + r * 1.25f, cy + r * 1.02f),
            stagePaint
        )

        when (motif) {
            SubjectMotif.DANCING_CAT -> drawDancingCat(canvas, cx, cy, r, outlineWidth, accentColor, timeSec)
            SubjectMotif.CITY_SKYLINE -> drawCitySkyline(canvas, w, h, cx, cy, r, accentColor, timeSec)
            SubjectMotif.NATURE_HORIZON -> drawNatureHorizon(canvas, w, h, cx, cy, r, accentColor, secondaryColor, timeSec)
            SubjectMotif.COSMIC_PORTAL -> drawCosmicPortal(canvas, cx, cy, r, accentColor, timeSec)
            SubjectMotif.ACTION_HERO -> drawActionHero(canvas, cx, cy, r, accentColor, timeSec)
            SubjectMotif.MUSIC_BEAT -> drawMusicBeat(canvas, cx, cy, r, accentColor, timeSec)
        }
    }

    private fun drawDancingCat(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        strokeW: Float,
        accentColor: Int,
        timeSec: Float
    ) {
        val groove = sin(timeSec * 6.5f)
        val swayX = groove * r * 0.14f
        val tiltDeg = groove * 9f
        val bounceY = -abs(groove) * r * 0.15f

        canvas.save()
        canvas.translate(cx + swayX, cy + bounceY)
        canvas.rotate(tiltDeg)

        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(255, 198, 109) }
        val bellyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(255, 243, 214) }
        val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(20, 22, 38)
            style = Paint.Style.STROKE
            strokeWidth = strokeW
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        // Swinging tail
        val tailPath = Path().apply {
            moveTo(r * 0.34f, r * 0.38f)
            quadTo(r * (0.95f + groove * 0.22f), r * 0.15f, r * (0.78f + groove * 0.26f), -r * 0.25f)
        }
        val tailPaint = Paint(outlinePaint).apply {
            color = Color.rgb(245, 158, 66)
            strokeWidth = r * 0.14f
        }
        canvas.drawPath(tailPath, tailPaint)

        // Torso
        val torsoRect = RectF(-r * 0.42f, -r * 0.08f, r * 0.42f, r * 0.72f)
        canvas.drawRoundRect(torsoRect, r * 0.34f, r * 0.34f, bodyPaint)
        canvas.drawRoundRect(torsoRect, r * 0.34f, r * 0.34f, outlinePaint)

        // Belly patch
        canvas.drawOval(RectF(-r * 0.24f, r * 0.08f, r * 0.24f, r * 0.62f), bellyPaint)

        // Dancing arms
        val armPaint = Paint(outlinePaint).apply {
            color = Color.rgb(255, 198, 109)
            strokeWidth = r * 0.15f
        }
        val leftArmLift = -r * 0.28f * (0.5f + 0.5f * groove)
        val rightArmLift = -r * 0.28f * (0.5f - 0.5f * groove)
        canvas.drawLine(-r * 0.35f, r * 0.14f, -r * 0.74f, leftArmLift, armPaint)
        canvas.drawLine(r * 0.35f, r * 0.14f, r * 0.74f, rightArmLift, armPaint)

        // Head
        val headCy = -r * 0.36f
        canvas.drawCircle(0f, headCy, r * 0.42f, bodyPaint)
        canvas.drawCircle(0f, headCy, r * 0.42f, outlinePaint)

        // Cat ears
        val leftEar = Path().apply {
            moveTo(-r * 0.36f, headCy - r * 0.2f)
            lineTo(-r * 0.46f, headCy - r * 0.72f)
            lineTo(-r * 0.08f, headCy - r * 0.38f)
            close()
        }
        val rightEar = Path().apply {
            moveTo(r * 0.36f, headCy - r * 0.2f)
            lineTo(r * 0.46f, headCy - r * 0.72f)
            lineTo(r * 0.08f, headCy - r * 0.38f)
            close()
        }
        canvas.drawPath(leftEar, bodyPaint)
        canvas.drawPath(leftEar, outlinePaint)
        canvas.drawPath(rightEar, bodyPaint)
        canvas.drawPath(rightEar, outlinePaint)

        // Expressive eyes & happy smile
        val eyePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(20, 22, 38) }
        canvas.drawCircle(-r * 0.15f, headCy - r * 0.04f, r * 0.06f, eyePaint)
        canvas.drawCircle(r * 0.15f, headCy - r * 0.04f, r * 0.06f, eyePaint)
        val nosePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accentColor }
        canvas.drawCircle(0f, headCy + r * 0.08f, r * 0.045f, nosePaint)

        // Floating music beat notes around cat
        val notePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accentColor
            textSize = r * 0.34f
            typeface = Typeface.DEFAULT_BOLD
        }
        canvas.drawText("♪", -r * 0.95f, -r * 0.48f - abs(groove) * r * 0.16f, notePaint)
        canvas.drawText("♫", r * 0.72f, -r * 0.56f - abs(sin(timeSec * 5f + 1f)) * r * 0.16f, notePaint)

        canvas.restore()
    }

    private fun drawCitySkyline(
        canvas: Canvas,
        w: Float,
        h: Float,
        cx: Float,
        cy: Float,
        r: Float,
        accentColor: Int,
        timeSec: Float
    ) {
        val buildingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(18, 22, 40) }
        val windowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(accentColor, 210) }
        val baseY = cy + r * 0.85f
        val heights = floatArrayOf(0.85f, 1.35f, 1.05f, 1.65f, 1.25f, 1.45f, 0.9f)
        val count = heights.size
        val spanW = min(w * 0.72f, r * 4.2f)
        val startX = cx - spanW * 0.5f
        val bw = spanW / count

        for (i in 0 until count) {
            val bh = r * heights[i] * (0.94f + 0.06f * sin(timeSec * 2f + i))
            val left = startX + i * bw + bw * 0.06f
            val right = left + bw * 0.88f
            val top = baseY - bh
            canvas.drawRoundRect(RectF(left, top, right, baseY), 6f, 6f, buildingPaint)

            // Lit windows
            var wy = top + bh * 0.12f
            while (wy < baseY - bh * 0.14f) {
                canvas.drawRect(left + bw * 0.18f, wy, left + bw * 0.36f, wy + r * 0.08f, windowPaint)
                canvas.drawRect(left + bw * 0.52f, wy, left + bw * 0.70f, wy + r * 0.08f, windowPaint)
                wy += r * 0.22f
            }
        }
    }

    private fun drawNatureHorizon(
        canvas: Canvas,
        w: Float,
        h: Float,
        cx: Float,
        cy: Float,
        r: Float,
        accentColor: Int,
        secondaryColor: Int,
        timeSec: Float
    ) {
        // Glowing sun/moon orb
        val sunY = cy - r * 0.35f + sin(timeSec * 1.5f) * r * 0.08f
        val sunPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                cx, sunY, r * 0.65f,
                intArrayOf(Color.rgb(253, 224, 71), accentColor, withAlpha(accentColor, 0)),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(cx, sunY, r * 0.65f, sunPaint)

        // Layered hills
        val hill1 = Path().apply {
            moveTo(0f, h)
            lineTo(0f, cy + r * 0.25f)
            quadTo(w * 0.28f, cy - r * 0.15f, w * 0.58f, cy + r * 0.3f)
            quadTo(w * 0.82f, cy + r * 0.55f, w, cy + r * 0.18f)
            lineTo(w, h)
            close()
        }
        canvas.drawPath(hill1, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = darken(secondaryColor, 0.55f) })

        val hill2 = Path().apply {
            moveTo(0f, h)
            lineTo(0f, cy + r * 0.5f)
            quadTo(w * 0.45f, cy + r * 0.15f, w, cy + r * 0.52f)
            lineTo(w, h)
            close()
        }
        canvas.drawPath(hill2, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(12, 16, 30) })
    }

    private fun drawCosmicPortal(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        accentColor: Int,
        timeSec: Float
    ) {
        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = (r * 0.07f).coerceAtLeast(3f)
        }
        for (ring in 0..3) {
            val factor = 0.45f + ring * 0.26f
            val rot = timeSec * (45f + ring * 25f) * if (ring % 2 == 0) 1f else -1f
            ringPaint.color = withAlpha(accentColor, 220 - ring * 40)
            canvas.save()
            canvas.rotate(rot, cx, cy)
            canvas.drawOval(
                RectF(cx - r * factor, cy - r * factor * 0.68f, cx + r * factor, cy + r * factor * 0.68f),
                ringPaint
            )
            canvas.restore()
        }
        val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        canvas.drawCircle(cx, cy, r * (0.22f + 0.04f * sin(timeSec * 5f)), corePaint)
    }

    private fun drawActionHero(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        accentColor: Int,
        timeSec: Float
    ) {
        val auraPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(accentColor, 140)
            style = Paint.Style.STROKE
            strokeWidth = (r * 0.09f).coerceAtLeast(3f)
        }
        val pulseR = r * (0.78f + 0.12f * sin(timeSec * 7f))
        canvas.drawCircle(cx, cy, pulseR, auraPaint)

        val silPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(15, 18, 34) }
        // Dynamic superhero silhouette + flowing cape
        val cape = Path().apply {
            moveTo(cx - r * 0.18f, cy - r * 0.15f)
            quadTo(cx - r * 0.85f, cy + r * 0.2f + sin(timeSec * 6f) * r * 0.12f, cx - r * 0.9f, cy + r * 0.72f)
            lineTo(cx - r * 0.1f, cy + r * 0.55f)
            close()
        }
        canvas.drawPath(cape, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accentColor })
        canvas.drawCircle(cx, cy - r * 0.36f, r * 0.22f, silPaint)
        canvas.drawRoundRect(
            RectF(cx - r * 0.25f, cy - r * 0.14f, cx + r * 0.25f, cy + r * 0.65f),
            r * 0.15f, r * 0.15f, silPaint
        )
    }

    private fun drawMusicBeat(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        accentColor: Int,
        timeSec: Float
    ) {
        val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accentColor }
        val bars = 9
        val barSpacing = r * 0.26f
        val startX = cx - (bars - 1) * barSpacing * 0.5f
        for (i in 0 until bars) {
            val wave = abs(sin(timeSec * 6.5f + i * 0.7f))
            val bh = r * (0.35f + 0.95f * wave)
            val bx = startX + i * barSpacing
            canvas.drawRoundRect(
                RectF(bx - r * 0.08f, cy - bh * 0.5f, bx + r * 0.08f, cy + bh * 0.5f),
                r * 0.08f, r * 0.08f, barPaint
            )
        }
    }

    private fun drawStyleForegroundFrame(
        canvas: Canvas,
        w: Float,
        h: Float,
        style: VideoStyle,
        accentColor: Int,
        timeSec: Float
    ) {
        when (style) {
            VideoStyle.CINEMATIC -> {
                val barH = h * 0.08f
                val barPaint = Paint().apply { color = Color.argb(230, 5, 6, 12) }
                canvas.drawRect(0f, 0f, w, barH, barPaint)
                canvas.drawRect(0f, h - barH, w, h, barPaint)
            }
            VideoStyle.CARTOON -> {
                val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = withAlpha(accentColor, 180)
                    setStyle(Paint.Style.STROKE)
                    strokeWidth = (min(w, h) * 0.014f).coerceAtLeast(4f)
                }
                canvas.drawRoundRect(RectF(8f, 8f, w - 8f, h - 8f), 20f, 20f, borderPaint)
            }
            VideoStyle.ANIME -> {
                val cornerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = withAlpha(accentColor, (140 + 60 * sin(timeSec * 4f)).toInt().coerceIn(80, 220))
                    setStyle(Paint.Style.STROKE)
                    strokeWidth = (min(w, h) * 0.01f).coerceAtLeast(3f)
                }
                val inset = min(w, h) * 0.03f
                val arm = min(w, h) * 0.08f
                canvas.drawLine(inset, inset, inset + arm, inset, cornerPaint)
                canvas.drawLine(inset, inset, inset, inset + arm, cornerPaint)
                canvas.drawLine(w - inset, inset, w - inset - arm, inset, cornerPaint)
                canvas.drawLine(w - inset, inset, w - inset, inset + arm, cornerPaint)
            }
            VideoStyle.REALISTIC -> {
                // Soft cinema vignette
                val vigPaint = Paint().apply {
                    shader = RadialGradient(
                        w * 0.5f, h * 0.5f, min(w, h) * 0.85f,
                        intArrayOf(Color.TRANSPARENT, Color.argb(115, 4, 6, 12)),
                        floatArrayOf(0.58f, 1f),
                        Shader.TileMode.CLAMP
                    )
                }
                canvas.drawRect(0f, 0f, w, h, vigPaint)
            }
        }
    }

    private fun drawTopBadges(
        canvas: Canvas,
        w: Float,
        h: Float,
        minDim: Float,
        style: VideoStyle,
        scene: VideoScene,
        accentColor: Int
    ) {
        val pad = minDim * 0.045f
        val topY = if (style == VideoStyle.CINEMATIC) h * 0.105f else pad
        val textSizePx = (minDim * 0.034f).coerceIn(13f, 24f)
        val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = textSizePx
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val pillBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(175, 10, 12, 22) }
        val pillStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(accentColor, 180)
            setStyle(Paint.Style.STROKE)
            strokeWidth = 2f
        }

        val label = if (scene.locationLabel.isNotBlank()) {
            "${style.label.uppercase()} • ${scene.locationLabel}"
        } else {
            style.label.uppercase()
        }
        val textW = badgeTextPaint.measureText(label)
        val pillRect = RectF(pad, topY, pad + textW + textSizePx * 1.6f, topY + textSizePx * 1.8f)
        canvas.drawRoundRect(pillRect, pillRect.height() * 0.5f, pillRect.height() * 0.5f, pillBgPaint)
        canvas.drawRoundRect(pillRect, pillRect.height() * 0.5f, pillRect.height() * 0.5f, pillStrokePaint)
        canvas.drawText(
            label,
            pillRect.left + textSizePx * 0.8f,
            pillRect.centerY() + textSizePx * 0.35f,
            badgeTextPaint
        )
    }

    private fun drawCaptionOverlay(
        canvas: Canvas,
        w: Float,
        h: Float,
        minDim: Float,
        scene: VideoScene,
        sceneIdx: Int,
        totalScenes: Int,
        localProgress: Float,
        accentColor: Int
    ) {
        val textSizePx = (minDim * 0.046f).coerceIn(16f, 34f)
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = textSizePx
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val caption = scene.caption.ifBlank { scene.visualCue }.take(52)
        val boxW = (textPaint.measureText(caption) + textSizePx * 2.2f).coerceAtMost(w * 0.9f)
        val boxH = textSizePx * 2.2f
        val bottomMargin = h * 0.11f
        val boxRect = RectF(
            w * 0.5f - boxW * 0.5f,
            h - bottomMargin - boxH,
            w * 0.5f + boxW * 0.5f,
            h - bottomMargin
        )

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(195, 9, 10, 18) }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(accentColor, 165)
            style = Paint.Style.STROKE
            strokeWidth = 2f
        }
        canvas.drawRoundRect(boxRect, boxH * 0.36f, boxH * 0.36f, bgPaint)
        canvas.drawRoundRect(boxRect, boxH * 0.36f, boxH * 0.36f, borderPaint)
        canvas.drawText(
            caption,
            w * 0.5f,
            boxRect.centerY() + textSizePx * 0.34f,
            textPaint
        )

        // Scene indicator bar
        val dotW = (w * 0.45f) / totalScenes.coerceAtLeast(1)
        val barY = h - h * 0.055f
        val startX = w * 0.5f - (dotW * totalScenes) * 0.5f
        for (i in 0 until totalScenes) {
            val segLeft = startX + i * dotW + 4f
            val segRight = startX + (i + 1) * dotW - 4f
            val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (i < sceneIdx) accentColor else Color.argb(90, 255, 255, 255)
            }
            canvas.drawRoundRect(RectF(segLeft, barY, segRight, barY + 5f), 3f, 3f, trackPaint)
            if (i == sceneIdx) {
                val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accentColor }
                val fillRight = segLeft + (segRight - segLeft) * localProgress
                canvas.drawRoundRect(RectF(segLeft, barY, fillRight, barY + 5f), 3f, 3f, fillPaint)
            }
        }
    }

    private fun parseColorSafe(hex: String, fallback: Int): Int = try {
        Color.parseColor(hex)
    } catch (_: Exception) {
        fallback
    }

    private fun withAlpha(color: Int, alpha: Int): Int =
        Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))

    private fun darken(color: Int, factor: Float): Int = Color.rgb(
        (Color.red(color) * factor).toInt().coerceIn(0, 255),
        (Color.green(color) * factor).toInt().coerceIn(0, 255),
        (Color.blue(color) * factor).toInt().coerceIn(0, 255)
    )
}
