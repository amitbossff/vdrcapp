package com.example.ui.screens

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.view.View
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.compression.CompressionCalculator
import com.example.compression.QualityPreset
import com.example.compression.VideoCodec
import com.example.data.DefaultResolutionSetting
import com.example.data.SavedCompressionPreferences
import com.example.media.GalleryMediaItem
import com.example.media.GalleryMediaType
import com.example.media.MediaAccessLevel
import com.example.media.MediaAlbum
import com.example.recorder.ScreenRecordResolution
import com.example.recorder.ScreenRecordSizeRate
import com.example.recorder.ScreenRecordingState
import com.example.ui.WebCompressionState
import com.example.ui.components.InAppMediaGallerySheet
import com.example.ui.components.SettingsDrawerContent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

const val DEFAULT_TASKS_URL = "https://earningxlifafa.com/tasks"

data class IncomingBrowserUrl(
    val url: String,
    val requestId: Long = System.nanoTime()
)

private enum class GalleryPickerPurpose {
    WEB_UPLOAD,
    MANUAL_COMPRESS
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun TaskBrowserScreen(
    prefs: SavedCompressionPreferences,
    incomingBrowserUrl: IncomingBrowserUrl?,
    onConsumeIncomingUrl: () -> Unit,
    historyCount: Int,
    totalBytesSaved: Long,
    galleryVideos: List<GalleryMediaItem>,
    galleryImages: List<GalleryMediaItem>,
    videoAlbums: List<MediaAlbum>,
    imageAlbums: List<MediaAlbum>,
    mediaAccessLevel: MediaAccessLevel,
    isRecorderOverlayVisible: Boolean,
    recordingState: ScreenRecordingState,
    isScanningGallery: Boolean,
    webCompressionState: WebCompressionState,
    onAutoCompressChange: (Boolean) -> Unit,
    onSelectCodec: (VideoCodec) -> Unit,
    onSelectQualityPreset: (QualityPreset) -> Unit,
    onCustomCrfChange: (Int) -> Unit,
    onCustomAudioBitrateChange: (Int) -> Unit,
    onSelectResolution: (DefaultResolutionSetting) -> Unit,
    onCustomTargetMbChange: (Float) -> Unit,
    onCopyMetadataChange: (Boolean) -> Unit,
    onRemoveAudioChange: (Boolean) -> Unit,
    onAudioVolumeChange: (Int) -> Unit,
    onResetAudioVolume: () -> Unit,
    onAutoSaveGalleryChange: (Boolean) -> Unit,
    onToggleRecorderOverlay: (Boolean) -> Unit,
    onStartOrStopScreenRecording: () -> Unit,
    onSelectScreenRecordResolution: (ScreenRecordResolution) -> Unit,
    onSelectScreenRecordSizeRate: (ScreenRecordSizeRate) -> Unit,
    onAllowSingleAppRecordingChange: (Boolean) -> Unit,
    onLiveCompressWhileRecordingChange: (Boolean) -> Unit,
    onShowLiveCompressPercentChange: (Boolean) -> Unit,
    onRequestMediaPermission: () -> Unit,
    onOpenDefaultBrowserSettings: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onRefreshGallery: () -> Unit,
    onCompressForWebUpload: (
        sourceUri: Uri,
        onCompleted: (attachedUri: Uri, bannerMessage: String) -> Unit,
        onFailedOrCancelled: () -> Unit
    ) -> Unit,
    onCancelWebCompression: () -> Unit,
    onDismissWebCompressionError: () -> Unit,
    onManualVideoSelected: (Uri) -> Unit,
    onOpenHistoryStudio: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)

    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var currentUrl by remember { mutableStateOf(incomingBrowserUrl?.url ?: DEFAULT_TASKS_URL) }
    var isEditingUrl by remember { mutableStateOf(false) }
    var urlDraft by remember { mutableStateOf(currentUrl) }
    var pageLoadProgress by remember { mutableIntStateOf(0) }
    var isPageLoading by remember { mutableStateOf(true) }
    val keyboardController = LocalSoftwareKeyboardController.current

    // Pending WebView <input type="file"> callback
    var pendingFileCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
    var showGallerySheet by remember { mutableStateOf(false) }
    var galleryInitialTab by remember { mutableStateOf(GalleryMediaType.VIDEO) }
    var galleryLockedType by remember { mutableStateOf<GalleryMediaType?>(GalleryMediaType.VIDEO) }
    var galleryPurpose by remember { mutableStateOf(GalleryPickerPurpose.WEB_UPLOAD) }

