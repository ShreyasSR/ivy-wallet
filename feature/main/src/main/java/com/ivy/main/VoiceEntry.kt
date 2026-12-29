package com.ivy.main

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.sharp.Close
import androidx.compose.material.icons.sharp.Mic
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.core.content.ContextCompat
import com.ivy.design.l0_system.UI
import com.ivy.design.l0_system.style
import com.ivy.ui.R

private val CancelRed = Color(0xFFE53935)
private const val OverlayZIndex = 300f // above the + button
private const val FullCircle = 360f
private const val TopOfCircle = -90f

/** Holding a button records; releasing it stops. Null until a Gemini API key is set. */
@Composable
fun rememberHoldToTalk(viewModel: VoiceViewModel): HoldAction? {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    // the user holds the button again after allowing the microphone
    val permission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) viewModel.permissionDenied()
    }

    LaunchedEffect(Unit) { viewModel.refresh() }
    // don't keep the microphone open after leaving the screen
    DisposableEffect(Unit) { onDispose { viewModel.cancel() } }

    return HoldAction(
        onStart = {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (granted) {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                viewModel.listen()
            } else {
                permission.launch(Manifest.permission.RECORD_AUDIO)
            }
        },
        onEnd = viewModel::finishListening
    ).takeIf { viewModel.enabled }
}

/** Covers the screen while voice entry is in progress. */
@Composable
fun BoxWithConstraintsScope.VoiceOverlay(
    viewModel: VoiceViewModel,
    modifier: Modifier = Modifier,
) {
    val state = viewModel.state
    if (state == VoiceState.Idle) return

    Column(
        modifier = modifier
            .fillMaxSize()
            .zIndex(OverlayZIndex)
            .background(UI.colors.pure.copy(alpha = 0.96f))
            // nothing below is clickable, and tapping here shows no ripple
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = {})
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        when (state) {
            VoiceState.Listening -> Icon(
                modifier = Modifier.size(72.dp),
                imageVector = Icons.Sharp.Mic,
                contentDescription = null,
                tint = UI.colors.pureInverse
            )

            VoiceState.Sending -> CancelCountdown(
                millis = viewModel.cancelMillis,
                onCancel = viewModel::cancel
            )
            VoiceState.Thinking -> CircularProgressIndicator(color = UI.colors.pureInverse)
            else -> {}
        }
        Spacer(Modifier.height(32.dp))
        Text(
            text = stringResource(
                when (state) {
                    is VoiceState.Error -> state.message
                    VoiceState.Sending -> R.string.voice_sending
                    VoiceState.Thinking -> R.string.voice_thinking
                    else -> R.string.voice_listening
                }
            ),
            style = UI.typo.b1.style(
                color = UI.colors.pureInverse,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
        )
        if (state == VoiceState.Thinking || state is VoiceState.Error) {
            Spacer(Modifier.height(24.dp))
            TextButton(onClick = viewModel::cancel) {
                Text(stringResource(R.string.voice_close))
            }
        }
    }
}

/** A ring which fills up until the recording is sent, around a button to cancel it. */
@Composable
private fun CancelCountdown(millis: Int, onCancel: () -> Unit) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(millis) {
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(millis, easing = LinearEasing)
        )
    }
    val track = UI.colors.medium
    val ring = UI.colors.pureInverse

    Box(
        modifier = Modifier
            .size(140.dp)
            .clip(CircleShape)
            .clickable(onClick = onCancel)
            .testTag("voice_cancel"),
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = Stroke(width = 8.dp.toPx(), cap = StrokeCap.Round)
            val inset = Offset(stroke.width / 2, stroke.width / 2)
            val arc = Size(size.width - stroke.width, size.height - stroke.width)
            drawArc(track, 0f, FullCircle, useCenter = false, inset, arc, style = stroke)
            val sweep = FullCircle * progress.value
            drawArc(ring, TopOfCircle, sweep, useCenter = false, inset, arc, style = stroke)
        }
        Icon(
            modifier = Modifier.size(64.dp),
            imageVector = Icons.Sharp.Close,
            contentDescription = stringResource(R.string.cancel),
            tint = CancelRed
        )
    }
}
