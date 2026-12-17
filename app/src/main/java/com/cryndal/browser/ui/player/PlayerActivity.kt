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
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.TextureView
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.Toast
import android.widget.VideoView
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.res.painterResource
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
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
import com.cryndal.browser.core.PrefsStore
import com.cryndal.browser.core.RefreshRate
import com.cryndal.browser.ui.theme.CryndalTheme
import com.cryndal.browser.ui.theme.ThemeMode
import kotlinx.coroutines.delay
import java.util.Locale

private enum class AspectMode(val labelKey: String) {
    FIT("ফিট"),
    FILL("ভরাট"),
    STRETCH("টান")
}

private data class AudioTrackOption(
    val label: String,
    val groupIndex: Int,
    val trackIndex: Int,
    val supported: Boolean,
    val selected: Boolean
)

@UnstableApi
class PlayerActivity : ComponentActivity() {

    private var url: String = ""
    private var audioUrl: String = ""
    private var videoTitle: String = ""
    private var cookie: String = ""
    private var referer: String = ""
    private var agent: String = ""
    private var origin: String = ""
    private var mimeHint: String = ""
    private var extraHeaders: Map<String, String> = emptyMap()
    private var startMs: Long = 0L

    private var exoPlayer: ExoPlayer? = null
    private var videoSurfaceView: TextureView? = null
    private var legacyVideoView: VideoView? = null
    private var useLegacy by mutableStateOf(false)
    private var swDecoder by mutableStateOf(false)

    private var isPlaying by mutableStateOf(false)
    private var isBuffering by mutableStateOf(true)
    private var isMuted by mutableStateOf(false)
    private var durationMs by mutableLongStateOf(0L)
    private var positionMs by mutableLongStateOf(0L)
    private var lastShownPos by mutableLongStateOf(0L)
    private var lastSeekAt by mutableLongStateOf(0L)
    private var videoWidth by mutableIntStateOf(0)
    private var videoHeight by mutableIntStateOf(0)
    private var speed by mutableFloatStateOf(1f)
    private var aspectMode by mutableStateOf(AspectMode.FIT)
    private var trackOptions by mutableStateOf<List<AudioTrackOption>>(emptyList())

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        RefreshRate.apply(this)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val prefs = PrefsStore.prefs(this)
        Lang.init(this, prefs)
        val themeMode = prefs.getString("theme", ThemeMode.SYSTEM) ?: ThemeMode.SYSTEM
        val materialYou = prefs.getBoolean("materialyou", true)

        url = intent.getStringExtra("url").orEmpty()
        startMs = intent.getLongExtra("startMs", 0L).coerceAtLeast(0L)
        audioUrl = intent.getStringExtra("audioUrl").orEmpty()
        videoTitle = intent.getStringExtra("title").orEmpty()
        cookie = intent.getStringExtra("cookie").orEmpty()
        referer = intent.getStringExtra("referer").orEmpty()
        agent = intent.getStringExtra("agent").orEmpty()
        origin = intent.getStringExtra("origin").orEmpty()
        mimeHint = intent.getStringExtra("mime").orEmpty()
        val hk = intent.getStringArrayListExtra("headerKeys")
        val hv = intent.getStringArrayListExtra("headerValues")
        if (hk != null && hv != null) {
            val hm = LinkedHashMap<String, String>()
            for (i in 0 until minOf(hk.size, hv.size)) {
                val k = hk[i]?.trim().orEmpty()
                val v = hv[i].orEmpty()
                if (k.isNotEmpty() && v.isNotEmpty()) hm[k] = v
            }
            extraHeaders = hm
        }
        if (url.isEmpty()) {
            finish()
            return
        }

        immersive()
        startExo(resumeMs = startMs)