    // Tracks last clicked upload card context ("video" / "image") in case a webpage omits <input accept="...">
    val tapHintHolder = remember {
        object {
            @Volatile var lastHint: String = ""
            @Volatile var lastHintTimeMs: Long = 0L

            @JavascriptInterface
            fun onUploadTapHint(hint: String) {
                if (hint == "video" || hint == "image") {
                    lastHint = hint
                    lastHintTimeMs = System.currentTimeMillis()
                }
            }
        }
    }

    // Transient confirmation banner after attaching a video/image
    var statusBanner by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(statusBanner) {
        if (statusBanner != null) {
            delay(3800L)
            statusBanner = null
        }
    }

    // Load incoming external links (from Telegram, WhatsApp, etc.) immediately in the active WebView
    LaunchedEffect(incomingBrowserUrl, webViewRef) {
        val incoming = incomingBrowserUrl ?: return@LaunchedEffect
        val webView = webViewRef ?: return@LaunchedEffect
        currentUrl = incoming.url
        isEditingUrl = false
        webView.loadUrl(incoming.url)
        onConsumeIncomingUrl()
    }

    // Keep screen awake during active inline web video compression
    val currentView = LocalView.current
    val isCompressingInline = webCompressionState is WebCompressionState.Preparing ||
        webCompressionState is WebCompressionState.Compressing
    DisposableEffect(currentView, isCompressingInline) {
        currentView.keepScreenOn = isCompressingInline
        onDispose { currentView.keepScreenOn = false }
    }

    fun deliverWebCallback(uris: Array<Uri>?) {
        val cb = pendingFileCallback
        pendingFileCallback = null
        runCatching { cb?.onReceiveValue(uris) }
    }

    fun handleSelectedMediaUri(
        uri: Uri,
        mediaType: GalleryMediaType,
        displayName: String? = null
    ) {
        if (galleryPurpose == GalleryPickerPurpose.MANUAL_COMPRESS) {
            onManualVideoSelected(uri)
            return
        }

        val alreadyLiveCompressed = mediaType == GalleryMediaType.VIDEO &&
            !displayName.isNullOrBlank() &&
            displayName in prefs.liveCompressedNames

        // Website upload flow: attach directly if already live-compressed during recording or if Auto Compress is OFF
        if (mediaType == GalleryMediaType.VIDEO && prefs.autoCompressEnabled && !alreadyLiveCompressed) {
            onCompressForWebUpload(
                uri,
                { compressedUri, bannerMsg ->
                    deliverWebCallback(arrayOf(compressedUri))
                    statusBanner = bannerMsg
                },
                {
                    deliverWebCallback(null)
                }
            )
        } else {
            deliverWebCallback(arrayOf(uri))
            statusBanner = when {
                alreadyLiveCompressed -> "Already live-compressed during recording — attached!"
                mediaType == GalleryMediaType.VIDEO -> "Original video attached (Auto Compress OFF)"
                else -> "Image attached"
            }
        }
    }

    // Ensure WebView callback isn't left dangling if composable disposes
    DisposableEffect(Unit) {
        onDispose {
            deliverWebCallback(null)
        }
    }

