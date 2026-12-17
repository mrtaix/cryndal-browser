/*
 * Copyright © 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.cryndal.browser.ui.browser

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Rect
import android.net.Uri
import android.net.http.SslError
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.print.PrintAttributes
import android.print.PrintManager
import android.provider.MediaStore
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Base64
import android.util.Log
import android.view.MotionEvent
import android.view.PixelCopy
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowInsets
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.JavascriptInterface
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.ServiceWorkerClient
import android.webkit.ServiceWorkerController
import android.webkit.SslErrorHandler
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebViewDatabase
import androidx.annotation.RequiresApi
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.webkit.ScriptHandler
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.cryndal.browser.BuildConfig
import com.cryndal.browser.MainActivity
import com.cryndal.browser.R
import com.cryndal.browser.ai.AiActionStep
import com.cryndal.browser.ai.AiAttachment
import com.cryndal.browser.ai.AiAttachmentHelper
import com.cryndal.browser.ai.AiChatSession
import com.cryndal.browser.ai.AiConfigState
import com.cryndal.browser.ai.AiMessage
import com.cryndal.browser.ai.AiRepository
import com.cryndal.browser.ai.AiResponse
import com.cryndal.browser.ai.AiThinkingLevel
import com.cryndal.browser.ai.CryndalAiRepository
import com.cryndal.browser.ai.CustomApiProvider
import com.cryndal.browser.core.AdBlock
import com.cryndal.browser.core.ApkProvider
import com.cryndal.browser.core.BrowserRole
import com.cryndal.browser.core.DownloadRecord
import com.cryndal.browser.core.Favicon
import com.cryndal.browser.core.Lang
import com.cryndal.browser.core.Langs
import com.cryndal.browser.core.PrefsStore
import com.cryndal.browser.extensions.ExtensionsEngine
import com.cryndal.browser.extensions.PendingScriptInstall
import com.cryndal.browser.extensions.RunAtPhase
import com.cryndal.browser.media.DownloadApps
import com.cryndal.browser.media.Downloader
import com.cryndal.browser.media.MediaCandidate
import com.cryndal.browser.media.MediaFinder
import com.cryndal.browser.media.Muxer
import com.cryndal.browser.media.Notify
import com.cryndal.browser.media.Pot
import com.cryndal.browser.media.Tube
import com.cryndal.browser.media.Updater
import com.cryndal.browser.security.Autofill
import com.cryndal.browser.security.Creds
import com.cryndal.browser.ui.theme.ThemeMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Collections
import java.util.Locale
import java.util.UUID
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume

data class ThemeHexSpec(
    val bgHex: String = "ffffff",
    val surfaceHex: String = "f3f7f5",
    val surface2Hex: String = "e9f0ec",
    val textHex: String = "0d1412",
    val mutedHex: String = "667471",
    val accentHex: String = "007a5a",
    val onAccentHex: String = "ffffff",
    val lineHex: String = "e4ebe7",
    val isDark: Boolean = false
)

data class SniffedMedia(
    val url: String,
    val ts: Long,
    val kind: String = "",
    val mime: String = "",
    val referer: String = "",
    val origin: String = "",
    val userAgent: String = "",
    val source: String = "",
    val headers: Map<String, String> = emptyMap()
)

data class PlayerLaunchRequest(
    val url: String,
    val title: String,
    val cookie: String,
    val referer: String,
    val agent: String,
    val audioUrl: String = "",
    val startPositionMs: Long = 0L,
    val origin: String = "",
    val mime: String = "",
    val headers: Map<String, String> = emptyMap()
)

data class PendingDownloadPerm(
    val url: String,
    val ua: String?,
    val cd: String?,
    val mime: String?,
    val length: Long,
    val tubeData: TubePickerData? = null,
    val tubeIndex: Int = -1
)

class BrowserViewModel(application: Application) : AndroidViewModel(application) {
    companion object {
        const val HOME_ASSET = "file:///android_asset/home.html"
        const val MAX_TABS = 50
        private const val SITES_REV = 4
        private val OLD_SITE_URLS = setOf(
            "https://www.youtube.com",
            "https://en.m.wikipedia.org",
            "https://www.bbc.com/bengali",
            "https://www.bbc.com/news",
            "https://www.prothomalo.com",
            "https://bn.wikipedia.org",
            "https://translate.google.com"
        )
        private val TUBE_PKGS = arrayOf("com.skyble.tube", "com.skyble.tube.plugin")
        private val TUBE_ACTIONS = arrayOf("com.skyble.tube.OPEN", "com.skyble.tube.plugin.OPEN")
        private const val PLUGIN_APK_URL =
            "https://github.com/cryndal-software/skyble-tube/releases/latest/download/SkybleTube-1.3.apk"
        private val MEDIA_EXT = arrayOf(".m3u8", ".mpd", ".mp4", ".m4v", ".webm", ".mkv", ".mp3", ".m4a")
    }

    private val appCtx: Context = application.applicationContext
    private val prefs = PrefsStore.prefs(appCtx)

    private val holders = mutableListOf<TabHolder>()
    private val sniffed = Collections.synchronizedMap(WeakHashMap<WebView, LinkedHashMap<String, SniffedMedia>>())
    private val playerScriptHandlers = Collections.synchronizedMap(WeakHashMap<WebView, ScriptHandler>())
    private val badAds = HashSet<String>()

    private var themeHex = ThemeHexSpec()
    private var uaWebView: String = ""
    private var uaMobile: String = ""
    private var uaDesktop: String =
        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Safari/537.36"
    private var uaTablet: String =
        "Mozilla/5.0 (Linux; Android 14; Pixel Tablet) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Safari/537.36"

    private var suggestJob: Job? = null
    private var thumbJob: Job? = null
    private var publishTabsJob: Job? = null
    private var undoBannerJob: Job? = null
    private var thumbCaptureInFlight = false
    private var suggestRemoteQuery = ""
    private var suggestRemote = emptyList<String>()

    private var lastAutoHost = ""
    private var lastUpdateShown: String? = null
    private var updateCheckedAt = 0L
    private var startupUpdateChecked = false
    private var startupDefaultPromptChecked = false
    private var scrollDeltaAccum = 0
    private var lastBarToggleAtMs = 0L

    private var fileChooserCallback: ValueCallback<Array<Uri>>? = null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null
    private var customViewToken: Long = 0L
    private var lastPlayerOpenUrl: String = ""
    private var lastPlayerOpenAt: Long = 0L
    private var skipNextSessionSaveOnPause: Boolean = false

    private val _tabs = MutableStateFlow<List<TabSnapshot>>(emptyList())
    val tabs: StateFlow<List<TabSnapshot>> = _tabs.asStateFlow()

    private val _activeTabId = MutableStateFlow("")
    val activeTabId: StateFlow<String> = _activeTabId.asStateFlow()

    private val _addressText = MutableStateFlow("")
    val addressText: StateFlow<String> = _addressText.asStateFlow()

    private val _isUrlFocused = MutableStateFlow(false)
    val isUrlFocused: StateFlow<Boolean> = _isUrlFocused.asStateFlow()

    private val _overlay = MutableStateFlow(BrowserOverlay.NONE)
    val overlay: StateFlow<BrowserOverlay> = _overlay.asStateFlow()

    private val _suggestions = MutableStateFlow<List<SuggestItem>>(emptyList())
    val suggestions: StateFlow<List<SuggestItem>> = _suggestions.asStateFlow()

    private val _bookmarks = MutableStateFlow<List<PageRecord>>(emptyList())
    val bookmarks: StateFlow<List<PageRecord>> = _bookmarks.asStateFlow()

    private val _history = MutableStateFlow<List<PageRecord>>(emptyList())
    val history: StateFlow<List<PageRecord>> = _history.asStateFlow()

    private val _sites = MutableStateFlow<List<SavedSite>>(emptyList())
    val sites: StateFlow<List<SavedSite>> = _sites.asStateFlow()

    val activeDownloads = Downloader.activeFlow
    val downloadHistory: StateFlow<List<DownloadRecord>> = PrefsStore.records

    private val _doneBanner = MutableStateFlow<DoneBannerData?>(null)
    val doneBanner: StateFlow<DoneBannerData?> = _doneBanner.asStateFlow()

    private val _autofillPrompt = MutableStateFlow<AutofillPrompt?>(null)
    val autofillPrompt: StateFlow<AutofillPrompt?> = _autofillPrompt.asStateFlow()

    private val _saveCredPrompt = MutableStateFlow<AutofillPrompt?>(null)
    val saveCredPrompt: StateFlow<AutofillPrompt?> = _saveCredPrompt.asStateFlow()

    private val _pendingSsl = MutableStateFlow<PendingSslWarning?>(null)
    val pendingSsl: StateFlow<PendingSslWarning?> = _pendingSsl.asStateFlow()

    private val _jsDialogPrompt = MutableStateFlow<JsDialogPrompt?>(null)
    val jsDialogPrompt: StateFlow<JsDialogPrompt?> = _jsDialogPrompt.asStateFlow()

    private val _sitePermissionPrompt = MutableStateFlow<SitePermissionPrompt?>(null)
    val sitePermissionPrompt: StateFlow<SitePermissionPrompt?> = _sitePermissionPrompt.asStateFlow()

    private val _webNotificationPrompt = MutableStateFlow<WebNotificationPermissionPrompt?>(null)
    val webNotificationPrompt: StateFlow<WebNotificationPermissionPrompt?> = _webNotificationPrompt.asStateFlow()

    private val incognitoNotifPerms = ConcurrentHashMap<String, String>()
    private var pendingWebNotifPromptAfterOsPerm: WebNotificationPermissionPrompt? = null
    private var pendingSiteNotifToggle: Triple<String, String, Boolean>? = null

    private val _siteNotifVersion = MutableStateFlow(0)
    val siteNotifVersion: StateFlow<Int> = _siteNotifVersion.asStateFlow()

    private val _undoClosedBanner = MutableStateFlow<UndoClosedTabBanner?>(null)
    val undoClosedBanner: StateFlow<UndoClosedTabBanner?> = _undoClosedBanner.asStateFlow()

    private val _pullToRefreshEnabled = MutableStateFlow(prefs.getBoolean("pull_refresh", true))
    val pullToRefreshEnabled: StateFlow<Boolean> = _pullToRefreshEnabled.asStateFlow()

    private val _profileHeader = MutableStateFlow<Pair<String, ImageBitmap?>>(Pair("", null))
    val profileHeader: StateFlow<Pair<String, ImageBitmap?>> = _profileHeader.asStateFlow()

    private val _linkSheet = MutableStateFlow<LinkSheetData?>(null)
    val linkSheet: StateFlow<LinkSheetData?> = _linkSheet.asStateFlow()

    private val _mediaPicker = MutableStateFlow<List<MediaCandidate>?>(null)
    val mediaPicker: StateFlow<List<MediaCandidate>?> = _mediaPicker.asStateFlow()

    private val _videoPlayerPicker = MutableStateFlow<List<MediaCandidate>?>(null)
    val videoPlayerPicker: StateFlow<List<MediaCandidate>?> = _videoPlayerPicker.asStateFlow()

    private val _tubePicker = MutableStateFlow<TubePickerData?>(null)
    val tubePicker: StateFlow<TubePickerData?> = _tubePicker.asStateFlow()

    private val _downloadPicker = MutableStateFlow<DownloadPickerData?>(null)
    val downloadPicker: StateFlow<DownloadPickerData?> = _downloadPicker.asStateFlow()

    private val _translateSheet = MutableStateFlow(false)
    val translateSheet: StateFlow<Boolean> = _translateSheet.asStateFlow()

    private val _langPickerSheet = MutableStateFlow(false)
    val langPickerSheet: StateFlow<Boolean> = _langPickerSheet.asStateFlow()

    private val _siteEditor = MutableStateFlow<Pair<Boolean, SavedSite?>?>(null)
    val siteEditor: StateFlow<Pair<Boolean, SavedSite?>?> = _siteEditor.asStateFlow()

    private val _updatePrompt = MutableStateFlow<UpdatePromptData?>(null)
    val updatePrompt: StateFlow<UpdatePromptData?> = _updatePrompt.asStateFlow()

    private val _knownUpdate = MutableStateFlow<UpdatePromptData?>(null)
    val knownUpdate: StateFlow<UpdatePromptData?> = _knownUpdate.asStateFlow()

    private val _networkCheckText = MutableStateFlow<String?>(null)
    val networkCheckText: StateFlow<String?> = _networkCheckText.asStateFlow()

    private val _aboutDialog = MutableStateFlow(false)
    val aboutDialog: StateFlow<Boolean> = _aboutDialog.asStateFlow()

    private val _isDefaultBrowser = MutableStateFlow(false)
    val isDefaultBrowser: StateFlow<Boolean> = _isDefaultBrowser.asStateFlow()

    private val _defaultBrowserPromptVisible = MutableStateFlow(false)
    val defaultBrowserPromptVisible: StateFlow<Boolean> = _defaultBrowserPromptVisible.asStateFlow()

    private val _findVisible = MutableStateFlow(false)
    val findVisible: StateFlow<Boolean> = _findVisible.asStateFlow()

    private val _findQuery = MutableStateFlow("")
    val findQuery: StateFlow<String> = _findQuery.asStateFlow()

    private val _findMatchText = MutableStateFlow("")
    val findMatchText: StateFlow<String> = _findMatchText.asStateFlow()

    private val _fullscreenView = MutableStateFlow<View?>(null)
    val fullscreenView: StateFlow<View?> = _fullscreenView.asStateFlow()

    private val _desktopMode = MutableStateFlow(false)
    val desktopMode: StateFlow<Boolean> = _desktopMode.asStateFlow()

    private val _forceDark = MutableStateFlow(false)
    val forceDark: StateFlow<Boolean> = _forceDark.asStateFlow()

    private val _adBlockEnabled = MutableStateFlow(prefs.getBoolean("adblock", true))
    val adBlockEnabled: StateFlow<Boolean> = _adBlockEnabled.asStateFlow()

    private val _jsEnabled = MutableStateFlow(prefs.getBoolean("js", true))
    val jsEnabled: StateFlow<Boolean> = _jsEnabled.asStateFlow()

    private val _imagesEnabled = MutableStateFlow(prefs.getBoolean("images", true))
    val imagesEnabled: StateFlow<Boolean> = _imagesEnabled.asStateFlow()

    private val _sessionBlockedAds = MutableStateFlow(0)
    val sessionBlockedAds: StateFlow<Int> = _sessionBlockedAds.asStateFlow()

    private val _closedTabs = MutableStateFlow<List<ClosedTabRecord>>(emptyList())
    val closedTabs: StateFlow<List<ClosedTabRecord>> = _closedTabs.asStateFlow()

    private val _siteSecurityVisible = MutableStateFlow(false)
    val siteSecurityVisible: StateFlow<Boolean> = _siteSecurityVisible.asStateFlow()

    private val _pageSourceText = MutableStateFlow<Pair<String, String>?>(null)
    val pageSourceText: StateFlow<Pair<String, String>?> = _pageSourceText.asStateFlow()

    private val _readerData = MutableStateFlow<ReaderData?>(null)
    val readerData: StateFlow<ReaderData?> = _readerData.asStateFlow()

    private val _pageQrUrl = MutableStateFlow<String?>(null)
    val pageQrUrl: StateFlow<String?> = _pageQrUrl.asStateFlow()

    private val _pageStats = MutableStateFlow<PageStatsData?>(null)
    val pageStats: StateFlow<PageStatsData?> = _pageStats.asStateFlow()

    private val tabNetworkLogs = ConcurrentHashMap<String, MutableList<NetworkLogEntry>>()
    private val aiRepository: AiRepository = CryndalAiRepository()
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var ttsChunks: List<String> = emptyList()
    private var ttsIndex = 0
    private var pendingTtsSpeak = false

    private val _themeMode = MutableStateFlow(prefs.getString("theme", ThemeMode.SYSTEM) ?: ThemeMode.SYSTEM)
    val themeMode: StateFlow<String> = _themeMode.asStateFlow()

    private val _materialYou = MutableStateFlow(prefs.getBoolean("materialyou", true))
    val materialYou: StateFlow<Boolean> = _materialYou.asStateFlow()

    private val _profileVersion = MutableStateFlow(0)
    val profileVersion: StateFlow<Int> = _profileVersion.asStateFlow()

    private val _webViewEpoch = MutableStateFlow(0)
    val webViewEpoch: StateFlow<Int> = _webViewEpoch.asStateFlow()

    private val _isFullscreenBrowser = MutableStateFlow(false)
    val isFullscreenBrowser: StateFlow<Boolean> = _isFullscreenBrowser.asStateFlow()

    private val _hideBarsMode = MutableStateFlow(
        HideBarsMode.fromId(prefs.getString("hide_bars_mode", HideBarsMode.NONE.id))
    )
    val hideBarsMode: StateFlow<HideBarsMode> = _hideBarsMode.asStateFlow()

    private val _topBarVisible = MutableStateFlow(true)
    val topBarVisible: StateFlow<Boolean> = _topBarVisible.asStateFlow()

    private val _bottomBarVisible = MutableStateFlow(true)
    val bottomBarVisible: StateFlow<Boolean> = _bottomBarVisible.asStateFlow()

    private val _showBottomAiButton = MutableStateFlow(prefs.getBoolean("bottom_bar_ai", true))
    val showBottomAiButton: StateFlow<Boolean> = _showBottomAiButton.asStateFlow()

    private val _userAgentPreset = MutableStateFlow(
        UserAgentPreset.entries.firstOrNull { it.id == prefs.getString("ua_preset", "mobile") }
            ?: UserAgentPreset.MOBILE
    )
    val userAgentPreset: StateFlow<UserAgentPreset> = _userAgentPreset.asStateFlow()

    private val _customUserAgent = MutableStateFlow(prefs.getString("custom_ua", "") ?: "")
    val customUserAgent: StateFlow<String> = _customUserAgent.asStateFlow()

    private val _orientationMode = MutableStateFlow(
        OrientationMode.entries.firstOrNull { it.id == prefs.getString("orientation", "auto") }
            ?: OrientationMode.AUTO
    )
    val orientationMode: StateFlow<OrientationMode> = _orientationMode.asStateFlow()

    private val _textZoom = MutableStateFlow(prefs.getInt("zoom", 100))
    val textZoom: StateFlow<Int> = _textZoom.asStateFlow()

    private val _savedPages = MutableStateFlow<List<SavedOfflinePage>>(emptyList())
    val savedPages: StateFlow<List<SavedOfflinePage>> = _savedPages.asStateFlow()

    private val _sniffedResources = MutableStateFlow<List<SniffedResource>>(emptyList())
    val sniffedResources: StateFlow<List<SniffedResource>> = _sniffedResources.asStateFlow()

    private val _networkLogs = MutableStateFlow<List<NetworkLogEntry>>(emptyList())
    val networkLogs: StateFlow<List<NetworkLogEntry>> = _networkLogs.asStateFlow()

    private val _readAloud = MutableStateFlow(ReadAloudState())
    val readAloud: StateFlow<ReadAloudState> = _readAloud.asStateFlow()

    private val _markAdActive = MutableStateFlow(false)
    val markAdActive: StateFlow<Boolean> = _markAdActive.asStateFlow()

    private val _pendingAdRule = MutableStateFlow<AdRuleCandidate?>(null)
    val pendingAdRule: StateFlow<AdRuleCandidate?> = _pendingAdRule.asStateFlow()

    private val _lastBlockedAdRule = MutableStateFlow<AdRuleCandidate?>(null)
    val lastBlockedAdRule: StateFlow<AdRuleCandidate?> = _lastBlockedAdRule.asStateFlow()

    private val _adPreviewActive = MutableStateFlow(false)
    val adPreviewActive: StateFlow<Boolean> = _adPreviewActive.asStateFlow()

    private val _aiChatSessions = MutableStateFlow<List<AiChatSession>>(emptyList())
    val aiChatSessions: StateFlow<List<AiChatSession>> = _aiChatSessions.asStateFlow()

    private val _activeAiChatId = MutableStateFlow("")
    val activeAiChatId: StateFlow<String> = _activeAiChatId.asStateFlow()

    private val _aiMessages = MutableStateFlow<List<AiMessage>>(emptyList())
    val aiMessages: StateFlow<List<AiMessage>> = _aiMessages.asStateFlow()

    private val _aiLoading = MutableStateFlow(false)
    val aiLoading: StateFlow<Boolean> = _aiLoading.asStateFlow()

    private val _aiStreamingText = MutableStateFlow("")
    val aiStreamingText: StateFlow<String> = _aiStreamingText.asStateFlow()

    private val _aiConfig = MutableStateFlow(loadAiConfig())
    val aiConfig: StateFlow<AiConfigState> = _aiConfig.asStateFlow()

    private val _aiAvailableModels = MutableStateFlow(_aiConfig.value.customProvider.quickModels)
    val aiAvailableModels: StateFlow<List<String>> = _aiAvailableModels.asStateFlow()

    private val _aiModelsLoading = MutableStateFlow(false)
    val aiModelsLoading: StateFlow<Boolean> = _aiModelsLoading.asStateFlow()

    private val _aiModelsStatus = MutableStateFlow<String?>(null)
    val aiModelsStatus: StateFlow<String?> = _aiModelsStatus.asStateFlow()

    private val _aiAttachments = MutableStateFlow<List<AiAttachment>>(emptyList())
    val aiAttachments: StateFlow<List<AiAttachment>> = _aiAttachments.asStateFlow()

    private val _aiIncludePageContext = MutableStateFlow(true)
    val aiIncludePageContext: StateFlow<Boolean> = _aiIncludePageContext.asStateFlow()

    private val aiJsWaiters = ConcurrentHashMap<String, kotlinx.coroutines.CancellableContinuation<String>>()

    private val _menuItems = MutableStateFlow<List<MenuConfigItem>>(emptyList())
    val menuItems: StateFlow<List<MenuConfigItem>> = _menuItems.asStateFlow()

    private val _userAgentDialog = MutableStateFlow(false)
    val userAgentDialog: StateFlow<Boolean> = _userAgentDialog.asStateFlow()

    private val _qrScannerDialog = MutableStateFlow(false)
    val qrScannerDialog: StateFlow<Boolean> = _qrScannerDialog.asStateFlow()

    private val _addToHomeDialog = MutableStateFlow(false)
    val addToHomeDialog: StateFlow<Boolean> = _addToHomeDialog.asStateFlow()

    private val _orientationDialog = MutableStateFlow(false)
    val orientationDialog: StateFlow<Boolean> = _orientationDialog.asStateFlow()

    private val _textSizeDialog = MutableStateFlow(false)
    val textSizeDialog: StateFlow<Boolean> = _textSizeDialog.asStateFlow()

    private val _clearDataDialog = MutableStateFlow(false)
    val clearDataDialog: StateFlow<Boolean> = _clearDataDialog.asStateFlow()

    private val _customizeMenuDialog = MutableStateFlow(false)
    val customizeMenuDialog: StateFlow<Boolean> = _customizeMenuDialog.asStateFlow()

    private val _autoScroll = MutableStateFlow(AutoScrollState())
    val autoScroll: StateFlow<AutoScrollState> = _autoScroll.asStateFlow()
    private var autoScrollJob: Job? = null

    private val _eyeCareEnabled = MutableStateFlow(prefs.getBoolean("eye_care", false))
    val eyeCareEnabled: StateFlow<Boolean> = _eyeCareEnabled.asStateFlow()

    private val _extractedLinks = MutableStateFlow<List<ExtractedLinkItem>?>(null)
    val extractedLinks: StateFlow<List<ExtractedLinkItem>?> = _extractedLinks.asStateFlow()

    private val _pageScreenshot = MutableStateFlow<Pair<String, Bitmap>?>(null)
    val pageScreenshot: StateFlow<Pair<String, Bitmap>?> = _pageScreenshot.asStateFlow()

    private val _pendingScriptInstall = MutableStateFlow<PendingScriptInstall?>(null)
    val pendingScriptInstall: StateFlow<PendingScriptInstall?> = _pendingScriptInstall.asStateFlow()

    private val _activeExtensionsCount = MutableStateFlow(0)
    val activeExtensionsCount: StateFlow<Int> = _activeExtensionsCount.asStateFlow()

    private val _toastEvents = MutableSharedFlow<String>(extraBufferCapacity = 12)
    val toastEvents: SharedFlow<String> = _toastEvents.asSharedFlow()

    private val _playerEvents = MutableSharedFlow<PlayerLaunchRequest>(extraBufferCapacity = 4)
    val playerEvents: SharedFlow<PlayerLaunchRequest> = _playerEvents.asSharedFlow()

    private val _popupPlayer = MutableStateFlow<PlayerLaunchRequest?>(null)
    val popupPlayer: StateFlow<PlayerLaunchRequest?> = _popupPlayer.asStateFlow()

    private val _apkInstallEvents = MutableSharedFlow<Uri>(extraBufferCapacity = 4)
    val apkInstallEvents: SharedFlow<Uri> = _apkInstallEvents.asSharedFlow()

    private val _fileChooserEvents = MutableSharedFlow<Intent>(extraBufferCapacity = 4)
    val fileChooserEvents: SharedFlow<Intent> = _fileChooserEvents.asSharedFlow()

    private val _permissionEvents = MutableSharedFlow<PendingDownloadPerm>(extraBufferCapacity = 4)
    val permissionEvents: SharedFlow<PendingDownloadPerm> = _permissionEvents.asSharedFlow()

    private val _webNotifPermissionEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val webNotifPermissionEvents: SharedFlow<Unit> = _webNotifPermissionEvents.asSharedFlow()

    init {
        Lang.init(appCtx, prefs)
        val rawUa = try {
            WebSettings.getDefaultUserAgent(appCtx)
        } catch (_: Exception) {
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Mobile Safari/537.36"
        }
        uaWebView = rawUa
        uaMobile = cleanWebViewUserAgent(rawUa)
        val chromeVer = Regex("Chrome/(\\d+\\.\\d+\\.\\d+\\.\\d+)").find(uaMobile)?.groupValues?.getOrNull(1)
            ?: "134.0.0.0"
        uaDesktop = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$chromeVer Safari/537.36"
        uaTablet = "Mozilla/5.0 (Linux; Android 14; Pixel Tablet) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$chromeVer Safari/537.36"

        configureServiceWorkers()
        refreshProfileHeader()
        reloadPrefsLists()
        loadAiChatSessions()
        _savedPages.value = loadSavedPages()
        _menuItems.value = loadMenuConfig()
        PrefsStore.refreshDownloads(appCtx)
        syncYouTubeTheme()
        ExtensionsEngine.init(appCtx)
        _activeExtensionsCount.value = ExtensionsEngine.activeCount(appCtx)

        viewModelScope.launch(Dispatchers.IO) {
            AdBlock.init(appCtx)
        }

        viewModelScope.launch {
            Downloader.completedEvents.collect { ev ->
                if (ev.selfUpdate && ev.uri != null) {
                    _apkInstallEvents.tryEmit(ev.uri)
                } else {
                    _doneBanner.value = DoneBannerData(
                        name = ev.name,
                        uriString = ev.uri?.toString().orEmpty(),
                        mime = ev.mime
                    )
                    delay(9000)
                    if (_doneBanner.value?.name == ev.name) {
                        _doneBanner.value = null
                    }
                }
            }
        }

        restoreSessionOrOpenHome()
    }

    private fun cleanWebViewUserAgent(raw: String): String {
        return raw
            .replace("; wv)", ")")
            .replace(Regex("Version/\\d+\\.\\d+\\s*"), "")
            .replace(Regex("\\s{2,}"), " ")
            .trim()
    }

    private fun newBlankResponse(): WebResourceResponse {
        val empty = ByteArrayInputStream(ByteArray(0))
        return if (Build.VERSION.SDK_INT >= 21) {
            WebResourceResponse("text/plain", "UTF-8", 200, "OK", emptyMap(), empty)
        } else {
            WebResourceResponse("text/plain", "UTF-8", empty)
        }
    }

    private fun configureServiceWorkers() {
        if (Build.VERSION.SDK_INT < 24) return
        try {
            val sw = ServiceWorkerController.getInstance()
            sw.serviceWorkerWebSettings.apply {
                allowContentAccess = true
                allowFileAccess = true
                blockNetworkLoads = false
                cacheMode = WebSettings.LOAD_DEFAULT
            }
            sw.setServiceWorkerClient(object : ServiceWorkerClient() {
                override fun shouldInterceptRequest(request: WebResourceRequest?): WebResourceResponse? {
                    val uri = request?.url ?: return null
                    if (prefs.getBoolean("adblock", true) && AdBlock.isBlocked(uri.host)) {
                        return newBlankResponse()
                    }
                    return null
                }
            })
        } catch (_: Throwable) {
        }
    }

    private fun refreshProfileHeader() {
        viewModelScope.launch(Dispatchers.IO) {
            val name = prefs.getString("profile.name", "").orEmpty()
                .ifEmpty { prefs.getString("profile_name", "").orEmpty() }
            val bmp = com.cryndal.browser.security.Backup.existingAvatarFile(appCtx)?.let { file ->
                try {
                    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(file.absolutePath, opts)
                    val targetPx = 128
                    var sample = 1
                    while (opts.outWidth / sample > targetPx * 2 || opts.outHeight / sample > targetPx * 2) {
                        sample *= 2
                    }
                    BitmapFactory.Options().apply { inSampleSize = sample }.let {
                        BitmapFactory.decodeFile(file.absolutePath, it)?.asImageBitmap()
                    }
                } catch (_: Throwable) {
                    null
                }
            }
            _profileHeader.value = name to bmp
        }
    }

    fun onStartupUpdateCheck() {
        if (!prefs.getBoolean("auto_update_check", true)) return
        if (!startupUpdateChecked || Updater.due(appCtx)) {
            startupUpdateChecked = true
            viewModelScope.launch {
                delay(1200)
                checkUpdates(manual = false)
            }
        }
    }

    fun refreshDefaultBrowserStatus(showResultToast: Boolean = false) {
        viewModelScope.launch {
            val isDef = withContext(Dispatchers.IO) { BrowserRole.isDefault(appCtx) }
            _isDefaultBrowser.value = isDef
            if (isDef) {
                _defaultBrowserPromptVisible.value = false
            }
            if (showResultToast) {
                _toastEvents.tryEmit(
                    if (isDef) Lang.t("ডিফল্ট ব্রাউজার সেট হয়েছে")
                    else Lang.t("ডিফল্ট ব্রাউজার সেট হয়নি")
                )
            }
        }
    }

    fun checkDefaultBrowserOnStartup() {
        if (startupDefaultPromptChecked) return
        startupDefaultPromptChecked = true
        viewModelScope.launch {
            val isDef = withContext(Dispatchers.IO) { BrowserRole.isDefault(appCtx) }
            _isDefaultBrowser.value = isDef
            val suppressed = prefs.getBoolean("default_browser_prompt_suppress", false)
            if (!isDef && !suppressed) {
                delay(350L)
                if (!_isDefaultBrowser.value) {
                    _defaultBrowserPromptVisible.value = true
                }
            }
        }
    }

    fun dismissDefaultBrowserPrompt(neverAskAgain: Boolean = false) {
        _defaultBrowserPromptVisible.value = false
        if (neverAskAgain) {
            prefs.edit().putBoolean("default_browser_prompt_suppress", true).apply()
        }
    }

    fun onSettingsUpdated() {
        Lang.init(appCtx, prefs)
        _themeMode.value = prefs.getString("theme", ThemeMode.SYSTEM) ?: ThemeMode.SYSTEM
        _forceDark.value = _themeMode.value == ThemeMode.FORCE
        _materialYou.value = prefs.getBoolean("materialyou", true)
        _adBlockEnabled.value = prefs.getBoolean("adblock", true)
        _jsEnabled.value = prefs.getBoolean("js", true)
        _imagesEnabled.value = prefs.getBoolean("images", true)
        _textZoom.value = prefs.getInt("zoom", 100)
        _showBottomAiButton.value = prefs.getBoolean("bottom_bar_ai", true)
        _pullToRefreshEnabled.value = prefs.getBoolean("pull_refresh", true)
        _hideBarsMode.value = HideBarsMode.fromId(prefs.getString("hide_bars_mode", HideBarsMode.NONE.id))
        if (_hideBarsMode.value == HideBarsMode.NONE) {
            showBars()
        } else {
            if (_hideBarsMode.value == HideBarsMode.TOP_ONLY) _bottomBarVisible.value = true
            if (_hideBarsMode.value == HideBarsMode.BOTTOM_ONLY) _topBarVisible.value = true
        }
        _profileVersion.value++
        refreshProfileHeader()
        reloadPrefsLists()
        syncYouTubeTheme()
        refreshExtensionsState()
        holders.forEach { h ->
            if (isHomeUrl(h.url)) {
                h.url = homeUrl()
                h.title = Lang.t("হোম")
            }
            h.webView?.let { wv ->
                applyWebSettings(wv, h.url)
                if (isHomeUrl(h.url)) {
                    wv.loadUrl(homeUrl())
                    injectTheme(wv)
                    injectVersion(wv)
                    injectSites(wv)
                    injectRecent(wv)
                } else if (isRealPage(h.url)) {
                    injectNotify(wv)
                    injectPlayer(wv)
                }
            }
        }
        publishTabs()
    }

    fun updateThemeHex(spec: ThemeHexSpec) {
        if (themeHex == spec) return
        themeHex = spec
        syncYouTubeTheme()
        holders.forEach { h ->
            h.webView?.let { wv ->
                try {
                    wv.setBackgroundColor(android.graphics.Color.parseColor("#${spec.bgHex}"))
                } catch (_: Exception) {
                }
                if (isHomeUrl(h.url)) {
                    applyWebSettings(wv, h.url)
                    injectTheme(wv)
                }
            }
        }
    }

    private fun homeUrl(): String {
        val l = Lang.code()
        return "$HOME_ASSET#lang=$l" +
            (if (themeHex.isDark) "&dark" else "") +
            "&bg=${themeHex.bgHex}&sf=${themeHex.surfaceHex}&sf2=${themeHex.surface2Hex}" +
            "&tx=${themeHex.textHex}&mu=${themeHex.mutedHex}&ac=${themeHex.accentHex}" +
            "&oa=${themeHex.onAccentHex}&ln=${themeHex.lineHex}"
    }

    private fun activeHolder(): TabHolder? = holders.firstOrNull { it.id == _activeTabId.value }

    fun activeWebView(): WebView? = activeHolder()?.webView

    fun isHomeUrl(url: String?): Boolean = url != null && url.startsWith(HOME_ASSET)

    fun isRealPage(url: String?): Boolean =
        url != null && (url.startsWith("http://") || url.startsWith("https://"))

    fun isCurrentBookmarked(): Boolean {
        val u = activeHolder()?.url ?: return false
        return _bookmarks.value.any { it.url == u }
    }

    private fun schedulePublishTabs(delayMs: Long = 120L) {
        if (publishTabsJob?.isActive == true) return
        publishTabsJob = viewModelScope.launch {
            delay(delayMs)
            publishTabs()
        }
    }

    private fun publishTabs() {
        publishTabsJob?.cancel()
        _tabs.value = holders.map { h ->
            TabSnapshot(
                id = h.id,
                url = h.url,
                title = h.title,
                isIncognito = h.isIncognito,
                isLoading = h.isLoading,
                progress = h.progress,
                canGoBack = h.webView?.canGoBack() ?: false,
                canGoForward = h.webView?.canGoForward() ?: false,
                blockedAds = h.blockedAds,
                thumb = h.thumb
            )
        }
        val active = activeHolder()
        if (active != null && !_isUrlFocused.value) {
            _addressText.value = if (isHomeUrl(active.url)) "" else active.url
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun getOrCreateWebView(context: Context, tabId: String): WebView {
        val h = holders.firstOrNull { it.id == tabId }
            ?: holders.first()
        h.webView?.let { return it }

        val web = CryndalWebView(context).apply {
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            try {
                setBackgroundColor(android.graphics.Color.parseColor("#${themeHex.bgHex}"))
            } catch (_: Exception) {
                setBackgroundColor(android.graphics.Color.WHITE)
            }
            fitsSystemWindows = false
            setPadding(0, 0, 0, 0)
            ViewCompat.setOnApplyWindowInsetsListener(this) { _, _ -> WindowInsetsCompat.CONSUMED }
            setLayerType(View.LAYER_TYPE_NONE, null)
            isVerticalScrollBarEnabled = true
            isHorizontalScrollBarEnabled = false
            applyWebSettings(this, h.url)
            addJavascriptInterface(TranslateBridge(), "BBTranslate")
            addJavascriptInterface(HomeBridge(this), "BBHome")
            addJavascriptInterface(PlayerBridge(this), "BBPlayer")
            addJavascriptInterface(AdMarkBridge(this), "BBAdMark")
            addJavascriptInterface(AiBridge(), "BBAi")
            addJavascriptInterface(BlobDownloadBridge(), "BBBlob")
            addJavascriptInterface(NotifyBridge(h), "BBNotify")
            if (prefs.getBoolean("js", true) && prefs.getBoolean("video_player", true)) {
                ensurePlayerDocumentStart(this)
            }
            ExtensionsEngine.attachBridge(this) { newUrl ->
                openTab(newUrl, h.isIncognito)
            }
            if (!h.isIncognito) {
                addJavascriptInterface(CredsBridge(this), "BBCreds")
            }
            setOnLongClickListener { v ->
                val wv = v as? WebView
                val res = wv?.hitTestResult
                if (isHomeUrl(wv?.url ?: h.url)) {
                    val type = res?.type ?: WebView.HitTestResult.UNKNOWN_TYPE
                    return@setOnLongClickListener type != WebView.HitTestResult.EDIT_TEXT_TYPE
                }
                if (res != null) {
                    val type = res.type
                    val extra = res.extra
                    if (!extra.isNullOrEmpty() && (
                            type == WebView.HitTestResult.SRC_ANCHOR_TYPE ||
                                type == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE ||
                                type == WebView.HitTestResult.IMAGE_TYPE
                            )
                    ) {
                        _linkSheet.value = LinkSheetData(extra, "", "")
                        return@setOnLongClickListener true
                    }
                }
                false
            }
            setDownloadListener { dlUrl, ua, cd, mime, len ->
                if (!dlUrl.isNullOrEmpty()) {
                    if (ExtensionsEngine.looksLikeUserScriptUrl(dlUrl)) {
                        promptInstallUserScript(dlUrl)
                    } else if (dlUrl.startsWith("data:", ignoreCase = true) || dlUrl.startsWith("blob:", ignoreCase = true)) {
                        handleBlobOrDataDownload(this, dlUrl, cd, mime)
                    } else {
                        askDownload(dlUrl, ua, cd, mime, len)
                    }
                }
            }
            setFindListener { activeMatchOrdinal, numberOfMatches, _ ->
                _findMatchText.value = if (_findQuery.value.isEmpty()) {
                    ""
                } else if (numberOfMatches == 0) {
                    "0/0"
                } else {
                    "${activeMatchOrdinal + 1}/$numberOfMatches"
                }
            }
            webViewClient = createWebClient(h)
            webChromeClient = createChromeClient(h)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                setOnScrollChangeListener { _, _, scrollY, _, oldScrollY ->
                    onWebScroll(this, scrollY - oldScrollY, scrollY)
                }
            } else {
                val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
                var downY = 0f
                var lastY = 0f
                var dragging = false
                setOnTouchListener { v, event ->
                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            downY = event.y
                            lastY = event.y
                            dragging = false
                        }
                        MotionEvent.ACTION_MOVE -> {
                            val dyFromDown = event.y - downY
                            if (!dragging && kotlin.math.abs(dyFromDown) > touchSlop) {
                                dragging = true
                            }
                            if (dragging) {
                                val step = (lastY - event.y).toInt()
                                lastY = event.y
                                onWebScroll(this, step, v.scrollY)
                            }
                        }
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                            dragging = false
                        }
                    }
                    false
                }
            }
        }
        h.webView = web
        if (h.skipInitialLoad) {
            h.skipInitialLoad = false
        } else if (h.url.isNotEmpty()) {
            val target = if (h.url == "home" || isHomeUrl(h.url)) homeUrl() else h.url
            h.url = target
            web.loadUrl(target)
        }
        publishTabs()
        return web
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun applyWebSettings(web: WebView, targetUrl: String = web.url.orEmpty()) {
        val s = web.settings
        val onHome = isHomeUrl(targetUrl)
        s.javaScriptEnabled = prefs.getBoolean("js", true)
        s.domStorageEnabled = true
        s.databaseEnabled = true
        s.cacheMode = WebSettings.LOAD_DEFAULT
        s.loadsImagesAutomatically = prefs.getBoolean("images", true)
        s.blockNetworkImage = !prefs.getBoolean("images", true)
        s.useWideViewPort = true
        s.loadWithOverviewMode = true
        s.builtInZoomControls = true
        s.displayZoomControls = false
        s.setSupportMultipleWindows(true)
        s.javaScriptCanOpenWindowsAutomatically = true
        s.mediaPlaybackRequiresUserGesture = false
        s.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        s.textZoom = _textZoom.value
        s.userAgentString = when (_userAgentPreset.value) {
            UserAgentPreset.MOBILE -> if (_desktopMode.value) uaDesktop else uaMobile
            UserAgentPreset.DESKTOP -> uaDesktop
            UserAgentPreset.TABLET -> uaTablet
            UserAgentPreset.IPHONE -> UserAgentPreset.IPHONE.ua ?: uaMobile
            UserAgentPreset.CUSTOM -> _customUserAgent.value.ifBlank { uaMobile }
        }
        if (Build.VERSION.SDK_INT >= 26) {
            s.safeBrowsingEnabled = true
        }
        if (Build.VERSION.SDK_INT >= 33) {
            s.isAlgorithmicDarkeningAllowed =
                !onHome && themeHex.isDark && prefs.getBoolean("darkpages", true)
        }
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true)
    }

    private fun createWebClient(tab: TabHolder): WebViewClient = object : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
            val uri = request?.url ?: return false
            val u = uri.toString()
            if (_markAdActive.value && tab.id == _activeTabId.value && request?.isForMainFrame == true) {
                // While picking an ad, the page must never navigate away when a tapped ad has a link.
                return true
            }
            if (u.startsWith("cryndal://reload")) {
                val target = tab.lastErrorUrl ?: tab.lastGood
                target?.let { view?.loadUrl(it) } ?: view?.loadUrl(homeUrl())
                return true
            }
            if (u.startsWith("cryndal://search")) {
                val q = uri.getQueryParameter("q").orEmpty()
                val eng = uri.getQueryParameter("engine")
                if (q.isNotEmpty()) {
                    if (!eng.isNullOrBlank()) searchWithEngine(q, eng) else go(q)
                }
                return true
            }
            if (u.startsWith("http://") || u.startsWith("https://") || u.startsWith("file://") ||
                u.startsWith("blob:") || u.startsWith("data:") || u == "about:blank"
            ) {
                if (request?.isForMainFrame == true && ExtensionsEngine.looksLikeUserScriptUrl(u)) {
                    promptInstallUserScript(u)
                    return true
                }
                return false
            }
            if (u.startsWith("intent://")) {
                return handleIntentUrl(u)
            }
            return try {
                val i = Intent(Intent.ACTION_VIEW, uri).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                appCtx.startActivity(i)
                true
            } catch (_: Exception) {
                true
            }
        }

        override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
            val uri = request?.url ?: return null
            val u = uri.toString()
            noteMedia(view, request)
            val blocked = prefs.getBoolean("adblock", true) &&
                request != null &&
                !request.isForMainFrame &&
                AdBlock.isBlocked(uri.host)

            if (u.startsWith("http://") || u.startsWith("https://")) {
                recordNetworkLog(
                    tab.id,
                    NetworkLogEntry(
                        id = UUID.randomUUID().toString(),
                        url = u,
                        host = uri.host.orEmpty(),
                        isMainFrame = request?.isForMainFrame ?: false,
                        blocked = blocked,
                        timestamp = System.currentTimeMillis()
                    )
                )
            }

            if (blocked) {
                tab.blockedAds += 1
                _sessionBlockedAds.update { it + 1 }
                if (tab.id == _activeTabId.value) {
                    schedulePublishTabs()
                }
                return newBlankResponse()
            }
            return null
        }

        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
            val u = url ?: return
            if (tab.openedWithoutGesture && AdBlock.isBlocked(Uri.parse(u).host)) {
                val opener = tab.openerTabId
                closeTab(tab.id, showUndo = false)
                if (opener != null && holders.any { it.id == opener }) {
                    performSelectTab(opener)
                }
                return
            }
            tab.lastErrorUrl = null
            if (u != tab.url) {
                tab.blockedAds = 0
                tabNetworkLogs.remove(tab.id)
                if (tab.id == _activeTabId.value) {
                    _networkLogs.value = emptyList()
                }
            }
            if (view != null && Build.VERSION.SDK_INT >= 33) {
                view.settings.isAlgorithmicDarkeningAllowed =
                    !isHomeUrl(u) && themeHex.isDark && prefs.getBoolean("darkpages", true)
            }
            tab.url = u
            tab.isLoading = true
            tab.progress = 10
            if (tab.id == _activeTabId.value) {
                _autofillPrompt.value = null
                _markAdActive.value = false
                _pendingAdRule.value = null
                _adPreviewActive.value = false
                showBars()
            }
            publishTabs()
        }

        @RequiresApi(Build.VERSION_CODES.M)
        override fun onPageCommitVisible(view: WebView?, url: String?) {
            super.onPageCommitVisible(view, url)
            if (view != null && url != null && !isHomeUrl(url)) {
                injectCustomAdRules(view, url)
                injectPlayer(view)
                if (prefs.getBoolean("js", true)) {
                    if (isRealPage(url)) {
                        injectNotify(view)
                    }
                    ExtensionsEngine.injectForPhase(appCtx, view, url, RunAtPhase.DOCUMENT_START)
                }
            }
        }

        override fun onPageFinished(view: WebView?, url: String?) {
            val u = url ?: return
            tab.url = u
            tab.isLoading = false
            tab.progress = 100
            if (isRealPage(u)) tab.lastGood = u

            if (isHomeUrl(u) && view != null) {
                tab.title = Lang.t("হোম")
                if (tab.id == _activeTabId.value) showBars()
                applyWebSettings(view, u)
                injectTheme(view)
                injectVersion(view)
                injectSites(view)
                injectRecent(view)
            } else if (view != null) {
                val t = view.title
                if (!t.isNullOrBlank()) tab.title = t
                if (isRealPage(u) && !tab.isIncognito) {
                    recordHistory(tab.title.ifBlank { prettyUrl(u) }, u)
                }
                if (!tab.isIncognito && prefs.getBoolean("js", true)) {
                    Autofill.injectSave(view)
                    if (tab.id == _activeTabId.value) {
                        checkAutofillOnPage(view, u)
                    }
                }
                injectCustomAdRules(view, u)
                injectNotify(view)
                injectPlayer(view)
                injectDark(view)
                injectTranslate(view)
                if (prefs.getBoolean("js", true)) {
                    ExtensionsEngine.injectForPhase(appCtx, view, u, RunAtPhase.DOCUMENT_END)
                    ExtensionsEngine.injectForPhase(appCtx, view, u, RunAtPhase.DOCUMENT_IDLE)
                }
            }
            publishTabs()
            if (tab.id == _activeTabId.value) {
                scheduleThumbCapture(tab.id, if (isHomeUrl(u)) 280L else 420L)
            }
        }

        override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
            val u = url ?: return
            if (u == "about:blank") return
            val changed = u != tab.url
            tab.url = u
            if (isRealPage(u)) tab.lastGood = u
            if (isHomeUrl(u) && tab.id == _activeTabId.value) showBars()
            val t = view?.title
            if (!t.isNullOrBlank() && !isHomeUrl(u)) tab.title = t
            if (changed && isRealPage(u) && !tab.isIncognito && !isReload) {
                recordHistory(tab.title.ifBlank { prettyUrl(u) }, u)
            }
            publishTabs()
            if (changed && tab.id == _activeTabId.value && !isHomeUrl(u)) {
                scheduleThumbCapture(tab.id, 550L)
            }
        }

        @SuppressLint("WebViewClientOnReceivedSslError")
        override fun onReceivedSslError(view: WebView?, handler: SslErrorHandler?, error: SslError?) {
            if (handler == null) return
            val failing = error?.url ?: tab.url
            _pendingSsl.value = PendingSslWarning(failing, handler)
        }

        override fun onReceivedError(
            view: WebView?,
            request: WebResourceRequest?,
            error: WebResourceError?
        ) {
            if (request == null || !request.isForMainFrame) return
            val failing = request.url?.toString().orEmpty()
            val code = error?.errorCode ?: -1
            val desc = error?.description?.toString().orEmpty()
            // Ignore aborted SPA navigations / OAuth redirects / blank frame transitions
            if (code == -3 || desc.contains("ERR_ABORTED", ignoreCase = true) ||
                failing.isEmpty() || failing == "about:blank"
            ) {
                return
            }
            if (recoverFromAd(view, failing)) return
            if (tryPlainHttp(view, failing, code, desc)) return
            tab.lastErrorUrl = failing
            showErrorPage(view, failing, code, desc)
        }

        @SuppressLint("NewApi")
        override fun onRenderProcessGone(
            view: WebView?,
            detail: RenderProcessGoneDetail?
        ): Boolean {
            val crashed = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && detail?.didCrash() == true
            Log.w("CryndalWebView", "WebView render process gone (crashed=$crashed) for tab=${tab.id}")
            if (tab.webView === view) {
                tab.webView = null
            }
            tab.isLoading = false
            destroyWebView(view)
            publishTabs()
            if (tab.id == _activeTabId.value) {
                _webViewEpoch.update { it + 1 }
            }
            return true
        }
    }

    private fun createChromeClient(tab: TabHolder): WebChromeClient = object : WebChromeClient() {
        override fun onProgressChanged(view: WebView?, newProgress: Int) {
            tab.progress = newProgress
            tab.isLoading = newProgress in 1..99
            publishTabs()
        }

        override fun onReceivedTitle(view: WebView?, title: String?) {
            if (!title.isNullOrBlank() && !isHomeUrl(tab.url)) {
                tab.title = title
                publishTabs()
            }
        }

        override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
            if (view == null) return
            val wv = tab.webView
            if (!prefs.getBoolean("video_player", true) || wv == null || !isRealPage(wv.url ?: tab.url)) {
                customViewToken++
                customViewCallback?.onCustomViewHidden()
                customViewCallback = callback
                _fullscreenView.value = view
                return
            }
            val token = ++customViewToken
            launchFullscreenInPlayer(wv, tab, view, callback, token)
        }

        override fun onHideCustomView() {
            customViewToken++
            customViewCallback?.onCustomViewHidden()
            customViewCallback = null
            _fullscreenView.value = null
        }

        override fun onCreateWindow(
            view: WebView?,
            isDialog: Boolean,
            isUserGesture: Boolean,
            resultMsg: Message?
        ): Boolean {
            if (_markAdActive.value) return false
            val href = view?.hitTestResult?.extra
            if (!href.isNullOrEmpty() && AdBlock.isBlocked(Uri.parse(href).host)) {
                return false
            }
            val transport = resultMsg?.obj as? WebView.WebViewTransport
            if (transport != null && view != null && holders.size < MAX_TABS) {
                activeWebView()?.onPause()
                val newId = UUID.randomUUID().toString()
                val childHolder = TabHolder(
                    id = newId,
                    url = href.orEmpty(),
                    title = if (!href.isNullOrEmpty()) prettyUrl(href) else Lang.t("নতুন ট্যাব"),
                    isIncognito = tab.isIncognito,
                    skipInitialLoad = true,
                    openerTabId = tab.id,
                    openedWithoutGesture = !isUserGesture
                )
                holders.add(childHolder)
                _activeTabId.value = newId
                _overlay.value = BrowserOverlay.NONE
                _autofillPrompt.value = null
                _markAdActive.value = false
                _pendingAdRule.value = null
                _adPreviewActive.value = false
                stopAutoScroll()
                showBars()
                val childWeb = getOrCreateWebView(view.context, newId)
                transport.webView = childWeb
                resultMsg.sendToTarget()
                refreshNetworkLogs()
                publishTabs()
                return true
            }
            if (!href.isNullOrEmpty() && isUserGesture) {
                openTab(href, tab.isIncognito)
                return true
            }
            return false
        }

        override fun onCloseWindow(window: WebView?) {
            val target = holders.firstOrNull { it.webView === window } ?: return
            val opener = target.openerTabId
            closeTab(target.id, showUndo = false)
            if (opener != null && holders.any { it.id == opener }) {
                performSelectTab(opener)
            }
        }

        override fun onJsAlert(
            view: WebView?,
            url: String?,
            message: String?,
            result: JsResult?
        ): Boolean {
            if (result == null) return false
            _jsDialogPrompt.value?.let {
                it.jsResult?.cancel()
                it.jsPromptResult?.cancel()
            }
            _jsDialogPrompt.value = JsDialogPrompt(
                kind = JsDialogKind.ALERT,
                url = url ?: tab.url,
                message = message.orEmpty(),
                jsResult = result
            )
            return true
        }

        override fun onJsConfirm(
            view: WebView?,
            url: String?,
            message: String?,
            result: JsResult?
        ): Boolean {
            if (result == null) return false
            _jsDialogPrompt.value?.let {
                it.jsResult?.cancel()
                it.jsPromptResult?.cancel()
            }
            _jsDialogPrompt.value = JsDialogPrompt(
                kind = JsDialogKind.CONFIRM,
                url = url ?: tab.url,
                message = message.orEmpty(),
                jsResult = result
            )
            return true
        }

        override fun onJsPrompt(
            view: WebView?,
            url: String?,
            message: String?,
            defaultValue: String?,
            result: JsPromptResult?
        ): Boolean {
            if (result == null) return false
            _jsDialogPrompt.value?.let {
                it.jsResult?.cancel()
                it.jsPromptResult?.cancel()
            }
            _jsDialogPrompt.value = JsDialogPrompt(
                kind = JsDialogKind.PROMPT,
                url = url ?: tab.url,
                message = message.orEmpty(),
                defaultValue = defaultValue.orEmpty(),
                jsPromptResult = result
            )
            return true
        }

        override fun onJsBeforeUnload(
            view: WebView?,
            url: String?,
            message: String?,
            result: JsResult?
        ): Boolean {
            if (result == null) return false
            _jsDialogPrompt.value?.let {
                it.jsResult?.cancel()
                it.jsPromptResult?.cancel()
            }
            _jsDialogPrompt.value = JsDialogPrompt(
                kind = JsDialogKind.BEFORE_UNLOAD,
                url = url ?: tab.url,
                message = message.orEmpty(),
                jsResult = result
            )
            return true
        }

        override fun onPermissionRequest(request: PermissionRequest?) {
            if (request == null) return
            val origin = request.origin?.toString().orEmpty()
            val requested = request.resources?.toList().orEmpty()
            val grantable = requested.filter { res ->
                when (res) {
                    PermissionRequest.RESOURCE_AUDIO_CAPTURE ->
                        ContextCompat.checkSelfPermission(appCtx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                    PermissionRequest.RESOURCE_VIDEO_CAPTURE ->
                        ContextCompat.checkSelfPermission(appCtx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                    else -> true
                }
            }
            if (grantable.isEmpty()) {
                try { request.deny() } catch (_: Exception) {}
                return
            }
            _sitePermissionPrompt.value?.let { prev ->
                try { prev.request.deny() } catch (_: Exception) {}
            }
            _sitePermissionPrompt.value = SitePermissionPrompt(
                origin = origin,
                resources = grantable,
                request = request
            )
        }

        override fun onPermissionRequestCanceled(request: PermissionRequest?) {
            if (_sitePermissionPrompt.value?.request === request) {
                _sitePermissionPrompt.value = null
            }
        }

        override fun onGeolocationPermissionsShowPrompt(
            origin: String?,
            callback: GeolocationPermissions.Callback?
        ) {
            callback?.invoke(origin, false, false)
        }

        override fun onShowFileChooser(
            webView: WebView?,
            filePathCallback: ValueCallback<Array<Uri>>?,
            fileChooserParams: FileChooserParams?
        ): Boolean {
            fileChooserCallback?.onReceiveValue(null)
            fileChooserCallback = filePathCallback
            val intent = try {
                fileChooserParams?.createIntent()
            } catch (_: Exception) {
                null
            } ?: Intent(Intent.ACTION_GET_CONTENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
            }
            _fileChooserEvents.tryEmit(intent)
            return true
        }
    }

    fun resolveJsDialog(confirmed: Boolean, input: String? = null) {
        val pending = _jsDialogPrompt.value ?: return
        _jsDialogPrompt.value = null
        try {
            if (pending.kind == JsDialogKind.PROMPT) {
                if (confirmed) pending.jsPromptResult?.confirm(input.orEmpty())
                else pending.jsPromptResult?.cancel()
            } else {
                if (confirmed) pending.jsResult?.confirm() else pending.jsResult?.cancel()
            }
        } catch (_: Exception) {
        }
    }

    fun resolveSitePermission(allow: Boolean) {
        val pending = _sitePermissionPrompt.value ?: return
        _sitePermissionPrompt.value = null
        try {
            if (allow) pending.request.grant(pending.resources.toTypedArray())
            else pending.request.deny()
        } catch (_: Exception) {
        }
    }

    fun deliverFileChooserResult(uris: Array<Uri>?) {
        fileChooserCallback?.onReceiveValue(uris)
        fileChooserCallback = null
    }

    fun exitFullscreenVideo() {
        customViewToken++
        customViewCallback?.onCustomViewHidden()
        customViewCallback = null
        _fullscreenView.value = null
    }

    fun resolveSslWarning(proceed: Boolean) {
        val pending = _pendingSsl.value ?: return
        _pendingSsl.value = null
        if (proceed) pending.handler.proceed() else pending.handler.cancel()
    }

    private fun handleIntentUrl(url: String): Boolean {
        return try {
            val i = Intent.parseUri(url, Intent.URI_INTENT_SCHEME)
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val fallback = i.getStringExtra("browser_fallback_url")
            try {
                appCtx.startActivity(i)
                true
            } catch (_: Exception) {
                if (!fallback.isNullOrEmpty()) {
                    activeWebView()?.loadUrl(fallback)
                }
                true
            }
        } catch (_: Exception) {
            true
        }
    }

    private fun recoverFromAd(view: WebView?, url: String): Boolean {
        val host = Uri.parse(url).host?.lowercase(Locale.US) ?: return false
        if (!AdBlock.isBlocked(host)) return false
        if (!badAds.add(host)) return false
        val target = activeHolder()?.lastGood ?: return false
        view?.loadUrl(target)
        return true
    }

    private fun tryPlainHttp(view: WebView?, url: String, code: Int, desc: String): Boolean {
        if (!url.startsWith("https://")) return false
        if (code != -6 && code != -11 && !"ERR_CONNECTION_REFUSED".equals(desc, true)) return false
        val http = "http://" + url.substring(8)
        view?.loadUrl(http)
        return true
    }

    private fun showErrorPage(view: WebView?, url: String, code: Int, desc: String) {
        if (view == null) return
        val bg = "#${themeHex.bgHex}"
        val tx = "#${themeHex.textHex}"
        val mu = "#${themeHex.mutedHex}"
        val ac = "#${themeHex.accentHex}"
        val oa = "#${themeHex.onAccentHex}"
        val info = if (desc.isNotEmpty()) "$desc ($code)" else ""
        val html = "<!doctype html><html><head><meta name='viewport' content='width=device-width,initial-scale=1'>" +
            "<style>body{background:$bg;color:$tx;font-family:sans-serif;text-align:center;padding:64px 24px}" +
            "p{color:$mu;font-size:14px;line-height:1.5}code{display:block;margin:14px auto;font-size:12px;color:$mu;word-break:break-all}" +
            "a{display:inline-block;margin-top:20px;padding:12px 24px;border-radius:999px;background:$ac;color:$oa;text-decoration:none;font-weight:600}</style></head>" +
            Lang.t("<body><div style='font-size:40px'>📡</div><h2>পেজ লোড হয়নি</h2>") +
            Lang.t("<p>ইন্টারনেট সংযোগ দেখুন, তারপর আবার চেষ্টা করুন।</p>") +
            (if (info.isNotEmpty()) "<code>${info.replace("<", "&lt;")}</code>" else "") +
            "<code>${url.replace("<", "&lt;")}</code>" +
            Lang.t("<a href='cryndal://reload'>আবার চেষ্টা করুন</a></body></html>")
        view.loadDataWithBaseURL(url, html, "text/html", "UTF-8", url)
    }

    private fun injectTheme(view: WebView) {
        if (!prefs.getBoolean("js", true)) return
        val js = "window.BBTheme&&window.BBTheme('#${themeHex.bgHex}','#${themeHex.surfaceHex}'," +
            "'#${themeHex.surface2Hex}','#${themeHex.textHex}','#${themeHex.mutedHex}'," +
            "'#${themeHex.accentHex}','#${themeHex.onAccentHex}','#${themeHex.lineHex}'," +
            "${themeHex.isDark});"
        view.evaluateJavascript(js, null)
    }

    private fun injectVersion(view: WebView) {
        view.evaluateJavascript(
            "window.setVersion && window.setVersion('${BuildConfig.VERSION_NAME.replace("'", "")}');",
            null
        )
    }

    private fun injectSites(view: WebView) {
        val arr = JSONArray()
        for (s in _sites.value) {
            arr.put(JSONObject().apply {
                put("n", Lang.t(s.name))
                put("u", s.url)
            })
        }
        view.evaluateJavascript("window.setSites && window.setSites($arr);", null)
    }

    private fun injectRecent(view: WebView) {
        val arr = JSONArray()
        for (r in _history.value.take(6)) {
            arr.put(JSONObject().apply {
                put("t", r.title)
                put("u", r.url)
            })
        }
        view.evaluateJavascript("window.setRecent && window.setRecent($arr);", null)
    }

    private fun injectPlayer(view: WebView) {
        if (!prefs.getBoolean("js", true) || !prefs.getBoolean("video_player", true)) {
            disablePlayerInjection(view)
            return
        }
        val docStartSupported = WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)
        val hadHandler = synchronized(playerScriptHandlers) { playerScriptHandlers.containsKey(view) }
        if (docStartSupported) ensurePlayerDocumentStart(view)
        try {
            if (docStartSupported && hadHandler) {
                // Document-start already loaded player.js for this frame; just rescan.
                view.evaluateJavascript(
                    "(function(){try{window.__bbPlayerDisabled=0;if(window.__bbScanVideos)window.__bbScanVideos();}catch(e){}})();",
                    null
                )
            } else {
                // First enable mid-session (or old WebView): load player.js into current frame.
                val js = readAsset("player.js") ?: return
                view.evaluateJavascript("window.__bbPlayerDisabled=0;$js", null)
            }
        } catch (_: Exception) {
        }
    }

    private fun ensurePlayerDocumentStart(view: WebView) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) return
        try {
            synchronized(playerScriptHandlers) {
                if (playerScriptHandlers.containsKey(view)) return
                val js = readAsset("player.js") ?: return
                val handler = WebViewCompat.addDocumentStartJavaScript(
                    view,
                    "window.__bbPlayerDisabled=0;\n$js",
                    setOf("*")
                )
                playerScriptHandlers[view] = handler
            }
        } catch (_: Throwable) {
        }
    }

    private fun disablePlayerInjection(view: WebView) {
        try {
            val handler = synchronized(playerScriptHandlers) { playerScriptHandlers.remove(view) }
            handler?.remove()
        } catch (_: Throwable) {
        }
        try {
            view.evaluateJavascript("window.__bbPlayerDisabled = 1;", null)
        } catch (_: Exception) {
        }
    }

    private fun injectNotify(view: WebView) {
        if (!prefs.getBoolean("js", true)) return
        val js = readAsset("notify.js") ?: return
        view.evaluateJavascript(js, null)
    }

    private fun injectDark(view: WebView) {
        if (!prefs.getBoolean("js", true)) return
        if (!_forceDark.value && !(themeHex.isDark && prefs.getBoolean("darkpages", true))) return
        val js = readAsset("dark.js") ?: return
        view.evaluateJavascript("window.__bbForceDark=${if (_forceDark.value) 1 else 0};$js", null)
    }

    fun injectTranslate(view: WebView? = activeWebView(), forceRun: Boolean = false) {
        if (view == null || !prefs.getBoolean("js", true)) return
        val u = view.url ?: return
        if (!isRealPage(u)) return
        val js = readAsset("translate.js") ?: return
        val auto = prefs.getBoolean("autotranslate", false)
        val tl = prefs.getString("translang", Lang.defaultTranslateCode()) ?: Lang.defaultTranslateCode()
        val tname = Langs.name(tl, Lang.isEn())
        val cfg = "window.__bbTrCfg={tl:${JSONObject.quote(tl)},auto:$auto,name:${JSONObject.quote(tname)}};"
        view.evaluateJavascript(cfg + js + if (forceRun) ";window.__bbTranslateNow&&window.__bbTranslateNow();" else "", null)
    }

    fun revertTranslation() {
        activeWebView()?.evaluateJavascript("window.__bbOriginal&&window.__bbOriginal();", null)
    }

    private fun readAsset(name: String): String? {
        return try {
            appCtx.assets.open(name).bufferedReader(Charsets.UTF_8).use { it.readText() }
        } catch (_: Exception) {
            null
        }
    }

    // ---- Tab Management ----

    fun openTab(url: String?, incognito: Boolean = false) {
        if (holders.size >= MAX_TABS) {
            _toastEvents.tryEmit(Lang.t("একসাথে সর্বোচ্চ ") + MAX_TABS + Lang.t(" ট্যাব খোলা যায়"))
            return
        }
        performOpenTab(url, incognito)
    }

    private fun dismissPendingWebPrompts() {
        _jsDialogPrompt.value?.let { pending ->
            _jsDialogPrompt.value = null
            try {
                pending.jsResult?.cancel()
                pending.jsPromptResult?.cancel()
            } catch (_: Exception) {
            }
        }
        _sitePermissionPrompt.value?.let { pending ->
            _sitePermissionPrompt.value = null
            try {
                pending.request.deny()
            } catch (_: Exception) {
            }
        }
        _webNotificationPrompt.value?.let { pending ->
            _webNotificationPrompt.value = null
            pendingWebNotifPromptAfterOsPerm = null
            deliverWebNotifPermissionJs(pending.tabId, pending.requestId, "denied")
        }
    }

    private fun performOpenTab(url: String?, incognito: Boolean) {
        if (holders.size >= MAX_TABS) {
            _toastEvents.tryEmit(Lang.t("একসাথে সর্বোচ্চ ") + MAX_TABS + Lang.t(" ট্যাব খোলা যায়"))
            return
        }
        dismissPendingWebPrompts()
        activeHolder()?.let { cur ->
            cur.webView?.let { w ->
                if (_overlay.value == BrowserOverlay.NONE && cur.thumb == null && w.width > 0 && w.height > 0) {
                    val scale = 320f / w.width.toFloat()
                    drawFallbackThumb(w, cur, 320, (w.height * scale).toInt().coerceIn(120, 640), scale)
                }
                w.onPause()
            }
        }
        val id = UUID.randomUUID().toString()
        val startUrl = if (url.isNullOrBlank() || isHomeUrl(url)) homeUrl() else url
        val holder = TabHolder(
            id = id,
            url = startUrl,
            title = if (isHomeUrl(startUrl)) Lang.t("হোম") else prettyUrl(startUrl),
            isIncognito = incognito
        )
        holders.add(holder)
        _activeTabId.value = id
        _overlay.value = BrowserOverlay.NONE
        _autofillPrompt.value = null
        _markAdActive.value = false
        _pendingAdRule.value = null
        stopAutoScroll()
        showBars()
        refreshNetworkLogs()
        publishTabs()
    }

    fun selectTab(id: String) {
        if (_activeTabId.value == id) {
            _overlay.value = BrowserOverlay.NONE
            return
        }
        performSelectTab(id)
    }

    fun switchAdjacentTab(delta: Int): Boolean {
        if (holders.size <= 1) return false
        val idx = holders.indexOfFirst { it.id == _activeTabId.value }
        if (idx < 0) return false
        val nextIdx = (idx + delta).coerceIn(0, holders.lastIndex)
        if (nextIdx == idx) return false
        performSelectTab(holders[nextIdx].id)
        return true
    }

    private fun performSelectTab(id: String) {
        if (holders.none { it.id == id }) return
        dismissPendingWebPrompts()
        activeHolder()?.let { cur ->
            cur.webView?.let { w ->
                if (_overlay.value == BrowserOverlay.NONE && cur.thumb == null && w.width > 0 && w.height > 0) {
                    val scale = 320f / w.width.toFloat()
                    drawFallbackThumb(w, cur, 320, (w.height * scale).toInt().coerceIn(120, 640), scale)
                }
                w.onPause()
            }
        }
        _activeTabId.value = id
        _overlay.value = BrowserOverlay.NONE
        _autofillPrompt.value = null
        _markAdActive.value = false
        _pendingAdRule.value = null
        stopAutoScroll()
        showBars()
        refreshNetworkLogs()
        publishTabs()
    }

    fun closeTab(id: String, showUndo: Boolean = true) {
        val idx = holders.indexOfFirst { it.id == id }
        if (idx < 0) return
        val removed = holders.removeAt(idx)
        val wasIncognito = removed.isIncognito
        if (!wasIncognito && removed.url.isNotBlank() && !isHomeUrl(removed.url)) {
            val tabTitle = removed.title.ifBlank { prettyUrl(removed.url) }
            val rec = ClosedTabRecord(
                url = removed.url,
                title = tabTitle
            )
            _closedTabs.update { listOf(rec) + it.filterNot { r -> r.url == rec.url }.take(14) }
            if (showUndo) {
                undoBannerJob?.cancel()
                _undoClosedBanner.value = UndoClosedTabBanner(removed.url, tabTitle)
                undoBannerJob = viewModelScope.launch {
                    delay(4500L)
                    _undoClosedBanner.value = null
                }
            }
        }
        destroyWebView(removed.webView, wasIncognito)
        if (wasIncognito) {
            incognitoNotifPerms.keys.removeIf { it.startsWith("$id|") }
            if (_webNotificationPrompt.value?.tabId == id) {
                _webNotificationPrompt.value = null
            }
            if (holders.none { it.isIncognito }) {
                clearIncognitoFootprint()
            }
        }
        tabNetworkLogs.remove(id)
        if (holders.isEmpty()) {
            openTab(null, false)
            return
        }
        if (_activeTabId.value == id) {
            val nextIdx = (idx - 1).coerceIn(0, holders.lastIndex)
            _activeTabId.value = holders[nextIdx].id
        }
        refreshNetworkLogs()
        publishTabs()
    }

    fun dismissUndoClosedBanner() {
        undoBannerJob?.cancel()
        _undoClosedBanner.value = null
    }

    fun undoClosedTabBanner() {
        val banner = _undoClosedBanner.value ?: return
        dismissUndoClosedBanner()
        _closedTabs.update { list -> list.filterNot { it.url == banner.url } }
        openTab(banner.url, incognito = false)
    }

    fun reopenLastClosedTab() {
        val list = _closedTabs.value
        val first = list.firstOrNull() ?: return
        _closedTabs.value = list.drop(1)
        openTab(first.url, incognito = false)
    }

    fun closeAllTabs() {
        stopAutoScroll()
        dismissUndoClosedBanner()
        val hadIncognito = holders.any { it.isIncognito }
        holders.forEach { destroyWebView(it.webView, it.isIncognito) }
        holders.clear()
        if (hadIncognito) clearIncognitoFootprint()
        openTab(null, false)
    }

    fun pauseWebViews() {
        holders.forEach { h ->
            try {
                h.webView?.onPause()
            } catch (_: Exception) {
            }
        }
    }

    fun resumeWebViews() {
        try {
            activeWebView()?.onResume()
        } catch (_: Exception) {
        }
    }

    private fun destroyWebView(wv: WebView?, clearEphemeral: Boolean = false) {
        if (wv == null) return
        try {
            synchronized(playerScriptHandlers) {
                playerScriptHandlers.remove(wv)?.let { handler ->
                    try {
                        handler.remove()
                    } catch (_: Exception) {
                    }
                }
            }
            sniffed.remove(wv)
        } catch (_: Exception) {
        }
        try {
            wv.stopLoading()
            wv.onPause()
            if (clearEphemeral) {
                wv.clearHistory()
                wv.clearFormData()
                wv.clearCache(false)
            }
            (wv.parent as? ViewGroup)?.removeView(wv)
            wv.loadUrl("about:blank")
            wv.removeAllViews()
            wv.destroy()
        } catch (_: Exception) {
        }
    }

    private fun clearIncognitoFootprint() {
        incognitoNotifPerms.clear()
        try {
            val cm = CookieManager.getInstance()
            cm.removeSessionCookies(null)
            cm.flush()
            WebViewDatabase.getInstance(appCtx).clearHttpAuthUsernamePassword()
        } catch (_: Exception) {
        }
    }

    private tailrec fun findActivity(ctx: Context?): Activity? = when (ctx) {
        is Activity -> ctx
        is ContextWrapper -> findActivity(ctx.baseContext)
        else -> null
    }

    private fun scheduleThumbCapture(tabId: String, delayMs: Long = 380L) {
        thumbJob?.cancel()
        thumbJob = viewModelScope.launch {
            delay(delayMs)
            if (_activeTabId.value == tabId && _overlay.value == BrowserOverlay.NONE) {
                val h = activeHolder()
                if (h != null && h.id == tabId && !h.isLoading) {
                    captureThumb()
                }
            }
        }
    }

    fun captureThumb(onComplete: (() -> Unit)? = null) {
        val h = activeHolder()
        val w = h?.webView
        if (h == null || w == null || _overlay.value != BrowserOverlay.NONE ||
            !w.isAttachedToWindow || w.windowVisibility != View.VISIBLE ||
            w.width <= 0 || w.height <= 0
        ) {
            onComplete?.invoke()
            return
        }
        val targetW = 320
        val scale = targetW.toFloat() / w.width.toFloat()
        val bw = targetW.coerceIn(120, 360)
        val bh = (w.height * scale).toInt().coerceIn(120, 640)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val window = findActivity(w.context)?.window
            val loc = IntArray(2)
            w.getLocationInWindow(loc)
            val rect = Rect(loc[0], loc[1], loc[0] + w.width, loc[1] + w.height)
            val decor = window?.decorView
            if (decor != null && decor.width > 0 && decor.height > 0) {
                rect.intersect(0, 0, decor.width, decor.height)
            }
            if (window == null || rect.width() <= 0 || rect.height() <= 0) {
                drawFallbackThumb(w, h, bw, bh, scale)
                onComplete?.invoke()
                return
            }
            val mainHandler = Handler(Looper.getMainLooper())
            val completed = java.util.concurrent.atomic.AtomicBoolean(false)
            val timeoutGuard = Runnable {
                if (completed.compareAndSet(false, true)) {
                    drawFallbackThumb(w, h, bw, bh, scale)
                    onComplete?.invoke()
                }
            }
            mainHandler.postDelayed(timeoutGuard, 160L)
            try {
                val bm = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
                PixelCopy.request(
                    window,
                    rect,
                    bm,
                    { result ->
                        mainHandler.removeCallbacks(timeoutGuard)
                        if (result == PixelCopy.SUCCESS) {
                            h.thumb = bm
                            publishTabs()
                        } else {
                            bm.recycle()
                            if (_overlay.value == BrowserOverlay.NONE) {
                                drawFallbackThumb(w, h, bw, bh, scale)
                            }
                        }
                        if (completed.compareAndSet(false, true)) {
                            onComplete?.invoke()
                        }
                    },
                    mainHandler
                )
            } catch (_: Throwable) {
                mainHandler.removeCallbacks(timeoutGuard)
                drawFallbackThumb(w, h, bw, bh, scale)
                if (completed.compareAndSet(false, true)) {
                    onComplete?.invoke()
                }
            }
        } else {
            drawFallbackThumb(w, h, bw, bh, scale)
            onComplete?.invoke()
        }
    }

    private fun drawFallbackThumb(w: WebView, h: TabHolder, bw: Int, bh: Int, scale: Float) {
        if (!w.isAttachedToWindow || w.width <= 0 || w.height <= 0) return
        try {
            val bm = Bitmap.createBitmap(bw, bh, Bitmap.Config.RGB_565)
            val c = Canvas(bm)
            c.scale(scale, scale)
            w.draw(c)
            h.thumb = bm
            publishTabs()
        } catch (_: Throwable) {
        }
    }

    // ---- Navigation ----

    fun go(rawInput: String) {
        val input = rawInput.trim()
        if (input.isEmpty()) return
        if (_markAdActive.value) stopMarkAsAd()
        val url = toUrlOrSearch(input)
        val wv = activeWebView() ?: return
        _isUrlFocused.value = false
        _suggestions.value = emptyList()
        _addressText.value = if (isHomeUrl(url)) "" else url
        showBars()
        wv.loadUrl(url)
    }

    fun reloadOrStop() {
        if (_markAdActive.value) stopMarkAsAd()
        val h = activeHolder() ?: return
        val wv = h.webView ?: return
        if (h.isLoading) {
            wv.stopLoading()
        } else if (!h.lastErrorUrl.isNullOrEmpty()) {
            val target = h.lastErrorUrl!!
            h.lastErrorUrl = null
            wv.loadUrl(target)
        } else {
            wv.reload()
        }
    }

    fun refreshActivePage() {
        if (_markAdActive.value) stopMarkAsAd()
        val h = activeHolder() ?: return
        val wv = h.webView ?: return
        if (!h.lastErrorUrl.isNullOrEmpty()) {
            val target = h.lastErrorUrl!!
            h.lastErrorUrl = null
            wv.loadUrl(target)
        } else {
            wv.reload()
        }
    }

    fun goBack(): Boolean {
        val wv = activeWebView() ?: return false
        return if (wv.canGoBack()) {
            wv.goBack()
            true
        } else {
            false
        }
    }

    fun goForward() {
        activeWebView()?.let { if (it.canGoForward()) it.goForward() }
    }

    fun goHome() {
        if (_markAdActive.value) stopMarkAsAd()
        _isUrlFocused.value = false
        _suggestions.value = emptyList()
        showBars()
        activeWebView()?.loadUrl(homeUrl())
    }

    fun searchWithEngine(query: String, engine: String) {
        val q = query.trim()
        if (q.isEmpty()) return
        val enc = try { URLEncoder.encode(q, "UTF-8") } catch (_: Exception) { q }
        val url = when (engine) {
            "google_ai" -> {
                if (looksLikeDirectUrl(q)) toDirectUrl(q)
                else "https://www.google.com/search?udm=50&q=$enc"
            }
            "duckduckgo", "ddg" -> "https://duckduckgo.com/?q=$enc"
            "bing" -> "https://www.bing.com/search?q=$enc"
            "startpage" -> "https://www.startpage.com/do/search?query=$enc"
            "brave" -> "https://search.brave.com/search?q=$enc"
            else -> "https://www.google.com/search?q=$enc"
        }
        val wv = activeWebView() ?: return
        _isUrlFocused.value = false
        _suggestions.value = emptyList()
        _addressText.value = url
        wv.loadUrl(url)
    }

    private fun looksLikeDirectUrl(input: String): Boolean {
        val lower = input.lowercase(Locale.US)
        if (lower.startsWith("http://") || lower.startsWith("https://") || lower.startsWith("file://")) {
            return true
        }
        return ' ' !in input && ('.' in input || lower.startsWith("localhost"))
    }

    private fun toDirectUrl(input: String): String {
        val lower = input.lowercase(Locale.US)
        return if (lower.startsWith("http://") || lower.startsWith("https://") || lower.startsWith("file://")) {
            input
        } else {
            "https://$input"
        }
    }

    private fun toUrlOrSearch(input: String): String {
        if (looksLikeDirectUrl(input)) {
            return toDirectUrl(input)
        }
        val enc = try { URLEncoder.encode(input, "UTF-8") } catch (_: Exception) { input }
        return when (prefs.getString("search", "google")) {
            "google_ai" -> "https://www.google.com/search?udm=50&q=$enc"
            "duckduckgo", "ddg" -> "https://duckduckgo.com/?q=$enc"
            "bing" -> "https://www.bing.com/search?q=$enc"
            "startpage" -> "https://www.startpage.com/do/search?query=$enc"
            "brave" -> "https://search.brave.com/search?q=$enc"
            else -> "https://www.google.com/search?q=$enc"
        }
    }

    fun prettyUrl(url: String?): String {
        if (url.isNullOrBlank()) return ""
        if (isHomeUrl(url)) return Lang.t("হোম")
        return try {
            val h = Uri.parse(url).host ?: return url
            if (h.startsWith("www.")) h.substring(4) else h
        } catch (_: Exception) {
            url
        }
    }

    // ---- Search Suggestions ----

    fun onAddressFocusChanged(focused: Boolean) {
        _isUrlFocused.value = focused
        if (focused) {
            showBars()
            val curUrl = activeHolder()?.url.orEmpty()
            _addressText.value = if (isHomeUrl(curUrl)) "" else curUrl
            updateSuggestions(_addressText.value)
        } else {
            _suggestions.value = emptyList()
            val curUrl = activeHolder()?.url.orEmpty()
            _addressText.value = if (isHomeUrl(curUrl)) "" else curUrl
        }
    }

    fun showBars() {
        scrollDeltaAccum = 0
        if (!_topBarVisible.value) _topBarVisible.value = true
        if (!_bottomBarVisible.value) _bottomBarVisible.value = true
    }

    private fun onWebScroll(view: WebView, deltaY: Int, scrollY: Int) {
        if (view !== activeWebView()) return
        val mode = _hideBarsMode.value
        val curUrl = activeHolder()?.url
        if (mode == HideBarsMode.NONE || isHomeUrl(curUrl) || _isUrlFocused.value || _findVisible.value || _isFullscreenBrowser.value) {
            showBars()
            return
        }
        if (scrollY <= 16 && deltaY <= 0) {
            showBars()
            return
        }
        if (kotlin.math.abs(deltaY) < 2) return
        if ((deltaY > 0 && scrollDeltaAccum < 0) || (deltaY < 0 && scrollDeltaAccum > 0)) {
            scrollDeltaAccum = 0
        }
        scrollDeltaAccum += deltaY
        val now = android.os.SystemClock.uptimeMillis()
        if (now - lastBarToggleAtMs < 140L) return

        val hideThreshold = 96
        val showThreshold = -32
        if (scrollDeltaAccum > hideThreshold) {
            scrollDeltaAccum = 0
            var changed = false
            if (mode == HideBarsMode.BOTH || mode == HideBarsMode.TOP_ONLY) {
                if (_topBarVisible.value) {
                    _topBarVisible.value = false
                    changed = true
                }
            }
            if (mode == HideBarsMode.BOTH || mode == HideBarsMode.BOTTOM_ONLY) {
                if (_bottomBarVisible.value) {
                    _bottomBarVisible.value = false
                    changed = true
                }
            }
            if (changed) lastBarToggleAtMs = now
        } else if (scrollDeltaAccum < showThreshold) {
            if (!_topBarVisible.value || !_bottomBarVisible.value) {
                lastBarToggleAtMs = now
            }
            showBars()
        }
    }

    fun onAddressChanged(q: String) {
        _addressText.value = q
        updateSuggestions(q)
    }

    private fun updateSuggestions(raw: String) {
        val q = raw.trim()
        if (!_isUrlFocused.value || q.isEmpty()) {
            _suggestions.value = emptyList()
            return
        }
        buildSuggestionList(q)
        if (q.length >= 2 && "://" !in q && ' ' in q || q.length >= 2 && '.' !in q) {
            suggestJob?.cancel()
            suggestJob = viewModelScope.launch {
                delay(220)
                val remote = fetchRemoteSuggestions(q)
                if (_isUrlFocused.value && _addressText.value.trim().equals(q, ignoreCase = true)) {
                    suggestRemote = remote
                    suggestRemoteQuery = q
                    buildSuggestionList(q)
                }
            }
        }
    }

    private fun buildSuggestionList(q: String) {
        val lower = q.lowercase(Locale.US)
        val out = mutableListOf<SuggestItem>()
        if ('.' in q && ' ' !in q) {
            val url = if (lower.startsWith("http")) q else "https://$q"
            out.add(SuggestItem("public", url, null, url))
        }
        out.add(SuggestItem("search", q, null, q))

        if (suggestRemoteQuery.equals(q, ignoreCase = true)) {
            for (term in suggestRemote.take(4)) {
                if (!term.equals(q, ignoreCase = true)) {
                    out.add(SuggestItem("search", term, null, term))
                }
            }
        }
        for (b in _bookmarks.value) {
            if (b.title.lowercase(Locale.US).contains(lower) || b.url.lowercase(Locale.US).contains(lower)) {
                out.add(SuggestItem("star", b.title, prettyUrl(b.url), b.url))
                if (out.size >= 8) break
            }
        }
        for (h in _history.value) {
            if (h.title.lowercase(Locale.US).contains(lower) || h.url.lowercase(Locale.US).contains(lower)) {
                if (out.none { it.target == h.url }) {
                    out.add(SuggestItem("history", h.title, prettyUrl(h.url), h.url))
                }
                if (out.size >= 9) break
            }
        }
        _suggestions.value = out.take(8)
    }

    private suspend fun fetchRemoteSuggestions(q: String): List<String> = withContext(Dispatchers.IO) {
        var cn: HttpURLConnection? = null
        try {
            val url = "https://suggestqueries.google.com/complete/search?client=firefox&q=${URLEncoder.encode(q, "UTF-8")}"
            cn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 3500
                readTimeout = 3500
                setRequestProperty("User-Agent", "Mozilla/5.0")
            }
            if (cn.responseCode != 200) return@withContext emptyList()
            val body = cn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val arr = JSONArray(body).optJSONArray(1) ?: return@withContext emptyList()
            (0 until minOf(arr.length(), 6)).mapNotNull { arr.optString(it).takeIf { s -> s.isNotEmpty() } }
        } catch (_: Exception) {
            emptyList()
        } finally {
            cn?.disconnect()
        }
    }

    // ---- Bookmarks / History / Sites / Session ----

    private fun reloadPrefsLists() {
        _bookmarks.value = loadPageList("bookmarks")
        _history.value = loadPageList("history")
        _sites.value = loadSitesList()
    }

    private fun loadPageList(key: String): List<PageRecord> {
        val out = mutableListOf<PageRecord>()
        try {
            val arr = JSONArray(prefs.getString(key, "[]") ?: "[]")
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                out.add(PageRecord(o.optString("t", ""), o.optString("u", "")))
            }
        } catch (_: Exception) {
        }
        return out
    }

    private fun savePageList(key: String, list: List<PageRecord>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().apply {
                put("t", it.title)
                put("u", it.url)
            })
        }
        prefs.edit().putString(key, arr.toString()).apply()
    }

    private fun defaultSites(): List<SavedSite> = listOf(
        SavedSite("Google", "https://www.google.com"),
        SavedSite("Facebook", "https://m.facebook.com"),
        SavedSite("Instagram", "https://www.instagram.com"),
        SavedSite("Gmail", "https://mail.google.com"),
        SavedSite("GitHub", "https://github.com"),
        SavedSite("YouTube", "https://m.youtube.com"),
        SavedSite("Stack Overflow", "https://stackoverflow.com"),
        SavedSite("MDN", "https://developer.mozilla.org")
    )

    private fun loadSitesList(): List<SavedSite> {
        if (prefs.getInt("sites_rev", 1) < SITES_REV) {
            val old = loadRawSites()
            val merged = if (prefs.contains("sites") && old.isEmpty()) {
                mutableListOf()
            } else {
                defaultSites().toMutableList()
            }
            for (row in old) {
                if (row.url in OLD_SITE_URLS) continue
                if (merged.none { it.url == row.url }) merged.add(row)
            }
            saveSitesList(merged)
            prefs.edit().putInt("sites_rev", SITES_REV).apply()
            return merged
        }
        return loadRawSites()
    }

    private fun loadRawSites(): List<SavedSite> {
        val out = mutableListOf<SavedSite>()
        try {
            val arr = JSONArray(prefs.getString("sites", "[]") ?: "[]")
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                out.add(SavedSite(o.optString("n", ""), o.optString("u", "")))
            }
        } catch (_: Exception) {
        }
        return out
    }

    private fun saveSitesList(list: List<SavedSite>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().apply {
                put("n", it.name)
                put("u", it.url)
            })
        }
        prefs.edit().putString("sites", arr.toString()).apply()
        _sites.value = list
        holders.forEach { h ->
            if (isHomeUrl(h.url)) h.webView?.let { injectSites(it) }
        }
    }

    fun toggleBookmark() {
        val h = activeHolder() ?: return
        val u = h.url
        if (!isRealPage(u)) {
            _toastEvents.tryEmit(Lang.t("এই পেজ বুকমার্ক করা যায় না"))
            return
        }
        val cur = _bookmarks.value.toMutableList()
        val idx = cur.indexOfFirst { it.url == u }
        if (idx >= 0) {
            cur.removeAt(idx)
            _toastEvents.tryEmit(Lang.t("বুকমার্ক সরানো হয়েছে"))
        } else {
            cur.add(0, PageRecord(h.title.ifBlank { prettyUrl(u) }, u))
            _toastEvents.tryEmit(Lang.t("বুকমার্ক সেভ হয়েছে"))
        }
        _bookmarks.value = cur
        savePageList("bookmarks", cur)
    }

    fun removeBookmark(url: String) {
        val next = _bookmarks.value.filterNot { it.url == url }
        _bookmarks.value = next
        savePageList("bookmarks", next)
    }

    private fun recordHistory(title: String, url: String) {
        val next = _history.value.filterNot { it.url == url }.toMutableList()
        next.add(0, PageRecord(title, url))
        val trimmed = next.take(150)
        _history.value = trimmed
        savePageList("history", trimmed)
    }

    fun removeHistoryItem(url: String) {
        val next = _history.value.filterNot { it.url == url }
        _history.value = next
        savePageList("history", next)
    }

    fun clearHistory() {
        _history.value = emptyList()
        savePageList("history", emptyList())
    }

    fun addCurrentToHome() {
        val h = activeHolder() ?: return
        val u = h.url
        if (!isRealPage(u)) {
            _toastEvents.tryEmit(Lang.t("এই পেজটা হোমে যোগ করা যায় না"))
            return
        }
        val cur = _sites.value.toMutableList()
        if (cur.any { it.url == u }) {
            _toastEvents.tryEmit(Lang.t("সাইটটা আগেই হোমে আছে"))
            return
        }
        var name = h.title.ifBlank { prettyUrl(u) }
        if (name.length > 24) name = name.substring(0, 24).trim() + "…"
        cur.add(SavedSite(name, u))
        saveSitesList(cur)
        _toastEvents.tryEmit(Lang.t("হোমে যোগ হয়েছে"))
    }

    fun openSiteEditor(forHomeAdd: Boolean, site: SavedSite? = null) {
        _siteEditor.value = forHomeAdd to site
    }

    fun closeSiteEditor() {
        _siteEditor.value = null
    }

    fun saveSiteFromEditor(oldUrl: String?, name: String, rawUrl: String) {
        val u = rawUrl.trim().let {
            if (it.startsWith("http://") || it.startsWith("https://")) it else "https://$it"
        }
        val n = name.trim().ifEmpty { prettyUrl(u) }
        val cur = _sites.value.toMutableList()
        if (oldUrl != null) {
            val idx = cur.indexOfFirst { it.url == oldUrl }
            if (idx >= 0) cur[idx] = SavedSite(n, u) else cur.add(SavedSite(n, u))
        } else {
            if (cur.none { it.url == u }) cur.add(SavedSite(n, u))
        }
        saveSitesList(cur)
        _siteEditor.value = null
    }

    fun removeSite(url: String) {
        val next = _sites.value.filterNot { it.url == url }
        saveSitesList(next)
        _toastEvents.tryEmit(Lang.t("হোম থেকে সরানো হয়েছে"))
    }

    fun saveSiteOrder(json: String) {
        try {
            val arr = JSONArray(json)
            val have = _sites.value.toMutableList()
            val out = mutableListOf<SavedSite>()
            for (i in 0 until arr.length()) {
                val u = arr.optString(i, "")
                val idx = have.indexOfFirst { it.url == u }
                if (idx >= 0) out.add(have.removeAt(idx))
            }
            out.addAll(have)
            saveSitesList(out)
        } catch (_: Exception) {
        }
    }

    fun prepareForBackup() {
        saveSession()
        try {
            CookieManager.getInstance().flush()
        } catch (_: Throwable) {
        }
    }

    fun markRestoredForRestart() {
        skipNextSessionSaveOnPause = true
    }

    fun saveSession() {
        if (skipNextSessionSaveOnPause) return
        try {
            val arr = JSONArray()
            var activeUrlIdx = 0
            var curIdx = 0
            for (h in holders) {
                if (h.isIncognito) continue
                val u = if (isHomeUrl(h.url)) "home" else h.url
                arr.put(JSONObject().apply {
                    put("u", u)
                    put("t", h.title)
                })
                if (h.id == _activeTabId.value) activeUrlIdx = curIdx
                curIdx++
            }
            prefs.edit()
                .putString("session_tabs", arr.toString())
                .putInt("session_active", activeUrlIdx)
                .apply()
        } catch (_: Exception) {
        }
    }

    private fun restoreSessionOrOpenHome() {
        if (!prefs.getBoolean("restore", true)) {
            openTab(null, false)
            return
        }
        try {
            val raw = prefs.getString("session_tabs", null)
            if (!raw.isNullOrEmpty()) {
                val arr = JSONArray(raw)
                val activeIdx = prefs.getInt("session_active", 0)
                if (arr.length() > 0) {
                    for (i in 0 until minOf(arr.length(), MAX_TABS)) {
                        val o = arr.optJSONObject(i) ?: continue
                        val u = o.optString("u", "home")
                        val t = o.optString("t", "")
                        val resolved = if (u == "home" || isHomeUrl(u)) homeUrl() else u
                        holders.add(
                            TabHolder(
                                id = UUID.randomUUID().toString(),
                                url = resolved,
                                title = t.ifBlank { Lang.t("হোম") }
                            )
                        )
                    }
                    if (holders.isNotEmpty()) {
                        val safeIdx = activeIdx.coerceIn(0, holders.lastIndex)
                        _activeTabId.value = holders[safeIdx].id
                        publishTabs()
                        return
                    }
                }
            }
        } catch (_: Exception) {
        }
        openTab(null, false)
    }

    // ---- Page & Tools ----

    fun setOverlay(target: BrowserOverlay) {
        if (target == BrowserOverlay.TABS && _overlay.value == BrowserOverlay.NONE) {
            val h = activeHolder()
            val w = h?.webView
            if (h != null && w != null && w.width > 0 && w.height > 0) {
                val scale = 320f / w.width.toFloat()
                drawFallbackThumb(w, h, 320, (w.height * scale).toInt().coerceIn(120, 640), scale)
            }
            _overlay.value = BrowserOverlay.TABS
            return
        }
        if (target == BrowserOverlay.NETWORK_LOG) refreshNetworkLogs()
        _overlay.value = target
    }

    fun toggleNightMode() {
        val next = if (themeHex.isDark) ThemeMode.LIGHT else ThemeMode.DARK
        prefs.edit().putString("theme", next).apply()
        onSettingsUpdated()
    }

    fun toggleDesktopMode() {
        _desktopMode.value = !_desktopMode.value
        if (_desktopMode.value) {
            _userAgentPreset.value = UserAgentPreset.DESKTOP
        } else if (_userAgentPreset.value == UserAgentPreset.DESKTOP) {
            _userAgentPreset.value = UserAgentPreset.MOBILE
        }
        activeWebView()?.let { wv ->
            applyWebSettings(wv, activeHolder()?.url.orEmpty())
            wv.reload()
        }
        _toastEvents.tryEmit(
            if (_desktopMode.value) Lang.t("ডেস্কটপ মোড চালু") else Lang.t("মোবাইল মোড চালু")
        )
    }

    fun toggleForceDark() {
        _forceDark.value = !_forceDark.value
        activeWebView()?.reload()
    }

    fun openFindInPage() {
        _overlay.value = BrowserOverlay.NONE
        _findVisible.value = true
    }

    fun updateFindQuery(q: String) {
        _findQuery.value = q
        if (q.isEmpty()) {
            activeWebView()?.clearMatches()
            _findMatchText.value = ""
        } else {
            activeWebView()?.findAllAsync(q)
        }
    }

    fun stepFind(forward: Boolean) {
        activeWebView()?.findNext(forward)
    }

    fun closeFind() {
        _findVisible.value = false
        _findQuery.value = ""
        _findMatchText.value = ""
        activeWebView()?.clearMatches()
    }

    fun printPage(activity: Activity?) {
        val wv = activeWebView() ?: return
        if (activity == null) return
        try {
            val pm = activity.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
            val jobName = (activeHolder()?.title ?: "Page").take(40)
            pm.print(jobName, wv.createPrintDocumentAdapter(jobName), PrintAttributes.Builder().build())
        } catch (_: Exception) {
            _toastEvents.tryEmit(Lang.t("এই ফোনে প্রিন্ট চালু নেই"))
        }
    }

    fun dismissDoneBanner() {
        _doneBanner.value = null
    }

    fun dismissLinkSheet() {
        _linkSheet.value = null
    }

    fun dismissMediaPicker() {
        _mediaPicker.value = null
    }

    fun dismissVideoPlayerPicker() {
        _videoPlayerPicker.value = null
    }

    fun dismissTubePicker() {
        _tubePicker.value = null
    }

    fun dismissDownloadPicker() {
        _downloadPicker.value = null
    }

    fun setTranslateSheet(visible: Boolean) {
        _translateSheet.value = visible
    }

    fun setLangPickerSheet(visible: Boolean) {
        _langPickerSheet.value = visible
    }

    fun dismissUpdatePrompt() {
        _updatePrompt.value = null
    }

    fun dismissNetworkCheck() {
        _networkCheckText.value = null
    }

    fun setAboutDialog(visible: Boolean) {
        _aboutDialog.value = visible
    }

    fun setSiteSecurityVisible(visible: Boolean) {
        _siteSecurityVisible.value = visible
    }

    fun toggleAdBlockPref() {
        val next = !_adBlockEnabled.value
        prefs.edit().putBoolean("adblock", next).apply()
        _adBlockEnabled.value = next
        activeWebView()?.reload()
    }

    fun toggleJsPref() {
        val next = !_jsEnabled.value
        prefs.edit().putBoolean("js", next).apply()
        _jsEnabled.value = next
        holders.forEach { it.webView?.let { wv -> applyWebSettings(wv) } }
        activeWebView()?.reload()
    }

    fun toggleImagesPref() {
        val next = !_imagesEnabled.value
        prefs.edit().putBoolean("images", next).apply()
        _imagesEnabled.value = next
        holders.forEach { it.webView?.let { wv -> applyWebSettings(wv) } }
        activeWebView()?.reload()
    }

    fun clearSiteCookies(url: String) {
        val host = try { Uri.parse(url).host?.lowercase(Locale.US) } catch (_: Exception) { null }
        if (host.isNullOrEmpty()) return
        try {
            val cm = CookieManager.getInstance()
            val origins = listOf("https://$host", "http://$host", "https://.$host")
            for (origin in origins) {
                val raw = cm.getCookie(origin) ?: continue
                raw.split(";").forEach { part ->
                    val name = part.substringBefore("=").trim()
                    if (name.isNotEmpty()) {
                        cm.setCookie(origin, "$name=; Max-Age=0; path=/")
                        cm.setCookie(origin, "$name=; Expires=Thu, 01 Jan 1970 00:00:00 GMT; domain=$host; path=/")
                        cm.setCookie(origin, "$name=; Expires=Thu, 01 Jan 1970 00:00:00 GMT; domain=.$host; path=/")
                    }
                }
            }
            cm.flush()
            _toastEvents.tryEmit(Lang.t("সাইটের কুকি মোছা হয়েছে"))
        } catch (_: Exception) {
        }
    }

    fun dismissPageQr() {
        _pageQrUrl.value = null
    }

    fun dismissPageStats() {
        _pageStats.value = null
    }

    fun runBrowserTool(tool: BrowserToolId, activity: Activity?) {
        val tab = activeHolder()
        val url = tab?.url.orEmpty()
        val wv = tab?.webView
        when (tool) {
            BrowserToolId.READER_MODE -> openReaderMode()
            BrowserToolId.PLAY_VIDEO -> playInPlayer()
            BrowserToolId.PRINT_PAGE -> printPage(activity)
            BrowserToolId.PAGE_QR -> {
                if (!isRealPage(url)) {
                    _toastEvents.tryEmit(Lang.t("এই পেজের লিংক নেই"))
                    return
                }
                _pageQrUrl.value = url
            }
            BrowserToolId.COPY_CLEAN_URL -> {
                if (!isRealPage(url)) {
                    _toastEvents.tryEmit(Lang.t("এই পেজের লিংক নেই"))
                    return
                }
                val clean = stripTrackingParams(url)
                val cm = appCtx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.setPrimaryClip(ClipData.newPlainText("url", clean))
                _toastEvents.tryEmit(Lang.t("ক্লিন লিংক কপি হয়েছে"))
            }
            BrowserToolId.FORCE_COPY -> {
                if (wv == null || !isRealPage(url)) {
                    _toastEvents.tryEmit(Lang.t("আগে কোনো পেজ খুলুন"))
                    return
                }
                val js = """
                    (function(){
                      try {
                        var st = document.getElementById('cryndal-unlock-copy') || document.createElement('style');
                        st.id = 'cryndal-unlock-copy';
                        st.textContent = '*{user-select:text !important;-webkit-user-select:text !important;-webkit-touch-callout:default !important;}';
                        (document.head || document.documentElement).appendChild(st);
                        ['copy','cut','selectstart','contextmenu','mousedown'].forEach(function(ev){
                          document['on'+ev] = null;
                          if (document.body) document.body['on'+ev] = null;
                          window.addEventListener(ev, function(e){ e.stopPropagation(); }, true);
                        });
                      } catch(e){}
                    })();
                """.trimIndent()
                wv.evaluateJavascript(js, null)
                _toastEvents.tryEmit(Lang.t("টেক্সট সিলেকশন চালু হয়েছে"))
            }
            BrowserToolId.PAGE_STATS -> inspectCurrentPage(wv, tab)
            BrowserToolId.SCROLL_TOP -> {
                showBars()
                wv?.evaluateJavascript("window.scrollTo({top:0,behavior:'smooth'});", null)
            }
            BrowserToolId.SCROLL_BOTTOM -> {
                wv?.evaluateJavascript(
                    "window.scrollTo({top:Math.max(document.body.scrollHeight||0,document.documentElement.scrollHeight||0),behavior:'smooth'});",
                    null
                )
            }
            BrowserToolId.REOPEN_TAB -> reopenLastClosedTab()
            BrowserToolId.AUTOFILL_LOGIN -> triggerManualAutofill(wv, url)
            BrowserToolId.CLEAR_SITE_COOKIES -> {
                if (!isRealPage(url)) {
                    _toastEvents.tryEmit(Lang.t("আগে কোনো পেজ খুলুন"))
                    return
                }
                clearSiteCookies(url)
            }
            BrowserToolId.AUTO_SCROLL -> toggleAutoScroll()
            BrowserToolId.EYE_CARE_FILTER -> toggleEyeCareFilter()
            BrowserToolId.PAGE_SCREENSHOT -> capturePageScreenshot()
            BrowserToolId.EXTRACT_LINKS -> extractPageLinks(wv, url)
        }
    }

    // ---- Standout Browser Tools (Auto-Scroll, Eye-Care, Screenshot, Links) ----

    fun toggleAutoScroll() {
        if (_autoScroll.value.isActive) {
            stopAutoScroll()
            return
        }
        val tab = activeHolder()
        if (tab?.webView == null || !isRealPage(tab.url)) {
            _toastEvents.tryEmit(Lang.t("আগে কোনো পেজ খুলুন"))
            return
        }
        _autoScroll.value = AutoScrollState(isActive = true, isPaused = false, speedMultiplier = _autoScroll.value.speedMultiplier)
        startAutoScrollLoop()
    }

    fun toggleAutoScrollPause() {
        if (!_autoScroll.value.isActive) return
        _autoScroll.update { it.copy(isPaused = !it.isPaused) }
    }

    fun setAutoScrollSpeed(speed: Float) {
        _autoScroll.update { it.copy(speedMultiplier = speed) }
    }

    fun stopAutoScroll() {
        autoScrollJob?.cancel()
        autoScrollJob = null
        if (_autoScroll.value.isActive) {
            _autoScroll.value = _autoScroll.value.copy(isActive = false, isPaused = false)
        }
    }

    private fun startAutoScrollLoop() {
        autoScrollJob?.cancel()
        autoScrollJob = viewModelScope.launch(Dispatchers.Main) {
            var frac = 0f
            var atBottomTicks = 0
            while (_autoScroll.value.isActive) {
                delay(16L)
                val state = _autoScroll.value
                if (state.isPaused || _overlay.value != BrowserOverlay.NONE) continue
                val wv = activeWebView() ?: continue
                if (!wv.canScrollVertically(1)) {
                    atBottomTicks++
                    if (atBottomTicks >= 30) {
                        atBottomTicks = 0
                        _autoScroll.update { it.copy(isPaused = true) }
                    }
                    continue
                }
                atBottomTicks = 0
                frac += state.speedMultiplier * 1.85f
                val step = frac.toInt()
                if (step >= 1) {
                    frac -= step
                    wv.scrollBy(0, step)
                }
            }
        }
    }

    fun toggleEyeCareFilter() {
        val next = !_eyeCareEnabled.value
        _eyeCareEnabled.value = next
        prefs.edit().putBoolean("eye_care", next).apply()
        _toastEvents.tryEmit(
            if (next) Lang.t("আই-কেয়ার ফিল্টার চালু হয়েছে")
            else Lang.t("আই-কেয়ার ফিল্টার বন্ধ হয়েছে")
        )
    }

    fun dismissExtractedLinks() {
        _extractedLinks.value = null
    }

    private fun extractPageLinks(wv: WebView?, url: String) {
        if (wv == null || !isRealPage(url)) {
            _toastEvents.tryEmit(Lang.t("আগে কোনো পেজ খুলুন"))
            return
        }
        val js = """
            (function(){
              try {
                var anchors = document.querySelectorAll('a[href]');
                var seen = {};
                var out = [];
                for (var i = 0; i < anchors.length; i++) {
                  var a = anchors[i];
                  var href = (a.href || '').trim();
                  if (!href || (href.indexOf('http://') !== 0 && href.indexOf('https://') !== 0)) continue;
                  if (seen[href]) continue;
                  seen[href] = 1;
                  var label = (a.innerText || a.getAttribute('aria-label') || a.title || '').replace(/\s+/g, ' ').trim();
                  if (!label) label = href;
                  out.push({t: label.slice(0, 120), u: href});
                  if (out.length >= 250) break;
                }
                return JSON.stringify(out);
              } catch(e) { return '[]'; }
            })();
        """.trimIndent()
        wv.evaluateJavascript(js) { raw ->
            try {
                val decoded = JSONTokener(raw).nextValue() as? String ?: "[]"
                val arr = JSONArray(decoded)
                val list = ArrayList<ExtractedLinkItem>(arr.length())
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val linkUrl = o.optString("u", "")
                    if (linkUrl.isEmpty()) continue
                    list.add(
                        ExtractedLinkItem(
                            title = o.optString("t", "").ifBlank { prettyUrl(linkUrl) },
                            url = linkUrl
                        )
                    )
                }
                if (list.isEmpty()) {
                    _toastEvents.tryEmit(Lang.t("কোনো লিংক পাওয়া যায়নি"))
                } else {
                    _extractedLinks.value = list
                }
            } catch (_: Exception) {
                _toastEvents.tryEmit(Lang.t("কোনো লিংক পাওয়া যায়নি"))
            }
        }
    }

    fun dismissPageScreenshot() {
        _pageScreenshot.value = null
    }

    fun capturePageScreenshot() {
        val h = activeHolder()
        val w = h?.webView
        if (h == null || w == null || !w.isAttachedToWindow || w.width <= 0 || w.height <= 0) {
            _toastEvents.tryEmit(Lang.t("স্ক্রিনশট তোলা যায়নি"))
            return
        }
        val title = h.title.ifBlank { prettyUrl(h.url) }
        viewModelScope.launch(Dispatchers.Main) {
            // Allow bottom sheet / menu overlay dismissal animation to finish cleanly
            delay(220L)
            val wv = activeHolder()?.webView ?: run {
                _toastEvents.tryEmit(Lang.t("স্ক্রিনশট তোলা যায়নি"))
                return@launch
            }
            if (!wv.isAttachedToWindow || wv.width <= 0 || wv.height <= 0) {
                _toastEvents.tryEmit(Lang.t("স্ক্রিনশট তোলা যায়নি"))
                return@launch
            }
            val scale = if (wv.width > 1080) 1080f / wv.width.toFloat() else 1f
            val bw = (wv.width * scale).toInt().coerceAtLeast(1)
            val bh = (wv.height * scale).toInt().coerceAtLeast(1)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val window = findActivity(wv.context)?.window
                val loc = IntArray(2)
                wv.getLocationInWindow(loc)
                val rect = Rect(loc[0], loc[1], loc[0] + wv.width, loc[1] + wv.height)
                val decor = window?.decorView
                if (decor != null && decor.width > 0 && decor.height > 0) {
                    rect.intersect(0, 0, decor.width, decor.height)
                }
                if (window != null && rect.width() > 0 && rect.height() > 0) {
                    try {
                        val bm = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
                        val mainHandler = Handler(Looper.getMainLooper())
                        PixelCopy.request(
                            window,
                            rect,
                            bm,
                            { result ->
                                if (result == PixelCopy.SUCCESS) {
                                    _pageScreenshot.value = title to bm
                                } else {
                                    bm.recycle()
                                    val fallback = captureFallbackBitmap(wv, bw, bh, scale)
                                    if (fallback != null) {
                                        _pageScreenshot.value = title to fallback
                                    } else {
                                        _toastEvents.tryEmit(Lang.t("স্ক্রিনশট তোলা যায়নি"))
                                    }
                                }
                            },
                            mainHandler
                        )
                        return@launch
                    } catch (_: Throwable) {
                    }
                }
            }
            val fallback = captureFallbackBitmap(wv, bw, bh, scale)
            if (fallback != null) {
                _pageScreenshot.value = title to fallback
            } else {
                _toastEvents.tryEmit(Lang.t("স্ক্রিনশট তোলা যায়নি"))
            }
        }
    }

    private fun captureFallbackBitmap(wv: WebView, bw: Int, bh: Int, scale: Float): Bitmap? {
        return try {
            val bm = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
            val c = Canvas(bm)
            c.scale(scale, scale)
            wv.draw(c)
            bm
        } catch (_: Throwable) {
            null
        }
    }

    fun saveScreenshotToGallery(bitmap: Bitmap) {
        viewModelScope.launch(Dispatchers.IO) {
            val fileName = "Cryndal_${System.currentTimeMillis()}.png"
            val saved = try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val values = ContentValues().apply {
                        put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                        put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                        put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Cryndal")
                        put(MediaStore.Images.Media.IS_PENDING, 1)
                    }
                    val resolver = appCtx.contentResolver
                    val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                        ?: return@launch _toastEvents.tryEmit(Lang.t("স্ক্রিনশট সেভ করা যায়নি")).let {}
                    resolver.openOutputStream(uri)?.use { out ->
                        bitmap.compress(Bitmap.CompressFormat.PNG, 95, out)
                    }
                    values.clear()
                    values.put(MediaStore.Images.Media.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                    true
                } else {
                    @Suppress("DEPRECATION")
                    val hasLegacyPerm = ContextCompat.checkSelfPermission(
                        appCtx,
                        Manifest.permission.WRITE_EXTERNAL_STORAGE
                    ) == PackageManager.PERMISSION_GRANTED
                    @Suppress("DEPRECATION")
                    val base = if (hasLegacyPerm) {
                        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
                    } else {
                        appCtx.getExternalFilesDir(Environment.DIRECTORY_PICTURES) ?: appCtx.filesDir
                    }
                    val dir = File(base, "Cryndal").apply { mkdirs() }
                    val file = File(dir, fileName)
                    FileOutputStream(file).use { out ->
                        bitmap.compress(Bitmap.CompressFormat.PNG, 95, out)
                    }
                    if (hasLegacyPerm) {
                        @Suppress("DEPRECATION")
                        val values = ContentValues().apply {
                            put(MediaStore.Images.Media.DATA, file.absolutePath)
                            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                        }
                        appCtx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    }
                    true
                }
            } catch (_: Exception) {
                false
            }
            _toastEvents.tryEmit(
                if (saved) Lang.t("স্ক্রিনশট গ্যালারিতে সেভ হয়েছে") else Lang.t("স্ক্রিনশট সেভ করা যায়নি")
            )
        }
    }

    fun shareScreenshot(context: Context, bitmap: Bitmap) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val fileName = "cryndal-shot-${System.currentTimeMillis()}.png"
                val file = File(appCtx.cacheDir, fileName)
                FileOutputStream(file).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 95, out)
                }
                withContext(Dispatchers.Main) {
                    ApkProvider.shared = file
                    val uri = Uri.parse("content://${ApkProvider.AUTHORITY}/$fileName")
                    val i = Intent(Intent.ACTION_SEND).apply {
                        type = "image/png"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(Intent.createChooser(i, Lang.t("শেয়ার করুন")))
                }
            } catch (_: Exception) {
                _toastEvents.tryEmit(Lang.t("শেয়ার করা যায়নি"))
            }
        }
    }

    private fun stripTrackingParams(rawUrl: String): String {
        return try {
            val uri = Uri.parse(rawUrl)
            val names = uri.queryParameterNames
            if (names.isEmpty()) return rawUrl
            val trackers = setOf(
                "fbclid", "gclid", "dclid", "gbraid", "wbraid", "msclkid",
                "yclid", "mc_cid", "mc_eid", "igshid", "si", "ref_src", "spm"
            )
            val kept = names.filter { name ->
                val low = name.lowercase(Locale.US)
                !low.startsWith("utm_") && low !in trackers
            }
            if (kept.size == names.size) return rawUrl
            val builder = uri.buildUpon().clearQuery()
            for (k in kept) {
                for (v in uri.getQueryParameters(k)) {
                    builder.appendQueryParameter(k, v)
                }
            }
            builder.build().toString()
        } catch (_: Exception) {
            rawUrl
        }
    }

    private fun inspectCurrentPage(wv: WebView?, tab: TabHolder?) {
        val url = tab?.url.orEmpty()
        if (wv == null || !isRealPage(url)) {
            _toastEvents.tryEmit(Lang.t("আগে কোনো পেজ খুলুন"))
            return
        }
        val js = """
            (function(){
              try {
                var txt = (document.body && document.body.innerText) ? document.body.innerText.trim() : '';
                var words = txt ? txt.split(/\s+/).filter(Boolean).length : 0;
                return JSON.stringify({
                  title: document.title || '',
                  words: words,
                  links: document.querySelectorAll('a[href]').length,
                  images: document.querySelectorAll('img').length,
                  scripts: document.querySelectorAll('script').length
                });
              } catch(e) { return ''; }
            })();
        """.trimIndent()
        wv.evaluateJavascript(js) { raw ->
            try {
                val decoded = JSONTokener(raw).nextValue() as? String ?: ""
                if (decoded.isBlank()) return@evaluateJavascript
                val obj = JSONObject(decoded)
                val words = obj.optInt("words", 0)
                val mins = ((words + 199) / 200).coerceAtLeast(if (words > 0) 1 else 0)
                _pageStats.value = PageStatsData(
                    title = obj.optString("title", tab?.title.orEmpty()).ifBlank { url },
                    url = url,
                    words = words,
                    readMinutes = mins,
                    links = obj.optInt("links", 0),
                    images = obj.optInt("images", 0),
                    scripts = obj.optInt("scripts", 0),
                    isHttps = url.startsWith("https://", ignoreCase = true)
                )
            } catch (_: Exception) {
            }
        }
    }

    private fun triggerManualAutofill(wv: WebView?, url: String) {
        val host = Creds.hostOf(url)
        if (wv == null || !isRealPage(url) || host == null) {
            _toastEvents.tryEmit(Lang.t("এই পেজে লগইন ফর্ম পাওয়া যায়নি"))
            return
        }
        val entry = Creds.find(appCtx, host)
        if (entry == null) {
            _toastEvents.tryEmit(Lang.t("এই সাইটের সেভ করা পাসওয়ার্ড নেই"))
            return
        }
        wv.evaluateJavascript(Autofill.fillScript(entry.user, entry.pass)) { res ->
            when {
                res?.contains("ok") == true -> _toastEvents.tryEmit(Lang.t("পাসওয়ার্ড বসানো হয়েছে"))
                res?.contains("user") == true -> _toastEvents.tryEmit(Lang.t("ইউজারনেম বসানো হয়েছে"))
                else -> _toastEvents.tryEmit(Lang.t("এই পেজে লগইন ফর্ম পাওয়া যায়নি"))
            }
        }
    }

    fun openReaderMode() {
        val wv = activeWebView()
        val u = activeHolder()?.url
        if (wv == null || !isRealPage(u)) {
            _toastEvents.tryEmit(Lang.t("এই পেজ রিডার মোডে খোলা যায়নি"))
            return
        }
        val js = """
            (function(){
              var root = document.querySelector('article') || document.querySelector('[role="main"]') || document.querySelector('main');
              if (!root) {
                var best = null, bestLen = 0;
                var blocks = document.querySelectorAll('div, section');
                for (var i = 0; i < blocks.length; i++) {
                  var pCount = blocks[i].querySelectorAll('p').length;
                  if (pCount < 2) continue;
                  var len = (blocks[i].innerText || '').length;
                  if (len > bestLen) { bestLen = len; best = blocks[i]; }
                }
                root = best || document.body;
              }
              var titleEl = document.querySelector('h1') || document.querySelector('meta[property="og:title"]');
              var title = titleEl ? (titleEl.content || titleEl.innerText || '') : (document.title || '');
              var authorEl = document.querySelector('meta[name="author"]') || document.querySelector('[rel="author"]') || document.querySelector('.author');
              var byline = authorEl ? (authorEl.content || authorEl.innerText || '') : '';
              var siteEl = document.querySelector('meta[property="og:site_name"]');
              var siteName = siteEl ? (siteEl.content || '') : (location.hostname || '');
              var nodes = root ? root.querySelectorAll('h2, h3, p, blockquote, li') : [];
              var paras = [];
              var seen = {};
              for (var j = 0; j < nodes.length; j++) {
                var n = nodes[j];
                if (n.closest && n.closest('nav, header, footer, aside')) continue;
                var txt = (n.innerText || '').replace(/\s+/g, ' ').trim();
                var tag = n.tagName ? n.tagName.toLowerCase() : 'p';
                var minLen = (tag === 'h2' || tag === 'h3') ? 8 : 35;
                if (txt.length >= minLen && !seen[txt]) {
                  seen[txt] = 1;
                  paras.push((tag === 'h2' || tag === 'h3') ? ('## ' + txt) : txt);
                }
                if (paras.length >= 160) break;
              }
              return JSON.stringify({title: title.trim(), byline: byline.trim(), siteName: siteName.trim(), paragraphs: paras});
            })();
        """.trimIndent()
        wv.evaluateJavascript(js) { raw ->
            try {
                if (raw.isNullOrEmpty() || raw == "null") {
                    _toastEvents.tryEmit(Lang.t("এই পেজ রিডার মোডে খোলা যায়নি"))
                    return@evaluateJavascript
                }
                val jsonStr = JSONArray("[$raw]").optString(0, "")
                val obj = JSONObject(jsonStr)
                val arr = obj.optJSONArray("paragraphs") ?: JSONArray()
                val paras = mutableListOf<String>()
                var words = 0
                for (i in 0 until arr.length()) {
                    val p = arr.optString(i, "").trim()
                    if (p.isNotEmpty()) {
                        paras.add(p)
                        words += p.split(Regex("\\s+")).size
                    }
                }
                if (paras.isEmpty()) {
                    _toastEvents.tryEmit(Lang.t("এই পেজ রিডার মোডে খোলা যায়নি"))
                    return@evaluateJavascript
                }
                val title = obj.optString("title", "").ifBlank { activeHolder()?.title.orEmpty().ifBlank { prettyUrl(u) } }
                val byline = obj.optString("byline", "")
                val siteName = obj.optString("siteName", "").ifBlank { prettyUrl(u) }
                val mins = (words / 200).coerceAtLeast(1)
                _readerData.value = ReaderData(
                    url = u.orEmpty(),
                    title = title,
                    byline = byline,
                    siteName = siteName,
                    paragraphs = paras,
                    minutes = mins
                )
                _overlay.value = BrowserOverlay.READER
            } catch (_: Exception) {
                _toastEvents.tryEmit(Lang.t("এই পেজ রিডার মোডে খোলা যায়নি"))
            }
        }
    }

    fun openPageSource() {
        val wv = activeWebView()
        val u = activeHolder()?.url
        if (wv == null || !isRealPage(u)) {
            _toastEvents.tryEmit(Lang.t("এই পেজের লিংক নেই"))
            return
        }
        wv.evaluateJavascript("(function(){return document.documentElement?document.documentElement.outerHTML:'';})();") { raw ->
            try {
                val html = if (!raw.isNullOrEmpty() && raw != "null") {
                    JSONArray("[$raw]").optString(0, "")
                } else ""
                val clipped = if (html.length > 100_000) {
                    html.take(100_000) + "\n\n... (truncated at 100 KB)"
                } else {
                    html
                }
                _pageSourceText.value = u.orEmpty() to clipped
            } catch (_: Exception) {
            }
        }
    }

    fun dismissPageSource() {
        _pageSourceText.value = null
    }

    fun savePageOffline(context: Context) {
        val wv = activeWebView()
        val h = activeHolder()
        if (wv == null || h == null || !isRealPage(h.url)) {
            _toastEvents.tryEmit(Lang.t("পেজ অফলাইনে সেভ করা যায়নি"))
            return
        }
        val pageUrl = h.url
        val pageTitle = h.title.ifBlank { prettyUrl(pageUrl) }
        val cleanTitle = pageTitle.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim()
        val fileName = (if (cleanTitle.isEmpty()) "page" else cleanTitle.take(50)) + ".mht"
        val savedDir = File(appCtx.filesDir, "saved_pages").apply { mkdirs() }
        val archiveFile = File(savedDir, "page_${System.currentTimeMillis()}.mht")
        wv.saveWebArchive(archiveFile.absolutePath, false) { savedPath ->
            if (savedPath == null) {
                _toastEvents.tryEmit(Lang.t("পেজ অফলাইনে সেভ করা যায়নি"))
                return@saveWebArchive
            }
            viewModelScope.launch(Dispatchers.IO) {
                try {
                    val src = File(savedPath)
                    if (!src.exists() || src.length() == 0L) {
                        _toastEvents.tryEmit(Lang.t("পেজ অফলাইনে সেভ করা যায়নি"))
                        return@launch
                    }
                    val size = src.length()
                    val rec = SavedOfflinePage(
                        id = UUID.randomUUID().toString(),
                        title = pageTitle,
                        url = pageUrl,
                        fileName = fileName,
                        filePath = src.absolutePath,
                        sizeBytes = size,
                        savedAt = System.currentTimeMillis()
                    )
                    val nextList = listOf(rec) + _savedPages.value
                    saveSavedPages(nextList)
                    val uri = Downloader.publishFile(appCtx, src, fileName, "multipart/related")
                    PrefsStore.addDownloadRecord(appCtx, fileName, uri?.toString().orEmpty(), "multipart/related", size)
                    withContext(Dispatchers.Main) {
                        _toastEvents.tryEmit(Lang.t("পেজ অফলাইনে সেভ হয়েছে"))
                        _doneBanner.value = DoneBannerData(fileName, uri?.toString().orEmpty(), "multipart/related")
                    }
                } catch (_: Exception) {
                    _toastEvents.tryEmit(Lang.t("পেজ অফলাইনে সেভ করা যায়নি"))
                }
            }
        }
    }

    // ---- Saved Pages, Fullscreen, User-Agent, Resource Sniffer, Network Log ----

    fun openSavedPagesOverlay() {
        _savedPages.value = loadSavedPages()
        _overlay.value = BrowserOverlay.SAVED_PAGES
    }

    fun openSavedOfflinePage(page: SavedOfflinePage) {
        val f = File(page.filePath)
        if (!f.exists()) {
            _toastEvents.tryEmit(Lang.t("ফাইলটা পাওয়া যায়নি"))
            return
        }
        _overlay.value = BrowserOverlay.NONE
        val wv = activeWebView() ?: return
        wv.loadUrl(Uri.fromFile(f).toString())
    }

    fun deleteSavedOfflinePage(page: SavedOfflinePage) {
        try {
            File(page.filePath).delete()
        } catch (_: Exception) {
        }
        saveSavedPages(_savedPages.value.filterNot { it.id == page.id })
    }

    fun shareSavedOfflinePage(context: Context, page: SavedOfflinePage) {
        val f = File(page.filePath)
        if (!f.exists()) {
            shareCurrentPage(context, page.url)
            return
        }
        try {
            ApkProvider.shared = f
            val uri = Uri.parse("content://${ApkProvider.AUTHORITY}/${page.fileName}")
            val i = Intent(Intent.ACTION_SEND).apply {
                type = "multipart/related"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(Intent.createChooser(i, Lang.t("শেয়ার করুন")))
        } catch (_: Exception) {
            shareCurrentPage(context, page.url)
        }
    }

    private fun loadSavedPages(): List<SavedOfflinePage> {
        val out = mutableListOf<SavedOfflinePage>()
        try {
            val arr = JSONArray(prefs.getString("saved_pages_list", "[]") ?: "[]")
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val path = o.optString("p", "")
                if (path.isEmpty() || !File(path).exists()) continue
                out.add(
                    SavedOfflinePage(
                        id = o.optString("id", UUID.randomUUID().toString()),
                        title = o.optString("t", "Page"),
                        url = o.optString("u", ""),
                        fileName = o.optString("fn", "page.mht"),
                        filePath = path,
                        sizeBytes = o.optLong("s", 0L),
                        savedAt = o.optLong("ts", 0L)
                    )
                )
            }
        } catch (_: Exception) {
        }
        return out
    }

    private fun saveSavedPages(list: List<SavedOfflinePage>) {
        val arr = JSONArray()
        list.forEach { p ->
            arr.put(JSONObject().apply {
                put("id", p.id)
                put("t", p.title)
                put("u", p.url)
                put("fn", p.fileName)
                put("p", p.filePath)
                put("s", p.sizeBytes)
                put("ts", p.savedAt)
            })
        }
        prefs.edit().putString("saved_pages_list", arr.toString()).apply()
        _savedPages.value = list
    }

    fun toggleFullscreenBrowser() {
        _isFullscreenBrowser.value = !_isFullscreenBrowser.value
    }

    fun exitFullscreenBrowser() {
        _isFullscreenBrowser.value = false
    }

    fun setUserAgentDialog(visible: Boolean) {
        _userAgentDialog.value = visible
    }

    fun applyUserAgent(preset: UserAgentPreset, customString: String? = null) {
        _userAgentPreset.value = preset
        _desktopMode.value = preset == UserAgentPreset.DESKTOP
        if (preset == UserAgentPreset.CUSTOM && customString != null) {
            _customUserAgent.value = customString.trim()
            prefs.edit().putString("custom_ua", customString.trim()).apply()
        }
        prefs.edit().putString("ua_preset", preset.id).apply()
        holders.forEach { h -> h.webView?.let { applyWebSettings(it, h.url) } }
        activeWebView()?.reload()
        _userAgentDialog.value = false
    }

    fun openResourceSniffer() {
        val wv = activeWebView()
        if (wv == null) {
            _sniffedResources.value = emptyList()
            _overlay.value = BrowserOverlay.RESOURCE_SNIFFER
            return
        }
        val netItems = synchronized(tabNetworkLogs) {
            tabNetworkLogs[_activeTabId.value]?.toList().orEmpty()
        }
        val js = """
            (function(){
              var out = [];
              var seen = {};
              function push(u, k, l) {
                if (!u || seen[u] || u.indexOf('data:') === 0) return;
                seen[u] = 1;
                out.push({u: u, k: k, l: (l || '').slice(0, 60)});
              }
              var vids = document.querySelectorAll('video, video source');
              for (var i = 0; i < vids.length; i++) push(vids[i].currentSrc || vids[i].src, 'video', 'Video');
              var auds = document.querySelectorAll('audio, audio source');
              for (var i = 0; i < auds.length; i++) push(auds[i].currentSrc || auds[i].src, 'audio', 'Audio');
              var imgs = document.querySelectorAll('img');
              for (var i = 0; i < imgs.length && out.length < 100; i++) push(imgs[i].currentSrc || imgs[i].src, 'image', imgs[i].alt || 'Image');
              var scs = document.querySelectorAll('script[src]');
              for (var i = 0; i < scs.length && out.length < 130; i++) push(scs[i].src, 'script', 'Script');
              var links = document.querySelectorAll('a[href]');
              for (var i = 0; i < links.length && out.length < 160; i++) {
                var h = links[i].href || '';
                if (/\.(pdf|zip|apk|mp4|mp3|webm|m4a|m3u8)(\?|$)/i.test(h)) {
                  push(h, 'doc', links[i].innerText || 'File');
                }
              }
              return JSON.stringify(out);
            })();
        """.trimIndent()
        wv.evaluateJavascript(js) { raw ->
            val merged = LinkedHashMap<String, SniffedResource>()
            for (u in sniffedList(wv)) {
                merged[u] = SniffedResource(u, classifyResourceKind(u), prettyUrl(u))
            }
            for (n in netItems) {
                if (!n.blocked && n.url !in merged) {
                    val kind = classifyResourceKind(n.url)
                    if (kind != "other") {
                        merged[n.url] = SniffedResource(n.url, kind, n.host.ifEmpty { prettyUrl(n.url) })
                    }
                }
            }
            try {
                if (!raw.isNullOrEmpty() && raw != "null") {
                    val jsonStr = JSONArray("[$raw]").optString(0, "[]")
                    val arr = JSONArray(jsonStr)
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        val u = o.optString("u", "")
                        if (u.isNotEmpty() && u !in merged) {
                            merged[u] = SniffedResource(
                                url = u,
                                kind = o.optString("k", "other"),
                                label = o.optString("l", "").ifBlank { prettyUrl(u) }
                            )
                        }
                    }
                }
            } catch (_: Exception) {
            }
            _sniffedResources.value = merged.values.toList()
            _overlay.value = BrowserOverlay.RESOURCE_SNIFFER
        }
    }

    private fun classifyResourceKind(url: String): String {
        val p = url.lowercase(Locale.US).substringBefore('?').substringBefore('#')
        return when {
            p.endsWith(".mp4") || p.endsWith(".webm") || p.endsWith(".mkv") || p.endsWith(".m4v") || p.endsWith(".m3u8") || p.endsWith(".mpd") -> "video"
            p.endsWith(".mp3") || p.endsWith(".m4a") || p.endsWith(".aac") || p.endsWith(".ogg") || p.endsWith(".wav") -> "audio"
            p.endsWith(".jpg") || p.endsWith(".jpeg") || p.endsWith(".png") || p.endsWith(".webp") || p.endsWith(".gif") || p.endsWith(".svg") -> "image"
            p.endsWith(".js") -> "script"
            p.endsWith(".pdf") || p.endsWith(".zip") || p.endsWith(".apk") -> "doc"
            else -> "other"
        }
    }

    private fun recordNetworkLog(tabId: String, entry: NetworkLogEntry) {
        val list = tabNetworkLogs.getOrPut(tabId) { Collections.synchronizedList(mutableListOf()) }
        synchronized(list) {
            list.add(0, entry)
            while (list.size > 150) {
                list.removeAt(list.lastIndex)
            }
        }
        if (_overlay.value == BrowserOverlay.NETWORK_LOG && tabId == _activeTabId.value) {
            viewModelScope.launch(Dispatchers.Main) { refreshNetworkLogs() }
        }
    }

    fun refreshNetworkLogs() {
        val list = tabNetworkLogs[_activeTabId.value]
        _networkLogs.value = if (list == null) emptyList() else synchronized(list) { list.toList() }
    }

    fun clearNetworkLogs() {
        tabNetworkLogs.remove(_activeTabId.value)
        _networkLogs.value = emptyList()
    }

    // ---- Page 3 Features: QR, Add to Home Screen, Read Aloud, AI, Orientation, Mark as Ad, Text Size, Clear Data, Customize Menu ----

    fun setQrScannerDialog(visible: Boolean) {
        _qrScannerDialog.value = visible
    }

    fun handleQrResult(raw: String) {
        val text = raw.trim()
        if (text.isEmpty()) return
        _qrScannerDialog.value = false
        go(text)
    }

    fun setAddToHomeDialog(visible: Boolean) {
        _addToHomeDialog.value = visible
    }

    fun pinToAndroidHomeScreen() {
        _addToHomeDialog.value = false
        val h = activeHolder()
        val u = h?.url
        if (u == null || !isRealPage(u)) {
            _toastEvents.tryEmit(Lang.t("এই পেজটা হোমে যোগ করা যায় না"))
            return
        }
        if (!ShortcutManagerCompat.isRequestPinShortcutSupported(appCtx)) {
            addCurrentToHome()
            return
        }
        val label = h.title.ifBlank { prettyUrl(u) }.take(28)
        val launchIntent = Intent(appCtx, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            data = Uri.parse(u)
        }
        val shortcut = ShortcutInfoCompat.Builder(appCtx, "web_${u.hashCode()}")
            .setShortLabel(label)
            .setLongLabel(label)
            .setIcon(IconCompat.createWithResource(appCtx, R.mipmap.ic_launcher))
            .setIntent(launchIntent)
            .build()
        val ok = ShortcutManagerCompat.requestPinShortcut(appCtx, shortcut, null)
        _toastEvents.tryEmit(
            if (ok) Lang.t("হোমে যোগ হয়েছে") else Lang.t("এই পেজটা হোমে যোগ করা যায় না")
        )
    }

    fun startReadAloud() {
        val wv = activeWebView()
        val h = activeHolder()
        if (wv == null || h == null || !isRealPage(h.url)) {
            _toastEvents.tryEmit(Lang.t("আগে কোনো পেজ খুলুন"))
            return
        }
        val js = """
            (function(){
              var root = document.querySelector('article') || document.querySelector('main') || document.body;
              if (!root) return '';
              var clone = root.cloneNode(true);
              var skip = clone.querySelectorAll('script,style,nav,footer,aside');
              for (var i = 0; i < skip.length; i++) skip[i].remove();
              return (document.title ? document.title + '. ' : '') + (clone.innerText || '');
            })();
        """.trimIndent()
        wv.evaluateJavascript(js) { raw ->
            val text = try {
                if (raw.isNullOrEmpty() || raw == "null") "" else JSONArray("[$raw]").optString(0, "")
            } catch (_: Exception) {
                ""
            }.replace(Regex("\\s+"), " ").trim()
            if (text.length < 10) {
                _toastEvents.tryEmit(Lang.t("এই পেজে পড়ার মতো লেখা নেই"))
                return@evaluateJavascript
            }
            val chunks = splitTtsChunks(text)
            ttsChunks = chunks
            ttsIndex = 0
            _readAloud.value = ReadAloudState(
                isActive = true,
                isPaused = false,
                title = h.title.ifBlank { prettyUrl(h.url) },
                currentChunk = 1,
                totalChunks = chunks.size,
                speed = _readAloud.value.speed
            )
            ensureTtsAndSpeak()
        }
    }

    private fun splitTtsChunks(text: String): List<String> {
        val out = mutableListOf<String>()
        var remaining = text
        while (remaining.isNotEmpty() && out.size < 80) {
            if (remaining.length <= 320) {
                out.add(remaining)
                break
            }
            var cut = remaining.lastIndexOf('.', 320)
            if (cut < 120) cut = remaining.lastIndexOf(' ', 320)
            if (cut < 80) cut = 320
            out.add(remaining.substring(0, cut + 1).trim())
            remaining = remaining.substring(cut + 1).trim()
        }
        return out
    }

    private fun ensureTtsAndSpeak() {
        val current = tts
        if (current == null) {
            pendingTtsSpeak = true
            tts = TextToSpeech(appCtx) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    ttsReady = true
                    tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {}
                        override fun onDone(utteranceId: String?) {
                            viewModelScope.launch(Dispatchers.Main) {
                                if (!_readAloud.value.isActive || _readAloud.value.isPaused) return@launch
                                if (ttsIndex + 1 < ttsChunks.size) {
                                    ttsIndex++
                                    speakCurrentChunk()
                                } else {
                                    stopReadAloud()
                                }
                            }
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            viewModelScope.launch(Dispatchers.Main) { stopReadAloud() }
                        }
                    })
                    if (pendingTtsSpeak) {
                        pendingTtsSpeak = false
                        speakCurrentChunk()
                    }
                } else {
                    viewModelScope.launch(Dispatchers.Main) {
                        _toastEvents.tryEmit(Lang.t("স্পিচ ইঞ্জিন চালু করা যায়নি"))
                        stopReadAloud()
                    }
                }
            }
        } else if (ttsReady) {
            speakCurrentChunk()
        } else {
            pendingTtsSpeak = true
        }
    }

    private fun speakCurrentChunk() {
        val engine = tts ?: return
        val chunk = ttsChunks.getOrNull(ttsIndex) ?: return
        engine.setSpeechRate(_readAloud.value.speed)
        _readAloud.update {
            it.copy(isActive = true, isPaused = false, currentChunk = ttsIndex + 1, totalChunks = ttsChunks.size)
        }
        engine.speak(chunk, TextToSpeech.QUEUE_FLUSH, null, "cryndal_tts_$ttsIndex")
    }

    fun toggleReadAloudPause() {
        val st = _readAloud.value
        if (!st.isActive) return
        if (st.isPaused) {
            _readAloud.update { it.copy(isPaused = false) }
            speakCurrentChunk()
        } else {
            tts?.stop()
            _readAloud.update { it.copy(isPaused = true) }
        }
    }

    fun setReadAloudSpeed(speed: Float) {
        _readAloud.update { it.copy(speed = speed) }
        if (_readAloud.value.isActive && !_readAloud.value.isPaused) {
            speakCurrentChunk()
        }
    }

    fun stopReadAloud() {
        pendingTtsSpeak = false
        tts?.stop()
        ttsChunks = emptyList()
        ttsIndex = 0
        _readAloud.update { ReadAloudState(speed = it.speed) }
    }

    private fun loadAiConfig(): AiConfigState {
        val provider = CustomApiProvider.fromId(prefs.getString("ai_custom_provider", CustomApiProvider.OPENAI.id))
        val apiKey = prefs.getString("ai_custom_key", "").orEmpty()
            .ifBlank { prefs.getString("ai_key_${provider.id}", "").orEmpty() }
        val modelId = prefs.getString("ai_custom_model", "").orEmpty()
            .ifBlank { prefs.getString("ai_model_${provider.id}", "").orEmpty() }
            .ifBlank { provider.defaultModel }
        val baseUrl = prefs.getString("ai_custom_base_url", "").orEmpty()
            .ifBlank { prefs.getString("ai_url_${provider.id}", "").orEmpty() }
            .ifBlank { provider.defaultBaseUrl }
        val thinking = AiThinkingLevel.fromId(prefs.getString("ai_thinking_level", AiThinkingLevel.MEDIUM.id))
        return AiConfigState(
            customProvider = provider,
            customApiKey = apiKey,
            customModelId = modelId,
            customBaseUrl = baseUrl,
            thinkingLevel = thinking
        )
    }

    fun savedProviderCredentials(provider: CustomApiProvider): Triple<String, String, String> {
        val current = _aiConfig.value
        val key = prefs.getString("ai_key_${provider.id}", null)
            ?: if (current.customProvider == provider) current.customApiKey else ""
        val model = prefs.getString("ai_model_${provider.id}", null)
            ?.ifBlank { null }
            ?: if (current.customProvider == provider) current.customModelId else provider.defaultModel
        val baseUrl = prefs.getString("ai_url_${provider.id}", null)
            ?.ifBlank { null }
            ?: if (current.customProvider == provider) current.customBaseUrl else provider.defaultBaseUrl
        return Triple(key, model, baseUrl)
    }

    fun selectAiModel(modelId: String) {
        val cleanModel = modelId.trim()
        if (cleanModel.isEmpty()) return
        val provider = _aiConfig.value.customProvider
        _aiConfig.update { it.copy(customModelId = cleanModel) }
        prefs.edit()
            .putString("ai_custom_model", cleanModel)
            .putString("ai_model_${provider.id}", cleanModel)
            .apply()
    }

    fun setAiThinkingLevel(level: AiThinkingLevel) {
        _aiConfig.update { it.copy(thinkingLevel = level) }
        prefs.edit().putString("ai_thinking_level", level.id).apply()
    }

    fun setAiIncludePageContext(include: Boolean) {
        _aiIncludePageContext.value = include
    }

    fun saveCustomApiConfig(
        provider: CustomApiProvider,
        apiKey: String,
        modelId: String,
        baseUrl: String
    ) {
        val cleanKey = apiKey.trim()
        val cleanModel = modelId.trim().ifEmpty { provider.defaultModel }
        val cleanBaseUrl = baseUrl.trim().ifEmpty { provider.defaultBaseUrl }
        val updated = _aiConfig.value.copy(
            customProvider = provider,
            customApiKey = cleanKey,
            customModelId = cleanModel,
            customBaseUrl = cleanBaseUrl
        )
        _aiConfig.value = updated
        prefs.edit()
            .putString("ai_custom_provider", provider.id)
            .putString("ai_custom_key", cleanKey)
            .putString("ai_custom_model", cleanModel)
            .putString("ai_custom_base_url", cleanBaseUrl)
            .putString("ai_key_${provider.id}", cleanKey)
            .putString("ai_model_${provider.id}", cleanModel)
            .putString("ai_url_${provider.id}", cleanBaseUrl)
            .apply()
        _toastEvents.tryEmit(Lang.t("সেভ হয়েছে"))
        refreshAiModels(updated)
    }

    fun openFreeApiProviderPage(provider: CustomApiProvider) {
        val (savedKey, savedModel, savedUrl) = savedProviderCredentials(provider)
        val cleanModel = savedModel.trim().ifEmpty { provider.defaultModel }
        val cleanUrl = savedUrl.trim().ifEmpty { provider.defaultBaseUrl }
        val updated = _aiConfig.value.copy(
            customProvider = provider,
            customApiKey = savedKey,
            customModelId = cleanModel,
            customBaseUrl = cleanUrl
        )
        _aiConfig.value = updated
        prefs.edit()
            .putString("ai_custom_provider", provider.id)
            .putString("ai_custom_key", savedKey)
            .putString("ai_custom_model", cleanModel)
            .putString("ai_custom_base_url", cleanUrl)
            .apply()
        _aiAvailableModels.value = provider.quickModels
        _aiModelsStatus.value = null

        val targetUrl = provider.freeApiKeyUrl
        if (targetUrl.isNotBlank()) {
            _overlay.value = BrowserOverlay.NONE
            if (isHomeUrl(activeHolder()?.url)) {
                go(targetUrl)
            } else {
                openTab(targetUrl, incognito = false)
            }
        }
    }

    fun refreshAiModels(overrideConfig: AiConfigState? = null) {
        val cfg = overrideConfig ?: _aiConfig.value
        viewModelScope.launch {
            _aiModelsLoading.value = true
            _aiModelsStatus.value = null
            val res = aiRepository.fetchAvailableModels(cfg)
            _aiAvailableModels.value = res.models.ifEmpty { cfg.customProvider.quickModels }
            _aiModelsStatus.value = res.errorMessage
            _aiModelsLoading.value = false
        }
    }

    fun addAiAttachments(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val prepared = uris.mapNotNull { uri ->
                AiAttachmentHelper.prepareAttachment(appCtx, uri)
            }
            if (prepared.isNotEmpty()) {
                _aiAttachments.update { existing ->
                    (existing + prepared).distinctBy { it.uriString }.take(5)
                }
            } else {
                _toastEvents.tryEmit(Lang.t("ফাইলটি পড়া যায়নি"))
            }
        }
    }

    fun removeAiAttachment(id: String) {
        _aiAttachments.update { list -> list.filterNot { it.id == id } }
    }

    fun openAiAssistant() {
        _overlay.value = BrowserOverlay.AI_ASSISTANT
        val cfg = _aiConfig.value
        if (cfg.customApiKey.isNotBlank() ||
            !cfg.customProvider.requiresApiKey ||
            cfg.customProvider == CustomApiProvider.OPENROUTER ||
            cfg.customProvider == CustomApiProvider.KILO_GATEWAY
        ) {
            refreshAiModels(cfg)
        } else {
            _aiAvailableModels.value = cfg.customProvider.quickModels
        }
    }

    private data class AiToolCall(val tool: String, val args: JSONObject)
    private data class AiToolResult(val ok: Boolean, val summary: String, val detail: String)

    private val adScanJs: String = """
        var vw = window.innerWidth || 360;
        var vh = window.innerHeight || 640;
        var total = Math.max(1, vw * vh);
        var AD_HOST_RE = /(^|\.)(doubleclick\.net|googlesyndication\.com|googleadservices\.com|adservice\.google\.com|imasdk\.googleapis\.com|adsrvr\.org|adnxs\.com|pubmatic\.com|rubiconproject\.com|criteo\.com|taboola\.com|outbrain\.com|mgid\.com|propellerads\.com|popads\.net|onclickads\.net|popcash\.net|adsterra\.com|hilltopads\.net|juicyads\.com|exoclick\.com|exosrv\.com|trafficjunky\.net|trafficstars\.com|bidvertiser\.com|revcontent\.com|zergnet\.com|adform\.net|smartadserver\.com|spotxchange\.com|springserve\.com|aniview\.com|connatix\.com|teads\.tv|vidoomy\.com|primis\.tech|media\.net|clickadu\.com|adcash\.com|adroll\.com|yieldmo\.com)${'$'}/i;
        var AD_ATTR_RE = /(^|[-_\s])(ads?|adsbygoogle|advert(isement|ising)?|ad[-_]?(container|wrapper|wrap|slot|unit|tag|box|banner|overlay|layer|area|space|frame)|banner[-_]?ad|sponsor(ed)?|video[-_]?ads?|google[-_]?ads|dfp|gpt[-_]?ad|preroll|midroll|postroll|popunder|interstitial)([-_\s]|${'$'})/i;
        var AD_SRC_RE = /(doubleclick|googlesyndication|google_ads_iframe|adservice|adsbygoogle|adunit|adserver|prebid|\/vast|vpaid|imasdk)/i;
        function classStr(el) {
          try {
            if (!el) return '';
            if (typeof el.className === 'string') return el.className;
            if (el.getAttribute) return el.getAttribute('class') || '';
          } catch (e) { }
          return '';
        }
        function isAdUrl(u) {
          if (!u) return false;
          var s = String(u);
          if (!/^https?:/i.test(s)) return false;
          try {
            var x = new URL(s, location.href);
            var host = (x.hostname || '').toLowerCase();
            if (host && AD_HOST_RE.test(host)) return true;
            if (/^(ad[0-9]?|ads?)[.-]/i.test(host)) return true;
            var pathq = (x.pathname || '') + (x.search || '');
            if (/(^|[\/_.?=&-])(ads?|advert(isement|ising)?|adserver|adservice|adunit|adtag|ad_tag|adslot|vast|vmap|vpaid|preroll|midroll|postroll|pre-roll|videoad|video-ad|banner-ad)([\/_.?=&-]|${'$'})/i.test(pathq)) return true;
          } catch (e) { }
          return false;
        }
        function textAd(el) {
          try {
            var t = (el.getAttribute && (el.getAttribute('aria-label') || el.getAttribute('title'))) || (el.innerText || el.textContent || '');
            t = String(t).replace(/\s+/g, ' ').trim().slice(0, 220);
            return /(^|\s)(advertisement|advertising|sponsored|promoted|ads by google|skip ad|quảng cáo|quang cao)(\s|${'$'})/i.test(t);
          } catch (e) { return false; }
        }
        function stableClasses(el) {
          var out = [];
          try {
            var raw = classStr(el);
            var parts = raw.trim().split(/\s+/);
            for (var i = 0; i < parts.length && out.length < 3; i++) {
              var c = parts[i];
              if (!c || c.length > 30) continue;
              if (!/^[A-Za-z_][\w-]*${'$'}/.test(c)) continue;
              if (/(^|[-_])[0-9]{4,}(${'$'}|[-_])/.test(c)) continue;
              if (/^(active|open|show|hidden|hover|focus|selected|loaded|playing|visible|in|out|expanded|collapsed)${'$'}/i.test(c)) continue;
              if (out.indexOf(c) < 0) out.push(c);
            }
          } catch (e) { }
          return out;
        }
        function uniqueSelector(el) {
          if (!el || el.nodeType !== 1) return '';
          try {
            var id = el.getAttribute && el.getAttribute('id');
            if (id && /^[A-Za-z_][\w-]*${'$'}/.test(id)) {
              var byId = '#' + id;
              var found = document.querySelectorAll(byId);
              if (found.length === 1 && found[0] === el) return byId;
            }
          } catch (e) { }
          function partFor(node) {
            var tag = (node.tagName || 'div').toLowerCase();
            var cls = stableClasses(node);
            return tag + (cls.length ? '.' + cls.join('.') : '');
          }
          function withNth(node, part) {
            try {
              var p = node.parentElement;
              if (!p) return part;
              var sibs = p.children || [];
              var same = 0, idx = 0;
              var tag = (node.tagName || '').toLowerCase();
              for (var i = 0; i < sibs.length; i++) {
                if ((sibs[i].tagName || '').toLowerCase() === tag) {
                  same++;
                  if (sibs[i] === node) idx = same;
                }
              }
              if (same > 1) return part + ':nth-of-type(' + idx + ')';
            } catch (e) { }
            return part;
          }
          var parts = [];
          var cur = el;
          var depth = 0;
          while (cur && cur.nodeType === 1 && cur !== document.documentElement && depth < 7) {
            var p = partFor(cur);
            var cand = [p].concat(parts).join(' > ');
            var uniq = false;
            try { var l = document.querySelectorAll(cand); uniq = l.length === 1 && l[0] === el; } catch (e) { }
            if (!uniq) p = withNth(cur, p);
            parts.unshift(p);
            cand = parts.join(' > ');
            try {
              var l2 = document.querySelectorAll(cand);
              if (l2.length === 1 && l2[0] === el) return cand;
            } catch (e) { }
            cur = cur.parentElement;
            depth++;
          }
          return parts.join(' > ');
        }
        function describe(el) {
          try {
            var tag = (el.tagName || 'div').toLowerCase();
            var r = el.getBoundingClientRect ? el.getBoundingClientRect() : { width: 0, height: 0 };
            var txt = (el.getAttribute && (el.getAttribute('aria-label') || el.getAttribute('title') || el.getAttribute('alt'))) || (el.innerText || el.textContent || '');
            txt = String(txt).replace(/\s+/g, ' ').trim().slice(0, 70);
            var s = tag + ' · ' + Math.round(r.width) + '×' + Math.round(r.height);
            if (txt) s += ' · ' + txt;
            return s;
          } catch (e) { return 'element'; }
        }
        function evaluate(el) {
          var score = 0;
          var reasons = [];
          var tag = (el.tagName || '').toLowerCase();
          var idc = ((el.id || '') + ' ' + classStr(el)).trim();
          if (idc && AD_ATTR_RE.test(idc)) { score += 6; reasons.push('ad name'); }
          if (tag === 'ins' && /adsbygoogle/i.test(classStr(el))) { score += 9; reasons.push('adsbygoogle'); }
          if (el.getAttribute) {
            if (el.getAttribute('data-ad') !== null || el.getAttribute('data-ad-slot') !== null || el.getAttribute('data-ad-client') !== null || el.getAttribute('data-google-query-id')) { score += 8; reasons.push('ad attribute'); }
            var onclk = el.getAttribute('onclick') || '';
            if (/(window\.open|popunder|adservice|googlesyndication)/i.test(onclk)) { score += 3; reasons.push('ad click handler'); }
          }
          if (tag === 'iframe') {
            var src = (el.getAttribute('src') || el.getAttribute('data-src') || '') + ' ' + (el.id || '') + ' ' + (el.name || '');
            if (src && (isAdUrl(src) || AD_SRC_RE.test(src))) { score += 9; reasons.push('ad iframe'); }
          }
          try {
            if (el.querySelector && el.querySelector('ins.adsbygoogle, iframe[id^="google_ads_iframe"], iframe[name^="google_ads_iframe"], iframe[src*="doubleclick"], iframe[src*="googlesyndication"], iframe[src*="adservice"], [data-ad-slot]')) { score += 7; reasons.push('contains ad frame'); }
          } catch (e) { }
          var r = { left: 0, top: 0, right: 0, bottom: 0, width: 0, height: 0 };
          try {
            var b = el.getBoundingClientRect();
            r = { left: b.left, top: b.top, right: b.right, bottom: b.bottom, width: b.width, height: b.height };
          } catch (e) { }
          var visW = Math.max(0, Math.min(r.right, vw) - Math.max(r.left, 0));
          var visH = Math.max(0, Math.min(r.bottom, vh) - Math.max(r.top, 0));
          var area = visW * visH;
          var coverage = area / total;
          var cs = null;
          try { cs = getComputedStyle(el); } catch (e) { }
          if (cs && (cs.display === 'none' || cs.visibility === 'hidden' || parseFloat(cs.opacity || '1') < 0.02)) return null;
          if (cs) {
            var pos = cs.position || '';
            var fixed = pos === 'fixed' || pos === 'sticky';
            var z = parseInt(cs.zIndex, 10) || 0;
            var bg = cs.backgroundColor || '';
            var transparent = bg === 'rgba(0, 0, 0, 0)' || bg === 'transparent';
            if (fixed && area > 0) {
              if (transparent && coverage >= 0.35 && z >= 100) { score += 9; reasons.push('invisible fullscreen overlay'); }
              else if (coverage >= 0.7 && z >= 500) {
                score += 5; reasons.push('fullscreen overlay');
                if (textAd(el)) { score += 4; reasons.push('ad label'); }
              } else if (coverage >= 0.7 && z >= 50 && tag === 'a') {
                score += 4; reasons.push('fullscreen click overlay');
              } else if (coverage >= 0.08 && coverage < 0.5 && z >= 100 && (tag === 'iframe' || idc && AD_ATTR_RE.test(idc))) {
                score += 2; reasons.push('floating ad');
              }
            }
            if (tag === 'a' && el.href && isAdUrl(el.href) && area > 0) { score += 8; reasons.push('ad link'); }
          }
          var links = [];
          try { links = el.querySelectorAll ? el.querySelectorAll('a[href]') : []; } catch (e) { }
          for (var i = 0; i < links.length && i < 5; i++) {
            var h = links[i].href || '';
            if (h && isAdUrl(h)) { score += 5; reasons.push('ad link inside'); break; }
          }
          if (textAd(el)) { score += 3; reasons.push('ad label'); }
          if (!score) return null;
          return { score: score, reasons: reasons, area: area, coverage: coverage };
        }
        var all = document.querySelectorAll('body *');
        var list = [];
        for (var i = 0; i < all.length && i < 6000; i++) {
          var el = all[i];
          if (!el || el.nodeType !== 1) continue;
          if (el.id && String(el.id).indexOf('__cryndal') === 0) continue;
          var tagU = (el.tagName || '').toUpperCase();
          if (tagU === 'SCRIPT' || tagU === 'STYLE' || tagU === 'LINK' || tagU === 'META' || tagU === 'VIDEO' || tagU === 'AUDIO' || tagU === 'MAIN' || tagU === 'ARTICLE') continue;
          var idc = ((el.id || '') + ' ' + classStr(el)).trim();
          var quick = !!(idc && AD_ATTR_RE.test(idc));
          if (!quick && (tagU === 'IFRAME' || tagU === 'INS')) quick = true;
          if (!quick && el.getAttribute && (el.getAttribute('data-ad') !== null || el.getAttribute('data-ad-slot') !== null || el.getAttribute('data-ad-client') !== null)) quick = true;
          if (!quick) {
            try {
              var cs0 = getComputedStyle(el);
              if (cs0 && (cs0.position === 'fixed' || cs0.position === 'sticky')) quick = true;
            } catch (e) { }
          }
          if (!quick) continue;
          var info = evaluate(el);
          if (!info || info.score < 4 || info.area < 400) continue;
          list.push({ el: el, score: info.score, reasons: info.reasons, area: info.area, coverage: info.coverage });
        }
        list.sort(function (a, b) { return (b.area - a.area) || (b.score - a.score); });
        var chosen = [];
        for (var k = 0; k < list.length && chosen.length < 30; k++) {
          var c = list[k];
          var skip = false;
          for (var m = 0; m < chosen.length; m++) {
            try {
              if (chosen[m].el.contains(c.el) || c.el.contains(chosen[m].el)) { skip = true; break; }
            } catch (e) { }
          }
          if (skip) continue;
          var sel = uniqueSelector(c.el);
          if (!sel) continue;
          chosen.push(c);
          c.selector = sel;
          c.label = describe(c.el);
          c.reason = c.reasons.join(', ');
        }
        var out = [];
        for (var q = 0; q < chosen.length; q++) {
          out.push({
            selector: chosen[q].selector,
            label: chosen[q].label,
            reason: chosen[q].reason,
            score: chosen[q].score,
            area: Math.round(chosen[q].area)
          });
        }
        return out;
    """.trimIndent()

    private suspend fun toolAutoBlockAds(args: JSONObject): AiToolResult {
        val dryRun = args.optBoolean("dryRun", args.optBoolean("preview", false))
        val limit = args.optInt("limit", 12).coerceIn(1, 20)
        val minScore = args.optInt("minScore", 6).coerceIn(4, 14)
        val wv = activeWebView() ?: return AiToolResult(false, "No active page", "Open a webpage first.")
        val url = activeHolder()?.url ?: wv.url.orEmpty()
        val host = adRuleHostFromUrl(url)
            ?: return AiToolResult(false, "Cannot block ads", "Current page has no website host.")
        val res = evalJsAsync(adScanJs, 9000L)
        if (res.startsWith("ERROR:")) return AiToolResult(false, "Ad scan failed", res)
        val arr = try { JSONArray(res) } catch (_: Exception) { JSONArray() }
        val candidates = mutableListOf<JSONObject>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (o.optInt("score", 0) >= minScore) candidates.add(o)
        }
        if (candidates.isEmpty()) {
            val msg = "Scanner found ${arr.length()} ad-like candidate(s); none reached minScore=$minScore. " +
                "Use run_js to inspect the DOM for ad iframes/overlays, or call auto_block_ads with minScore=4."
            return AiToolResult(true, if (dryRun) "No ad candidates at threshold $minScore" else "No ads detected to block", msg)
        }
        val detail = candidates.take(limit).joinToString("\n") { o ->
            "- [score ${o.optInt("score")}] ${o.optString("selector")} | ${o.optString("label")} | ${o.optString("reason")}"
        }
        if (dryRun) {
            return AiToolResult(true, "Found ${candidates.size} ad candidate(s)", detail.take(6000))
        }
        val selectorsToAdd = candidates.take(limit).mapNotNull { o ->
            o.optString("selector", "").trim().takeIf { it.isNotEmpty() }
        }
        val rules = loadAdRulesForHost(host).toMutableList()
        val added = mutableListOf<String>()
        for (sel in selectorsToAdd) {
            if (!rules.contains(sel)) {
                rules.add(sel)
                added.add(sel)
            }
        }
        if (added.isNotEmpty()) {
            saveAdRulesForHost(host, rules)
            _lastBlockedAdRule.value = AdRuleCandidate(host, added.last())
        }
        injectCustomAdRules(wv, url)
        val selArr = JSONArray()
        selectorsToAdd.forEach { selArr.put(it) }
        val verifyJs = """
            var sels = $selArr;
            var out = [];
            for (var i = 0; i < sels.length; i++) {
              var s = sels[i];
              try {
                var els = document.querySelectorAll(s);
                var hidden = 0;
                for (var j = 0; j < els.length; j++) {
                  var cs = getComputedStyle(els[j]);
                  if (cs.display === 'none' || cs.visibility === 'hidden') hidden++;
                }
                out.push({ s: s, matched: els.length, hidden: hidden });
              } catch (e) { out.push({ s: s, error: String(e) }); }
            }
            return out;
        """.trimIndent()
        val verify = evalJsAsync(verifyJs, 6000L)
        val summary = if (added.isEmpty()) "Ad rules already active (${candidates.size} found)" else "Blocked ${added.size} ad element(s)"
        val body = buildString {
            appendLine("Host: $host")
            appendLine("Newly added rules (${added.size}):")
            if (added.isEmpty()) appendLine("(none — already blocked)") else added.forEach { appendLine("- $it") }
            appendLine()
            appendLine("Detection details:")
            appendLine(detail.take(3000))
            appendLine()
            appendLine("Verification:")
            appendLine(verify.take(2500))
            appendLine()
            append("Total ad rules for this site: ${rules.size}. If verification still shows visible ad elements or hidden=0, inspect with run_js and block more selectors.")
        }
        return AiToolResult(true, summary, body)
    }

    private fun parseAiActions(text: String): List<AiToolCall> {
        val out = mutableListOf<AiToolCall>()
        val actionRegex = Regex("""<(?:cryndal_)?action>\s*([\s\S]*?)\s*</(?:cryndal_)?action>""", RegexOption.IGNORE_CASE)
        for (m in actionRegex.findAll(text)) {
            val raw = m.groupValues[1].trim()
                .removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
            try {
                val obj = JSONObject(raw)
                val tool = obj.optString("tool", obj.optString("action", "")).trim()
                if (tool.isNotEmpty()) {
                    val args = obj.optJSONObject("args")
                        ?: obj.optJSONObject("input")
                        ?: JSONObject()
                    out.add(AiToolCall(tool, args))
                }
            } catch (_: Exception) {
            }
        }
        if (out.isEmpty()) {
            val fenceRegex = Regex("""```(?:action|cryndal-action|tool)\s*([\s\S]*?)```""", RegexOption.IGNORE_CASE)
            for (m in fenceRegex.findAll(text)) {
                try {
                    val obj = JSONObject(m.groupValues[1].trim())
                    val tool = obj.optString("tool", obj.optString("action", "")).trim()
                    if (tool.isNotEmpty()) {
                        out.add(AiToolCall(tool, obj.optJSONObject("args") ?: JSONObject()))
                    }
                } catch (_: Exception) {
                }
            }
        }
        return out
    }

    private fun stripAiActionBlocks(text: String): String {
        var out = text.replace(Regex("""<(?:cryndal_)?action>[\s\S]*?</(?:cryndal_)?action>""", RegexOption.IGNORE_CASE), "")
        out = out.replace(Regex("""```(?:action|cryndal-action|tool)\s*[\s\S]*?```""", RegexOption.IGNORE_CASE), "")
        return out.trim()
    }

    private fun buildAgentFollowUpPrompt(
        originalPrompt: String,
        transcript: String,
        steps: List<AiActionStep>,
        title: String = "",
        url: String = ""
    ): String = buildString {
        if (url.isNotBlank()) {
            appendLine("[Active page]")
            if (title.isNotBlank()) appendLine("Title: $title")
            appendLine("URL: $url")
            appendLine()
        }
        appendLine("[Original user request]")
        appendLine(originalPrompt)
        appendLine()
        appendLine("[Tool execution results]")
        appendLine(transcript.trim().take(14_000))
        appendLine("[End tool results]")
        appendLine()
        if (steps.isNotEmpty()) {
            appendLine("Actions executed so far: " + steps.joinToString(", ") { it.tool })
            appendLine()
        }
        append("Continue. If more browser actions are needed, emit more <action> blocks. Otherwise give the final answer to the user now, without any <action> blocks.")
    }

    private suspend fun runAiAgent(
        cfg: AiConfigState,
        title: String,
        url: String,
        pageText: String,
        priorHistory: List<AiMessage>,
        userPrompt: String,
        attachments: List<AiAttachment>,
        includePage: Boolean,
        onProgress: (String) -> Unit
    ): Pair<AiResponse, List<AiActionStep>> {
        val steps = mutableListOf<AiActionStep>()
        val transcript = StringBuilder()
        var round = 0
        var totalActions = 0
        val maxRounds = 14
        val maxActions = 40
        var first = true
        while (true) {
            val promptForCall = if (first) userPrompt else buildAgentFollowUpPrompt(userPrompt, transcript.toString(), steps, title, url)
            if (!first) {
                onProgress(steps.joinToString("\n") { (if (it.ok) "✓ " else "✗ ") + it.tool + ": " + it.summary })
            }
            val reply = aiRepository.askPageAssistant(
                config = cfg,
                title = title,
                url = url,
                pageText = if (first) pageText else "",
                history = priorHistory,
                prompt = promptForCall,
                attachments = if (first) attachments else emptyList(),
                includePageContext = first && includePage,
                onStreamChunk = { partial ->
                    _aiStreamingText.value = partial
                }
            )
            val calls = parseAiActions(reply.text)
            if (calls.isEmpty()) {
                val cleaned = stripAiActionBlocks(reply.text).ifBlank { reply.text.trim() }
                return reply.copy(text = cleaned) to steps.toList()
            }
            if (round >= maxRounds || totalActions >= maxActions) {
                val cleaned = stripAiActionBlocks(reply.text)
                val note = "\n\n(Stopped after $totalActions tool action(s) to avoid an endless loop.)"
                return reply.copy(text = (cleaned + note).trim()) to steps.toList()
            }
            for (call in calls.take(6)) {
                if (totalActions >= maxActions) break
                totalActions++
                _aiStreamingText.value = "⚙ ${call.tool}…"
                val res = executeAiTool(call.tool, call.args)
                steps.add(
                    AiActionStep(
                        tool = call.tool,
                        summary = res.summary,
                        ok = res.ok,
                        detail = res.detail.take(1200)
                    )
                )
                transcript.append("\n[").append(totalActions).append("] ")
                    .append(call.tool).append(" args=").append(call.args.toString().take(600)).append("\n")
                    .append(if (res.ok) "OK: " else "ERROR: ").append(res.detail.take(4000)).append("\n")
                onProgress(steps.joinToString("\n") { (if (it.ok) "✓ " else "✗ ") + it.tool + ": " + it.summary })
            }
            round++
            first = false
            // Only apply ad-hoc attachments on the first request; later rounds carry tool results.
        }
    }

    private suspend fun evalJsAsync(code: String, timeoutMs: Long = 12_000L): String {
        val wv = activeWebView() ?: return "ERROR: no active webpage"
        val id = UUID.randomUUID().toString()
        val idJson = JSONObject.quote(id)
        val wrapped = """(function(){
          var __id = $idJson;
          function __send(ok, val) {
            try {
              if (window.BBAi && window.BBAi.onResult) window.BBAi.onResult(__id, ok ? '1' : '0', String(val === undefined ? 'undefined' : val));
            } catch (e) {}
          }
          try {
            (async function(){
$code
            })().then(function(v){
              var out;
              try { out = (typeof v === 'string') ? v : JSON.stringify(v); } catch (e) { out = String(v); }
              if (out === undefined) out = 'undefined';
              __send(true, out);
            }, function(e){
              __send(false, 'ERROR: ' + (e && e.message ? e.message : String(e)));
            });
          } catch (e) {
            __send(false, 'ERROR: ' + (e && e.message ? e.message : String(e)));
          }
        })();"""
        val result = withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine<String> { cont ->
                aiJsWaiters[id] = cont
                cont.invokeOnCancellation { aiJsWaiters.remove(id) }
                Handler(Looper.getMainLooper()).post {
                    try {
                        wv.evaluateJavascript(wrapped, null)
                    } catch (e: Exception) {
                        aiJsWaiters.remove(id)
                        if (cont.isActive) cont.resume("ERROR: " + (e.message ?: "evaluateJavascript failed"))
                    }
                }
            }
        }
        return result ?: run {
            aiJsWaiters.remove(id)
            "ERROR: JavaScript timed out after ${timeoutMs / 1000}s"
        }
    }

    private fun summarizeCode(code: String): String {
        val oneLine = code.replace(Regex("\\s+"), " ").trim()
        return oneLine.take(70) + if (oneLine.length > 70) "…" else ""
    }

    private suspend fun executeAiTool(rawTool: String, args: JSONObject): AiToolResult {
        val tool = rawTool.trim().lowercase(Locale.US)
        return try {
            when (tool) {
                "get_page", "page_info", "inspect_page" -> toolGetPage()
                "read_page" -> toolReadPage(args)
                "run_js", "eval_js", "execute_js", "run_script" -> toolRunJs(args)
                "create_script", "install_script", "create_userscript" -> toolCreateScript(args)
                "list_scripts", "list_userscripts" -> toolListScripts()
                "navigate", "open_url", "go" -> toolNavigate(args)
                "open_tab" -> toolOpenTab(args)
                "list_tabs" -> toolListTabs()
                "sniff_media", "find_media", "get_media" -> toolSniffMedia()
                "play_video", "open_player" -> toolPlayVideo(args)
                "auto_block_ads", "block_ads", "hide_ads", "remove_ads", "auto_hide_ads", "mark_as_ad" -> toolAutoBlockAds(args)
                "scan_ads", "find_ads", "detect_ads" -> {
                    val scanArgs = try { JSONObject(args.toString()) } catch (_: Exception) { JSONObject() }
                    scanArgs.put("dryRun", true)
                    toolAutoBlockAds(scanArgs)
                }
                "start_ad_picker", "pick_ad", "manual_ad_picker" -> {
                    startMarkAsAd()
                    if (_markAdActive.value) {
                        AiToolResult(
                            true,
                            "Manual ad picker started",
                            "The manual picker is active on the active tab. Ask the user to tap the ad/element on the page, preview it if needed, then confirm."
                        )
                    } else {
                        AiToolResult(false, "Cannot start picker", "No real webpage is open in the active tab.")
                    }
                }
                "block_selector", "block_element", "hide_element" -> {
                    val sel = args.optString("selector", args.optString("css", "")).trim()
                    if (sel.isEmpty()) {
                        AiToolResult(false, "block_selector: missing selector", "Provide {\"selector\":\"css selector\"}")
                    } else {
                        val msg = blockSelectorOnCurrentPage(sel)
                        AiToolResult(!msg.startsWith("ERROR:"), "Blocked $sel", msg)
                    }
                }
                "list_ad_rules" -> {
                    val rules = listAdRulesForCurrentPage()
                    AiToolResult(true, "${rules.size} ad rule(s)", if (rules.isEmpty()) "(none)" else rules.joinToString("\n"))
                }
                "clear_ad_rules" -> {
                    val msg = clearAdRulesForCurrentPage()
                    AiToolResult(!msg.startsWith("ERROR:"), "Cleared ad rules", msg)
                }
                "scroll" -> toolScroll(args)
                "click", "click_element" -> toolClick(args)
                "fill", "fill_input", "type_text" -> toolFill(args)
                "download", "download_url", "download_media" -> toolDownload(args)
                else -> AiToolResult(
                    false,
                    "Unknown tool $rawTool",
                    "Supported tools: get_page, read_page, run_js, create_script, list_scripts, navigate, open_tab, list_tabs, sniff_media, play_video, auto_block_ads, scan_ads, block_selector, list_ad_rules, clear_ad_rules, scroll, click, fill, download, start_ad_picker."
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AiToolResult(false, "$rawTool failed", e.localizedMessage ?: e.javaClass.simpleName)
        }
    }

    private suspend fun toolGetPage(): AiToolResult {
        val js = """
            var out = {
              title: document.title || '',
              url: location.href || '',
              text: (document.body ? (document.body.innerText || '') : '').slice(0, 3500)
            };
            var links = [];
            try {
              var as = document.querySelectorAll('a[href]');
              for (var i = 0; i < as.length && links.length < 40; i++) {
                var a = as[i];
                var h = a.href;
                if (!h || !/^https?:/i.test(h)) continue;
                var t = (a.innerText || a.textContent || '').replace(/\s+/g, ' ').trim().slice(0, 80);
                links.push({ t: t, u: h.slice(0, 400) });
              }
            } catch (e) {}
            out.links = links;
            var media = [];
            try {
              var vs = document.querySelectorAll('video,audio,source');
              for (var i = 0; i < vs.length && media.length < 20; i++) {
                var v = vs[i];
                var s = v.currentSrc || v.src || (v.getAttribute && (v.getAttribute('data-src') || v.getAttribute('data-hls'))) || '';
                if (s) media.push(String(s).slice(0, 400));
              }
            } catch (e) {}
            out.media = media;
            var fields = [];
            try {
              var ins = document.querySelectorAll('input,textarea,select');
              for (var i = 0; i < ins.length && fields.length < 30; i++) {
                var el = ins[i];
                fields.push({ tag: (el.tagName || '').toLowerCase(), type: el.type || '', name: el.name || '', id: el.id || '', placeholder: el.placeholder || '', label: (el.getAttribute('aria-label') || '').slice(0, 60) });
              }
            } catch (e) {}
            out.fields = fields;
            return out;
        """.trimIndent()
        val pageRes = evalJsAsync(js, 8000L)
        val tabInfo = holders.take(12).joinToString("\n") { h ->
            (if (h.id == _activeTabId.value) "* " else "- ") + h.title.ifBlank { prettyUrl(h.url) } + " | " + h.url
        }
        val ok = !pageRes.startsWith("ERROR:")
        return AiToolResult(ok, "Read active page info", "$pageRes\n\n[Open tabs]\n$tabInfo".take(9000))
    }

    private suspend fun toolReadPage(args: JSONObject): AiToolResult {
        val maxChars = args.optInt("maxChars", 6000).coerceIn(500, 20000)
        val res = evalJsAsync(
            "var t = document.body ? (document.body.innerText || '') : ''; return t.slice(0, $maxChars);",
            8000L
        )
        val ok = !res.startsWith("ERROR:")
        val label = if (res.length > maxChars) "Read ${maxChars} chars" else "Read ${res.length} chars"
        return AiToolResult(ok, label, res.take(maxChars + 200))
    }

    private suspend fun toolRunJs(args: JSONObject): AiToolResult {
        val code = args.optString("code", args.optString("script", "")).trim()
        if (code.isEmpty()) return AiToolResult(false, "run_js: missing code", "Provide {\"code\":\"...\"}")
        if (code.length > 60_000) return AiToolResult(false, "run_js: code too long", "Limit 60000 chars")
        val res = evalJsAsync(code, 12_000L)
        val ok = !res.startsWith("ERROR:")
        return AiToolResult(ok, summarizeCode(code), res.take(6000))
    }

    private suspend fun toolCreateScript(args: JSONObject): AiToolResult {
        val name = args.optString("name", "").trim().ifEmpty { "AI Script ${System.currentTimeMillis() % 100000}" }
        val code = args.optString("code", args.optString("js", "")).trim()
        val css = args.optString("css", "").trim()
        if (code.isEmpty() && css.isEmpty()) {
            return AiToolResult(false, "create_script: missing code", "Provide code and/or css")
        }
        val matches = mutableListOf<String>()
        args.optJSONArray("matches")?.let { arr ->
            for (i in 0 until arr.length()) {
                val m = arr.optString(i, "").trim()
                if (m.isNotEmpty()) matches.add(m)
            }
        }
        args.optString("match", "").trim().takeIf { it.isNotEmpty() }?.let { matches.add(it) }
        if (matches.isEmpty()) {
            val host = adRuleHostFromUrl(activeHolder()?.url ?: activeWebView()?.url)
            if (host != null) {
                matches.add("*://*.$host/*")
                matches.add("*://$host/*")
            }
        }
        if (matches.isEmpty()) matches.add("*://*/*")
        val rawRunAt = args.optString("runAt", args.optString("run_at", "")).lowercase(Locale.US)
        val phase = when (rawRunAt) {
            "document-start", "start", "document_start" -> RunAtPhase.DOCUMENT_START
            "document-idle", "idle", "document_idle" -> RunAtPhase.DOCUMENT_IDLE
            else -> RunAtPhase.DOCUMENT_END
        }
        val runAtHeader = when (phase) {
            RunAtPhase.DOCUMENT_START -> "document-start"
            RunAtPhase.DOCUMENT_IDLE -> "document-idle"
            else -> "document-end"
        }
        val desc = args.optString("description", "").replace("\n", " ").take(160)
        val header = buildString {
            appendLine("// ==UserScript==")
            appendLine("// @name $name")
            appendLine("// @description ${desc.ifEmpty { "Created by Cryndal AI" }}")
            matches.distinct().forEach { appendLine("// @match $it") }
            appendLine("// @run-at $runAtHeader")
            appendLine("// @grant GM_getValue")
            appendLine("// @grant GM_setValue")
            appendLine("// @grant GM_addStyle")
            appendLine("// ==/UserScript==")
        }
        val fullCode = header + "\n" + code
        val parsed = ExtensionsEngine.parseUserScript(fullCode, "")
        val existing = ExtensionsEngine.userScripts.value.firstOrNull { it.name.equals(name, true) }
        val entry = parsed.copy(
            id = existing?.id ?: parsed.id,
            name = name,
            matches = matches.distinct(),
            description = desc.ifEmpty { parsed.description },
            runAt = phase,
            cssCode = css,
            code = code.ifEmpty { "// CSS-only userscript" },
            enabled = true
        )
        ExtensionsEngine.addOrUpdateUserScript(appCtx, entry)
        _activeExtensionsCount.value = ExtensionsEngine.activeCount(appCtx)
        var runNote = ""
        val runNow = args.optBoolean("runNow", args.optBoolean("run_now", true))
        val curWv = activeWebView()
        val curUrl = activeHolder()?.url ?: curWv?.url.orEmpty()
        if (runNow && code.isNotEmpty() && code.contains("GM_") && curWv != null && isRealPage(curUrl)) {
            ExtensionsEngine.injectForPhase(appCtx, curWv, curUrl, phase)
            runNote = "\nImmediate run: injected via userscript engine with GM helpers on the current page."
        } else if (runNow && code.isNotEmpty()) {
            val executed = evalJsAsync(code, 10_000L)
            runNote = "\nImmediate run result: " + executed.take(1500)
        } else if (runNow && css.isNotEmpty()) {
            val quotedCss = JSONObject.quote(css)
            val executed = evalJsAsync(
                "var s=document.createElement('style'); s.textContent=$quotedCss; (document.head||document.documentElement).appendChild(s); return 'css injected';",
                5000L
            )
            runNote = "\nImmediate CSS result: " + executed.take(400)
        }
        return AiToolResult(
            true,
            "Installed userscript \"$name\"",
            "Saved${if (existing != null) " (updated existing)" else ""}. Matches: ${matches.distinct().joinToString(", ")}. Run-at: $runAtHeader. Enabled: true.$runNote"
        )
    }

    private fun toolListScripts(): AiToolResult {
        val scripts = ExtensionsEngine.userScripts.value
        val detail = if (scripts.isEmpty()) "(no userscripts installed)" else scripts.joinToString("\n") { sc ->
            "- ${sc.name} [${if (sc.enabled) "enabled" else "disabled"}] matches=${sc.matches.joinToString(",")} runAt=${sc.runAt} id=${sc.id}"
        }
        return AiToolResult(true, "${scripts.size} userscript(s)", detail.take(6000))
    }

    private fun toolNavigate(args: JSONObject): AiToolResult {
        val url = args.optString("url", args.optString("query", "")).trim()
        if (url.isEmpty()) return AiToolResult(false, "navigate: missing url", "Provide {\"url\":\"https://...\"}")
        go(url)
        return AiToolResult(true, "Navigating to ${url.take(80)}", "Navigation started in the active tab: $url")
    }

    private fun toolOpenTab(args: JSONObject): AiToolResult {
        val url = args.optString("url", "").trim()
        if (url.isEmpty()) return AiToolResult(false, "open_tab: missing url", "Provide {\"url\":\"https://...\"}")
        val incognito = args.optBoolean("incognito", false)
        openTab(url, incognito)
        return AiToolResult(true, "Opened new tab: ${url.take(70)}", "Opened in a new ${if (incognito) "incognito " else ""}tab: $url")
    }

    private fun toolListTabs(): AiToolResult {
        val detail = holders.mapIndexed { idx, h ->
            "${idx + 1}. ${if (h.id == _activeTabId.value) "[active] " else ""}${h.title.ifBlank { prettyUrl(h.url) }} | ${h.url}"
        }.joinToString("\n")
        return AiToolResult(true, "${holders.size} open tab(s)", detail.take(6000))
    }

    private suspend fun toolSniffMedia(): AiToolResult {
        val wv = activeWebView() ?: return AiToolResult(false, "No active page", "Open a webpage first.")
        val urls = LinkedHashSet<String>()
        sniffedList(wv).forEach { if (it.startsWith("http")) urls.add(it) }
        val domRes = evalJsAsync(
            """var out=[];
try{
  document.querySelectorAll('video,audio,source').forEach(function(v){
    var s = v.currentSrc || v.src || (v.getAttribute && (v.getAttribute('data-src') || v.getAttribute('data-hls') || v.getAttribute('data-mp4'))) || '';
    if (s && /^https?:/i.test(s)) out.push(String(s).slice(0, 600));
  });
}catch(e){}
try{
  performance.getEntriesByType('resource').forEach(function(e){
    var n = e && e.name;
    if (n && /^https?:/i.test(n) && /\.(m3u8|mpd|mp4|m4v|webm|mkv|mp3|m4a|aac)(\?|$)/i.test(n)) out.push(String(n).slice(0, 600));
  });
}catch(e){}
return out.slice(0, 60);""",
            6000L
        )
        if (!domRes.startsWith("ERROR:")) {
            Regex("""https?://[^\s"'<>\\]+""").findAll(domRes).forEach { m ->
                if (urls.size < 60) urls.add(m.value)
            }
        }
        val detail = if (urls.isEmpty()) "(no media URLs detected yet — start playing the video first, then call sniff_media again)" else urls.joinToString("\n")
        return AiToolResult(true, "${urls.size} media URL(s) detected", detail.take(6000))
    }

    private suspend fun toolPlayVideo(args: JSONObject): AiToolResult {
        val wv = activeWebView() ?: return AiToolResult(false, "No active page", "Open a webpage first.")
        var url = args.optString("url", args.optString("src", "")).trim()
        if (url.isEmpty() || (!url.startsWith("http://") && !url.startsWith("https://") && !url.startsWith("blob:"))) {
            url = sniffedBest(wv).orEmpty()
        }
        if (url.isEmpty() || url.startsWith("blob:")) {
            val domRes = evalJsAsync(
                "var v = document.querySelector('video'); return v ? (v.currentSrc || v.src || '') : '';",
                5000L
            )
            if (domRes.startsWith("http") && !domRes.startsWith("ERROR:")) url = domRes
        }
        if (url.startsWith("blob:")) {
            url = sniffedBest(wv).orEmpty()
        }
        if (url.isEmpty() || (!url.startsWith("http://") && !url.startsWith("https://"))) {
            return AiToolResult(
                false,
                "No playable video found",
                "No sniffed stream or playable <video> source on this page. Start playback in the page or pass an explicit http(s) URL."
            )
        }
        val title = args.optString("title", "").ifBlank { activeHolder()?.title.orEmpty() }
        openPlayer(url, title)
        return AiToolResult(true, "Playing in popup player", url)
    }

    private suspend fun toolScroll(args: JSONObject): AiToolResult {
        val to = args.optString("to", args.optString("direction", "down")).lowercase(Locale.US)
        val amount = args.optInt("amount", 600).coerceIn(50, 20_000)
        val js = when (to) {
            "top" -> "window.scrollTo({ top: 0, behavior: 'smooth' }); return 'scrolled to top';"
            "bottom" -> "window.scrollTo({ top: document.documentElement.scrollHeight, behavior: 'smooth' }); return 'scrolled to bottom; y=' + Math.round(window.scrollY);"
            "up" -> "window.scrollBy({ top: -$amount, behavior: 'smooth' }); return 'scrolled up $amount px; y=' + Math.round(window.scrollY);"
            else -> "window.scrollBy({ top: $amount, behavior: 'smooth' }); return 'scrolled down $amount px; y=' + Math.round(window.scrollY);"
        }
        val res = evalJsAsync(js, 5000L)
        return AiToolResult(!res.startsWith("ERROR:"), "Scroll: $to", res.take(200))
    }

    private suspend fun toolClick(args: JSONObject): AiToolResult {
        val selector = args.optString("selector", "").trim()
        val text = args.optString("text", "").trim()
        if (selector.isEmpty() && text.isEmpty()) {
            return AiToolResult(false, "click: missing selector/text", "Provide {\"selector\":\"css\"} or {\"text\":\"button label\"}")
        }
        val selJson = JSONObject.quote(selector)
        val txtJson = JSONObject.quote(text)
        val js = """
            var sel = $selJson;
            var txt = $txtJson;
            var el = null;
            if (sel) {
              try { el = document.querySelector(sel); } catch (e) { return 'ERROR: invalid selector: ' + e.message; }
            }
            if (!el && txt) {
              var low = txt.toLowerCase();
              var all = document.querySelectorAll('button,a,[role="button"],input[type="submit"],input[type="button"],[onclick],summary,li,div,span');
              for (var i = 0; i < all.length; i++) {
                var cand = all[i];
                var t = (cand.innerText || cand.value || cand.getAttribute('aria-label') || '').replace(/\s+/g, ' ').trim();
                if (!t) continue;
                if (t.toLowerCase() === low || t.toLowerCase().indexOf(low) >= 0) {
                  var r = cand.getBoundingClientRect();
                  if (r.width > 0 && r.height > 0) { el = cand; break; }
                }
              }
            }
            if (!el) return 'ERROR: element not found';
            try { el.scrollIntoView({ block: 'center', inline: 'center' }); } catch (e) {}
            try { el.click(); } catch (e) { try { el.dispatchEvent(new MouseEvent('click', { bubbles: true, cancelable: true, view: window })); } catch (e2) { return 'ERROR: ' + e2.message; } }
            return 'clicked ' + (el.tagName || '').toLowerCase() + (el.id ? '#' + el.id : '') + (el.innerText ? ' "' + (el.innerText || '').replace(/\s+/g, ' ').trim().slice(0, 40) + '"' : '');
        """.trimIndent()
        val res = evalJsAsync(js, 6000L)
        return AiToolResult(!res.startsWith("ERROR:"), res.take(80), res.take(500))
    }

    private suspend fun toolFill(args: JSONObject): AiToolResult {
        val selector = args.optString("selector", "").trim()
        val value = args.optString("value", args.optString("text", ""))
        val submit = args.optBoolean("submit", false)
        if (selector.isEmpty()) return AiToolResult(false, "fill: missing selector", "Provide {\"selector\":\"css\",\"value\":\"text\"}")
        val selJson = JSONObject.quote(selector)
        val valJson = JSONObject.quote(value)
        val js = """
            var sel = $selJson;
            var val = $valJson;
            var submit = ${if (submit) "true" else "false"};
            var el = null;
            try { el = document.querySelector(sel); } catch (e) { return 'ERROR: invalid selector: ' + e.message; }
            if (!el) return 'ERROR: element not found';
            try { el.focus(); } catch (e) {}
            if ((el.tagName || '').toUpperCase() === 'SELECT') {
              el.value = val;
            } else if (el.isContentEditable) {
              el.textContent = val;
            } else {
              var proto = (el.tagName || '').toUpperCase() === 'TEXTAREA' ? HTMLTextAreaElement.prototype : HTMLInputElement.prototype;
              var desc = Object.getOwnPropertyDescriptor(proto, 'value');
              if (desc && desc.set) desc.set.call(el, val); else el.value = val;
            }
            try {
              el.dispatchEvent(new Event('input', { bubbles: true }));
              el.dispatchEvent(new Event('change', { bubbles: true }));
            } catch (e) {}
            if (submit) {
              var form = el.form || (el.closest ? el.closest('form') : null);
              if (form) {
                try { if (form.requestSubmit) form.requestSubmit(); else form.submit(); return 'filled and submitted form'; } catch (e) { return 'ERROR: ' + e.message; }
              }
              try {
                el.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true }));
                el.dispatchEvent(new KeyboardEvent('keyup', { key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true }));
                return 'filled and pressed Enter';
              } catch (e) {}
            }
            return 'filled ' + (el.tagName || '').toLowerCase() + (el.name ? '[name=' + el.name + ']' : '');
        """.trimIndent()
        val res = evalJsAsync(js, 6000L)
        return AiToolResult(!res.startsWith("ERROR:"), res.take(80), res.take(400))
    }

    private fun toolDownload(args: JSONObject): AiToolResult {
        val url = args.optString("url", args.optString("src", "")).trim()
        if (url.isEmpty()) return AiToolResult(false, "download: missing url", "Provide {\"url\":\"https://...\"}")
        if (!url.startsWith("http://") && !url.startsWith("https://") && !url.startsWith("content://") && !url.startsWith("file://")) {
            return AiToolResult(false, "download: invalid url", "Only http(s), content:// or file:// URLs are supported.")
        }
        val mime = mediaMime(url, MediaFinder.classifyUrl(url))
        askDownload(url, null, null, mime, 0L)
        return AiToolResult(true, "Download started: ${prettyUrl(url).take(60)}", "Download requested for $url ($mime)")
    }

    fun sendAiPrompt(prompt: String) {
        val rawPrompt = prompt.trim()
        val attachments = _aiAttachments.value
        if ((rawPrompt.isEmpty() && attachments.isEmpty()) || _aiLoading.value) return
        val q = rawPrompt.ifEmpty { Lang.t("এই সংযুক্ত ফাইল বা ছবিটি বিশ্লেষণ করো") }

        val cfg = _aiConfig.value
        if (cfg.customProvider.requiresApiKey && cfg.customApiKey.isBlank()) {
            updateActiveAiChatMessages {
                it + AiMessage(isUser = true, text = q, attachmentNames = attachments.map { a -> a.displayName }) + AiMessage(
                    isUser = false,
                    text = Lang.t("API কী দিয়ে মডেল চালাতে উপরে আপনার Provider ও API Key দিন।"),
                    isError = true
                )
            }
            return
        }

        val priorHistory = _aiMessages.value
        val userMsg = AiMessage(
            isUser = true,
            text = q,
            attachmentNames = attachments.map { it.displayName }
        )
        updateActiveAiChatMessages { it + userMsg }
        _aiAttachments.value = emptyList()
        _aiStreamingText.value = ""
        _aiLoading.value = true

        val wv = activeWebView()
        val h = activeHolder()
        val title = h?.title.orEmpty()
        val url = h?.url.orEmpty()
        val includePage = _aiIncludePageContext.value

        val extractAndRun: (String) -> Unit = { pageText ->
            viewModelScope.launch {
                try {
                    val (reply, steps) = runAiAgent(
                        cfg = cfg,
                        title = title,
                        url = url,
                        pageText = pageText,
                        priorHistory = priorHistory,
                        userPrompt = q,
                        attachments = attachments,
                        includePage = includePage,
                        onProgress = { status ->
                            _aiStreamingText.value = status
                        }
                    )
                    updateActiveAiChatMessages {
                        it + AiMessage(
                            isUser = false,
                            text = reply.text,
                            modelLabel = reply.modelLabel,
                            thinkingText = reply.thinkingText,
                            actions = steps
                        )
                    }
                } catch (e: TimeoutCancellationException) {
                    Log.e("CryndalAi", "AI request timed out", e)
                    updateActiveAiChatMessages {
                        it + AiMessage(
                            isUser = false,
                            text = Lang.t("সময় শেষ হয়ে গেছে, আবার চেষ্টা করুন।"),
                            isError = true
                        )
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e("CryndalAi", "AI request failed", e)
                    updateActiveAiChatMessages {
                        it + AiMessage(
                            isUser = false,
                            text = e.localizedMessage ?: Lang.t("এআই উত্তর পাওয়া যায়নি"),
                            isError = true
                        )
                    }
                } finally {
                    _aiStreamingText.value = ""
                    _aiLoading.value = false
                }
            }
        }

        if (includePage && wv != null && isRealPage(url)) {
            wv.evaluateJavascript("(function(){return document.body?(document.body.innerText||'').slice(0,6500):'';})();") { raw ->
                val txt = try {
                    if (raw.isNullOrEmpty() || raw == "null") "" else JSONArray("[$raw]").optString(0, "")
                } catch (_: Exception) {
                    ""
                }
                extractAndRun(txt)
            }
        } else {
            extractAndRun("")
        }
    }

    fun clearAiMessages() {
        updateActiveAiChatMessages { emptyList() }
        _aiStreamingText.value = ""
    }

    fun startNewAiChat() {
        if (_aiLoading.value) return
        val existingEmpty = _aiChatSessions.value.firstOrNull { it.messages.isEmpty() }
        if (existingEmpty != null) {
            _activeAiChatId.value = existingEmpty.id
            _aiMessages.value = emptyList()
            _aiAttachments.value = emptyList()
            _aiStreamingText.value = ""
            prefs.edit().putString("ai_active_chat_id", existingEmpty.id).apply()
            return
        }
        val fresh = AiChatSession()
        _aiChatSessions.update { current ->
            listOf(fresh) + current.filter { it.messages.isNotEmpty() }.take(39)
        }
        _activeAiChatId.value = fresh.id
        _aiMessages.value = emptyList()
        _aiAttachments.value = emptyList()
        _aiStreamingText.value = ""
        persistAiChatSessions()
    }

    fun selectAiChat(sessionId: String) {
        if (_aiLoading.value) return
        val target = _aiChatSessions.value.firstOrNull { it.id == sessionId } ?: return
        _activeAiChatId.value = target.id
        _aiMessages.value = target.messages
        _aiAttachments.value = emptyList()
        _aiStreamingText.value = ""
        prefs.edit().putString("ai_active_chat_id", target.id).apply()
    }

    fun deleteAiChat(sessionId: String) {
        if (_aiLoading.value && _activeAiChatId.value == sessionId) return
        val remaining = _aiChatSessions.value.filterNot { it.id == sessionId }
        val updatedList = remaining.ifEmpty { listOf(AiChatSession()) }
        _aiChatSessions.value = updatedList
        if (_activeAiChatId.value == sessionId || updatedList.none { it.id == _activeAiChatId.value }) {
            val next = updatedList.first()
            _activeAiChatId.value = next.id
            _aiMessages.value = next.messages
            _aiAttachments.value = emptyList()
            _aiStreamingText.value = ""
        }
        persistAiChatSessions()
    }

    private fun updateActiveAiChatMessages(transform: (List<AiMessage>) -> List<AiMessage>) {
        val currentId = _activeAiChatId.value.ifBlank { UUID.randomUUID().toString() }
        val nextMsgs = transform(_aiMessages.value)
        _aiMessages.value = nextMsgs
        val now = System.currentTimeMillis()
        _aiChatSessions.update { list ->
            val existing = list.firstOrNull { it.id == currentId }
            val derivedTitle = existing?.title?.takeIf { it.isNotBlank() && nextMsgs.isNotEmpty() }
                ?: nextMsgs.firstOrNull { it.isUser }?.text
                    ?.replace('\n', ' ')
                    ?.trim()
                    ?.take(46)
                    .orEmpty()
            val updatedSession = AiChatSession(
                id = currentId,
                title = derivedTitle,
                updatedAt = now,
                messages = nextMsgs
            )
            val others = list.filterNot { it.id == currentId }
            (listOf(updatedSession) + others)
                .sortedByDescending { it.updatedAt }
                .take(40)
        }
        _activeAiChatId.value = currentId
        persistAiChatSessions()
    }

    private fun loadAiChatSessions() {
        val raw = prefs.getString("ai_chat_sessions_v1", null)
        val loaded = mutableListOf<AiChatSession>()
        if (!raw.isNullOrBlank()) {
            try {
                val arr = JSONArray(raw)
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id").ifBlank { UUID.randomUUID().toString() }
                    val title = obj.optString("title", "")
                    val updatedAt = obj.optLong("updatedAt", System.currentTimeMillis())
                    val msgArr = obj.optJSONArray("messages") ?: JSONArray()
                    val msgs = mutableListOf<AiMessage>()
                    for (j in 0 until msgArr.length()) {
                        val m = msgArr.optJSONObject(j) ?: continue
                        val attArr = m.optJSONArray("attachments")
                        val atts = mutableListOf<String>()
                        if (attArr != null) {
                            for (k in 0 until attArr.length()) {
                                val s = attArr.optString(k)
                                if (s.isNotBlank()) atts.add(s)
                            }
                        }
                        val actArr = m.optJSONArray("actions")
                        val acts = mutableListOf<AiActionStep>()
                        if (actArr != null) {
                            for (k in 0 until actArr.length()) {
                                val ao = actArr.optJSONObject(k) ?: continue
                                acts.add(
                                    AiActionStep(
                                        tool = ao.optString("tool", ""),
                                        summary = ao.optString("summary", ""),
                                        ok = ao.optBoolean("ok", true),
                                        detail = ao.optString("detail", "")
                                    )
                                )
                            }
                        }
                        msgs.add(
                            AiMessage(
                                id = m.optString("id").ifBlank { UUID.randomUUID().toString() },
                                isUser = m.optBoolean("isUser", false),
                                text = m.optString("text", ""),
                                modelLabel = m.optString("modelLabel", ""),
                                thinkingText = m.optString("thinkingText", ""),
                                attachmentNames = atts,
                                isError = m.optBoolean("isError", false),
                                actions = acts
                            )
                        )
                    }
                    loaded.add(AiChatSession(id = id, title = title, updatedAt = updatedAt, messages = msgs))
                }
            } catch (_: Exception) {
                loaded.clear()
            }
        }
        val finalSessions = if (loaded.isEmpty()) listOf(AiChatSession()) else loaded
        val savedActiveId = prefs.getString("ai_active_chat_id", null)
        val activeSession = finalSessions.firstOrNull { it.id == savedActiveId } ?: finalSessions.first()
        _aiChatSessions.value = finalSessions
        _activeAiChatId.value = activeSession.id
        _aiMessages.value = activeSession.messages
    }

    private fun persistAiChatSessions() {
        try {
            val arr = JSONArray()
            _aiChatSessions.value.take(40).forEach { session ->
                if (session.messages.isEmpty() && session.id != _activeAiChatId.value) return@forEach
                val msgArr = JSONArray()
                session.messages.takeLast(80).forEach { msg ->
                    val attArr = JSONArray()
                    msg.attachmentNames.forEach { attArr.put(it) }
                    val actArr = JSONArray()
                    msg.actions.forEach { a ->
                        actArr.put(
                            JSONObject()
                                .put("tool", a.tool)
                                .put("summary", a.summary)
                                .put("ok", a.ok)
                                .put("detail", a.detail)
                        )
                    }
                    msgArr.put(
                        JSONObject()
                            .put("id", msg.id)
                            .put("isUser", msg.isUser)
                            .put("text", msg.text)
                            .put("modelLabel", msg.modelLabel)
                            .put("thinkingText", msg.thinkingText)
                            .put("attachments", attArr)
                            .put("isError", msg.isError)
                            .put("actions", actArr)
                    )
                }
                arr.put(
                    JSONObject()
                        .put("id", session.id)
                        .put("title", session.title)
                        .put("updatedAt", session.updatedAt)
                        .put("messages", msgArr)
                )
            }
            prefs.edit()
                .putString("ai_chat_sessions_v1", arr.toString())
                .putString("ai_active_chat_id", _activeAiChatId.value)
                .apply()
        } catch (_: Exception) {
        }
    }

    fun setOrientationDialog(visible: Boolean) {
        _orientationDialog.value = visible
    }

    fun setOrientationMode(mode: OrientationMode) {
        _orientationMode.value = mode
        prefs.edit().putString("orientation", mode.id).apply()
        _orientationDialog.value = false
    }

    private fun adRuleHost(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val h = raw.lowercase(Locale.US).trim().trimEnd('.')
        val clean = h.removePrefix("www.")
        return clean.takeIf { it.isNotEmpty() }
    }

    private fun adRuleHostFromUrl(url: String?): String? {
        if (url.isNullOrBlank()) return null
        return try {
            adRuleHost(Uri.parse(url).host)
        } catch (_: Exception) {
            null
        }
    }

    private fun loadAdRulesForHost(hostRaw: String): List<String> {
        val h = adRuleHost(hostRaw) ?: return emptyList()
        val out = LinkedHashSet<String>()
        val keys = ArrayList<String>()
        keys.add("ad_rules_$h")
        try {
            for (key in prefs.all.keys) {
                if (!key.startsWith("ad_rules_")) continue
                val kHost = adRuleHost(key.removePrefix("ad_rules_")) ?: continue
                if (kHost == h || h.endsWith(".$kHost") || kHost.endsWith(".$h")) {
                    if (!keys.contains(key)) keys.add(key)
                }
            }
        } catch (_: Exception) {
        }
        for (key in keys) {
            val arr = try { JSONArray(prefs.getString(key, "[]") ?: "[]") } catch (_: Exception) { JSONArray() }
            for (i in 0 until arr.length()) {
                val sel = arr.optString(i, "").trim()
                if (sel.isNotEmpty()) out.add(sel)
            }
        }
        return out.toList()
    }

    private fun saveAdRulesForHost(hostRaw: String, selectors: List<String>) {
        val h = adRuleHost(hostRaw) ?: return
        prefs.edit().putString("ad_rules_$h", JSONArray(selectors.distinct()).toString()).apply()
    }

    private fun boostAdSelector(sel: String): String {
        val clean = sel.trim()
        if (clean.isEmpty()) return ""
        val idx = clean.indexOf("::")
        return if (idx > 0) {
            clean.substring(0, idx) + ":not(#__cryndal_keepalive)" + clean.substring(idx)
        } else {
            "$clean:not(#__cryndal_keepalive)"
        }
    }

    private fun adCssInjectionJs(selectors: List<String>): String {
        val parts = selectors.flatMap { it.split(",") }
            .map { boostAdSelector(it) }
            .filter { it.isNotEmpty() }
        val css = if (parts.isEmpty()) "" else parts.joinToString(",\n") +
            "{display:none!important;visibility:hidden!important;opacity:0!important;pointer-events:none!important;}"
        val quoted = JSONObject.quote(css)
        return """(function(){
          var css = $quoted;
          function apply(doc){
            if (!doc) return;
            try {
              var root = doc.head || doc.documentElement;
              if (!root) return;
              var st = doc.getElementById('__cryndal_ad_rules');
              if (!st) {
                st = doc.createElement('style');
                st.id = '__cryndal_ad_rules';
                root.appendChild(st);
              }
              st.textContent = css;
            } catch(e){}
          }
          apply(document);
          try {
            var fs = document.querySelectorAll('iframe');
            for (var i = 0; i < fs.length && i < 10; i++) {
              try { if (fs[i].contentDocument) apply(fs[i].contentDocument); } catch(e){}
            }
          } catch(e){}
        })();"""
    }

    private fun applyAdRulesToActivePage() {
        val wv = activeWebView() ?: return
        val url = activeHolder()?.url ?: wv.url.orEmpty()
        injectCustomAdRules(wv, url)
    }

    private val adPickJs: String = """
        (function(){
          try { if (window.__bbAdPick && window.__bbAdPick.destroy) window.__bbAdPick.destroy(); } catch(e){}
          var boxEl = null, chipEl = null, pickedEl = null, lastPickAt = 0;
          var hintLayer = null;
          var hintTimer = null;
          var hintPending = false;
          var downX = 0, downY = 0, downAt = 0, moved = false;
          var guidesHidden = false;
          var AD_HOST_RE = /(^|\.)(doubleclick\.net|googlesyndication\.com|googleadservices\.com|adservice\.google\.com|imasdk\.googleapis\.com|adsrvr\.org|adnxs\.com|pubmatic\.com|rubiconproject\.com|criteo\.com|taboola\.com|outbrain\.com|mgid\.com|propellerads\.com|popads\.net|onclickads\.net|popcash\.net|adsterra\.com|hilltopads\.net|juicyads\.com|exoclick\.com|exosrv\.com|trafficjunky\.net|trafficstars\.com|bidvertiser\.com|revcontent\.com|zergnet\.com|adform\.net|smartadserver\.com|spotxchange\.com|springserve\.com|aniview\.com|connatix\.com|teads\.tv|vidoomy\.com|primis\.tech|media\.net|clickadu\.com|adcash\.com|adroll\.com|yieldmo\.com)${'$'}/i;
          var AD_ATTR_RE = /(^|[-_\s])(ads?|adsbygoogle|advert(isement|ising)?|ad[-_]?(container|wrapper|wrap|slot|unit|tag|box|banner|overlay|layer|area|space|frame)|banner[-_]?ad|sponsor(ed)?|video[-_]?ads?|google[-_]?ads|dfp|gpt[-_]?ad|preroll|midroll|postroll|popunder|interstitial)([-_\s]|${'$'})/i;
          var AD_SRC_RE = /(doubleclick|googlesyndication|google_ads_iframe|adservice|adsbygoogle|adunit|adserver|prebid|imasdk)/i;
          function viewW() { return window.innerWidth || 360; }
          function viewH() { return window.innerHeight || 640; }
          function classStr(el) {
            try {
              if (!el) return '';
              if (typeof el.className === 'string') return el.className;
              if (el.getAttribute) return el.getAttribute('class') || '';
            } catch(e) {}
            return '';
          }
          function isAdUrl(u) {
            if (!u) return false;
            var s = String(u);
            if (!/^https?:/i.test(s)) return false;
            try {
              var x = new URL(s, location.href);
              var host = (x.hostname || '').toLowerCase();
              if (host && AD_HOST_RE.test(host)) return true;
              if (/^(ad[0-9]?|ads?)[.-]/i.test(host)) return true;
              var pathq = (x.pathname || '') + (x.search || '');
              if (/(^|[\/_.?=&-])(ads?|advert(isement|ising)?|adserver|adservice|adunit|adtag|ad_tag|adslot|vast|vmap|vpaid|preroll|midroll|postroll|pre-roll|videoad|video-ad|banner-ad)([\/_.?=&-]|${'$'})/i.test(pathq)) return true;
            } catch(e) {}
            return false;
          }
          function isOurs(el) {
            try {
              var id = el && el.id ? String(el.id) : '';
              if (id.indexOf('__cryndal_ad_') === 0) return true;
              var cl = el && el.className ? String(el.className) : '';
              if (cl.indexOf('__cryndal_ad_') >= 0) return true;
            } catch(e) {}
            return false;
          }
          function scoreOf(el) {
            if (!el || el.nodeType !== 1) return { score: 0, reasons: [] };
            var score = 0, reasons = [];
            try {
              var tag = (el.tagName || '').toLowerCase();
              var idc = ((el.id || '') + ' ' + classStr(el)).trim();
              if (idc && AD_ATTR_RE.test(idc)) { score += 6; reasons.push('ad name'); }
              if (tag === 'ins' && /adsbygoogle/i.test(classStr(el))) { score += 9; reasons.push('adsbygoogle'); }
              if (tag === 'iframe') {
                var src = (el.getAttribute('src') || el.getAttribute('data-src') || '') + ' ' + (el.id || '') + ' ' + (el.name || '');
                if (isAdUrl(src) || AD_SRC_RE.test(src)) { score += 9; reasons.push('ad iframe'); }
              }
              if (el.getAttribute) {
                if (el.getAttribute('data-ad') !== null || el.getAttribute('data-ad-slot') !== null || el.getAttribute('data-google-query-id')) { score += 8; reasons.push('ad attr'); }
                var onclk = el.getAttribute('onclick') || '';
                if (/(window\.open|popunder|adservice|googlesyndication)/i.test(onclk)) { score += 3; reasons.push('ad click'); }
              }
              try {
                if (el.querySelector && el.querySelector('ins.adsbygoogle, iframe[id^="google_ads_iframe"], iframe[src*="doubleclick"], iframe[src*="googlesyndication"], iframe[src*="adservice"], [data-ad-slot]')) { score += 6; reasons.push('contains ad'); }
              } catch(e) {}
              var iw = viewW(), ih = viewH(), total = Math.max(1, iw * ih);
              var r = el.getBoundingClientRect ? el.getBoundingClientRect() : null;
              var cov = 0;
              if (r) {
                var vw = Math.max(0, Math.min(r.right, iw) - Math.max(r.left, 0));
                var vh = Math.max(0, Math.min(r.bottom, ih) - Math.max(r.top, 0));
                cov = (vw * vh) / total;
                var cs = null;
                try { cs = getComputedStyle(el); } catch(e) {}
                if (cs && (cs.position === 'fixed' || cs.position === 'sticky')) {
                  var z = parseInt(cs.zIndex, 10) || 0;
                  var bg = cs.backgroundColor || '';
                  var transparent = bg === 'rgba(0, 0, 0, 0)' || bg === 'transparent';
                  if (transparent && cov >= 0.3 && z >= 100) { score += 9; reasons.push('invisible overlay'); }
                  else if (cov >= 0.7 && z >= 500) { score += 4; reasons.push('fullscreen overlay'); }
                  else if (cov >= 0.7 && z >= 50 && tag === 'a') { score += 4; reasons.push('fullscreen link'); }
                }
                if (tag === 'a' && el.href && isAdUrl(el.href) && cov > 0.04) { score += 8; reasons.push('ad link'); }
              }
              var links = [];
              try { links = el.querySelectorAll ? el.querySelectorAll('a[href]') : []; } catch(e) {}
              for (var i = 0; i < links.length && i < 4; i++) {
                if (isAdUrl(links[i].href || '')) { score += 5; reasons.push('ad link inside'); break; }
              }
              var txt = '';
              try { txt = String((el.getAttribute && (el.getAttribute('aria-label') || el.getAttribute('title'))) || (el.innerText || el.textContent || '')).replace(/\s+/g, ' ').trim().slice(0, 160); } catch(e) {}
              if (/(^|\s)(advertisement|advertising|sponsored|promoted|ads by google|skip ad|quảng cáo|quang cao)(\s|${'$'})/i.test(txt)) { score += 3; reasons.push('ad label'); }
            } catch(e) {}
            return { score: score, reasons: reasons };
          }
          function ensureOverlay() {
            var root = document.documentElement || document.body;
            if (!root) return;
            if (!boxEl) {
              boxEl = document.createElement('div');
              boxEl.id = '__cryndal_ad_pick_box';
              boxEl.style.cssText = 'position:fixed;left:0;top:0;pointer-events:none;z-index:2147483646;border:3px solid #e11d48;background:rgba(225,29,72,0.14);box-sizing:border-box;border-radius:4px;display:none;';
              root.appendChild(boxEl);
            }
            if (chipEl) {
              var r0 = root.ownerDocument ? root : document;
              if (r0.documentElement && chipEl.parentNode !== document.documentElement) document.documentElement.appendChild(chipEl);
            }
            if (!chipEl) {
              chipEl = document.createElement('div');
              chipEl.id = '__cryndal_ad_pick_chip';
              chipEl.style.cssText = 'position:fixed;left:8px;top:8px;pointer-events:none;z-index:2147483647;background:#e11d48;color:#fff;font:600 11px/1.35 system-ui,-apple-system,sans-serif;padding:4px 9px;border-radius:999px;max-width:80vw;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;display:none;box-shadow:0 4px 12px rgba(0,0,0,0.35);';
              root.appendChild(chipEl);
            }
            if (!hintLayer) {
              hintLayer = document.createElement('div');
              hintLayer.id = '__cryndal_ad_hint_layer';
              hintLayer.style.cssText = 'position:fixed;left:0;top:0;width:100vw;height:100vh;pointer-events:none;z-index:2147483644;margin:0;padding:0;overflow:hidden;';
              root.appendChild(hintLayer);
            }
            if (boxEl.parentNode !== root) root.appendChild(boxEl);
            if (chipEl.parentNode !== root) root.appendChild(chipEl);
          }
          function drawBox() {
            if (!pickedEl || !boxEl) return;
            try {
              var r = pickedEl.getBoundingClientRect();
              boxEl.style.display = 'block';
              var left = Math.max(0, r.left);
              var top = Math.max(0, r.top);
              var right = Math.min(viewW(), r.right);
              var bottom = Math.min(viewH(), r.bottom);
              boxEl.style.left = left + 'px';
              boxEl.style.top = top + 'px';
              boxEl.style.width = Math.max(2, right - left) + 'px';
              boxEl.style.height = Math.max(2, bottom - top) + 'px';
            } catch(e) {}
          }
          function hideOverlays() {
            try { if (boxEl) boxEl.style.display = 'none'; if (chipEl) chipEl.style.display = 'none'; } catch(e) {}
          }
          function stableClasses(el) {
            var out = [];
            try {
              var raw = classStr(el);
              var parts = raw.trim().split(/\s+/);
              for (var i = 0; i < parts.length && out.length < 3; i++) {
                var c = parts[i];
                if (!c || c.length > 28) continue;
                if (!/^[A-Za-z_][\w-]*${'$'}/.test(c)) continue;
                if (/(^|[-_])[0-9]{4,}(${'$'}|[-_])/.test(c)) continue;
                if (/^(active|open|show|hidden|hover|focus|selected|loaded|playing|visible|in|out|expanded|collapsed)${'$'}/i.test(c)) continue;
                if (out.indexOf(c) < 0) out.push(c);
              }
            } catch(e) {}
            return out;
          }
          function partFor(el) {
            var tag = (el.tagName || 'div').toLowerCase();
            var id = el.getAttribute && el.getAttribute('id');
            if (id && /^[A-Za-z_][\w-]*${'$'}/.test(id)) {
              var byId = '#' + id;
              try { if (document.querySelectorAll(byId).length === 1) return byId; } catch(e) {}
            }
            var cls = stableClasses(el);
            return tag + (cls.length ? '.' + cls.join('.') : '');
          }
          function withNth(el, part) {
            try {
              var p = el.parentElement;
              if (!p) return part;
              var sibs = p.children || [];
              var same = 0, idx = 0;
              var tag = (el.tagName || '').toLowerCase();
              for (var i = 0; i < sibs.length; i++) {
                if ((sibs[i].tagName || '').toLowerCase() === tag) {
                  same++;
                  if (sibs[i] === el) idx = same;
                }
              }
              if (same > 1) return part + ':nth-of-type(' + idx + ')';
            } catch(e) {}
            return part;
          }
          function isUnique(sel, el) {
            try { var l = document.querySelectorAll(sel); return l.length === 1 && l[0] === el; } catch(e) { return false; }
          }
          function uniqueSelector(el) {
            if (!el || el.nodeType !== 1) return '';
            var id = el.getAttribute && el.getAttribute('id');
            if (id && /^[A-Za-z_][\w-]*${'$'}/.test(id)) {
              var s = '#' + id;
              if (isUnique(s, el)) return s;
            }
            var cls = stableClasses(el);
            var tag = (el.tagName || 'div').toLowerCase();
            if (cls.length) {
              var cs = tag + '.' + cls.join('.');
              if (isUnique(cs, el)) return cs;
              var cs2 = '.' + cls.join('.');
              if (isUnique(cs2, el)) return cs2;
            }
            var parts = [];
            var cur = el;
            var depth = 0;
            while (cur && cur.nodeType === 1 && cur !== document.documentElement && depth < 7) {
              var p = partFor(cur);
              if (cur !== el || !isUnique(p, cur)) p = withNth(cur, p);
              parts.unshift(p);
              var candidate = parts.join(' > ');
              if (isUnique(candidate, el)) return candidate;
              cur = cur.parentElement;
              depth++;
            }
            return parts.join(' > ');
          }
          function parentBlockSelector(el) {
            try {
              if (!el || !el.parentElement) return '';
              var p = el.parentElement;
              if (p === document.body || p === document.documentElement) return '';
              return uniqueSelector(p);
            } catch(e) { return ''; }
          }
          function describe(el) {
            try {
              var tag = (el.tagName || 'div').toLowerCase();
              var r = el.getBoundingClientRect ? el.getBoundingClientRect() : { width: 0, height: 0 };
              var txt = (el.getAttribute && (el.getAttribute('aria-label') || el.getAttribute('alt') || el.getAttribute('title'))) || (el.innerText || el.textContent || '');
              txt = String(txt).replace(/\s+/g, ' ').trim().slice(0, 60);
              var s = tag + ' · ' + Math.round(r.width) + '×' + Math.round(r.height);
              if (txt) s += ' · ' + txt;
              return s;
            } catch(e) { return 'element'; }
          }
          function pointOf(e) {
            try {
              if (e.touches && e.touches.length) return { x: e.touches[0].clientX, y: e.touches[0].clientY };
              if (e.changedTouches && e.changedTouches.length) return { x: e.changedTouches[0].clientX, y: e.changedTouches[0].clientY };
              if (typeof e.clientX === 'number') return { x: e.clientX, y: e.clientY };
            } catch(err) {}
            return null;
          }
          function pick(x, y, fallbackTarget) {
            var now = Date.now();
            if (now - lastPickAt < 300) return;
            lastPickAt = now;
            var stack = [];
            try {
              stack = (typeof x === 'number' && typeof y === 'number' && document.elementsFromPoint) ? document.elementsFromPoint(x, y) : [];
            } catch(e) { stack = []; }
            if (!stack.length && typeof x === 'number' && typeof y === 'number') {
              try { var ep = document.elementFromPoint(x, y); if (ep) stack = [ep]; } catch(e) {}
            }
            if (!stack.length && fallbackTarget) stack = [fallbackTarget];
            var hit = null;
            for (var i = 0; i < stack.length; i++) {
              var el = stack[i];
              if (!el || el.nodeType !== 1) continue;
              if (el.__bbAdTarget) { hit = el.__bbAdTarget; break; }
              if (isOurs(el)) continue;
              hit = el;
              break;
            }
            if (!hit && fallbackTarget && !isOurs(fallbackTarget)) hit = fallbackTarget;
            if (!hit || hit === document.body || hit === document.documentElement) return;
            var bestEl = hit;
            var bestScore = 0;
            var bestReasons = [];
            function consider(el) {
              if (!el || el.nodeType !== 1) return;
              if (el === document.body || el === document.documentElement) return;
              if (isOurs(el)) return;
              var info = scoreOf(el);
              if (info.score >= 5 && info.score >= bestScore) {
                bestScore = info.score;
                bestEl = el;
                bestReasons = info.reasons;
              }
            }
            consider(hit);
            for (var j = 0; j < stack.length && j < 12; j++) {
              var sEl = stack[j];
              if (!sEl || typeof sEl.nodeType !== 'number') continue;
              if (sEl.__bbAdTarget) continue;
              if (isOurs(sEl)) continue;
              consider(sEl);
            }
            var anc = hit;
            for (var d = 0; anc && anc.nodeType === 1 && d < 7; d++, anc = anc.parentElement) {
              consider(anc);
            }
            pickedEl = bestEl;
            ensureOverlay();
            drawBox();
            var label = describe(bestEl);
            if (bestScore >= 5 && bestReasons.length) {
              try { label += ' · ' + bestReasons.join(', '); } catch(e) {}
            }
            try {
              if (chipEl) {
                chipEl.textContent = 'Selected: ' + label;
                chipEl.style.display = 'block';
              }
            } catch(e) {}
            var sel = uniqueSelector(bestEl);
            var parentSel = parentBlockSelector(bestEl);
            if (sel && window.BBAdMark) {
              try { window.BBAdMark.onPicked(sel, label, parentSel); } catch(e) {}
            }
          }
          function schedulePick(x, y, target) {
            setTimeout(function(){ pick(x, y, target); }, 0);
          }
          function onDown(e) {
            var p = pointOf(e);
            if (p) { downX = p.x; downY = p.y; moved = false; downAt = Date.now(); }
            try { e.stopPropagation(); } catch(err) {}
            try { if (e.stopImmediatePropagation) e.stopImmediatePropagation(); } catch(err) {}
          }
          function onMove(e) {
            var p = pointOf(e);
            if (p && (Math.abs(p.x - downX) > 10 || Math.abs(p.y - downY) > 10)) moved = true;
            try { e.stopPropagation(); } catch(err) {}
            try { if (e.stopImmediatePropagation) e.stopImmediatePropagation(); } catch(err) {}
          }
          function onUp(e) {
            var p = pointOf(e);
            try { e.preventDefault(); } catch(err) {}
            try { e.stopPropagation(); } catch(err) {}
            try { if (e.stopImmediatePropagation) e.stopImmediatePropagation(); } catch(err) {}
            if (moved) return;
            if (Date.now() - downAt > 1200) return;
            schedulePick(p ? p.x : null, p ? p.y : null, e.target || null);
          }
          function onClickBlock(e) {
            try { e.preventDefault(); } catch(err) {}
            try { e.stopPropagation(); } catch(err) {}
            try { if (e.stopImmediatePropagation) e.stopImmediatePropagation(); } catch(err) {}
          }
          function clearHints() {
            try { if (hintLayer) hintLayer.textContent = ''; } catch(e) {}
          }
          function refreshHints() {
            if (window.__bbAdPickDone || guidesHidden) return;
            try {
              ensureOverlay();
              if (!hintLayer) return;
              hintLayer.style.display = 'block';
              var iw = viewW(), ih = viewH(), total = Math.max(1, iw * ih);
              var all = document.querySelectorAll('body *');
              var cands = [];
              for (var i = 0; i < all.length && i < 3500; i++) {
                var el = all[i];
                if (!el || el.nodeType !== 1) continue;
                if (isOurs(el)) continue;
                var tag = (el.tagName || '').toUpperCase();
                if (tag === 'SCRIPT' || tag === 'STYLE' || tag === 'LINK' || tag === 'META' || tag === 'VIDEO' || tag === 'AUDIO' || tag === 'MAIN' || tag === 'ARTICLE') continue;
                var idc = ((el.id || '') + ' ' + classStr(el)).trim();
                var quick = !!(idc && AD_ATTR_RE.test(idc)) || tag === 'IFRAME' || tag === 'INS';
                if (!quick) {
                  try { var cs0 = getComputedStyle(el); if (cs0 && (cs0.position === 'fixed' || cs0.position === 'sticky')) quick = true; } catch(e) {}
                }
                if (!quick) continue;
                var info = scoreOf(el);
                if (info.score < 5) continue;
                var r = el.getBoundingClientRect ? el.getBoundingClientRect() : null;
                if (!r || r.width < 12 || r.height < 12) continue;
                var vw = Math.max(0, Math.min(r.right, iw) - Math.max(r.left, 0));
                var vh = Math.max(0, Math.min(r.bottom, ih) - Math.max(r.top, 0));
                if (vw * vh < 350) continue;
                cands.push({ el: el, score: info.score, area: vw * vh, r: { left: r.left, top: r.top, right: r.right, bottom: r.bottom }, tag: tag });
              }
              cands.sort(function(a, b) { return (b.area - a.area) || (b.score - a.score); });
              var picked = [];
              for (var c = 0; c < cands.length && picked.length < 8; c++) {
                var cand = cands[c];
                var dup = false;
                for (var d = 0; d < picked.length; d++) {
                  try { if (picked[d].el.contains(cand.el) || cand.el.contains(picked[d].el)) { dup = true; break; } } catch(e) {}
                }
                if (!dup) picked.push(cand);
              }
              var frag = document.createDocumentFragment();
              for (var k = 0; k < picked.length; k++) {
                var it = picked[k];
                var rr = it.r;
                var left = Math.max(0, rr.left);
                var top = Math.max(0, rr.top);
                var right = Math.min(iw, rr.right);
                var bottom = Math.min(ih, rr.bottom);
                if (right - left < 8 || bottom - top < 8) continue;
                var hb = document.createElement('div');
                hb.className = '__cryndal_ad_hint_box';
                hb.style.cssText = 'position:fixed;pointer-events:none;z-index:2147483644;border:2px dashed #f59e0b;background:rgba(245,158,11,0.09);box-sizing:border-box;border-radius:4px;left:' + left + 'px;top:' + top + 'px;width:' + (right - left) + 'px;height:' + (bottom - top) + 'px;';
                var lbl = document.createElement('div');
                lbl.style.cssText = 'position:absolute;left:0;top:0;background:#f59e0b;color:#111;font:700 9px/1.2 system-ui,-apple-system,sans-serif;padding:2px 5px;border-radius:0 0 4px 0;pointer-events:none;';
                lbl.textContent = 'AD?';
                hb.appendChild(lbl);
                frag.appendChild(hb);
                if (it.tag === 'IFRAME') {
                  var sh = document.createElement('div');
                  sh.className = '__cryndal_ad_hint_shield';
                  sh.style.cssText = 'position:fixed;pointer-events:auto;z-index:2147483645;background:transparent;left:' + left + 'px;top:' + top + 'px;width:' + (right - left) + 'px;height:' + (bottom - top) + 'px;';
                  sh.__bbAdTarget = it.el;
                  frag.appendChild(sh);
                }
              }
              hintLayer.textContent = '';
              hintLayer.appendChild(frag);
            } catch(e) {}
          }
          function scheduleHints() {
            if (hintPending) return;
            hintPending = true;
            setTimeout(function(){ hintPending = false; refreshHints(); }, 150);
          }
          var opts = { capture: true, passive: false };
          window.addEventListener('pointerdown', onDown, opts);
          window.addEventListener('pointermove', onMove, opts);
          window.addEventListener('pointerup', onUp, opts);
          window.addEventListener('touchstart', onDown, opts);
          window.addEventListener('touchmove', onMove, opts);
          window.addEventListener('touchend', onUp, opts);
          window.addEventListener('mousedown', onDown, opts);
          window.addEventListener('mousemove', onMove, opts);
          window.addEventListener('mouseup', onUp, opts);
          window.addEventListener('click', onClickBlock, opts);
          window.addEventListener('dblclick', onClickBlock, opts);
          window.addEventListener('auxclick', onClickBlock, opts);
          window.addEventListener('contextmenu', onClickBlock, opts);
          window.addEventListener('scroll', scheduleHints, true);
          window.addEventListener('resize', scheduleHints, true);
          window.__bbAdPickDone = false;
          ensureOverlay();
          refreshHints();
          hintTimer = setInterval(function(){
            if (!window.__bbAdPickDone && !document.hidden) refreshHints();
          }, 2400);
          window.__bbAdPick = {
            destroy: function() {
              try {
                window.removeEventListener('pointerdown', onDown, opts);
                window.removeEventListener('pointermove', onMove, opts);
                window.removeEventListener('pointerup', onUp, opts);
                window.removeEventListener('touchstart', onDown, opts);
                window.removeEventListener('touchmove', onMove, opts);
                window.removeEventListener('touchend', onUp, opts);
                window.removeEventListener('mousedown', onDown, opts);
                window.removeEventListener('mousemove', onMove, opts);
                window.removeEventListener('mouseup', onUp, opts);
                window.removeEventListener('click', onClickBlock, opts);
                window.removeEventListener('dblclick', onClickBlock, opts);
                window.removeEventListener('auxclick', onClickBlock, opts);
                window.removeEventListener('contextmenu', onClickBlock, opts);
                window.removeEventListener('scroll', scheduleHints, true);
                window.removeEventListener('resize', scheduleHints, true);
                if (hintTimer) { clearInterval(hintTimer); hintTimer = null; }
              } catch(e) {}
              hideOverlays();
              try { if (boxEl && boxEl.parentNode) boxEl.parentNode.removeChild(boxEl); } catch(e) {}
              try { if (chipEl && chipEl.parentNode) chipEl.parentNode.removeChild(chipEl); } catch(e) {}
              try { if (hintLayer && hintLayer.parentNode) hintLayer.parentNode.removeChild(hintLayer); } catch(e) {}
              boxEl = null; chipEl = null; hintLayer = null; pickedEl = null;
            },
            repick: function() {
              window.__bbAdPickDone = false;
              pickedEl = null;
              lastPickAt = 0;
              hideOverlays();
              refreshHints();
            },
            refresh: function() { refreshHints(); },
            hideGuides: function() {
              guidesHidden = true;
              clearHints();
              hideOverlays();
              try { if (hintLayer) hintLayer.style.display = 'none'; } catch(e) {}
            },
            showGuides: function() {
              guidesHidden = false;
              try { if (hintLayer) hintLayer.style.display = 'block'; } catch(e) {}
              refreshHints();
            }
          };
        })();
    """.trimIndent()

    fun startMarkAsAd() {
        val wv = activeWebView()
        val u = activeHolder()?.url ?: wv?.url
        if (wv == null || !isRealPage(u)) {
            _toastEvents.tryEmit(Lang.t("আগে কোনো পেজ খুলুন"))
            return
        }
        _markAdActive.value = true
        _pendingAdRule.value = null
        _lastBlockedAdRule.value = null
        _adPreviewActive.value = false
        wv.evaluateJavascript(adPickJs, null)
    }

    fun pickAdAgain() {
        val wv = activeWebView() ?: return
        _pendingAdRule.value = null
        _adPreviewActive.value = false
        wv.evaluateJavascript(
            "(function(){try{var s=document.getElementById('__cryndal_ad_preview');if(s&&s.parentNode)s.parentNode.removeChild(s);}catch(e){}if(window.__bbAdPick){window.__bbAdPick.repick();}else{window.__bbAdPickDone=false;}})();",
            null
        )
    }

    private fun previewClearJs(): String =
        "(function(){try{var s=document.getElementById('__cryndal_ad_preview');if(s&&s.parentNode)s.parentNode.removeChild(s);if(window.__bbAdPick&&window.__bbAdPick.showGuides)window.__bbAdPick.showGuides();}catch(e){}})();"

    private fun clearAdPreview(view: WebView? = activeWebView()) {
        _adPreviewActive.value = false
        try {
            view?.evaluateJavascript(previewClearJs(), null)
        } catch (_: Exception) {
        }
    }

    fun previewPendingAd() {
        val rule = _pendingAdRule.value ?: return
        val wv = activeWebView() ?: return
        if (_adPreviewActive.value) {
            clearAdPreview(wv)
            return
        }
        val sel = rule.selector.trim()
        if (sel.isEmpty()) return
        _adPreviewActive.value = true
        val css = JSONObject.quote(sel + "{display:none !important;}")
        val js = "(function(){try{var s=document.getElementById('__cryndal_ad_preview');if(!s){s=document.createElement('style');s.id='__cryndal_ad_preview';(document.head||document.documentElement).appendChild(s);}s.textContent=$css;if(window.__bbAdPick&&window.__bbAdPick.hideGuides)window.__bbAdPick.hideGuides();}catch(e){}})();"
        wv.evaluateJavascript(js, null)
    }

    fun stopMarkAsAd() {
        _markAdActive.value = false
        _pendingAdRule.value = null
        _adPreviewActive.value = false
        activeWebView()?.evaluateJavascript(
            "(function(){try{var s=document.getElementById('__cryndal_ad_preview');if(s&&s.parentNode)s.parentNode.removeChild(s);if(window.__bbAdPick){window.__bbAdPick.destroy();}window.__bbAdPick=null;window.__bbAdPickDone=false;}catch(e){}})();",
            null
        )
    }

    fun confirmPendingAdRule(useParent: Boolean = false) {
        val rule = _pendingAdRule.value ?: return
        val sel = (if (useParent && rule.parentSelector.isNotBlank()) rule.parentSelector else rule.selector).trim()
        if (sel.isEmpty()) return
        val host = adRuleHost(rule.host) ?: rule.host
        val rules = loadAdRulesForHost(host).toMutableList()
        val added = !rules.contains(sel)
        if (added) rules.add(sel)
        saveAdRulesForHost(host, rules)
        _lastBlockedAdRule.value = AdRuleCandidate(host, sel, rule.label, rule.parentSelector)
        _pendingAdRule.value = null
        _adPreviewActive.value = false
        _toastEvents.tryEmit(Lang.t("Ad hidden on this site"))
        applyAdRulesToActivePage()
        if (_markAdActive.value) {
            // Stay in picking mode so the next ad can be blocked right away.
            try {
                activeWebView()?.evaluateJavascript(
                    "(function(){try{var p=document.getElementById('__cryndal_ad_preview');if(p&&p.parentNode)p.parentNode.removeChild(p);if(window.__bbAdPick){if(window.__bbAdPick.showGuides)window.__bbAdPick.showGuides();if(window.__bbAdPick.repick)window.__bbAdPick.repick();}}catch(e){}})();",
                    null
                )
            } catch (_: Exception) {
            }
        } else {
            stopMarkAsAd()
        }
    }

    fun undoLastBlockedAdRule() {
        val last = _lastBlockedAdRule.value ?: return
        val host = adRuleHost(last.host) ?: return
        val rules = loadAdRulesForHost(host).filterNot { it == last.selector }
        saveAdRulesForHost(host, rules)
        _lastBlockedAdRule.value = null
        applyAdRulesToActivePage()
        _toastEvents.tryEmit(Lang.t("Ad rule removed"))
    }

    fun dismissAdRuleUndo() {
        _lastBlockedAdRule.value = null
    }

    fun blockSelectorOnCurrentPage(rawSelector: String): String {
        val sel = rawSelector.trim()
        if (sel.isEmpty()) return "ERROR: selector is empty"
        val wv = activeWebView() ?: return "ERROR: no active page"
        val url = activeHolder()?.url ?: wv.url.orEmpty()
        val host = adRuleHostFromUrl(url) ?: return "ERROR: current page has no host"
        val rules = loadAdRulesForHost(host).toMutableList()
        if (!rules.contains(sel)) rules.add(sel)
        saveAdRulesForHost(host, rules)
        injectCustomAdRules(wv, url)
        _lastBlockedAdRule.value = AdRuleCandidate(host, sel)
        return "Blocked '$sel' on $host. Total rules for this site: ${rules.size}."
    }

    fun listAdRulesForCurrentPage(): List<String> {
        val url = activeHolder()?.url ?: activeWebView()?.url.orEmpty()
        val host = adRuleHostFromUrl(url) ?: return emptyList()
        return loadAdRulesForHost(host)
    }

    fun clearAdRulesForCurrentPage(): String {
        val wv = activeWebView() ?: return "ERROR: no active page"
        val url = activeHolder()?.url ?: wv.url.orEmpty()
        val host = adRuleHostFromUrl(url) ?: return "ERROR: current page has no host"
        val existing = loadAdRulesForHost(host)
        saveAdRulesForHost(host, emptyList())
        try {
            for (key in prefs.all.keys.toList()) {
                if (!key.startsWith("ad_rules_")) continue
                val kHost = adRuleHost(key.removePrefix("ad_rules_")) ?: continue
                if (kHost == host || host.endsWith(".$kHost") || kHost.endsWith(".$host")) {
                    prefs.edit().remove(key).apply()
                }
            }
        } catch (_: Exception) {
        }
        injectCustomAdRules(wv, url)
        _lastBlockedAdRule.value = null
        return "Removed ${existing.size} ad rule(s) for $host."
    }

    private fun injectCustomAdRules(view: WebView, url: String) {
        val host = adRuleHostFromUrl(url) ?: adRuleHostFromUrl(view.url) ?: return
        val selectors = loadAdRulesForHost(host)
        try {
            view.evaluateJavascript(adCssInjectionJs(selectors), null)
        } catch (_: Exception) {
        }
    }

    fun setTextSizeDialog(visible: Boolean) {
        _textSizeDialog.value = visible
    }

    fun setTextZoom(percent: Int) {
        val clamped = percent.coerceIn(50, 200)
        _textZoom.value = clamped
        prefs.edit().putInt("zoom", clamped).apply()
        holders.forEach { h ->
            h.webView?.settings?.textZoom = clamped
        }
    }

    fun setClearDataDialog(visible: Boolean) {
        _clearDataDialog.value = visible
    }

    fun clearSelectedData(
        history: Boolean,
        cookiesAndCache: Boolean,
        bookmarks: Boolean,
        savedPages: Boolean,
        customAdRules: Boolean
    ) {
        if (history) clearHistory()
        if (bookmarks) {
            _bookmarks.value = emptyList()
            savePageList("bookmarks", emptyList())
        }
        if (cookiesAndCache) {
            try {
                CookieManager.getInstance().removeAllCookies(null)
                CookieManager.getInstance().flush()
                WebStorage.getInstance().deleteAllData()
                activeWebView()?.clearCache(true)
            } catch (_: Exception) {
            }
        }
        if (savedPages) {
            _savedPages.value.forEach { try { File(it.filePath).delete() } catch (_: Exception) {} }
            saveSavedPages(emptyList())
        }
        if (customAdRules) {
            val edit = prefs.edit()
            prefs.all.keys.filter { it.startsWith("ad_rules_") }.forEach { edit.remove(it) }
            edit.apply()
        }
        _clearDataDialog.value = false
        _toastEvents.tryEmit(Lang.t("মুছে ফেলা হয়েছে"))
    }

    fun setCustomizeMenuDialog(visible: Boolean) {
        _customizeMenuDialog.value = visible
    }

    private fun loadMenuConfig(): List<MenuConfigItem> {
        val defaults = MenuActionId.entries.map { MenuConfigItem(it, true) }
        val rawV2 = prefs.getString("menu_config_v2", null)
        if (rawV2 != null) {
            return parseMenuConfig(rawV2, defaults)
        }
        val rawV1 = prefs.getString("menu_config_v1", null) ?: return defaults
        // Promote AI_ASSISTANT to the very front on migration so existing users see it on Page 1.
        val migrated = parseMenuConfig(rawV1, defaults)
            .filter { it.id != MenuActionId.AI_ASSISTANT }
            .toMutableList()
        val aiItem = parseMenuConfig(rawV1, defaults)
            .firstOrNull { it.id == MenuActionId.AI_ASSISTANT }
            ?: MenuConfigItem(MenuActionId.AI_ASSISTANT, true)
        migrated.add(0, aiItem.copy(visible = true))
        saveMenuConfig(migrated)
        return migrated
    }

    private fun parseMenuConfig(raw: String, defaults: List<MenuConfigItem>): List<MenuConfigItem> {
        return try {
            val arr = JSONArray(raw)
            val out = mutableListOf<MenuConfigItem>()
            val seen = HashSet<MenuActionId>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = MenuActionId.entries.firstOrNull { it.name == o.optString("id") } ?: continue
                if (seen.add(id)) {
                    out.add(MenuConfigItem(id, o.optBoolean("v", true)))
                }
            }
            defaults.forEach { d -> if (d.id !in seen) out.add(d) }
            out
        } catch (_: Exception) {
            defaults
        }
    }

    fun saveMenuConfig(items: List<MenuConfigItem>) {
        val arr = JSONArray()
        items.forEach {
            arr.put(JSONObject().apply {
                put("id", it.id.name)
                put("v", it.visible)
            })
        }
        prefs.edit().putString("menu_config_v2", arr.toString()).apply()
        _menuItems.value = items
    }

    fun resetMenuConfig() {
        prefs.edit().remove("menu_config_v2").remove("menu_config_v1").apply()
        _menuItems.value = MenuActionId.entries.map { MenuConfigItem(it, true) }
    }

    // ---- Extensions & Userscripts ----

    fun refreshExtensionsState() {
        ExtensionsEngine.reload(appCtx)
        _activeExtensionsCount.value = ExtensionsEngine.activeCount(appCtx)
    }

    fun promptInstallUserScript(scriptUrl: String) {
        viewModelScope.launch(Dispatchers.IO) {
            var conn: HttpURLConnection? = null
            try {
                conn = (URL(scriptUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 10000
                    readTimeout = 12000
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", uaMobile.ifBlank { "CryndalBrowser/3.0" })
                }
                if (conn.responseCode !in 200..299) {
                    _toastEvents.tryEmit(Lang.t("লিংক থেকে স্ক্রিপ্ট আনা যায়নি"))
                    return@launch
                }
                val raw = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val parsed = ExtensionsEngine.parseUserScript(raw, scriptUrl)
                _pendingScriptInstall.value = PendingScriptInstall(
                    sourceUrl = scriptUrl,
                    rawCode = raw,
                    parsed = parsed
                )
            } catch (_: Exception) {
                _toastEvents.tryEmit(Lang.t("লিংক থেকে স্ক্রিপ্ট আনা যায়নি"))
            } finally {
                conn?.disconnect()
            }
        }
    }

    fun confirmPendingUserScriptInstall() {
        val pending = _pendingScriptInstall.value ?: return
        _pendingScriptInstall.value = null
        ExtensionsEngine.addOrUpdateUserScript(appCtx, pending.parsed)
        _activeExtensionsCount.value = ExtensionsEngine.activeCount(appCtx)
        _toastEvents.tryEmit("${Lang.t("ইনস্টল হয়েছে")}: ${pending.parsed.name}")
        val wv = activeWebView()
        val url = wv?.url.orEmpty()
        if (wv != null && isRealPage(url) && prefs.getBoolean("js", true)) {
            ExtensionsEngine.injectForPhase(appCtx, wv, url, pending.parsed.runAt)
        }
    }

    fun dismissPendingUserScriptInstall() {
        _pendingScriptInstall.value = null
    }

    // ---- Autofill & Vault ----

    private fun checkAutofillOnPage(web: WebView, url: String) {
        val host = Creds.hostOf(url) ?: return
        if (host == lastAutoHost) return
        val entry = Creds.find(appCtx, host) ?: return
        web.evaluateJavascript(Autofill.loginQuery()) { res ->
            if (res?.contains("1") == true) {
                lastAutoHost = host
                _autofillPrompt.value = AutofillPrompt(entry.host, entry.user, entry.pass)
            }
        }
    }

    fun applyAutofill(prompt: AutofillPrompt) {
        val wv = activeWebView() ?: return
        wv.evaluateJavascript(Autofill.fillScript(prompt.user, prompt.pass)) { res ->
            if (res?.contains("ok") == true) {
                _toastEvents.tryEmit(Lang.t("পাসওয়ার্ড বসানো হয়েছে"))
            } else if (res?.contains("user") == true) {
                _toastEvents.tryEmit(Lang.t("ইউজারনেম বসানো হয়েছে"))
            }
        }
        _autofillPrompt.value = null
    }

    fun dismissAutofill() {
        _autofillPrompt.value = null
    }

    fun resolveSaveCredPrompt(save: Boolean) {
        val p = _saveCredPrompt.value ?: return
        _saveCredPrompt.value = null
        if (save) {
            Creds.save(appCtx, p.host, p.user, p.pass)
            _toastEvents.tryEmit(Lang.t("পাসওয়ার্ড সেভ হয়েছে"))
        }
    }

    // ---- Media, YouTube & Downloads ----

    fun requestDownloadMedia() {
        val wv = activeWebView() ?: return
        val holderUrl = activeHolder()?.url.orEmpty()
        val liveUrl = wv.url.orEmpty()
        if (Tube.isYouTube(holderUrl) || Tube.isYouTube(liveUrl)) {
            startYouTubeDownload(liveUrl.ifEmpty { holderUrl })
            return
        }
        val netItems = synchronized(tabNetworkLogs) {
            tabNetworkLogs[_activeTabId.value]?.toList().orEmpty()
        }
        _toastEvents.tryEmit(Lang.t("ছবি, ভিডিও ও অডিও খোঁজা হচ্ছে…"))
        wv.evaluateJavascript(MediaFinder.JS) { value ->
            val seen = LinkedHashSet<String>()
            val list = mutableListOf<MediaCandidate>()
            for (u in sniffedList(wv)) {
                val k = MediaFinder.classifyUrl(u) ?: "video"
                if (seen.add(u)) {
                    list.add(MediaCandidate(u, k, prettyUrl(u), ""))
                }
            }
            for (m in MediaFinder.parse(value)) {
                if (seen.add(m.url)) list.add(m)
            }
            for (n in netItems) {
                if (n.blocked) continue
                val k = MediaFinder.classifyUrl(n.url) ?: continue
                if (seen.add(n.url)) {
                    list.add(MediaCandidate(n.url, k, prettyUrl(n.url), ""))
                }
            }
            _mediaPicker.value = list
        }
    }

    fun downloadMediaCandidate(item: MediaCandidate) {
        askDownload(item.url, uaMobile, null, mediaMime(item.url, item.kind), 0L)
    }

    fun playInPlayer() {
        if (!prefs.getBoolean("video_player", true)) return
        val wv = activeWebView() ?: return
        wv.evaluateJavascript(MediaFinder.JS) { value ->
            val seen = LinkedHashSet<String>()
            val vids = mutableListOf<MediaCandidate>()
            for (u in sniffedList(wv)) {
                if (isLikelyAdMediaUrl(u)) continue
                val k = MediaFinder.classifyUrl(u) ?: "video"
                if ((k == "video" || k == "stream") && seen.add(u)) {
                    vids.add(MediaCandidate(u, k, prettyUrl(u), ""))
                }
            }
            for (m in MediaFinder.parse(value)) {
                if (isLikelyAdMediaUrl(m.url)) continue
                if ((m.kind == "video" || m.kind == "stream") && seen.add(m.url)) {
                    vids.add(m)
                }
            }
            if (vids.isEmpty()) {
                _toastEvents.tryEmit(Lang.t("এই পেজে ভিডিও পাওয়া যায়নি"))
            } else if (vids.size == 1) {
                openPlayer(vids[0].url, null)
            } else {
                _videoPlayerPicker.value = vids
            }
        }
    }

    fun grabVideoManually() {
        if (!prefs.getBoolean("video_player", true)) return
        val wv = activeWebView() ?: return
        val u = activeHolder()?.url ?: wv.url.orEmpty()
        if (!isRealPage(u)) {
            _toastEvents.tryEmit(Lang.t("এই পেজে ভিডিও পাওয়া যায়নি"))
            return
        }
        injectPlayer(wv)
        wv.evaluateJavascript(
            "(function(){try{if(window.__bbGrabVideo)return window.__bbGrabVideo()===true;return false;}catch(e){return false;}})();"
        ) { raw ->
            val opened = raw == "true"
            if (!opened) playInPlayer()
        }
    }

    fun openPlayer(
        url: String,
        title: String?,
        audioUrl: String = "",
        customAgent: String? = null,
        origin: String = "",
        referer: String = "",
        cookie: String = "",
        headers: Map<String, String> = emptyMap(),
        streamKind: String = ""
    ) {
        val remote = url.startsWith("http://") || url.startsWith("https://")
        val local = url.startsWith("content://") || url.startsWith("file://")
        if (!remote && !local) return
        val now = System.currentTimeMillis()
        if (url == lastPlayerOpenUrl && now - lastPlayerOpenAt < 1200L) return
        lastPlayerOpenUrl = url
        lastPlayerOpenAt = now
        val meta = if (remote) {
            sniffedMeta(activeWebView(), url) ?: sniffedMeta(activeWebView(), url.substringBefore('#'))
        } else null
        val pageUrl = activeHolder()?.url.orEmpty()
        val ref = if (remote) {
            referer.ifBlank { meta?.referer.orEmpty() }.ifBlank { pageUrl }.ifBlank { url }
        } else ""
        val ck = if (remote) cookie.ifBlank { cookiesForPlayer(url, ref) } else ""
        val name = title?.takeIf { it.isNotBlank() } ?: activeHolder()?.title.orEmpty()
        val pageAgent = try {
            activeWebView()?.settings?.userAgentString
        } catch (_: Exception) {
            null
        }
        val rawAgent = customAgent?.takeIf { it.isNotBlank() }
            ?: meta?.userAgent?.takeIf { it.isNotBlank() }
            ?: pageAgent?.takeIf { it.isNotBlank() }
            ?: uaMobile
        // cleanWebViewUserAgent strips "; wv)" and "Version/x.y"; Cloudflare-fronted
        // media CDNs answer 403 to that Chrome-looking UA from ExoPlayer/HttpURLConnection.
        // Keep the real WebView UA when the default cleaned mobile UA would be sent.
        val agent = if (rawAgent == uaMobile && uaWebView.isNotBlank()) uaWebView else rawAgent
        val org = origin.ifBlank { meta?.origin.orEmpty() }.ifBlank {
            if (remote) originOfUrl(ref) else ""
        }
        val kind = streamKind.lowercase(Locale.US)
            .ifBlank { meta?.kind.orEmpty().lowercase(Locale.US) }
            .ifBlank { if (remote) mediaKindFromUrl(url) else "" }
        val metaMime = meta?.mime.orEmpty().substringBefore(';').trim()
        val hintMime = when {
            kind == "hls" -> "application/vnd.apple.mpegurl"
            kind == "dash" -> "application/dash+xml"
            kind == "stream" -> {
                val low = url.lowercase(Locale.US)
                if ("dash" in low || ".mpd" in low || "mpd" in low) "application/dash+xml"
                else "application/vnd.apple.mpegurl"
            }
            metaMime.isNotEmpty() && !metaMime.endsWith("/*") && metaMime != "application/octet-stream" -> metaMime
            else -> ""
        }
        _popupPlayer.value = PlayerLaunchRequest(
            url = url,
            title = name,
            cookie = ck,
            referer = ref,
            agent = agent,
            audioUrl = audioUrl,
            origin = org,
            mime = hintMime,
            headers = meta?.headers.orEmpty() + headers
        )
    }

    private fun originOfUrl(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        return try {
            val uri = Uri.parse(raw)
            val scheme = uri.scheme?.lowercase(Locale.US) ?: return ""
            val rawHost = uri.host ?: return ""
            val host = if (':' in rawHost && !rawHost.startsWith("[")) "[$rawHost]" else rawHost
            val port = uri.port
            if (port > 0 && !((scheme == "http" && port == 80) || (scheme == "https" && port == 443))) {
                "$scheme://$host:$port"
            } else {
                "$scheme://$host"
            }
        } catch (_: Exception) {
            ""
        }
    }

    private fun cookiesForPlayer(mediaUrl: String, referer: String): String {
        return try {
            val cm = CookieManager.getInstance()
            val pairs = LinkedHashMap<String, String>()
            fun addCookies(raw: String) {
                for (part in raw.split(';')) {
                    val t = part.trim()
                    val eq = t.indexOf('=')
                    if (eq > 0) {
                        val k = t.substring(0, eq).trim()
                        if (k.isNotEmpty() && !pairs.containsKey(k)) {
                            pairs[k] = t.substring(eq + 1).trim()
                        }
                    }
                }
            }
            addCookies(cm.getCookie(mediaUrl).orEmpty())
            if (referer.startsWith("http://") || referer.startsWith("https://")) {
                addCookies(cm.getCookie(referer).orEmpty())
            }
            pairs.entries.joinToString("; ") { "${it.key}=${it.value}" }
        } catch (_: Exception) {
            ""
        }
    }

    fun closePopupPlayer() {
        _popupPlayer.value = null
    }

    fun expandPopupPlayer(positionMs: Long) {
        val req = _popupPlayer.value ?: return
        _popupPlayer.value = null
        _playerEvents.tryEmit(req.copy(startPositionMs = positionMs.coerceAtLeast(0L)))
    }

    private fun launchFullscreenInPlayer(
        wv: WebView,
        tab: TabHolder,
        view: View,
        callback: WebChromeClient.CustomViewCallback?,
        token: Long
    ) {
        fun fallbackToWebFullscreen() {
            if (token != customViewToken) {
                try { callback?.onCustomViewHidden() } catch (_: Exception) {}
                return
            }
            customViewCallback?.onCustomViewHidden()
            customViewCallback = callback
            _fullscreenView.value = view
        }

        fun handOffToPlayer(
            videoUrl: String,
            title: String?,
            audioUrl: String = "",
            customAgent: String? = null
        ) {
            if (token != customViewToken) {
                try { callback?.onCustomViewHidden() } catch (_: Exception) {}
                return
            }
            customViewToken++
            try { callback?.onCustomViewHidden() } catch (_: Exception) {}
            if (customViewCallback === callback) customViewCallback = null
            _fullscreenView.value = null
            try {
                wv.evaluateJavascript(
                    "(function(){try{var mp=document.getElementById('movie_player');if(mp&&mp.pauseVideo)mp.pauseVideo();document.querySelectorAll('video').forEach(function(v){try{v.pause();}catch(e){}});if(document.fullscreenElement&&document.exitFullscreen)document.exitFullscreen();else if(document.webkitFullscreenElement&&document.webkitExitFullscreen)document.webkitExitFullscreen();}catch(e){}})();",
                    null
                )
            } catch (_: Exception) {}
            openPlayer(videoUrl, title, audioUrl = audioUrl, customAgent = customAgent)
        }

        val currentUrl = wv.url ?: tab.url
        if (Tube.isYouTube(currentUrl)) {
            val ytInspectJs = """(function(){try{
                var href=location.href||'';
                var canon=(document.querySelector('link[rel="canonical"]')||{}).href||'';
                var meta=(document.querySelector('meta[itemprop="videoId"]')||{}).content||'';
                var vid='';var title='';var playerJson='';
                var mp=document.getElementById('movie_player');
                var pr=null;
                if(mp&&mp.getPlayerResponse){try{pr=mp.getPlayerResponse();}catch(e){}}
                if((!pr||!pr.streamingData)&&window.ytInitialPlayerResponse){pr=window.ytInitialPlayerResponse;}
                if(pr){
                    if(pr.videoDetails&&pr.videoDetails.videoId)vid=String(pr.videoDetails.videoId);
                    if(pr.videoDetails&&pr.videoDetails.title)title=String(pr.videoDetails.title);
                    if(pr.streamingData){try{playerJson=JSON.stringify(pr);}catch(e){}}
                }
                if(!title){
                    var mt=document.querySelector('meta[name="title"]');
                    title=(mt&&mt.content)||document.title||'';
                }
                return JSON.stringify({href:href,canon:canon,meta:meta,vid:vid,title:title,player:playerJson});
            }catch(e){return '';}})();"""
            wv.evaluateJavascript(ytInspectJs) { raw ->
                var href = currentUrl
                var canon = ""
                var meta = ""
                var vid = ""
                var videoTitle = tab.title
                var playerJson = ""
                try {
                    val decoded = if (raw != null) JSONTokener(raw).nextValue() as? String else null
                    if (!decoded.isNullOrEmpty()) {
                        val o = JSONObject(decoded)
                        href = o.optString("href", href).ifEmpty { href }
                        canon = o.optString("canon", "")
                        meta = o.optString("meta", "")
                        vid = o.optString("vid", "")
                        videoTitle = o.optString("title", videoTitle).replace(" - YouTube", "").trim()
                        playerJson = o.optString("player", "")
                    }
                } catch (_: Exception) {}

                val id = Tube.videoId(href)
                    ?: Tube.videoId(currentUrl)
                    ?: Tube.videoId(canon)
                    ?: vid.takeIf { Tube.isBareId(it) }
                    ?: meta.takeIf { Tube.isBareId(it) }

                viewModelScope.launch {
                    val streams = withContext(Dispatchers.IO) {
                        var found = if (playerJson.isNotEmpty()) Tube.parsePlayerJson(playerJson) else emptyList()
                        if (found.isEmpty() && id != null) {
                            found = withTimeoutOrNull(4500L) { Tube.resolve(id) }.orEmpty()
                        }
                        found
                    }
                    val picked = streams.firstOrNull { it.quality.startsWith("720") }
                        ?: streams.firstOrNull { it.audioUrl.isEmpty() }
                        ?: streams.firstOrNull()
                    if (picked != null && picked.url.startsWith("http")) {
                        handOffToPlayer(
                            videoUrl = picked.url,
                            title = videoTitle.ifBlank { tab.title },
                            audioUrl = picked.audioUrl,
                            customAgent = Tube.uaForUrl(picked.url)
                        )
                    } else {
                        fallbackToWebFullscreen()
                    }
                }
            }
            return
        }

        val fsInspectJs = """(function(){try{
            function direct(u){
                if(!u)return '';
                u=String(u).trim();
                if(/^(blob|data|mediasource|filesystem|about|javascript):/i.test(u))return '';
                try{u=new URL(u,location.href).href;}catch(e){return '';}
                return /^https?:\/\//i.test(u)?u:'';
            }
            function pickFromVideo(v){
                if(!v)return '';
                var attrs=['currentSrc','src'];
                for(var i=0;i<attrs.length;i++){var u=direct(v[attrs[i]]);if(u)return u;}
                var dAttrs=['data-hls','data-mp4','data-video-src','data-src','data-url'];
                for(var j=0;j<dAttrs.length;j++){var d=direct(v.getAttribute&&v.getAttribute(dAttrs[j]));if(d)return d;}
                var ss=v.querySelectorAll?v.querySelectorAll('source'):[];
                for(var k=0;k<ss.length;k++){
                    var su=direct(ss[k].src||(ss[k].getAttribute&&(ss[k].getAttribute('src')||ss[k].getAttribute('data-src'))));
                    if(su)return su;
                }
                return '';
            }
            var vids=[];
            var hasIframe=false;
            function collect(root){
                if(!root)return;
                try{
                    var els=root.querySelectorAll('*');
                    for(var i=0;i<els.length;i++){
                        var el=els[i];
                        var t=(el.tagName||'').toLowerCase();
                        if(t==='video')vids.push(el);
                        if(t==='iframe')hasIframe=true;
                        if(el.shadowRoot)collect(el.shadowRoot);
                    }
                }catch(e){}
            }
            var fs=document.fullscreenElement||document.webkitFullscreenElement;
            if(fs){
                if((fs.tagName||'').toLowerCase()==='video')vids.push(fs);
                if((fs.tagName||'').toLowerCase()==='iframe')hasIframe=true;
                collect(fs);
            }
            collect(document);
            try{
                var iframes=document.querySelectorAll('iframe');
                for(var f=0;f<iframes.length&&f<8;f++){
                    try{if(iframes[f].contentDocument)collect(iframes[f].contentDocument);}catch(e){}
                }
            }catch(e){}
            var bestUrl='';
            for(var i=0;i<vids.length;i++){
                if(!vids[i].paused){bestUrl=pickFromVideo(vids[i]);if(bestUrl)break;}
            }
            if(!bestUrl){
                for(var i=0;i<vids.length;i++){
                    bestUrl=pickFromVideo(vids[i]);if(bestUrl)break;
                }
            }
            var perfUrl='';
            try{
                var entries=performance.getEntriesByType('resource');
                var fb='';
                for(var i=entries.length-1;i>=0;i--){
                    var u=direct(entries[i]&&entries[i].name);
                    if(!u)continue;
                    var low=u.toLowerCase();var path=low.split('?')[0].split('#')[0];
                    if(/\.(ts|m4s|cmfv|cmfa|vtt|srt|jpg|jpeg|png|webp|gif|js|css|json)$/i.test(path))continue;
                    if(/googlevideo\.com\/videoplayback/i.test(low)&&/[?&]range=/i.test(low))continue;
                    if(/\.(m3u8|mpd)$/i.test(path)){perfUrl=u;break;}
                    if(!fb&&(/\.(mp4|m4v|webm|mkv|mov)$/i.test(path)||entries[i].initiatorType==='video'))fb=u;
                }
                if(!perfUrl)perfUrl=fb;
            }catch(e){}
            var metaUrl='';
            var mt=document.querySelector('meta[property="og:video"],meta[property="og:video:url"],meta[property="og:video:secure_url"],meta[name="twitter:player:stream"]');
            if(mt)metaUrl=direct(mt.getAttribute('content')||'');
            return JSON.stringify({
                url:bestUrl,
                perf:perfUrl,
                meta:metaUrl,
                hasMedia:(vids.length>0||hasIframe),
                title:document.title||''
            });
        }catch(e){return '';}})();"""

        wv.evaluateJavascript(fsInspectJs) { raw ->
            if (token != customViewToken) return@evaluateJavascript
            var url = ""
            var perf = ""
            var meta = ""
            var hasMedia = false
            var title = tab.title
            try {
                val decoded = if (raw != null) JSONTokener(raw).nextValue() as? String else null
                if (!decoded.isNullOrEmpty()) {
                    val o = JSONObject(decoded)
                    url = o.optString("url", "")
                    perf = o.optString("perf", "")
                    meta = o.optString("meta", "")
                    hasMedia = o.optBoolean("hasMedia", false)
                    title = o.optString("title", title).ifBlank { tab.title }
                }
            } catch (_: Exception) {}

            val sniffedUrl = sniffedBest(wv).orEmpty()
            val candidate = when {
                url.startsWith("http") -> url
                sniffedUrl.startsWith("http") -> sniffedUrl
                perf.startsWith("http") -> perf
                hasMedia && meta.startsWith("http") -> meta
                else -> ""
            }
            if (candidate.isNotEmpty()) {
                handOffToPlayer(candidate, title)
            } else if (hasMedia) {
                viewModelScope.launch {
                    delay(260L)
                    if (token != customViewToken) return@launch
                    val late = sniffedBest(wv).orEmpty()
                    if (late.startsWith("http")) {
                        handOffToPlayer(late, title)
                    } else {
                        fallbackToWebFullscreen()
                    }
                }
            } else {
                fallbackToWebFullscreen()
            }
        }
    }

    fun startYouTubeDownload(pageUrl: String) {
        val wv = activeWebView()
        if (wv == null) {
            val directId = Tube.videoId(pageUrl)
            if (directId == null) {
                _toastEvents.tryEmit(Lang.t("আগে কোনো ইউটিউব ভিডিও খুলুন"))
                return
            }
            resolveAndShowTubePicker(pageUrl, directId, tubeFileName(), "")
            return
        }

        val inspectJs = """(function(){try{
            var href=location.href||'';
            var canon=(document.querySelector('link[rel="canonical"]')||{}).href||'';
            var meta=(document.querySelector('meta[itemprop="videoId"]')||{}).content||'';
            var vid='';
            var title='';
            var playerJson='';
            var mp=document.getElementById('movie_player');
            var pr=null;
            if(mp&&mp.getPlayerResponse){try{pr=mp.getPlayerResponse();}catch(e){}}
            if((!pr||!pr.streamingData)&&window.ytInitialPlayerResponse){pr=window.ytInitialPlayerResponse;}
            if(pr){
                if(pr.videoDetails&&pr.videoDetails.videoId)vid=String(pr.videoDetails.videoId);
                if(pr.videoDetails&&pr.videoDetails.title)title=String(pr.videoDetails.title);
                if(pr.streamingData){try{playerJson=JSON.stringify(pr);}catch(e){}}
            }
            if(!title){
                var mt=document.querySelector('meta[name="title"]');
                title=(mt&&mt.content)||document.title||'';
            }
            return JSON.stringify({href:href,canon:canon,meta:meta,vid:vid,title:title,player:playerJson});
        }catch(e){return '';}})();"""

        wv.evaluateJavascript(inspectJs) { raw ->
            var href = wv.url.orEmpty().ifEmpty { pageUrl }
            var canon = ""
            var meta = ""
            var vid = ""
            var videoTitle = ""
            var playerJson = ""
            try {
                val decoded = if (raw != null) JSONTokener(raw).nextValue() as? String else null
                if (!decoded.isNullOrEmpty()) {
                    val o = JSONObject(decoded)
                    href = o.optString("href", href).ifEmpty { href }
                    canon = o.optString("canon", "")
                    meta = o.optString("meta", "")
                    vid = o.optString("vid", "")
                    videoTitle = o.optString("title", "")
                    playerJson = o.optString("player", "")
                }
            } catch (_: Exception) {
            }

            val holder = activeHolder()
            if (holder != null && isRealPage(href) && href != holder.url) {
                holder.url = href
                if (videoTitle.isNotBlank()) holder.title = videoTitle
                publishTabs()
            }

            val id = Tube.videoId(href)
                ?: Tube.videoId(pageUrl)
                ?: Tube.videoId(canon)
                ?: vid.takeIf { Tube.isBareId(it) }
                ?: meta.takeIf { Tube.isBareId(it) }

            if (id == null) {
                _toastEvents.tryEmit(Lang.t("আগে কোনো ইউটিউব ভিডিও খুলুন"))
                return@evaluateJavascript
            }

            val cleanTitle = videoTitle
                .replace(" - YouTube", "")
                .trim()
                .ifEmpty { holder?.title?.trim().orEmpty() }
                .ifEmpty { "video" }
                .replace(Regex("[\\\\/:*?\"<>|]"), "_")
                .take(60) + ".mp4"

            resolveAndShowTubePicker(href, id, cleanTitle, playerJson)
        }
    }

    private fun resolveAndShowTubePicker(
        pageUrl: String,
        id: String,
        fileName: String,
        webPlayerJson: String
    ) {
        _toastEvents.tryEmit(Lang.t("ভিডিওর লিংক খোঁজা হচ্ছে…"))
        viewModelScope.launch(Dispatchers.IO) {
            var streams = Tube.resolve(id)
            if (streams.isEmpty() && webPlayerJson.isNotEmpty()) {
                streams = Tube.parsePlayerJson(webPlayerJson)
            }
            _tubePicker.value = TubePickerData(
                pageUrl = pageUrl,
                videoId = id,
                fileName = fileName,
                streams = streams,
                errorWhy = if (streams.isEmpty()) Tube.friendlyError() else ""
            )
        }
    }

    fun startTubeMuxer(activity: Activity?, data: TubePickerData, index: Int) {
        _tubePicker.value = null
        if (!hasStoragePermissionForLegacyDownload()) {
            _permissionEvents.tryEmit(
                PendingDownloadPerm(
                    url = data.pageUrl,
                    ua = null,
                    cd = null,
                    mime = "video/mp4",
                    length = 0L,
                    tubeData = data,
                    tubeIndex = index
                )
            )
            return
        }
        Muxer.start(activity, appCtx, data.videoId, data.streams, index, data.fileName)
    }

    fun isTubeHelperInstalled(): Boolean = tubeAppIndex() >= 0

    private fun tubeAppIndex(): Int {
        for (i in TUBE_PKGS.indices) {
            try {
                appCtx.packageManager.getPackageInfo(TUBE_PKGS[i], 0)
                return i
            } catch (_: Exception) {
            }
        }
        return -1
    }

    fun launchOrDownloadTubeHelper(pageUrl: String) {
        _tubePicker.value = null
        val idx = tubeAppIndex()
        if (idx >= 0) {
            val i = Intent(TUBE_ACTIONS[idx]).apply {
                setPackage(TUBE_PKGS[idx])
                putExtra("url", pageUrl)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                appCtx.startActivity(i)
            } catch (_: Exception) {
                _toastEvents.tryEmit(Lang.t("Tube অ্যাপ খোলা যায়নি"))
            }
        } else {
            askDownload(PLUGIN_APK_URL, uaMobile, null, "application/vnd.android.package-archive", 0L)
            _toastEvents.tryEmit(Lang.t("ডাউনলোড শেষ হলে ফাইলটা খুলে ইনস্টল করো"))
        }
    }

    fun handleBlobOrDataDownload(webView: WebView, url: String, cd: String?, mime: String?) {
        val suggested = Downloader.fileName(url, cd, mime)
        if (url.startsWith("data:", ignoreCase = true)) {
            Downloader.saveDataUrl(appCtx, url, suggested, mime)
            return
        }
        val js = """
            (function(){
              try {
                fetch(${JSONObject.quote(url)})
                  .then(function(r){ return r.blob(); })
                  .then(function(b){
                    var rd = new FileReader();
                    rd.onloadend = function(){
                      if (window.BBBlob && rd.result) {
                        window.BBBlob.onData(String(rd.result), ${JSONObject.quote(suggested)}, String(b.type || ${JSONObject.quote(mime.orEmpty())}));
                      }
                    };
                    rd.readAsDataURL(b);
                  })
                  .catch(function(){
                    if (window.BBBlob) window.BBBlob.onFail();
                  });
              } catch(e) {
                if (window.BBBlob) window.BBBlob.onFail();
              }
            })();
        """.trimIndent()
        webView.evaluateJavascript(js, null)
    }

    fun askDownload(url: String, ua: String?, cd: String?, mime: String?, length: Long) {
        if (url.startsWith("data:", ignoreCase = true)) {
            Downloader.saveDataUrl(appCtx, url, Downloader.fileName(url, cd, mime), mime)
            return
        }
        if (url.startsWith("blob:", ignoreCase = true)) {
            activeWebView()?.let { wv ->
                handleBlobOrDataDownload(wv, url, cd, mime)
            } ?: _toastEvents.tryEmit(Lang.t("নেটওয়ার্ক সমস্যা, ফাইলটা নামানো যায়নি"))
            return
        }
        if (!hasNotificationPermission() || !hasStoragePermissionForLegacyDownload()) {
            _permissionEvents.tryEmit(PendingDownloadPerm(url, ua, cd, mime, length))
            return
        }
        proceedDownload(url, ua, cd, mime, length)
    }

    fun proceedDownload(url: String, ua: String?, cd: String?, mime: String?, length: Long) {
        val pref = prefs.getString("dlmgr", "builtin") ?: "builtin"
        val apps = DownloadApps.list(appCtx, url, mime)
        if (pref == "builtin" || pref == "internal" || apps.isEmpty()) {
            Downloader.start(appCtx, url, ua, cd, mime, length, activeHolder()?.url)
            return
        }
        if (pref != "ask") {
            if (DownloadApps.open(appCtx, pref, url, mime)) return
        }
        _downloadPicker.value = DownloadPickerData(url, ua, cd, mime, length, apps)
    }

    fun togglePauseDownload(id: String) {
        Downloader.togglePause(appCtx, id)
    }

    fun cancelDownload(id: String) {
        Downloader.cancel(appCtx, id)
    }

    fun removeDownloadRecord(record: DownloadRecord) {
        PrefsStore.removeDownloadRecord(appCtx, record)
    }

    fun chooseDownloadTarget(data: DownloadPickerData, pkg: String?) {
        _downloadPicker.value = null
        if (pkg == null) {
            Downloader.start(appCtx, data.url, data.ua, data.cd, data.mime, data.length, activeHolder()?.url)
        } else {
            DownloadApps.open(appCtx, pkg, data.url, data.mime)
        }
    }

    private fun hasNotificationPermission(): Boolean {
        if (Build.VERSION.SDK_INT < 33) return true
        return ContextCompat.checkSelfPermission(
            appCtx, Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun hasStoragePermissionForLegacyDownload(): Boolean {
        if (Build.VERSION.SDK_INT >= 29) return true
        return ContextCompat.checkSelfPermission(
            appCtx, Manifest.permission.WRITE_EXTERNAL_STORAGE
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun mediaMime(url: String?, kind: String?): String {
        val u = url?.lowercase(Locale.US).orEmpty().substringBefore('?').substringBefore('#')
        return when {
            u.endsWith(".m3u8") -> "application/vnd.apple.mpegurl"
            u.endsWith(".mpd") -> "application/dash+xml"
            u.endsWith(".mp4") || u.endsWith(".m4v") -> "video/mp4"
            u.endsWith(".webm") -> "video/webm"
            u.endsWith(".mkv") -> "video/x-matroska"
            u.endsWith(".mov") -> "video/quicktime"
            u.endsWith(".3gp") -> "video/3gpp"
            u.endsWith(".mp3") -> "audio/mpeg"
            u.endsWith(".m4a") -> "audio/mp4"
            u.endsWith(".aac") -> "audio/aac"
            u.endsWith(".ogg") || u.endsWith(".opus") -> "audio/ogg"
            u.endsWith(".wav") -> "audio/wav"
            u.endsWith(".flac") -> "audio/flac"
            u.endsWith(".jpg") || u.endsWith(".jpeg") -> "image/jpeg"
            u.endsWith(".png") -> "image/png"
            u.endsWith(".webp") -> "image/webp"
            u.endsWith(".gif") -> "image/gif"
            u.endsWith(".avif") -> "image/avif"
            u.endsWith(".bmp") -> "image/bmp"
            u.endsWith(".pdf") -> "application/pdf"
            u.endsWith(".zip") -> "application/zip"
            u.endsWith(".apk") -> "application/vnd.android.package-archive"
            kind == "audio" -> "audio/*"
            kind == "photo" || kind == "image" -> "image/*"
            kind == "file" -> "application/octet-stream"
            else -> "video/*"
        }
    }

    private fun tubeFileName(): String {
        var title = activeHolder()?.title?.trim().orEmpty().ifEmpty { "video" }
        title = title.replace(Regex("[\\\\/:*?\"<>|]"), "_")
        if (title.length > 60) title = title.substring(0, 60)
        return "$title.mp4"
    }

    private val adMediaHosts = listOf(
        "doubleclick.net", "googlesyndication.com", "googleadservices.com", "adservice.google.com",
        "imasdk.googleapis.com", "adsrvr.org", "adnxs.com", "pubmatic.com", "rubiconproject.com",
        "criteo.com", "taboola.com", "outbrain.com", "mgid.com", "propellerads.com", "popads.net",
        "onclickads.net", "popcash.net", "adsterra.com", "hilltopads.net", "juicyads.com",
        "exoclick.com", "exosrv.com", "trafficjunky.net", "trafficstars.com", "bidvertiser.com",
        "revcontent.com", "zergnet.com", "adform.net", "smartadserver.com", "spotxchange.com",
        "springserve.com", "aniview.com", "connatix.com", "teads.tv", "vidoomy.com", "primis.tech",
        "media.net", "clickadu.com", "adcash.com", "a-ads.com", "adroll.com", "yieldmo.com"
    )

    private val adMediaPathRegex = Regex(
        "(^|[/_.?=&-])(ads?|advert(isement|ising)?|adserver|adservice|adunit|adtag|ad_tag|adslot|ad_slot|" +
            "vast|vmap|vpaid|preroll|midroll|postroll|pre-roll|videoad|video-ad|banner-ad|ad_type|ad_slot|" +
            "googleads|adsbygoogle|ad_break|adbreak)([/_.?=&-]|$)",
        RegexOption.IGNORE_CASE
    )

    private val adMediaHostPrefixRegex = Regex(
        "^(ads?|adserver|adservice|adunit|adtag|adslot|vast|preroll|adsrv|adx|ad[-.]?server)[.-]",
        RegexOption.IGNORE_CASE
    )

    private fun isLikelyAdMediaUrl(raw: String?): Boolean {
        val u = (raw ?: return false).trim().lowercase(Locale.US)
        if (!u.startsWith("http://") && !u.startsWith("https://")) return false
        val host = try {
            Uri.parse(u).host.orEmpty().lowercase(Locale.US)
        } catch (_: Exception) {
            ""
        }
        if (host.isNotEmpty()) {
            if (adMediaHosts.any { host == it || host.endsWith(".$it") }) return true
            if (adMediaHostPrefixRegex.containsMatchIn(host)) return true
        }
        val pathAndQuery = u.substringAfter("://", "").substringAfter('/', "")
        return adMediaPathRegex.containsMatchIn(pathAndQuery)
    }

    private val hlsParamRegex = Regex("(^|&)(format|type|ext|output|mime|mime_type|content-type|container|f)=[^&]*(hls|m3u8|mpegurl)")
    private val hlsMimeRegex = Regex("(^|&)(mime|mime_type|content-type)=application(?:%2f|/)(?:x-|vnd\\.apple\\.)?mpegurl")
    private val dashParamRegex = Regex("(^|&)(format|type|ext|output|mime|mime_type|content-type|container|f)=[^&]*(dash|mpd)")
    private val dashMimeRegex = Regex("(^|&)(mime|mime_type|content-type)=application(?:%2f|/)dash(?:\\+|%2b)xml")
    private val videoParamRegex = Regex("(^|&)(format|type|ext|output)=[^&]*(mp4|video)")
    private val videoMimeRegex = Regex("(^|&)(mime|mime_type|content-type)=video(?:%2f|/)")
    private val audioMimeRegex = Regex("(^|&)(mime|mime_type|content-type)=audio(?:%2f|/)")
    private val audioParamRegex = Regex("(^|&)(format|type|ext|output)=[^&]*(mp3|m4a|aac|ogg|opus|audio)")
    private val streamPathRegex = Regex("/(manifest|playlists?|master|chunklist)([/_.-][^/?]*)?$")
    private val skipAssetExt = arrayOf(
        ".js", ".mjs", ".css", ".png", ".jpg", ".jpeg", ".gif", ".webp", ".svg", ".ico",
        ".woff", ".woff2", ".ttf", ".eot", ".html", ".htm", ".map",
        ".ts", ".m4s", ".cmfv", ".cmfa", ".m4f", ".m4i", ".vtt", ".srt"
    )

    private fun isSkippableAssetUrl(lowPath: String): Boolean =
        skipAssetExt.any { lowPath.endsWith(it) }

    private fun kindRank(kind: String): Int = when (kind.lowercase(Locale.US)) {
        "hls", "dash" -> 3
        "stream" -> 2
        "video", "audio" -> 1
        else -> 0
    }

    private fun mediaKindFromUrl(raw: String): String {
        val low = raw.lowercase(Locale.US)
        val path = low.substringBefore('?').substringBefore('#')
        if (path.endsWith(".m3u8")) return "hls"
        if (path.endsWith(".mpd")) return "dash"
        val q = low.indexOf('?')
        if (q >= 0) {
            val query = low.substring(q + 1).substringBefore('#')
            if (query.isNotEmpty()) {
                if (("hls" in query || "m3u8" in query || "mpegurl" in query) &&
                    (hlsParamRegex.containsMatchIn(query) || hlsMimeRegex.containsMatchIn(query))
                ) return "hls"
                if (("dash" in query || "mpd" in query) &&
                    (dashParamRegex.containsMatchIn(query) || dashMimeRegex.containsMatchIn(query))
                ) return "dash"
                if (("mp4" in query || "video" in query) &&
                    (videoParamRegex.containsMatchIn(query) || videoMimeRegex.containsMatchIn(query))
                ) return "video"
                if (("audio" in query || "mp3" in query || "m4a" in query || "aac" in query ||
                        "ogg" in query || "opus" in query) &&
                    (audioParamRegex.containsMatchIn(query) || audioMimeRegex.containsMatchIn(query))
                ) return "audio"
            }
        }
        if (path.endsWith(".mp4") || path.endsWith(".m4v") || path.endsWith(".webm") || path.endsWith(".mkv") ||
            path.endsWith(".mov") || path.endsWith(".3gp")) return "video"
        if (path.endsWith(".mp3") || path.endsWith(".m4a") || path.endsWith(".aac") || path.endsWith(".ogg") ||
            path.endsWith(".opus") || path.endsWith(".wav") || path.endsWith(".flac")) return "audio"
        if (streamPathRegex.containsMatchIn(path) &&
            ("hls" in low || "dash" in low || "m3u8" in low || "mpd" in low || "manifest" in low ||
                "playlist" in low || "master" in low || "chunklist" in low || "stream" in low ||
                "video" in low || "media" in low)
        ) return "stream"
        return ""
    }

    private fun sniffKindFrom(raw: String?, mime: String?, url: String): String {
        val k = raw.orEmpty().lowercase(Locale.US)
        val m = mime.orEmpty().lowercase(Locale.US)
        val fromUrl = mediaKindFromUrl(url)
        return when {
            "hls" in k || "m3u8" in k || "mpegurl" in k || "mpegurl" in m || fromUrl == "hls" -> "hls"
            "dash" in k || "mpd" in k || "dash+xml" in k || "dash+xml" in m || fromUrl == "dash" -> "dash"
            k == "stream" || k == "manifest" || fromUrl == "stream" -> "stream"
            "audio" in k || m.startsWith("audio/") || fromUrl == "audio" -> "audio"
            "video" in k || k == "mp4" || k == "file" || m.startsWith("video/") || fromUrl == "video" -> "video"
            else -> ""
        }
    }

    private fun headerIgnoreCase(headers: Map<String, String>?, name: String): String {
        if (headers.isNullOrEmpty()) return ""
        for ((k, v) in headers) {
            if (k.equals(name, ignoreCase = true) && v.isNotBlank()) return v
        }
        return ""
    }

    private fun storeSniffedMedia(view: WebView, media: SniffedMedia) {
        synchronized(sniffed) {
            val map = sniffed.getOrPut(view) { LinkedHashMap() }
            val prev = map.remove(media.url)
            val merged = if (prev == null) media else media.copy(
                ts = media.ts,
                kind = when {
                    kindRank(media.kind) > kindRank(prev.kind) -> media.kind
                    kindRank(prev.kind) > kindRank(media.kind) -> prev.kind
                    media.kind.isNotBlank() -> media.kind
                    else -> prev.kind
                },
                mime = media.mime.ifBlank { prev.mime },
                referer = media.referer.ifBlank { prev.referer },
                origin = media.origin.ifBlank { prev.origin },
                userAgent = media.userAgent.ifBlank { prev.userAgent },
                source = if (media.source == "js" || prev.source == "js") "js" else media.source.ifBlank { prev.source },
                headers = if (prev.headers.isEmpty()) media.headers else prev.headers + media.headers
            )
            map[media.url] = merged
            while (map.size > 48) {
                val victim = map.values.firstOrNull { it.kind != "hls" && it.kind != "dash" }?.url
                    ?: map.keys.firstOrNull() ?: break
                map.remove(victim)
            }
        }
    }

    private fun noteMedia(view: WebView?, request: WebResourceRequest?) {
        if (view == null || request == null) return
        val uri = request.url ?: return
        val u = uri.toString().substringBefore('#')
        if (!u.startsWith("http://") && !u.startsWith("https://")) return
        val low = u.lowercase(Locale.US)
        val path = low.substringBefore('?').substringBefore('#')
        if (isSkippableAssetUrl(path)) return
        val kind = mediaKindFromUrl(u)
        if (kind.isEmpty() && MEDIA_EXT.none { path.endsWith(it) }) return
        if (isLikelyAdMediaUrl(u)) return
        if ("googlevideo.com/videoplayback" in low && ("&range=" in low || "?range=" in low)) return
        val hs = request.requestHeaders
        val referer = headerIgnoreCase(hs, "Referer")
        val origin = headerIgnoreCase(hs, "Origin")
        val userAgent = headerIgnoreCase(hs, "User-Agent")
        val kept = LinkedHashMap<String, String>()
        if (!hs.isNullOrEmpty()) {
            for ((k, v) in hs) {
                if (k.isNullOrBlank() || v.isNullOrBlank()) continue
                val lk = k.lowercase(Locale.US)
                if (lk == "authorization" || lk == "x-requested-with" || lk == "x-auth-token" ||
                    lk == "x-api-key" || lk == "token" || lk == "accept-language"
                ) {
                    kept[k] = v
                }
            }
        }
        storeSniffedMedia(
            view,
            SniffedMedia(
                url = u,
                ts = System.currentTimeMillis(),
                kind = kind.ifEmpty { "video" },
                mime = "",
                referer = referer,
                origin = origin,
                userAgent = userAgent,
                source = "net",
                headers = kept
            )
        )
    }

    private fun sniffedList(view: WebView?): List<String> {
        if (view == null) return emptyList()
        synchronized(sniffed) {
            val map = sniffed[view] ?: return emptyList()
            return map.keys.toList().asReversed()
        }
    }

    private fun sniffedMeta(view: WebView?, url: String): SniffedMedia? {
        if (view == null) return null
        synchronized(sniffed) {
            return sniffed[view]?.get(url)
        }
    }

    private fun sniffedBest(view: WebView?): String? {
        if (view == null) return null
        val entries = synchronized(sniffed) {
            sniffed[view]?.values?.toList()?.asReversed() ?: emptyList()
        }
        var best: SniffedMedia? = null
        var bestScore = -1
        for (m in entries) {
            if (isLikelyAdMediaUrl(m.url)) continue
            val low = m.url.lowercase(Locale.US)
            val path = low.substringBefore('?')
            val kind = m.kind.lowercase(Locale.US)
            val mime = m.mime.lowercase(Locale.US)
            if ("googlevideo.com/videoplayback" in low && ("&range=" in low || "?range=" in low)) continue
            var score = when (kind) {
                "hls", "dash" -> 100
                "stream" -> 80
                "video" -> 60
                "audio" -> 20
                else -> 10
            }
            if (kind == "hls" || kind == "dash") {
                if ("master" in path || "playlist" in path || "index" in path || "manifest" in path) score += 30
                if ("mpegurl" in mime || "dash+xml" in mime) score += 15
                if (m.source == "js") score += 20
            }
            if (path.endsWith(".mp4") || path.endsWith(".webm") || path.endsWith(".mkv")) score += 10
            if ("googlevideo.com/videoplayback" in low) score -= 5
            if (score > bestScore) {
                bestScore = score
                best = m
            }
        }
        return best?.url
    }

    private fun syncYouTubeTheme() {
        try {
            val cm = CookieManager.getInstance()
            val cur = cm.getCookie("https://m.youtube.com").orEmpty()
            val f6 = if (themeHex.isDark) "400" else "800"
            if ("f6=$f6" in cur) return
            cm.setCookie("https://m.youtube.com", "PREF=f6=$f6; domain=.youtube.com; path=/; Secure")
            cm.setCookie("https://www.youtube.com", "PREF=f6=$f6; domain=.youtube.com; path=/; Secure")
            cm.flush()
        } catch (_: Exception) {
        }
    }

    // ---- Updates & Network Check ----

    fun checkUpdates(manual: Boolean) {
        updateCheckedAt = System.currentTimeMillis()
        if (manual) _toastEvents.tryEmit(Lang.t("আপডেট খোঁজা হচ্ছে…"))
        Updater.checkDetailed(appCtx, Updater.currentVersion(appCtx)) { res ->
            if (res.failed) {
                if (manual) _toastEvents.tryEmit(Lang.t("আপডেট চেক করা যায়নি"))
                return@checkDetailed
            }
            val version = res.version
            if (version == null) {
                _knownUpdate.value = null
                lastUpdateShown = null
                if (manual) _toastEvents.tryEmit(Lang.t("আপনি সর্বশেষ সংস্করণ ব্যবহার করছেন"))
                return@checkDetailed
            }
            val data = UpdatePromptData(
                version = version,
                apkUrl = res.apkUrl,
                notes = res.notes,
                releaseUrl = res.releaseUrl
            )
            _knownUpdate.value = data
            if (manual || version != lastUpdateShown) {
                lastUpdateShown = version
                _updatePrompt.value = data
            }
        }
    }

    fun openUpdatePromptFromPill() {
        _knownUpdate.value?.let { _updatePrompt.value = it }
    }

    fun runNetworkCheck() {
        val wvVer = try {
            appCtx.packageManager.getPackageInfo("com.google.android.webview", 0).versionName ?: "?"
        } catch (_: Exception) {
            "?"
        }
        val head = "Android ${Build.VERSION.RELEASE} · SDK ${Build.VERSION.SDK_INT}\nWebView $wvVer\n\n"
        _networkCheckText.value = head + Lang.t("দেখা হচ্ছে…")
        val urls = arrayOf("https://www.google.com/", "https://www.prothomalo.com/", "http://example.com/")
        viewModelScope.launch(Dispatchers.IO) {
            val sb = StringBuilder(head)
            for (u in urls) {
                sb.append(probeUrl(u)).append("\n")
                _networkCheckText.value = sb.toString()
            }
        }
    }

    private fun probeUrl(url: String): String {
        var cn: HttpURLConnection? = null
        return try {
            cn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 9000
                readTimeout = 9000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", uaMobile.ifEmpty { "CryndalBrowser" })
            }
            "$url  →  ${cn.responseCode}"
        } catch (e: Exception) {
            val m = e.message?.take(70).orEmpty()
            "$url  →  ${e.javaClass.simpleName}${if (m.isEmpty()) "" else ": $m"}"
        } finally {
            cn?.disconnect()
        }
    }

    fun shareCurrentPage(context: Context, targetUrl: String? = null) {
        val u = targetUrl ?: activeHolder()?.url
        if (!isRealPage(u) && targetUrl == null) {
            _toastEvents.tryEmit(Lang.t("এই পেজের লিংক নেই"))
            return
        }
        val i = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, u.orEmpty())
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(Intent.createChooser(i, Lang.t("শেয়ার করুন")))
        } catch (_: Exception) {
            _toastEvents.tryEmit(Lang.t("শেয়ার করা যায়নি"))
        }
    }

    fun buildApkInstallIntent(apkUri: Uri): Intent? {
        return try {
            var installUri = apkUri
            if ("content" == apkUri.scheme) {
                val tmp = File(appCtx.cacheDir, "cryndal-update.apk")
                appCtx.contentResolver.openInputStream(apkUri)?.use { input ->
                    tmp.outputStream().use { output -> input.copyTo(output) }
                }
                ApkProvider.shared = tmp
                installUri = Uri.parse("content://${ApkProvider.AUTHORITY}/update.apk")
            }
            Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(installUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } catch (_: Exception) {
            null
        }
    }

    // ---- JS Bridges ----

    private inner class HomeBridge(private val page: WebView) {
        private fun onHome(): Boolean = isHomeUrl(page.url)

        @JavascriptInterface
        fun add() {
            viewModelScope.launch(Dispatchers.Main) {
                if (onHome()) openSiteEditor(forHomeAdd = true)
            }
        }

        @JavascriptInterface
        fun edit(url: String?) {
            viewModelScope.launch(Dispatchers.Main) {
                if (!onHome() || url == null) return@launch
                val s = _sites.value.firstOrNull { it.url == url } ?: SavedSite(prettyUrl(url), url)
                openSiteEditor(forHomeAdd = false, site = s)
            }
        }

        @JavascriptInterface
        fun remove(url: String?) {
            viewModelScope.launch(Dispatchers.Main) {
                if (onHome() && url != null) removeSite(url)
            }
        }

        @JavascriptInterface
        fun order(json: String?) {
            viewModelScope.launch(Dispatchers.Main) {
                if (onHome() && json != null) saveSiteOrder(json)
            }
        }
    }

    private inner class CredsBridge(private val page: WebView) {
        @JavascriptInterface
        fun offer(user: String?, pass: String?) {
            if (!prefs.getBoolean("savecreds", true)) return
            val p = pass ?: return
            if (p.isEmpty() || p.length > 200) return
            viewModelScope.launch(Dispatchers.Main) {
                val host = Creds.hostOf(page.url) ?: return@launch
                val u = user?.trim().orEmpty()
                val existing = Creds.find(appCtx, host)
                if (existing != null && existing.user == u && existing.pass == p) return@launch
                _saveCredPrompt.value = AutofillPrompt(host, u, p)
            }
        }

        @JavascriptInterface
        fun login() {
            viewModelScope.launch(Dispatchers.Main) {
                val url = page.url ?: return@launch
                val host = Creds.hostOf(url) ?: return@launch
                val entry = Creds.find(appCtx, host) ?: return@launch
                if (activeWebView() == page) {
                    lastAutoHost = host
                    _autofillPrompt.value = AutofillPrompt(entry.host, entry.user, entry.pass)
                }
            }
        }
    }

    private inner class PlayerBridge(private val page: WebView) {
        private fun playerEnabled(): Boolean =
            prefs.getBoolean("js", true) && prefs.getBoolean("video_player", true)

        @JavascriptInterface
        fun open(url: String?, title: String?, frameUrl: String?): Boolean {
            if (!playerEnabled()) return false
            if (url == null) return false
            var u = url.trim()
            if (u.startsWith("blob:") || u.startsWith("mediasource:")) {
                val fallback = u.substringAfter(':').trim()
                    .takeIf { (it.startsWith("http://") || it.startsWith("https://")) && !isLikelyAdMediaUrl(it) }
                val sniffed = sniffedBest(page)
                u = when {
                    fallback != null -> fallback
                    sniffed != null && !isLikelyAdMediaUrl(sniffed) -> sniffed
                    else -> return false
                }
            }
            if (isLikelyAdMediaUrl(u)) return false
            if (!u.startsWith("https://") && !u.startsWith("http://")) return false
            val target = u
            val name = title?.takeIf { it.isNotBlank() }
            val frameParam = frameUrl?.trim()?.takeIf {
                it.startsWith("http://") || it.startsWith("https://")
            }
            val meta = sniffedMeta(page, target) ?: sniffedMeta(page, target.substringBefore('#'))
            viewModelScope.launch(Dispatchers.Main) {
                val frame = frameParam
                    ?: page.url?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
                    ?: activeHolder()?.url.orEmpty()
                val ref = meta?.referer?.takeIf {
                    it.startsWith("http://") || it.startsWith("https://")
                } ?: frame
                val org = meta?.origin?.takeIf { it.isNotBlank() } ?: originOfUrl(frame)
                openPlayer(
                    url = target,
                    title = name,
                    customAgent = meta?.userAgent?.takeIf { it.isNotBlank() },
                    origin = org,
                    referer = ref,
                    headers = meta?.headers.orEmpty(),
                    streamKind = meta?.kind.orEmpty()
                )
            }
            return true
        }

        @JavascriptInterface
        fun note(url: String?, kind: String?, mime: String?, frameUrl: String?) {
            if (!playerEnabled()) return
            val u = url?.trim()?.substringBefore('#') ?: return
            if (!u.startsWith("http://") && !u.startsWith("https://")) return
            val low = u.lowercase(Locale.US)
            if (isSkippableAssetUrl(low.substringBefore('?'))) return
            if (isLikelyAdMediaUrl(u)) return
            val m = mime.orEmpty()
            val k = sniffKindFrom(kind, m, u)
            if (k.isEmpty()) return
            val pageUrl = frameUrl?.takeIf {
                it.startsWith("http://") || it.startsWith("https://")
            }.orEmpty()
            storeSniffedMedia(
                page,
                SniffedMedia(
                    url = u,
                    ts = System.currentTimeMillis(),
                    kind = k,
                    mime = m,
                    referer = pageUrl,
                    origin = originOfUrl(pageUrl),
                    source = "js"
                )
            )
        }

        @JavascriptInterface
        fun openTube(pageUrl: String?, title: String?): Boolean {
            if (!playerEnabled()) return false
            val name = title?.takeIf { it.isNotBlank() }
            val id = Tube.videoId(pageUrl) ?: Tube.videoId(page.url) ?: return false
            viewModelScope.launch(Dispatchers.Main) {
                val streams = withContext(Dispatchers.IO) {
                    try {
                        withTimeoutOrNull(8000L) { Tube.resolve(id) }.orEmpty()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        emptyList()
                    }
                }
                val playable = streams.filter { it.url.startsWith("http") }
                val picked = playable.firstOrNull { it.quality.startsWith("720") }
                    ?: playable.firstOrNull { it.audioUrl.isEmpty() }
                    ?: playable.firstOrNull()
                if (picked != null) {
                    openPlayer(
                        url = picked.url,
                        title = name,
                        audioUrl = picked.audioUrl,
                        customAgent = Tube.uaForUrl(picked.url),
                        origin = "https://www.youtube.com",
                        referer = "https://www.youtube.com/",
                        streamKind = "video"
                    )
                } else {
                    val why = Tube.friendlyError()
                    _toastEvents.tryEmit(why.ifBlank { Lang.t("এই ভিডিওটা চালানো যাচ্ছে না") })
                }
            }
            return true
        }
    }

    private inner class AdMarkBridge(private val page: WebView) {
        @JavascriptInterface
        fun onPicked(selector: String?, label: String?, parentSelector: String?) {
            val sel = selector?.trim().orEmpty()
            if (sel.isEmpty()) return
            viewModelScope.launch(Dispatchers.Main) {
                val host = adRuleHostFromUrl(page.url) ?: return@launch
                if (!_markAdActive.value) return@launch
                if (_adPreviewActive.value) {
                    _adPreviewActive.value = false
                    try {
                        page.evaluateJavascript(
                            "(function(){try{var s=document.getElementById('__cryndal_ad_preview');if(s&&s.parentNode)s.parentNode.removeChild(s);}catch(e){}})();",
                            null
                        )
                        try {
                            page.evaluateJavascript(
                                "try{if(window.__bbAdPick&&window.__bbAdPick.showGuides)window.__bbAdPick.showGuides();}catch(e){}",
                                null
                            )
                        } catch (_: Exception) {
                        }
                    } catch (_: Exception) {
                    }
                }
                _pendingAdRule.value = AdRuleCandidate(
                    host = host,
                    selector = sel,
                    label = label?.trim().orEmpty(),
                    parentSelector = parentSelector?.trim().orEmpty()
                )
            }
        }
    }

    private inner class AiBridge {
        @JavascriptInterface
        fun onResult(id: String?, ok: String?, payload: String?) {
            val key = id ?: return
            val waiter = aiJsWaiters.remove(key) ?: return
            val okBool = ok == "1"
            val result = if (okBool) payload.orEmpty() else (payload.orEmpty().ifBlank { "ERROR" })
            try {
                waiter.resume(result)
            } catch (_: Exception) {
            }
        }
    }

    private inner class BlobDownloadBridge {
        @JavascriptInterface
        fun onData(dataUrl: String?, name: String?, mime: String?) {
            if (dataUrl.isNullOrEmpty()) return
            Downloader.saveDataUrl(appCtx, dataUrl, name, mime)
        }

        @JavascriptInterface
        fun onFail() {
            _toastEvents.tryEmit(Lang.t("নেটওয়ার্ক সমস্যা, ফাইলটা নামানো যায়নি"))
        }
    }

    // ---- Website Notifications ----

    private fun originKeyOf(url: String?): String? {
        if (url.isNullOrBlank()) return null
        return try {
            val uri = Uri.parse(url)
            val scheme = uri.scheme?.lowercase(Locale.US) ?: return null
            if (scheme != "http" && scheme != "https") return null
            val host = uri.host?.lowercase(Locale.US)?.takeIf { it.isNotBlank() } ?: return null
            val port = uri.port
            if (port > 0 && !((scheme == "http" && port == 80) || (scheme == "https" && port == 443))) {
                "$scheme://$host:$port"
            } else {
                "$scheme://$host"
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun webNotifPermissionFor(origin: String?, tabId: String, isIncognito: Boolean): String {
        if (!prefs.getBoolean("web_notifications", true)) return "denied"
        if (origin.isNullOrBlank()) return "denied"
        return if (isIncognito) {
            incognitoNotifPerms["$tabId|$origin"] ?: "default"
        } else {
            prefs.getString("web_notif_perm_$origin", "default") ?: "default"
        }
    }

    private fun saveWebNotifPermission(origin: String, tabId: String, isIncognito: Boolean, status: String) {
        if (isIncognito) {
            incognitoNotifPerms["$tabId|$origin"] = status
        } else {
            prefs.edit().putString("web_notif_perm_$origin", status).apply()
        }
        _siteNotifVersion.update { it + 1 }
    }

    fun isSiteNotificationsAllowed(url: String, isIncognito: Boolean): Boolean {
        val origin = originKeyOf(url) ?: return false
        val tabId = activeHolder()?.id.orEmpty()
        return webNotifPermissionFor(origin, tabId, isIncognito) == "granted" && Notify.allowed(appCtx)
    }

    fun toggleSiteNotifications(url: String, isIncognito: Boolean) {
        val tab = activeHolder() ?: return
        val origin = originKeyOf(url) ?: return
        val currentlyAllowed = isSiteNotificationsAllowed(url, isIncognito)
        if (currentlyAllowed) {
            saveWebNotifPermission(origin, tab.id, isIncognito, "denied")
            _toastEvents.tryEmit(Lang.t("এই সাইটের নোটিফিকেশন বন্ধ করা হয়েছে"))
            return
        }
        if (!prefs.getBoolean("web_notifications", true)) {
            prefs.edit().putBoolean("web_notifications", true).apply()
        }
        if (Build.VERSION.SDK_INT >= 33 && !Notify.allowed(appCtx)) {
            pendingSiteNotifToggle = Triple(origin, tab.id, isIncognito)
            _webNotifPermissionEvents.tryEmit(Unit)
            return
        }
        saveWebNotifPermission(origin, tab.id, isIncognito, "granted")
        _toastEvents.tryEmit(Lang.t("এই সাইটের নোটিফিকেশন চালু হয়েছে"))
    }

    fun resolveWebNotificationPrompt(allow: Boolean) {
        val pending = _webNotificationPrompt.value ?: return
        _webNotificationPrompt.value = null
        if (!allow) {
            saveWebNotifPermission(pending.origin, pending.tabId, pending.isIncognito, "denied")
            deliverWebNotifPermissionJs(pending.tabId, pending.requestId, "denied")
            return
        }
        if (Build.VERSION.SDK_INT >= 33 && !Notify.allowed(appCtx)) {
            pendingWebNotifPromptAfterOsPerm = pending
            _webNotifPermissionEvents.tryEmit(Unit)
            return
        }
        saveWebNotifPermission(pending.origin, pending.tabId, pending.isIncognito, "granted")
        deliverWebNotifPermissionJs(pending.tabId, pending.requestId, "granted")
    }

    fun onSystemNotificationPermissionResult(granted: Boolean) {
        pendingWebNotifPromptAfterOsPerm?.let { pending ->
            pendingWebNotifPromptAfterOsPerm = null
            val status = if (granted) "granted" else "denied"
            saveWebNotifPermission(pending.origin, pending.tabId, pending.isIncognito, status)
            deliverWebNotifPermissionJs(pending.tabId, pending.requestId, status)
            if (!granted) {
                _toastEvents.tryEmit(Lang.t("নোটিফিকেশনের অনুমতি দেওয়া হয়নি"))
            }
        }
        pendingSiteNotifToggle?.let { (origin, tabId, isIncog) ->
            pendingSiteNotifToggle = null
            if (granted) {
                saveWebNotifPermission(origin, tabId, isIncog, "granted")
                _toastEvents.tryEmit(Lang.t("এই সাইটের নোটিফিকেশন চালু হয়েছে"))
            } else {
                _toastEvents.tryEmit(Lang.t("নোটিফিকেশনের অনুমতি দেওয়া হয়নি"))
            }
        }
    }

    private fun deliverWebNotifPermissionJs(tabId: String, requestId: String, status: String) {
        val wv = holders.firstOrNull { it.id == tabId }?.webView ?: return
        val qReq = JSONObject.quote(requestId)
        val qStat = JSONObject.quote(status)
        wv.post {
            wv.evaluateJavascript("window.__bbNotifyResolve&&window.__bbNotifyResolve($qReq,$qStat);", null)
        }
    }

    fun openFromNotification(url: String) {
        if (!isRealPage(url)) return
        val match = holders.firstOrNull { !it.isIncognito && it.url == url }
            ?: holders.firstOrNull { !it.isIncognito && originKeyOf(it.url) == originKeyOf(url) }
        if (match != null) {
            performSelectTab(match.id)
            if (match.url != url) {
                match.webView?.loadUrl(url)
            }
        } else {
            openTab(url, incognito = false)
        }
    }

    private inner class NotifyBridge(
        private val tab: TabHolder
    ) {
        @JavascriptInterface
        fun permission(): String {
            val origin = originKeyOf(tab.url)
            return webNotifPermissionFor(origin, tab.id, tab.isIncognito)
        }

        @JavascriptInterface
        fun requestPermission(requestId: String?) {
            val reqId = requestId.orEmpty()
            if (reqId.isEmpty()) return
            viewModelScope.launch(Dispatchers.Main) {
                val pageUrl = tab.webView?.url ?: tab.url
                val origin = originKeyOf(pageUrl)
                if (origin == null) {
                    deliverWebNotifPermissionJs(tab.id, reqId, "denied")
                    return@launch
                }
                val current = webNotifPermissionFor(origin, tab.id, tab.isIncognito)
                if (current == "granted" || current == "denied") {
                    deliverWebNotifPermissionJs(tab.id, reqId, current)
                    return@launch
                }
                val host = try { Uri.parse(pageUrl).host.orEmpty() } catch (_: Exception) { origin }
                _webNotificationPrompt.value?.let { prev ->
                    deliverWebNotifPermissionJs(prev.tabId, prev.requestId, "denied")
                }
                _webNotificationPrompt.value = WebNotificationPermissionPrompt(
                    requestId = reqId,
                    origin = origin,
                    host = host.ifEmpty { origin },
                    pageUrl = pageUrl,
                    tabId = tab.id,
                    isIncognito = tab.isIncognito
                )
            }
        }

        @JavascriptInterface
        fun show(
            jsId: String?,
            title: String?,
            body: String?,
            tag: String?,
            @Suppress("UNUSED_PARAMETER") icon: String?
        ): Boolean {
            val id = jsId.orEmpty()
            val pageUrl = tab.url
            val origin = originKeyOf(pageUrl) ?: return false
            if (webNotifPermissionFor(origin, tab.id, tab.isIncognito) != "granted") return false
            val host = try { Uri.parse(pageUrl).host.orEmpty() } catch (_: Exception) { origin }
            return Notify.postWebNotification(
                context = appCtx,
                jsId = id,
                originHost = host.ifEmpty { origin },
                pageUrl = pageUrl,
                title = title.orEmpty(),
                body = body.orEmpty(),
                tag = tag.orEmpty()
            )
        }

        @JavascriptInterface
        fun close(jsId: String?) {
            val id = jsId.orEmpty()
            if (id.isEmpty()) return
            val host = try { Uri.parse(tab.url).host.orEmpty() } catch (_: Exception) { "" }
            Notify.cancelWebNotification(appCtx, host, id)
        }
    }

    private class TranslateBridge {
        @JavascriptInterface
        fun get(url: String?): String {
            if (url == null || !url.startsWith("https://translate.googleapis.com/")) return ""
            var cn: HttpURLConnection? = null
            return try {
                cn = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 8000
                    readTimeout = 12000
                    setRequestProperty(
                        "User-Agent",
                        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Mobile Safari/537.36"
                    )
                }
                if (cn.responseCode != 200) "" else cn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } catch (_: Exception) {
                ""
            } finally {
                cn?.disconnect()
            }
        }
    }

    override fun onCleared() {
        autoScrollJob?.cancel()
        publishTabsJob?.cancel()
        undoBannerJob?.cancel()
        thumbJob?.cancel()
        suggestJob?.cancel()
        dismissPendingWebPrompts()
        try {
            tts?.stop()
            tts?.shutdown()
        } catch (_: Exception) {
        }
        holders.forEach { destroyWebView(it.webView, it.isIncognito) }
        holders.clear()
        super.onCleared()
    }
}

private class CryndalWebView(context: Context) : WebView(context) {
    init {
        fitsSystemWindows = false
        setPadding(0, 0, 0, 0)
        ViewCompat.setOnApplyWindowInsetsListener(this) { _, _ -> WindowInsetsCompat.CONSUMED }
    }

    override fun dispatchApplyWindowInsets(insets: WindowInsets): WindowInsets {
        return consumedPlatformInsets(insets)
    }

    override fun onApplyWindowInsets(insets: WindowInsets): WindowInsets {
        return consumedPlatformInsets(insets)
    }

    @Suppress("DEPRECATION")
    override fun fitSystemWindows(insets: Rect?): Boolean {
        setPadding(0, 0, 0, 0)
        return true
    }

    private fun consumedPlatformInsets(insets: WindowInsets): WindowInsets {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            WindowInsets.CONSUMED
        } else {
            @Suppress("DEPRECATION")
            insets.consumeSystemWindowInsets()
        }
    }
}