        setContent {
            CryndalTheme(themeMode = themeMode, materialYou = materialYou) {
                PlayerScreen()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        immersive()
    }

    override fun onPause() {
        super.onPause()
        try {
            exoPlayer?.pause()
            if (legacyVideoView?.isPlaying == true) legacyVideoView?.pause()
        } catch (_: Exception) {
        }
    }

    override fun onDestroy() {
        releasePlayer()
        super.onDestroy()
    }

    @Suppress("DEPRECATION")
    private fun immersive() {
        if (Build.VERSION.SDK_INT >= 30) {
            window.insetsController?.let { ic ->
                ic.hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
                ic.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            window.decorView.systemUiVisibility = (
                View.SYSTEM_UI_FLAG_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                    View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                    View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                )
        }
    }

    private fun startExo(resumeMs: Long) {
        releasePlayer()
        useLegacy = false
        isBuffering = true
        lastShownPos = resumeMs
        positionMs = resumeMs

        val headers = buildPlayerHeaders(cookie, referer, origin, extraHeaders)
        headers.entries.removeAll { it.value.isEmpty() }

        val httpFactory = DefaultHttpDataSource.Factory().apply {
            setUserAgent(agent.ifEmpty { "Mozilla/5.0 (Linux; Android) AppleWebKit/537.36 Chrome/122 Mobile Safari/537.36" })
            setAllowCrossProtocolRedirects(true)
            if (headers.isNotEmpty()) setDefaultRequestProperties(headers)
        }
        val dsFactory = DefaultDataSource.Factory(this, httpFactory)

        val renderersFactory = DefaultRenderersFactory(this).apply {
            if (swDecoder) {
                setMediaCodecSelector(swOnlySelector())
            }
        }

        val player = ExoPlayer.Builder(this, renderersFactory)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dsFactory))
            .build()

        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                isBuffering = state == Player.STATE_BUFFERING
                if (state == Player.STATE_READY) {
                    durationMs = player.duration.coerceAtLeast(0L)
                }
                isPlaying = player.isPlaying
            }

            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onVideoSizeChanged(size: VideoSize) {
                if (size.width > 0 && size.height > 0) {
                    videoWidth = size.width
                    videoHeight = size.height
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                val opts = mutableListOf<AudioTrackOption>()
                var count = 0
                for (gIdx in 0 until tracks.groups.size) {
                    val g = tracks.groups[gIdx]
                    if (g.type != C.TRACK_TYPE_AUDIO) continue
                    for (tIdx in 0 until g.length) {
                        count++
                        val fmt = g.getTrackFormat(tIdx)
                        val lang = fmt.language?.let { Locale(it).displayLanguage }?.takeIf { it.isNotEmpty() }
                            ?: "${Lang.t("অডিও")} $count"
                        val label = buildString {
                            append(lang)
                            if (fmt.channelCount > 2) append(" · ${fmt.channelCount}ch")
                            if (!g.isTrackSupported(tIdx)) append(" (${Lang.t("চলবে না")})")
                        }
                        opts.add(
                            AudioTrackOption(
                                label = label,
                                groupIndex = gIdx,
                                trackIndex = tIdx,
                                supported = g.isTrackSupported(tIdx),
                                selected = g.isTrackSelected(tIdx)
                            )
                        )
                    }
                }
                trackOptions = opts
            }

            override fun onPlayerError(error: PlaybackException) {
                if (!swDecoder) {
                    swDecoder = true
                    startExo(player.currentPosition.coerceAtLeast(0L))
                } else {
                    startLegacy()
                }
            }
        })

        exoPlayer = player
        videoSurfaceView?.let { player.setVideoTextureView(it) }
        fun mediaItemFor(link: String, hintMime: String = ""): MediaItem {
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
        if (audioUrl.isNotEmpty()) {
            val msFactory = DefaultMediaSourceFactory(dsFactory)
            val vSrc = msFactory.createMediaSource(mediaItemFor(url, mimeHint))
            val aSrc = msFactory.createMediaSource(mediaItemFor(audioUrl))
            player.setMediaSource(MergingMediaSource(vSrc, aSrc))
        } else {
            player.setMediaItem(mediaItemFor(url, mimeHint))
        }
        player.playbackParameters = PlaybackParameters(speed)
        player.volume = if (isMuted) 0f else 1f
        if (resumeMs > 0) player.seekTo(resumeMs)
        player.prepare()
        player.playWhenReady = true
    }

    private fun swOnlySelector(): MediaCodecSelector {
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

    private fun startLegacy() {
        releasePlayer()
        useLegacy = true
        isBuffering = true
    }

    private fun releasePlayer() {
        try {
            exoPlayer?.release()
        } catch (_: Exception) {
        }
        exoPlayer = null
        try {
            legacyVideoView?.stopPlayback()
        } catch (_: Exception) {
        }
    }

    private fun currentPos(): Long {
        return if (useLegacy) {
            (legacyVideoView?.currentPosition ?: 0).toLong()
        } else {
            exoPlayer?.currentPosition?.coerceAtLeast(0L) ?: 0L
        }
    }

    private fun totalDur(): Long {
        return if (useLegacy) {
            (legacyVideoView?.duration ?: 0).coerceAtLeast(0).toLong()
        } else {
            exoPlayer?.duration?.coerceAtLeast(0L) ?: durationMs
        }
    }

    private fun seekTo(pos: Long) {
        val dur = totalDur()
        val target = if (dur > 0) pos.coerceIn(0L, dur) else pos.coerceAtLeast(0L)
        lastSeekAt = System.currentTimeMillis()
        lastShownPos = target
        positionMs = target
        if (useLegacy) {
            legacyVideoView?.seekTo(target.toInt())
        } else {
            exoPlayer?.seekTo(target)
        }
    }

    private fun togglePlay() {
        if (useLegacy) {
            val vv = legacyVideoView ?: return
            if (vv.isPlaying) {
                vv.pause()
                isPlaying = false
            } else {
                vv.start()
                isPlaying = true
            }
        } else {
            val p = exoPlayer ?: return
            if (p.isPlaying) p.pause() else p.play()
        }
    }

    @Composable
    private fun PlayerScreen() {
        var controlsVisible by remember { mutableStateOf(true) }
        var showAudioDialog by remember { mutableStateOf(false) }
        var showSpeedDialog by remember { mutableStateOf(false) }
        var gestureHud by remember { mutableStateOf<String?>(null) }
        var containerSize by remember { mutableStateOf(IntSize.Zero) }
        var userDraggingSlider by remember { mutableStateOf(false) }
        var sliderFraction by remember { mutableFloatStateOf(0f) }

        val audioManager = remember { getSystemService(Context.AUDIO_SERVICE) as AudioManager }
        val maxVolume = remember { audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }
        val density = LocalDensity.current

        BackHandler(enabled = controlsVisible) {
            controlsVisible = false
        }

        LaunchedEffect(controlsVisible, isPlaying) {
            if (controlsVisible && isPlaying) {
                delay(3800)
                controlsVisible = false
            }
        }

        LaunchedEffect(gestureHud) {
            if (gestureHud != null) {
                delay(900)
                gestureHud = null
            }
        }

        LaunchedEffect(Unit) {
            while (true) {
                delay(250)
                val dur = totalDur()
                if (dur > 0) durationMs = dur
                if (!userDraggingSlider) {
                    val raw = currentPos()
                    val now = System.currentTimeMillis()
                    if (now - lastSeekAt < 1200) {
                        lastShownPos = maxOf(lastShownPos, raw)
                    } else if (raw >= lastShownPos || lastShownPos - raw > 2500) {
                        lastShownPos = raw
                    }
                    positionMs = lastShownPos
                }
            }
        }

        val barGuardPx = with(density) { 88.dp.toPx() }
        var dragMode by remember { mutableStateOf(0) } // 1=brightness, 2=volume, 3=seek
        var dragStartX by remember { mutableFloatStateOf(0f) }
        var dragStartY by remember { mutableFloatStateOf(0f) }
        var startBright by remember { mutableFloatStateOf(0.5f) }
        var startVol by remember { mutableIntStateOf(0) }
        var startSeekPos by remember { mutableLongStateOf(0L) }
        var seekPreview by remember { mutableLongStateOf(-1L) }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .onSizeChanged { containerSize = it }
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { controlsVisible = !controlsVisible },
                        onDoubleTap = { offset ->
                            if (offset.x < containerSize.width / 2f) {
                                seekTo(currentPos() - 10_000L)
                                gestureHud = "-10s"
                            } else {
                                seekTo(currentPos() + 10_000L)
                                gestureHud = "+10s"
                            }
                        }
                    )
                }
                .pointerInput(containerSize) {
                    detectDragGestures(
                        onDragStart = { start ->
                            dragMode = 0
                            dragStartX = start.x
                            dragStartY = start.y
                            if (controlsVisible && start.y > containerSize.height - barGuardPx) {
                                dragMode = -1
                                return@detectDragGestures
                            }
                            val curBright = window.attributes.screenBrightness
                            startBright = if (curBright < 0f) 0.5f else curBright
                            startVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                            startSeekPos = currentPos()
                            seekPreview = -1L
                        },
                        onDrag = { change, _ ->
                            if (dragMode == -1) return@detectDragGestures
                            val dx = change.position.x - dragStartX
                            val dy = change.position.y - dragStartY
                            if (dragMode == 0 && (kotlin.math.abs(dx) > 22f || kotlin.math.abs(dy) > 22f)) {
                                dragMode = when {
                                    kotlin.math.abs(dx) > kotlin.math.abs(dy) -> 3
                                    dragStartX < containerSize.width / 2f -> 1
                                    else -> 2
                                }
                            }
                            when (dragMode) {
                                1 -> {
                                    val delta = -dy / containerSize.height.coerceAtLeast(1) * 1.4f
                                    val b = (startBright + delta).coerceIn(0.02f, 1f)
                                    val lp = window.attributes
                                    lp.screenBrightness = b
                                    window.attributes = lp
                                    gestureHud = "☀ ${(b * 100).toInt()}%"
                                }
                                2 -> {
                                    val delta = -dy / containerSize.height.coerceAtLeast(1) * maxVolume * 1.4f
                                    val v = (startVol + delta.toInt()).coerceIn(0, maxVolume)
                                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0)
                                    gestureHud = "🔊 ${(v * 100 / maxVolume)}%"
                                }
                                3 -> {
                                    val dur = totalDur()
                                    if (dur > 0) {
                                        val deltaMs = (dx / containerSize.width.coerceAtLeast(1) * 90_000f).toLong()
                                        val next = (startSeekPos + deltaMs).coerceIn(0L, dur)
                                        seekPreview = next
                                        gestureHud = "${formatTime(next)} / ${formatTime(dur)}"
                                    }
                                }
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
            // Video rendering surface sized by aspectMode
            BoxWithConstraints(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                val maxW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
                val maxH = constraints.maxHeight.toFloat().coerceAtLeast(1f)
                val vw = if (videoWidth > 0) videoWidth.toFloat() else maxW
                val vh = if (videoHeight > 0) videoHeight.toFloat() else maxH
                val videoRatio = vw / vh
                val boxRatio = maxW / maxH

                val (targetW, targetH) = when (aspectMode) {
                    AspectMode.FIT -> {
                        if (videoRatio > boxRatio) maxW to (maxW / videoRatio)
                        else (maxH * videoRatio) to maxH
                    }
                    AspectMode.FILL -> {
                        if (videoRatio > boxRatio) (maxH * videoRatio) to maxH
                        else maxW to (maxW / videoRatio)
                    }
                    AspectMode.STRETCH -> maxW to maxH
                }

                val wDp = with(density) { targetW.toDp() }
                val hDp = with(density) { targetH.toDp() }

                if (useLegacy) {
                    AndroidView(
                        factory = { ctx ->
                            VideoView(ctx).apply {
                                legacyVideoView = this
                                val headers = buildPlayerHeaders(cookie, referer, origin, extraHeaders)
                                if (agent.isNotEmpty()) headers["User-Agent"] = agent
                                setVideoURI(Uri.parse(url), headers)
                                setOnPreparedListener { mp ->
                                    isBuffering = false
                                    durationMs = duration.toLong().coerceAtLeast(0L)
                                    if (mp.videoWidth > 0 && mp.videoHeight > 0) {
                                        videoWidth = mp.videoWidth
                                        videoHeight = mp.videoHeight
                                    }
                                    start()
                                    this@PlayerActivity.isPlaying = true
                                }
                                setOnErrorListener { _, _, _ ->
                                    isBuffering = false
                                    Toast.makeText(
                                        this@PlayerActivity,
                                        Lang.t("এই ভিডিওটা চালানো যাচ্ছে না"),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                    true
                                }
                            }
                        },
                        modifier = Modifier.size(wDp, hDp)
                    )
                } else {
                    AndroidView(
                        factory = { ctx ->
                            TextureView(ctx).also { tv ->
                                videoSurfaceView = tv
                                exoPlayer?.setVideoTextureView(tv)
                            }
                        },
                        modifier = Modifier.size(wDp, hDp)
                    )
                }
            }

            if (isBuffering) {
                CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center),
                    color = MaterialTheme.colorScheme.primary
                )
            }

            if (gestureHud != null) {
                Surface(
                    modifier = Modifier.align(Alignment.Center),
                    color = Color.Black.copy(alpha = 0.72f),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Text(
                        text = gestureHud.orEmpty(),
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)
                    )
                }
            }

            AnimatedVisibility(
                visible = controlsVisible,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    // Top bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.TopCenter)
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Black.copy(alpha = 0.75f), Color.Transparent)
                                )
                            )
                            .statusBarsPadding()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = { finish() },
                            modifier = Modifier.testTag("player_back_button")
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_arrow_back),
                                contentDescription = stringResource(R.string.cd_back),
                                tint = Color.White
                            )
                        }
                        Text(
                            text = videoTitle.ifEmpty { Lang.t("ভিডিও") },
                            color = Color.White,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        // Decoder pill
                        Surface(
                            color = Color.White.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(20.dp))
                                .clickable {
                                    swDecoder = !swDecoder
                                    Toast.makeText(
                                        this@PlayerActivity,
                                        Lang.t(if (swDecoder) "সফটওয়্যার ডিকোডার" else "হার্ডওয়্যার ডিকোডার"),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                    startExo(currentPos())
                                }
                                .testTag("player_decoder_button")
                        ) {
                            Text(
                                text = if (swDecoder) "SW" else "HW",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }

                    // Center playback controls
                    Row(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalArrangement = Arrangement.spacedBy(28.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = { seekTo(currentPos() - 10_000L) },
                            modifier = Modifier
                                .size(52.dp)
                                .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                                .testTag("player_rewind_button")
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_replay_10),
                                contentDescription = stringResource(R.string.cd_rewind),
                                tint = Color.White,
                                modifier = Modifier.size(30.dp)
                            )
                        }

                        IconButton(
                            onClick = { togglePlay() },
                            modifier = Modifier
                                .size(68.dp)
                                .background(MaterialTheme.colorScheme.primary, CircleShape)
                                .testTag("player_play_pause_button")
                        ) {
                            Icon(
                                painter = painterResource(if (isPlaying) R.drawable.ic_pause else R.drawable.ic_play_arrow),
                                contentDescription = stringResource(R.string.cd_play_pause),
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(38.dp)
                            )
                        }

                        IconButton(
                            onClick = { seekTo(currentPos() + 10_000L) },
                            modifier = Modifier
                                .size(52.dp)
                                .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                                .testTag("player_forward_button")
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_forward_10),
                                contentDescription = stringResource(R.string.cd_fast_forward),
                                tint = Color.White,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                    }

                    // Bottom bar
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.BottomCenter)
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))
                                )
                            )
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 10.dp)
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
                                text = formatTime(
                                    if (userDraggingSlider) (sliderFraction * effectiveDuration).toLong() else positionMs
                                ),
                                color = Color.White,
                                fontSize = 12.sp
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
                                    thumbColor = MaterialTheme.colorScheme.primary,
                                    activeTrackColor = MaterialTheme.colorScheme.primary,
                                    inactiveTrackColor = Color.White.copy(alpha = 0.3f)
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(horizontal = 10.dp)
                                    .testTag("player_seek_slider")
                            )
                            Text(
                                text = formatTime(durationMs),
                                color = Color.White,
                                fontSize = 12.sp
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = {
                                        isMuted = !isMuted
                                        exoPlayer?.volume = if (isMuted) 0f else 1f
                                    },
                                    modifier = Modifier.testTag("player_mute_button")
                                ) {
                                    Icon(
                                        painter = painterResource(if (isMuted) R.drawable.ic_volume_off else R.drawable.ic_volume_up),
                                        contentDescription = stringResource(R.string.cd_mute),
                                        tint = Color.White
                                    )
                                }
                                IconButton(
                                    onClick = { showAudioDialog = true },
                                    modifier = Modifier.testTag("player_audio_button")
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_audiotrack),
                                        contentDescription = stringResource(R.string.cd_audio_track),
                                        tint = Color.White
                                    )
                                }
                            }

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    color = Color.White.copy(alpha = 0.16f),
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(16.dp))
                                        .clickable { showSpeedDialog = true }
                                        .testTag("player_speed_button")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_speed),
                                            contentDescription = stringResource(R.string.cd_speed),
                                            tint = Color.White,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text("${speed}x", color = Color.White, fontSize = 12.sp)
                                    }
                                }

                                Surface(
                                    color = Color.White.copy(alpha = 0.16f),
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(16.dp))
                                        .clickable {
                                            val all = AspectMode.entries
                                            aspectMode = all[(aspectMode.ordinal + 1) % all.size]
                                        }
                                        .testTag("player_aspect_button")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_aspect_ratio),
                                            contentDescription = stringResource(R.string.cd_aspect),
                                            tint = Color.White,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text(Lang.t(aspectMode.labelKey), color = Color.White, fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (showSpeedDialog) {
            val speeds = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
            AlertDialog(
                onDismissRequest = { showSpeedDialog = false },
                title = { Text(Lang.t("গতি")) },
                text = {
                    Column {
                        speeds.forEach { s ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        speed = s
                                        exoPlayer?.playbackParameters = PlaybackParameters(s)
                                        showSpeedDialog = false
                                    }
                                    .padding(vertical = 12.dp, horizontal = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("${s}x")
                                if (s == speed) Text("✓", color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showSpeedDialog = false }) { Text(Lang.t("বন্ধ")) }
                }
            )
        }

        if (showAudioDialog) {
            AlertDialog(
                onDismissRequest = { showAudioDialog = false },
                title = { Text(Lang.t("অডিও ট্র্যাক")) },
                text = {
                    if (trackOptions.isEmpty()) {
                        Text(Lang.t("অডিও ট্র্যাক নেই"))
                    } else {
                        Column {
                            trackOptions.forEach { opt ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable(enabled = opt.supported) {
                                            val p = exoPlayer ?: return@clickable
                                            val g = p.currentTracks.groups.getOrNull(opt.groupIndex) ?: return@clickable
                                            p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
                                                .setOverrideForType(TrackSelectionOverride(g.mediaTrackGroup, opt.trackIndex))
                                                .build()
                                            showAudioDialog = false
                                        }
                                        .padding(vertical = 12.dp, horizontal = 12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = opt.label,
                                        color = if (opt.supported) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (opt.selected) Text("✓", color = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showAudioDialog = false }) { Text(Lang.t("বন্ধ")) }
                }
            )
        }
    }

    private fun formatTime(ms: Long): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        val hrs = totalSec / 3600L
        val min = (totalSec % 3600L) / 60L
        val sec = totalSec % 60L
        return if (hrs > 0) {
            String.format(Locale.US, "%d:%02d:%02d", hrs, min, sec)
        } else {
            String.format(Locale.US, "%d:%02d", min, sec)
        }
    }
}
