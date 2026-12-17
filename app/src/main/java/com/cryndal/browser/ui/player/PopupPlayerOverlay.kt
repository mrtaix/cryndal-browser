/*
 * Copyright © 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * The MPL-2.0 also grants the rights of the GNU GPL, LGPL and AGPL
 * licences under its Secondary Licences terms. Distributed as is,
 * without warranty of any kind. Cryndal Software, the Cryndal name and
 * the Cryndal logo are trademarks of Cryndal Software.
 */

package com.cryndal.browser.ui.player

import android.content.Context
import android.net.Uri
import android.view.TextureView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.mediacodec.MediaCodecInfo
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MergingMediaSource
import com.cryndal.browser.R
import com.cryndal.browser.core.Lang
import com.cryndal.browser.ui.browser.PlayerLaunchRequest
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.abs

private fun popupPlaybackErrorText(error: PlaybackException): String {
    return when (error.errorCode) {
        PlaybackException.ERROR_CODE_DRM_LICENSE_ACQUISITION_FAILED,
        PlaybackException.ERROR_CODE_DRM_LICENSE_EXPIRED,
        PlaybackException.ERROR_CODE_DRM_SCHEME_UNSUPPORTED,
        PlaybackException.ERROR_CODE_DRM_CONTENT_ERROR -> "DRM-protected video can't be played here"
        PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> "Server refused the video (link expired or needs headers)"
        PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FAILED -> "This video codec isn't supported on this device"
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
        PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED -> "Stream format not supported here (encrypted or live stream?)"
        else -> error.localizedMessage?.takeIf { it.isNotBlank() }
            ?: Lang.t("এই ভিডিওটা চালানো যাচ্ছে না")
    }
}

@UnstableApi
private fun popupSwOnlySelector(): MediaCodecSelector {
    return MediaCodecSelector { mimeType, requiresSecureDecoder, requiresTunnelingDecoder ->
        val all = MediaCodecSelector.DEFAULT.getDecoderInfos(
            mimeType,
            requiresSecureDecoder,
            requiresTunnelingDecoder
        )
        val sw = ArrayList<MediaCodecInfo>()
        for (info in all) {
            val n = info.name.lowercase(Locale.US)
            if (n.startsWith("omx.google.") || n.startsWith("c2.android.") || info.softwareOnly) {
                sw.add(info)
            }
        }
        sw.ifEmpty { all }
    }
}

@UnstableApi
private fun popupMediaItem(link: String, hintMime: String = ""): MediaItem {
    val builder = MediaItem.Builder().setUri(Uri.parse(link))
    val low = link.lowercase(Locale.US)
    val hm = hintMime.substringBefore(';').trim().lowercase(Locale.US)
    when {
        "mpegurl" in hm || "m3u8" in hm || low.contains(".m3u8") ->
            builder.setMimeType(MimeTypes.APPLICATION_M3U8)
        "dash+xml" in hm || "mpd" in hm || low.contains(".mpd") ->
            builder.setMimeType(MimeTypes.APPLICATION_MPD)
        hm.startsWith("video/") || hm.startsWith("audio/") ->
            builder.setMimeType(hintMime.substringBefore(';').trim())
    }
    return builder.build()
}