    // Hardware Back button handles url edit -> drawer -> gallery -> inline cancel -> WebView history
    BackHandler(
        enabled = isEditingUrl ||
            drawerState.isOpen ||
            showGallerySheet ||
            isCompressingInline ||
            (webViewRef?.canGoBack() == true)
    ) {
        when {
            isEditingUrl -> {
                isEditingUrl = false
                keyboardController?.hide()
            }
            isCompressingInline -> {
                onCancelWebCompression()
                deliverWebCallback(null)
            }
            showGallerySheet -> {
                showGallerySheet = false
                if (galleryPurpose == GalleryPickerPurpose.WEB_UPLOAD) {
                    deliverWebCallback(null)
                }
            }
            drawerState.isOpen -> {
                scope.launch { drawerState.close() }
            }
            webViewRef?.canGoBack() == true -> {
                webViewRef?.goBack()
            }
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = drawerState.isOpen,
        drawerContent = {
            SettingsDrawerContent(
                prefs = prefs,
                historyCount = historyCount,
                totalBytesSaved = totalBytesSaved,
                onAutoCompressChange = onAutoCompressChange,
                onSelectCodec = onSelectCodec,
                onSelectQualityPreset = onSelectQualityPreset,
                onCustomCrfChange = onCustomCrfChange,
                onCustomAudioBitrateChange = onCustomAudioBitrateChange,
                onSelectResolution = onSelectResolution,
                onCustomTargetMbChange = onCustomTargetMbChange,
                onCopyMetadataChange = onCopyMetadataChange,
                onRemoveAudioChange = onRemoveAudioChange,
                onAudioVolumeChange = onAudioVolumeChange,
                onResetAudioVolume = onResetAudioVolume,
                onAutoSaveGalleryChange = onAutoSaveGalleryChange,
                mediaAccessLevel = mediaAccessLevel,
                isRecorderOverlayVisible = isRecorderOverlayVisible,
                recordingState = recordingState,
                onToggleRecorderOverlay = { enable ->
                    if (enable) scope.launch { drawerState.close() }
                    onToggleRecorderOverlay(enable)
                },
                onStartOrStopScreenRecording = {
                    scope.launch { drawerState.close() }
                    onStartOrStopScreenRecording()
                },
                onSelectScreenRecordResolution = onSelectScreenRecordResolution,
                onSelectScreenRecordSizeRate = onSelectScreenRecordSizeRate,
                onAllowSingleAppRecordingChange = onAllowSingleAppRecordingChange,
                onLiveCompressWhileRecordingChange = onLiveCompressWhileRecordingChange,
                onShowLiveCompressPercentChange = onShowLiveCompressPercentChange,
                onRequestMediaPermission = onRequestMediaPermission,
                onOpenDefaultBrowserSettings = {
                    scope.launch { drawerState.close() }
                    onOpenDefaultBrowserSettings()
                },
                onOpenManualCompress = {
                    scope.launch { drawerState.close() }
                    galleryPurpose = GalleryPickerPurpose.MANUAL_COMPRESS
                    galleryInitialTab = GalleryMediaType.VIDEO
                    galleryLockedType = GalleryMediaType.VIDEO
                    onRefreshGallery()
                    showGallerySheet = true
                },
                onOpenHistoryStudio = {
                    scope.launch { drawerState.close() }
                    onOpenHistoryStudio()
                },
                onGoTasksHome = {
                    scope.launch { drawerState.close() }
                    webViewRef?.loadUrl(DEFAULT_TASKS_URL)
                },
                onCloseDrawer = {
                    scope.launch { drawerState.close() }
                }
            )
        }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Clean Browser Top Bar: Left Menu | Center Live URL Bar | Right Refresh
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shadowElevation = 2.dp
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp)
                                .padding(horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            // Left Top Menu Button
                            IconButton(
                                onClick = {
                                    isEditingUrl = false
                                    keyboardController?.hide()
                                    scope.launch { drawerState.open() }
                                },
                                modifier = Modifier.testTag("open_settings_menu_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Menu,
                                    contentDescription = "Open compression settings menu",
                                    tint = MaterialTheme.colorScheme.onSurface
                                )
                            }

                            // Center Live Webpage URL Address Bar
                            val isSecureUrl = currentUrl.startsWith("https://", ignoreCase = true)
                            val displayUrl = currentUrl
                                .removePrefix("https://")
                                .removePrefix("http://")
                                .removeSuffix("/")

                            fun submitDraftUrl() {
                                val trimmed = urlDraft.trim()
                                isEditingUrl = false
                                keyboardController?.hide()
                                if (trimmed.isBlank()) return
                                val lower = trimmed.lowercase()
                                if (lower.startsWith("javascript:") || lower.startsWith("file:") || lower.startsWith("data:")) {
                                    return
                                }
                                val targetUrl = if (lower.startsWith("http://") || lower.startsWith("https://")) {
                                    trimmed
                                } else {
                                    "https://$trimmed"
                                }
                                currentUrl = targetUrl
                                webViewRef?.loadUrl(targetUrl)
                            }

                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                border = BorderStroke(
                                    width = 1.dp,
                                    color = if (isEditingUrl) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outlineVariant
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(38.dp)
                                    .clickable(enabled = !isEditingUrl) {
                                        urlDraft = currentUrl
                                        isEditingUrl = true
                                    }
                                    .testTag("browser_url_bar")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isSecureUrl) Icons.Filled.Lock else Icons.Filled.Public,
                                        contentDescription = null,
                                        tint = if (isSecureUrl) MaterialTheme.colorScheme.secondary
                                        else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    if (isEditingUrl) {
                                        BasicTextField(
                                            value = urlDraft,
                                            onValueChange = { urlDraft = it },
                                            singleLine = true,
                                            textStyle = MaterialTheme.typography.bodySmall.copy(
                                                color = MaterialTheme.colorScheme.onSurface
                                            ),
                                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                            keyboardOptions = KeyboardOptions(
                                                keyboardType = KeyboardType.Uri,
                                                imeAction = ImeAction.Go
                                            ),
                                            keyboardActions = KeyboardActions(
                                                onGo = { submitDraftUrl() },
                                                onDone = { submitDraftUrl() }
                                            ),
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("browser_url_input")
                                        )
                                        Icon(
                                            imageVector = Icons.Filled.Close,
                                            contentDescription = "Cancel editing URL",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier
                                                .size(18.dp)
                                                .clickable {
                                                    isEditingUrl = false
                                                    keyboardController?.hide()
                                                }
                                        )
                                    } else {
                                        Text(
                                            text = displayUrl,
                                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }

                            // Refresh webpage button
                            IconButton(
                                onClick = {
                                    isEditingUrl = false
                                    keyboardController?.hide()
                                    webViewRef?.reload()
                                },
                                modifier = Modifier.testTag("webview_refresh_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Refresh,
                                    contentDescription = "Reload page",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        if (isPageLoading && pageLoadProgress in 1..99) {
                            LinearProgressIndicator(
                                progress = { pageLoadProgress / 100f },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(2.5.dp),
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = Color.Transparent
                            )
                        }
                    }
                }

                // Main WebView hosting https://earningxlifafa.com/tasks
                AndroidView(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            // Direct hardware compositing & clean touch handling so horizontal slide-to-claim never freezes
                            isScrollbarFadingEnabled = true
                            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
                            isNestedScrollingEnabled = false
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
                            }

                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.databaseEnabled = true
                            settings.cacheMode = WebSettings.LOAD_DEFAULT
                            settings.allowFileAccess = false
                            settings.allowContentAccess = true
                            settings.loadsImagesAutomatically = true
                            settings.blockNetworkImage = false
                            settings.useWideViewPort = true
                            settings.loadWithOverviewMode = true
                            settings.setSupportZoom(false)
                            settings.builtInZoomControls = false
                            settings.displayZoomControls = false
                            settings.mediaPlaybackRequiresUserGesture = false
                            settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                            settings.setSupportMultipleWindows(false)
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                                settings.offscreenPreRaster = true
                            }
                            // Use standard mobile Chrome User-Agent (removes "; wv" token for faster CDN/upload handling)
                            settings.userAgentString = settings.userAgentString.replace("; wv", "")

                            val cookieManager = CookieManager.getInstance()
                            cookieManager.setAcceptCookie(true)
                            cookieManager.setAcceptThirdPartyCookies(this, true)

                            addJavascriptInterface(tapHintHolder, "CoreCompressPickerBridge")

                            webViewClient = object : WebViewClient() {
                                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                    isPageLoading = true
                                    if (!url.isNullOrBlank()) {
                                        currentUrl = url
                                    }
                                }

                                override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                                    super.doUpdateVisitedHistory(view, url, isReload)
                                    if (!url.isNullOrBlank()) {
                                        currentUrl = url
                                    }
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    isPageLoading = false
                                    if (!url.isNullOrBlank()) {
                                        currentUrl = url
                                    }
                                    scope.launch(Dispatchers.IO) {
                                        runCatching { CookieManager.getInstance().flush() }
                                    }
                                    // Lightweight listener to detect whether the user tapped Screen recording (video) or Screenshot (image)
                                    view?.evaluateJavascript(
                                        """
                                        (function() {
                                          if (window.__ccUploadHooked) return;
                                          window.__ccUploadHooked = true;
                                          function detectUploadKind(target) {
                                            try {
                                              var el = target;
                                              var depth = 0;
                                              while (el && depth < 6) {
                                                var info = '';
                                                if (el.tagName === 'INPUT' && el.type === 'file') {
                                                  info = (el.accept || '') + ' ' + (el.name || '') + ' ' + (el.id || '');
                                                } else {
                                                  var inputChild = el.querySelector ? el.querySelector('input[type="file"]') : null;
                                                  if (inputChild) {
                                                    info += ' ' + (inputChild.accept || '') + ' ' + (inputChild.name || '') + ' ' + (inputChild.id || '');
                                                  }
                                                  var txt = (el.innerText || el.textContent || '');
                                                  if (txt && txt.length < 160) info += ' ' + txt;
                                                }
                                                var lower = info.toLowerCase();
                                                var isVid = lower.indexOf('screen recording') !== -1 ||
                                                            lower.indexOf('recording') !== -1 ||
                                                            lower.indexOf('mp4') !== -1 ||
                                                            lower.indexOf('mov') !== -1 ||
                                                            lower.indexOf('video') !== -1;
                                                var isImg = lower.indexOf('screenshot') !== -1 ||
                                                            lower.indexOf('comment shot') !== -1 ||
                                                            lower.indexOf('png') !== -1 ||
                                                            lower.indexOf('jpg') !== -1 ||
                                                            lower.indexOf('jpeg') !== -1 ||
                                                            lower.indexOf('image') !== -1;
                                                if (isVid && !isImg) {
                                                  CoreCompressPickerBridge.onUploadTapHint('video');
                                                  return;
                                                }
                                                if (isImg && !isVid) {
                                                  CoreCompressPickerBridge.onUploadTapHint('image');
                                                  return;
                                                }
                                                el = el.parentElement;
                                                depth++;
                                              }
                                            } catch (err) {}
                                          }
                                          document.addEventListener('click', function(e) { detectUploadKind(e.target); }, true);
                                          document.addEventListener('touchstart', function(e) { detectUploadKind(e.target); }, true);
                                        })();
                                        """.trimIndent(),
                                        null
                                    )
                                }

                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): Boolean {
                                    val reqUri = request?.url ?: return false
                                    val url = reqUri.toString()
                                    val scheme = reqUri.scheme.orEmpty().lowercase()
                                    val host = reqUri.host.orEmpty().lowercase()

                                    // Block unsafe schemes inside WebView
                                    if (scheme == "file" || scheme == "javascript" || scheme == "data" || scheme == "content") {
                                        return true
                                    }

                                    // Keep earningxlifafa.com inside WebView
                                    if ((scheme == "http" || scheme == "https") && host.contains("earningxlifafa.com")) {
                                        return false
                                    }

                                    // Handle intent:// safely without allowing internal component launches
                                    if (scheme == "intent") {
                                        return runCatching {
                                            val intent = Intent.parseUri(url, Intent.URI_INTENT_SCHEME).apply {
                                                addCategory(Intent.CATEGORY_BROWSABLE)
                                                component = null
                                                selector = null
                                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                                    addFlags(Intent.FLAG_ACTIVITY_REQUIRE_NON_BROWSER)
                                                }
                                            }
                                            val fallbackUrl = intent.getStringExtra("browser_fallback_url")
                                            val launched = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                                runCatching {
                                                    ctx.startActivity(intent)
                                                    true
                                                }.getOrDefault(false)
                                            } else {
                                                val resolved = ctx.packageManager.resolveActivity(intent, 0)
                                                if (resolved != null && resolved.activityInfo?.packageName != ctx.packageName) {
                                                    ctx.startActivity(intent)
                                                    true
                                                } else {
                                                    false
                                                }
                                            }
                                            if (!launched && !fallbackUrl.isNullOrBlank() &&
                                                (fallbackUrl.startsWith("https://") || fallbackUrl.startsWith("http://"))
                                            ) {
                                                view?.loadUrl(fallbackUrl)
                                            }
                                            true
                                        }.getOrDefault(true)
                                    }

                                    // Route non-HTTP custom app schemes (tg://, vnd.youtube://, whatsapp://, mailto:, tel:)
                                    val isExternalAppScheme = scheme != "http" && scheme != "https"
                                    val isExternalTaskHost = host.contains("youtube.com") ||
                                        host.contains("youtu.be") ||
                                        host.contains("t.me") ||
                                        host.contains("telegram.me") ||
                                        host.contains("instagram.com") ||
                                        host.contains("whatsapp.com") ||
                                        host.contains("play.google.com")

                                    if (isExternalAppScheme || isExternalTaskHost) {
                                        return runCatching {
                                            val intent = Intent(Intent.ACTION_VIEW, reqUri).apply {
                                                addCategory(Intent.CATEGORY_BROWSABLE)
                                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !isExternalAppScheme) {
                                                    // Opens native app (YouTube/Telegram) and never loops back to CoreCompress
                                                    addFlags(Intent.FLAG_ACTIVITY_REQUIRE_NON_BROWSER)
                                                }
                                            }
                                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                                ctx.startActivity(intent)
                                                true
                                            } else {
                                                val resolved = ctx.packageManager.resolveActivity(intent, 0)
                                                if (resolved != null && resolved.activityInfo?.packageName != ctx.packageName) {
                                                    ctx.startActivity(intent)
                                                    true
                                                } else {
                                                    isExternalAppScheme
                                                }
                                            }
                                        }.getOrDefault(isExternalAppScheme)
                                    }
                                    return false
                                }

                                override fun onRenderProcessGone(
                                    view: WebView?,
                                    detail: android.webkit.RenderProcessGoneDetail?
                                ): Boolean {
                                    isPageLoading = false
                                    return true
                                }
                            }

                            webChromeClient = object : WebChromeClient() {
                                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                    pageLoadProgress = newProgress
                                    isPageLoading = newProgress < 100
                                }

                                override fun onShowFileChooser(
                                    webView: WebView?,
                                    filePathCallback: ValueCallback<Array<Uri>>?,
                                    fileChooserParams: FileChooserParams?
                                ): Boolean {
                                    // Cancel any stale previous callback first so Chromium never freezes
                                    pendingFileCallback?.onReceiveValue(null)
                                    pendingFileCallback = filePathCallback

                                    val rawAccept = fileChooserParams?.acceptTypes
                                        ?.filter { it.isNotBlank() }
                                        ?.joinToString(",")
                                        ?.lowercase()
                                        .orEmpty()

                                    val acceptsImage = rawAccept.contains("image") ||
                                        rawAccept.contains("png") ||
                                        rawAccept.contains("jpg") ||
                                        rawAccept.contains("jpeg") ||
                                        rawAccept.contains("webp") ||
                                        rawAccept.contains("heic")
                                    val acceptsVideo = rawAccept.contains("video") ||
                                        rawAccept.contains("mp4") ||
                                        rawAccept.contains("mov") ||
                                        rawAccept.contains("mkv") ||
                                        rawAccept.contains("webm") ||
                                        rawAccept.contains("3gp")

                                    val recentHint = if (System.currentTimeMillis() - tapHintHolder.lastHintTimeMs <= 4000L) {
                                        tapHintHolder.lastHint
                                    } else {
                                        ""
                                    }

                                    // Strict separation: Video slot shows ONLY Videos, Image slot shows ONLY Images
                                    val resolvedLock: GalleryMediaType? = when {
                                        acceptsVideo && !acceptsImage -> GalleryMediaType.VIDEO
                                        acceptsImage && !acceptsVideo -> GalleryMediaType.IMAGE
                                        recentHint == "video" -> GalleryMediaType.VIDEO
                                        recentHint == "image" -> GalleryMediaType.IMAGE
                                        else -> null
                                    }

                                    galleryPurpose = GalleryPickerPurpose.WEB_UPLOAD
                                    galleryLockedType = resolvedLock
                                    galleryInitialTab = resolvedLock ?: GalleryMediaType.VIDEO
                                    onRefreshGallery()
                                    showGallerySheet = true
                                    return true
                                }
                            }

                            val startUrl = incomingBrowserUrl?.url ?: DEFAULT_TASKS_URL
                            if (incomingBrowserUrl != null) {
                                onConsumeIncomingUrl()
                            }
                            loadUrl(startUrl)
                            webViewRef = this
                        }
                    },
                    onRelease = { view ->
                        if (webViewRef === view) {
                            webViewRef = null
                        }
                        runCatching {
                            view.stopLoading()
                            view.removeJavascriptInterface("CoreCompressPickerBridge")
                            view.destroy()
                        }
                    }
                )
            }

            // Floating Status Confirmation Toast after attaching compressed/original media
            AnimatedVisibility(
                visible = statusBanner != null,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 16.dp, vertical = 16.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xFF1A261B),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary),
                    shadowElevation = 6.dp
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = statusBanner.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            color = Color.White
                        )
                    }
                }
            }

            // Inline Auto-Compression Progress / Error Overlay (preserves WebView state completely)
            if (webCompressionState !is WebCompressionState.Idle) {
                InlineWebCompressionOverlay(
                    state = webCompressionState,
                    onCancel = {
                        onCancelWebCompression()
                        deliverWebCallback(null)
                    },
                    onDismissError = {
                        onDismissWebCompressionError()
                        deliverWebCallback(null)
                    }
                )
            }
        }
    }

    // Custom In-App Native MediaStore Gallery Sheet (strictly separated Videos / Images, Newest First)
    if (showGallerySheet) {
        InAppMediaGallerySheet(
            initialTab = galleryInitialTab,
            videos = galleryVideos,
            images = galleryImages,
            videoAlbums = videoAlbums,
            imageAlbums = imageAlbums,
            mediaAccessLevel = mediaAccessLevel,
            isScanning = isScanningGallery,
            autoCompressBadge = galleryPurpose == GalleryPickerPurpose.WEB_UPLOAD && prefs.autoCompressEnabled,
            lockedMediaType = galleryLockedType,
            onSelectItem = { item ->
                showGallerySheet = false
                handleSelectedMediaUri(
                    uri = Uri.parse(item.uriString),
                    mediaType = item.mediaType,
                    displayName = item.displayName
                )
            },
            onRequestMediaPermission = onRequestMediaPermission,
            onOpenAppSettings = onOpenAppSettings,
            onRefreshClick = onRefreshGallery,
            onDismiss = {
                showGallerySheet = false
                if (galleryPurpose == GalleryPickerPurpose.WEB_UPLOAD) {
                    deliverWebCallback(null)
                }
            }
        )
    }
}

