package com.example.media

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.util.Log
import android.view.Surface
import com.example.model.VideoAspectRatio
import com.example.model.VideoDuration
import com.example.model.VideoStoryboard
import com.example.model.VideoStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File

private const val TAG = "Mp4VideoRenderer"
private const val FRAME_RATE = 24
private const val I_FRAME_INTERVAL = 1
private const val BIT_RATE = 2_400_000

class Mp4VideoRenderer(private val context: Context) {

    suspend fun renderToMp4(
        clipId: String,
        storyboard: VideoStoryboard,
        style: VideoStyle,
        duration: VideoDuration,
        aspectRatio: VideoAspectRatio,
        onProgress: (Float) -> Unit
    ): String? = withContext(Dispatchers.Default) {
        val videosDir = File(context.filesDir, "videos").apply { mkdirs() }
        val outputFile = File(videosDir, "$clipId.mp4")
        if (outputFile.exists()) outputFile.delete()

        val width = aspectRatio.widthPx
        val height = aspectRatio.heightPx
        val totalFrames = duration.seconds * FRAME_RATE

        var codec: MediaCodec? = null
        var inputSurface: Surface? = null
        var muxer: MediaMuxer? = null
        var muxerStarted = false

        try {
            val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
                setInteger(
                    MediaFormat.KEY_COLOR_FORMAT,
                    MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface
                )
                setInteger(MediaFormat.KEY_BIT_RATE, BIT_RATE)
                setInteger(MediaFormat.KEY_FRAME_RATE, FRAME_RATE)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, I_FRAME_INTERVAL)
            }

            codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            inputSurface = codec.createInputSurface()
            codec.start()

            muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            var trackIndex = -1
            val bufferInfo = MediaCodec.BufferInfo()

            for (frameIndex in 0 until totalFrames) {
                ensureActive()

                val canvas = inputSurface.lockCanvas(null)
                try {
                    val elapsedSec = frameIndex.toFloat() / FRAME_RATE
                    StoryboardFramePainter.drawFrame(
                        canvas = canvas,
                        width = width,
                        height = height,
                        storyboard = storyboard,
                        style = style,
                        elapsedSec = elapsedSec,
                        totalSec = duration.seconds.toFloat()
                    )
                } finally {
                    inputSurface.unlockCanvasAndPost(canvas)
                }

                drainEncoder(codec, muxer, bufferInfo, endOfStream = false, trackIndex = trackIndex) { newTrack ->
                    trackIndex = newTrack
                    muxerStarted = true
                }

                if (frameIndex % 4 == 0 || frameIndex == totalFrames - 1) {
                    onProgress((frameIndex + 1).toFloat() / totalFrames)
                }
            }

            codec.signalEndOfInputStream()
            drainEncoder(codec, muxer, bufferInfo, endOfStream = true, trackIndex = trackIndex) { newTrack ->
                trackIndex = newTrack
                muxerStarted = true
            }

            if (outputFile.exists() && outputFile.length() > 0L) {
                outputFile.absolutePath
            } else {
                null
            }
        } catch (e: Exception) {
            Log.e(TAG, "MP4 hardware encoding unavailable; interactive canvas player remains active", e)
            runCatching { outputFile.delete() }
            null
        } finally {
            runCatching {
                if (muxerStarted) muxer?.stop()
            }
            runCatching { muxer?.release() }
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { inputSurface?.release() }
        }
    }

    private fun drainEncoder(
        codec: MediaCodec,
        muxer: MediaMuxer,
        bufferInfo: MediaCodec.BufferInfo,
        endOfStream: Boolean,
        trackIndex: Int,
        onMuxerStarted: (Int) -> Unit
    ) {
        var currentTrackIndex = trackIndex
        val timeoutUs = if (endOfStream) 10_000L else 0L
        while (true) {
            val outputBufferIndex = codec.dequeueOutputBuffer(bufferInfo, timeoutUs)
            when {
                outputBufferIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!endOfStream) break
                }
                outputBufferIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    if (currentTrackIndex < 0) {
                        val newFormat = codec.outputFormat
                        currentTrackIndex = muxer.addTrack(newFormat)
                        muxer.start()
                        onMuxerStarted(currentTrackIndex)
                    }
                }
                outputBufferIndex >= 0 -> {
                    val encodedData = codec.getOutputBuffer(outputBufferIndex)
                    if (encodedData != null) {
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                            bufferInfo.size = 0
                        }
                        if (bufferInfo.size > 0 && currentTrackIndex >= 0) {
                            encodedData.position(bufferInfo.offset)
                            encodedData.limit(bufferInfo.offset + bufferInfo.size)
                            muxer.writeSampleData(currentTrackIndex, encodedData, bufferInfo)
                        }
                    }
                    codec.releaseOutputBuffer(outputBufferIndex, false)
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        break
                    }
                }
            }
        }
    }
}