@UnstableApi
private fun buildPopupExoPlayer(
    context: Context,
    request: PlayerLaunchRequest,
    swOnly: Boolean,
    resumeMs: Long,
    onState: (Int) -> Unit,
    onPlaying: (Boolean) -> Unit,
    onDuration: (Long) -> Unit,
    onVideoSize: (Int, Int) -> Unit,
    onError: (PlaybackException, Long) -> Unit
): ExoPlayer {
    val headers = buildPlayerHeaders(request.cookie, request.referer, request.origin, request.headers)
    val httpFactory = DefaultHttpDataSource.Factory().apply {
        setUserAgent(
            request.agent.ifEmpty {
                "Mozilla/5.0 (Linux; Android) AppleWebKit/537.36 Chrome/122 Mobile Safari/537.36"
            }
        )
        setAllowCrossProtocolRedirects(true)
        if (headers.isNotEmpty()) setDefaultRequestProperties(headers)
    }
    val dsFactory = DefaultDataSource.Factory(context, httpFactory)
    val renderersFactory = DefaultRenderersFactory(context).apply {
        if (swOnly) {
            setMediaCodecSelector(popupSwOnlySelector())
        }
    }
    val attrs = AudioAttributes.Builder()
        .setUsage(C.USAGE_MEDIA)
        .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
        .build()
    val player = ExoPlayer.Builder(context, renderersFactory)
        .setMediaSourceFactory(DefaultMediaSourceFactory(dsFactory))
        .setAudioAttributes(attrs, true)
        .build()
    player.addListener(object : Player.Listener {
        override fun onPlaybackStateChanged(state: Int) {
            onState(state)
            if (state == Player.STATE_READY) {
                val d = player.duration
                if (d > 0 && d != C.TIME_UNSET) onDuration(d)
            }
        }

        override fun onIsPlayingChanged(playing: Boolean) {
            onPlaying(playing)
        }

        override fun onVideoSizeChanged(size: VideoSize) {
            if (size.width > 0 && size.height > 0) {
                onVideoSize(size.width, size.height)
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            onError(error, player.currentPosition.coerceAtLeast(0L))
        }
    })
    if (request.audioUrl.isNotEmpty()) {
        val msFactory = DefaultMediaSourceFactory(dsFactory)
        val vSrc = msFactory.createMediaSource(popupMediaItem(request.url, request.mime))
        val aSrc = msFactory.createMediaSource(popupMediaItem(request.audioUrl))
        player.setMediaSource(MergingMediaSource(vSrc, aSrc))
    } else {
        player.setMediaItem(popupMediaItem(request.url, request.mime))
    }
    player.playbackParameters = PlaybackParameters(1f)
    if (resumeMs > 0) player.seekTo(resumeMs)
    player.prepare()
    player.playWhenReady = true
    return player
}

@UnstableApi
@Composable
fun PopupPlayerOverlay(
    request: PlayerLaunchRequest,
    modifier: Modifier = Modifier,
    onClose: () -> Unit,
    onExpand: (positionMs: Long) -> Unit
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val lifecycleOwner = LocalLifecycleOwner.current
    val density = LocalDensity.current

    var player by remember { mutableStateOf<ExoPlayer?>(null) }
    var texture by remember { mutableStateOf<TextureView?>(null) }
    var attempt by remember(request.url) { mutableIntStateOf(0) }
    var resumeMs by remember(request.url) { mutableStateOf(request.startPositionMs) }
    var isPlaying by remember(request.url) { mutableStateOf(false) }
    var isBuffering by remember(request.url) { mutableStateOf(true) }
    var isMuted by remember(request.url) { mutableStateOf(false) }
    var errorText by remember(request.url) { mutableStateOf<String?>(null) }
    var durationMs by remember(request.url) { mutableLongStateOf(0L) }
    var positionMs by remember(request.url) { mutableLongStateOf(request.startPositionMs) }
    var lastSeekAt by remember(request.url) { mutableLongStateOf(0L) }
    var lastShownPos by remember(request.url) { mutableLongStateOf(request.startPositionMs) }
    var videoW by remember(request.url) { mutableIntStateOf(0) }
    var videoH by remember(request.url) { mutableIntStateOf(0) }
    var speed by remember(request.url) { mutableFloatStateOf(1f) }
    var controlsVisible by remember(request.url) { mutableStateOf(true) }
    var gestureHud by remember { mutableStateOf<String?>(null) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    var userDraggingSlider by remember { mutableStateOf(false) }
    var sliderFraction by remember { mutableFloatStateOf(0f) }

    fun fmt(ms: Long): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        val hrs = totalSec / 3600L
        val min = (totalSec % 3600L) / 60L
        val sec = totalSec % 60L
        return if (hrs > 0) String.format(Locale.US, "%d:%02d:%02d", hrs, min, sec)
        else String.format(Locale.US, "%d:%02d", min, sec)
    }

    fun currentPos(): Long = player?.currentPosition?.coerceAtLeast(0L) ?: positionMs

    fun seekTo(targetPos: Long) {
        val p = player ?: return
        val dur = if (durationMs > 0) durationMs else {
            val d = p.duration
            if (d > 0 && d != C.TIME_UNSET) d else 0L
        }
        val target = if (dur > 0) targetPos.coerceIn(0L, dur) else targetPos.coerceAtLeast(0L)
        lastSeekAt = System.currentTimeMillis()
        lastShownPos = target
        positionMs = target
        try {
            p.seekTo(target)
        } catch (_: Exception) {
        }
    }

    fun togglePlay() {
        val p = player ?: return
        if (p.isPlaying) p.pause() else p.play()
    }

    DisposableEffect(request.url, attempt) {
        errorText = null
        isBuffering = true
        videoW = 0
        videoH = 0
        val exo = buildPopupExoPlayer(
            context = context,
            request = request,
            swOnly = attempt > 0,
            resumeMs = resumeMs,
            onState = { state ->
                isBuffering = state == Player.STATE_BUFFERING
                if (state == Player.STATE_ENDED) {
                    isPlaying = false
                }
            },
            onPlaying = { playing -> isPlaying = playing },
            onDuration = { d -> durationMs = d },
            onVideoSize = { w, h ->
                videoW = w
                videoH = h
            },
            onError = { error, pos ->
                if (attempt == 0) {
                    resumeMs = pos
                    lastShownPos = pos
                    positionMs = pos
                    attempt = 1
                } else {
                    errorText = popupPlaybackErrorText(error)
                    isBuffering = false
                }
            }
        )
        player = exo
        try {
            exo.playbackParameters = PlaybackParameters(speed)
            exo.volume = if (isMuted) 0f else 1f
        } catch (_: Exception) {
        }
        texture?.let { tv ->
            try {
                exo.setVideoTextureView(tv)
            } catch (_: Exception) {
            }
        }
        onDispose {
            try {
                exo.release()
            } catch (_: Exception) {
            }
            if (player === exo) player = null
        }
    }

    LaunchedEffect(player, texture) {
        val p = player
        val tv = texture
        if (p != null && tv != null) {
            try {
                p.setVideoTextureView(tv)
            } catch (_: Exception) {
            }
        }
    }

    // Pause when the app goes to background; the page and popup both stay warm otherwise.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                try {
                    player?.pause()
                } catch (_: Exception) {
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(controlsVisible, isPlaying, errorText) {
        if (controlsVisible && isPlaying && errorText == null) {
            delay(3600)
            controlsVisible = false
        }
    }

    LaunchedEffect(gestureHud) {
        if (gestureHud != null) {
            delay(800)
            gestureHud = null
        }
    }

    LaunchedEffect(request.url, attempt) {
        while (true) {
            delay(250)
            val p = player ?: continue
            try {
                val d = p.duration
                if (d > 0 && d != C.TIME_UNSET) durationMs = d
                if (!userDraggingSlider) {
                    val raw = p.currentPosition.coerceAtLeast(0L)
                    val now = System.currentTimeMillis()
                    if (now - lastSeekAt < 1200) {
                        lastShownPos = maxOf(lastShownPos, raw)
                    } else if (raw >= lastShownPos || lastShownPos - raw > 2500) {
                        lastShownPos = raw
                    }
                    positionMs = lastShownPos
                }
            } catch (_: Exception) {
            }
        }
    }

    val barGuardPx = with(density) { 62.dp.toPx() }
    val topGuardPx = with(density) { 46.dp.toPx() }
    var dragMode by remember { mutableIntStateOf(0) } // 3 = horizontal seek
    var dragStartX by remember { mutableFloatStateOf(0f) }
    var dragStartPos by remember { mutableLongStateOf(0L) }
    var seekPreview by remember { mutableLongStateOf(-1L) }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = Color.Black,
        shadowElevation = 12.dp,
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 560.dp)
            .aspectRatio(16f / 9f)
            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(16.dp))
            .clip(RoundedCornerShape(16.dp))
            .testTag("popup_video_player")
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .onSizeChanged { boxSize = it }
                .pointerInput(request.url) {
                    detectTapGestures(
                        onTap = { controlsVisible = !controlsVisible },
                        onDoubleTap = { offset ->
                            val half = boxSize.width / 2f
                            if (offset.x < half) {
                                seekTo(currentPos() - 10_000L)
                                gestureHud = "-10s"
                            } else {
                                seekTo(currentPos() + 10_000L)
                                gestureHud = "+10s"
                            }
                            controlsVisible = true
                        }
                    )
                }
                .pointerInput(request.url, boxSize) {
                    detectDragGestures(
                        onDragStart = { start ->
                            dragMode = 0
                            if (controlsVisible &&
                                (start.y > boxSize.height - barGuardPx || start.y < topGuardPx)
                            ) {
                                dragMode = -1
                                return@detectDragGestures
                            }
                            dragStartX = start.x
                            dragStartPos = currentPos()
                            seekPreview = -1L
                        },
                        onDrag = { change, _ ->
                            if (dragMode == -1) return@detectDragGestures
                            val dx = change.position.x - dragStartX
                            if (dragMode == 0 && abs(dx) > 18f) dragMode = 3
                            if (dragMode == 3) {
                                val w = boxSize.width.coerceAtLeast(1)
                                val dur = if (durationMs > 0) durationMs else 0L
                                val deltaMs = (dx / w * 90_000f).toLong()
                                val rawNext = dragStartPos + deltaMs
                                val next = if (dur > 0) rawNext.coerceIn(0L, dur) else rawNext.coerceAtLeast(0L)
                                seekPreview = next
                                gestureHud = "${fmt(next)} / ${fmt(dur)}"
                            }
                        },
                        onDragEnd = {
                            if (dragMode == 3 && seekPreview >= 0) {
                                seekTo(seekPreview)
                            }
                            dragMode = 0
                            seekPreview = -1L
                        },
                        onDragCancel = {
                            dragMode = 0
                            seekPreview = -1L
                        }
                    )
                }
        ) {
            // Video surface sized to preserve aspect ratio
            BoxWithConstraints(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                val maxW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
                val maxH = constraints.maxHeight.toFloat().coerceAtLeast(1f)
                val vw = if (videoW > 0) videoW.toFloat() else maxW
                val vh = if (videoH > 0) videoH.toFloat() else maxH
                val videoRatio = vw / vh
                val boxRatio = maxW / maxH
                val (targetW, targetH) = if (videoRatio > boxRatio) {
                    maxW to (maxW / videoRatio)
                } else {
                    (maxH * videoRatio) to maxH
                }
                val wDp = with(density) { targetW.toDp() }
                val hDp = with(density) { targetH.toDp() }
                AndroidView(
                    factory = { ctx ->
                        TextureView(ctx).also { tv ->
                            texture = tv
                            try {
                                player?.setVideoTextureView(tv)
                            } catch (_: Exception) {
                            }
                        }
                    },
                    update = { tv ->
                        if (texture !== tv) {
                            texture = tv
                            try {
                                player?.setVideoTextureView(tv)
                            } catch (_: Exception) {
                            }
                        }
                    },
                    modifier = Modifier.size(wDp, hDp)
                )
            }

            if (isBuffering && errorText == null) {
                androidx.compose.material3.CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center),
                    color = cs.primary
                )
            }

            if (gestureHud != null) {
                Surface(
                    modifier = Modifier.align(Alignment.Center),
                    color = Color.Black.copy(alpha = 0.72f),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text(
                        text = gestureHud.orEmpty(),
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
            }

            if (errorText != null) {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = errorText.orEmpty(),
                        color = Color.White,
                        fontSize = 12.sp,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = cs.primary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .clickable {
                                    resumeMs = positionMs
                                    errorText = null
                                    attempt = 0
                                }
                        ) {
                            Text(
                                text = "Retry",
                                color = cs.onPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = Color.White.copy(alpha = 0.2f),
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { onExpand(currentPos()) }
                        ) {
                            Text(
                                text = "Full screen",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = controlsVisible,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    // Top bar: title + collapse + fullscreen + close
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.TopCenter)
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent)
                                )
                            )
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = request.title.ifBlank { Lang.t("ভিডিও") },
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .padding(start = 6.dp)
                        )
                        IconButton(
                            onClick = {
                                val pos = currentPos()
                                try {
                                    player?.pause()
                                } catch (_: Exception) {
                                }
                                onExpand(pos)
                            },
                            modifier = Modifier
                                .size(34.dp)
                                .testTag("popup_player_expand")
                        ) {
                            Icon(
                                painter = androidx.compose.ui.res.painterResource(R.drawable.ic_fullscreen),
                                contentDescription = "Full screen",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(
                            onClick = onClose,
                            modifier = Modifier
                                .size(34.dp)
                                .testTag("popup_player_close")
                        ) {
                            Icon(
                                painter = androidx.compose.ui.res.painterResource(R.drawable.ic_close),
                                contentDescription = "Close player",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    // Center controls
                    Row(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = { seekTo(currentPos() - 10_000L) },
                            modifier = Modifier
                                .size(40.dp)
                                .background(Color.Black.copy(alpha = 0.45f), CircleShape)
                        ) {
                            Icon(
                                painter = androidx.compose.ui.res.painterResource(R.drawable.ic_replay_10),
                                contentDescription = "Back 10 seconds",
                                tint = Color.White,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                        IconButton(
                            onClick = { togglePlay() },
                            modifier = Modifier
                                .size(52.dp)
                                .background(cs.primary, CircleShape)
                                .testTag("popup_player_play_pause")
                        ) {
                            Icon(
                                painter = androidx.compose.ui.res.painterResource(
                                    if (isPlaying) R.drawable.ic_pause else R.drawable.ic_play_arrow
                                ),
                                contentDescription = "Play / pause",
                                tint = cs.onPrimary,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                        IconButton(
                            onClick = { seekTo(currentPos() + 10_000L) },
                            modifier = Modifier
                                .size(40.dp)
                                .background(Color.Black.copy(alpha = 0.45f), CircleShape)
                        ) {
                            Icon(
                                painter = androidx.compose.ui.res.painterResource(R.drawable.ic_forward_10),
                                contentDescription = "Forward 10 seconds",
                                tint = Color.White,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }

                    // Bottom bar: slider + mute + speed
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.BottomCenter)
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Transparent, Color.Black.copy(alpha = 0.82f))
                                )
                            )
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        val effectiveDuration = durationMs.coerceAtLeast(1L)
                        val fraction = if (userDraggingSlider) {
                            sliderFraction
                        } else {
                            (positionMs.toFloat() / effectiveDuration.toFloat()).coerceIn(0f, 1f)
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = fmt(
                                    if (userDraggingSlider) (sliderFraction * effectiveDuration).toLong() else positionMs
                                ),
                                color = Color.White,
                                fontSize = 10.sp
                            )
                            Slider(
                                value = fraction,
                                onValueChange = {
                                    userDraggingSlider = true
                                    sliderFraction = it
                                },
                                onValueChangeFinished = {
                                    userDraggingSlider = false
                                    seekTo((sliderFraction * effectiveDuration).toLong())
                                },
                                colors = SliderDefaults.colors(
                                    thumbColor = cs.primary,
                                    activeTrackColor = cs.primary,
                                    inactiveTrackColor = Color.White.copy(alpha = 0.3f)
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(horizontal = 6.dp)
                            )
                            Text(
                                text = fmt(durationMs),
                                color = Color.White,
                                fontSize = 10.sp
                            )
                            IconButton(
                                onClick = {
                                    isMuted = !isMuted
                                    try {
                                        player?.volume = if (isMuted) 0f else 1f
                                    } catch (_: Exception) {
                                    }
                                },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    painter = androidx.compose.ui.res.painterResource(
                                        if (isMuted) R.drawable.ic_volume_off else R.drawable.ic_volume_up
                                    ),
                                    contentDescription = "Mute",
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Surface(
                                color = Color.White.copy(alpha = 0.16f),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        val next = when (speed) {
                                            1f -> 1.25f
                                            1.25f -> 1.5f
                                            1.5f -> 2f
                                            else -> 1f
                                        }
                                        speed = next
                                        try {
                                            player?.playbackParameters = PlaybackParameters(next)
                                        } catch (_: Exception) {
                                        }
                                    }
                            ) {
                                Text(
                                    text = "${speed}x",
                                    color = Color.White,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