@Composable
private fun InlineWebCompressionOverlay(
    state: WebCompressionState,
    onCancel: () -> Unit,
    onDismissError: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.78f))
            .clickable(enabled = false) {},
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 380.dp)
                .padding(horizontal = 24.dp)
        ) {
            when (state) {
                is WebCompressionState.Preparing -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        CircularProgressIndicator(
                            color = MaterialTheme.colorScheme.primary,
                            strokeWidth = 3.dp
                        )
                        Text(
                            text = "Preparing Video…",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Starting auto-compression before attaching to page",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                is WebCompressionState.Compressing -> {
                    val animatedProgress by animateFloatAsState(
                        targetValue = state.progressPercent / 100f,
                        animationSpec = tween(220),
                        label = "inline_progress"
                    )
                    val trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
                    val activeColor = if (state.progressPercent >= 95) MaterialTheme.colorScheme.secondary
                    else MaterialTheme.colorScheme.primary

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Text(
                            text = "Compressing Video",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = state.fileName,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.size(136.dp)
                        ) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val strokePx = 10.dp.toPx()
                                val inset = strokePx / 2f
                                val arcSize = Size(size.width - strokePx, size.height - strokePx)
                                drawArc(
                                    color = trackColor,
                                    startAngle = 0f,
                                    sweepAngle = 360f,
                                    useCenter = false,
                                    topLeft = Offset(inset, inset),
                                    size = arcSize,
                                    style = Stroke(width = strokePx, cap = StrokeCap.Round)
                                )
                                drawArc(
                                    color = activeColor,
                                    startAngle = -90f,
                                    sweepAngle = (animatedProgress * 360f).coerceAtLeast(5f),
                                    useCenter = false,
                                    topLeft = Offset(inset, inset),
                                    size = arcSize,
                                    style = Stroke(width = strokePx, cap = StrokeCap.Round)
                                )
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "${state.progressPercent}%",
                                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = state.etaMs?.let { "ETA ${CompressionCalculator.formatDuration(it)}" } ?: "Compressing…",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            }
                        }

                        LinearProgressIndicator(
                            progress = { animatedProgress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant,
                            strokeCap = StrokeCap.Round
                        )

                        Text(
                            text = "${state.modeLabel} • ${state.resolutionLabel} • ${state.qualityLabel}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        OutlinedButton(
                            onClick = onCancel,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp)
                                .testTag("cancel_inline_compression_button"),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                        ) {
                            Text("Cancel", color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }

                is WebCompressionState.Error -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(42.dp)
                        )
                        Text(
                            text = "Compression Failed",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = state.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Button(
                            onClick = onDismissError,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                        ) {
                            Text("Close", color = Color.White)
                        }
                    }
                }

                WebCompressionState.Idle -> Unit
            }
        }
    }
}
