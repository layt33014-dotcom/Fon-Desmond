package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.media.StoryboardFramePainter
import com.example.model.VideoAspectRatio
import com.example.model.VideoStoryboard
import com.example.model.VideoStyle

@Composable
fun StoryboardCanvasViewport(
    storyboard: VideoStoryboard,
    style: VideoStyle,
    aspectRatio: VideoAspectRatio,
    elapsedSec: Float,
    totalSec: Float,
    modifier: Modifier = Modifier,
    maxHeight: Dp = 420.dp
) {
    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .heightIn(max = maxHeight)
                .aspectRatio(aspectRatio.ratioFloat, matchHeightConstraintsFirst = aspectRatio == VideoAspectRatio.RATIO_9_16)
                .clip(RoundedCornerShape(18.dp))
                .background(MaterialTheme.colorScheme.surface)
                .border(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outline,
                    shape = RoundedCornerShape(18.dp)
                )
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width.toInt().coerceAtLeast(1)
                val h = size.height.toInt().coerceAtLeast(1)
                StoryboardFramePainter.drawFrame(
                    canvas = drawContext.canvas.nativeCanvas,
                    width = w,
                    height = h,
                    storyboard = storyboard,
                    style = style,
                    elapsedSec = elapsedSec,
                    totalSec = totalSec
                )
            }
        }
    }
}
