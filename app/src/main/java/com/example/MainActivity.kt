package com.example

import android.Manifest
import android.app.role.RoleManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.compression.CompressionJobState
import com.example.media.InAppMediaRepository
import com.example.media.MediaAccessLevel
import com.example.recorder.FloatingOverlayService
import com.example.recorder.ScreenCapturePermissionActivity
import com.example.recorder.ScreenRecorderCoordinator
import com.example.recorder.ScreenRecordingService
import com.example.recorder.ScreenRecordingState
import com.example.ui.CompressorViewModel
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.IncomingBrowserUrl
import com.example.ui.screens.ProcessingScreen
import com.example.ui.screens.ResultComparisonScreen
import com.example.ui.screens.SelectResolutionQualityScreen
import com.example.ui.screens.TaskBrowserScreen
import com.example.ui.theme.CoreCompressTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.Serializable

@Serializable
data object BrowserRoute

@Serializable
data object HomeRoute

@Serializable
data object ConfigureRoute

@Serializable
data object ProcessingRoute

@Serializable
data object ResultRoute

class MainActivity : ComponentActivity() {
    private val incomingSharedVideoUri = MutableStateFlow<Uri?>(null)
    private val incomingBrowserUrl = MutableStateFlow<IncomingBrowserUrl?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingIntent(intent)
        setContent {
            CoreCompressTheme {
                val sharedUri by incomingSharedVideoUri.collectAsStateWithLifecycle()
                val externalUrl by incomingBrowserUrl.collectAsStateWithLifecycle()
                CoreCompressApp(
                    incomingSharedUri = sharedUri,
                    onConsumeSharedUri = { incomingSharedVideoUri.value = null },
                    incomingBrowserUrl = externalUrl,
                    onConsumeIncomingUrl = { incomingBrowserUrl.value = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return

        // Handle web links opened from Telegram, WhatsApp, or when CoreCompress is set as Default Browser
        if (intent.action == Intent.ACTION_VIEW && intent.data != null) {
            val safeUrl = sanitizeExternalWebUrl(intent.data)
            if (safeUrl != null) {
                incomingBrowserUrl.value = IncomingBrowserUrl(
                    url = safeUrl,
                    requestId = System.nanoTime()
                )
                return
            }
        }

        if (intent.action == Intent.ACTION_SEND && intent.type?.startsWith("video/") == true) {
            val uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(Intent.EXTRA_STREAM)
            }
            if (uri != null) {
                incomingSharedVideoUri.value = uri
            }
        }
    }

    private fun sanitizeExternalWebUrl(uri: Uri?): String? {
        if (uri == null) return null
        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme != "http" && scheme != "https") return null
        if (uri.host.isNullOrBlank()) return null
        val raw = uri.toString().trim()
        if (raw.any { it.isISOControl() }) return null
        return raw
    }
}

@Composable
fun CoreCompressApp(
    incomingSharedUri: Uri? = null,
    onConsumeSharedUri: () -> Unit = {},
    incomingBrowserUrl: IncomingBrowserUrl? = null,
    onConsumeIncomingUrl: () -> Unit = {},
    viewModel: CompressorViewModel = viewModel()
) {
    val navController = rememberNavController()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val prefs by viewModel.savedPreferences.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val totalBytesSaved by viewModel.totalBytesSaved.collectAsStateWithLifecycle()
    val mediaAccessLevel by viewModel.mediaAccessLevel.collectAsStateWithLifecycle()
    val galleryVideos by viewModel.galleryVideos.collectAsStateWithLifecycle()
    val galleryImages by viewModel.galleryImages.collectAsStateWithLifecycle()
    val videoAlbums by viewModel.videoAlbums.collectAsStateWithLifecycle()
    val imageAlbums by viewModel.imageAlbums.collectAsStateWithLifecycle()
    val isScanningGallery by viewModel.isScanningGallery.collectAsStateWithLifecycle()
    val webCompressionState by viewModel.webCompressionState.collectAsStateWithLifecycle()
    val isRecorderOverlayVisible by ScreenRecorderCoordinator.isOverlayVisible.collectAsStateWithLifecycle()
    val recordingState by ScreenRecorderCoordinator.recordingState.collectAsStateWithLifecycle()
    val lastSavedRecording by ScreenRecorderCoordinator.lastSavedEvent.collectAsStateWithLifecycle()

    // Immediately refresh gallery whenever a screen recording finishes saving
    LaunchedEffect(lastSavedRecording) {
        if (lastSavedRecording != null) {
            ScreenRecorderCoordinator.consumeSavedEvent()
            viewModel.refreshMediaAccessAndGallery(force = true)
        }
    }

    val isLoadingVideo by viewModel.isLoadingVideo.collectAsStateWithLifecycle()
    val config by viewModel.config.collectAsStateWithLifecycle()
    val plan by viewModel.plan.collectAsStateWithLifecycle()
    val thumbnail by viewModel.selectedThumbnail.collectAsStateWithLifecycle()
    val downscalePresets by viewModel.downscalePresets.collectAsStateWithLifecycle()
    val jobState by viewModel.jobState.collectAsStateWithLifecycle()
    val activeResult by viewModel.activeResult.collectAsStateWithLifecycle()
    val gallerySaveStatus by viewModel.gallerySaveStatus.collectAsStateWithLifecycle()

    // Runtime Photos & Videos permission launcher (matches Android 14+ Allow limited / Allow all dialog)
    val mediaPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.refreshMediaAccessAndGallery(force = true)
    }

    // Request Photos & Videos permission smoothly on initial launch if not yet granted
    LaunchedEffect(Unit) {
        if (InAppMediaRepository.getMediaAccessLevel(context) == MediaAccessLevel.NONE) {
            mediaPermissionLauncher.launch(InAppMediaRepository.requiredMediaPermissions())
        }
    }

    // Refresh media permission status & newest videos/images whenever returning to the app
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshMediaAccessAndGallery()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Default Browser Role launcher (Android 10+ native prompt to set CoreCompress as Default Browser)
    val defaultBrowserRoleLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { /* User completed or dismissed the Default Browser dialog */ }

    fun openDefaultBrowserSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roleManager = context.getSystemService(RoleManager::class.java)
            if (roleManager != null &&
                roleManager.isRoleAvailable(RoleManager.ROLE_BROWSER) &&
                !roleManager.isRoleHeld(RoleManager.ROLE_BROWSER)
            ) {
                runCatching {
                    defaultBrowserRoleLauncher.launch(
                        roleManager.createRequestRoleIntent(RoleManager.ROLE_BROWSER)
                    )
                    return
                }
            }
        }
        runCatching {
            val intent = Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    // If a web link arrives from Telegram/etc. while on another screen, return to BrowserRoute immediately
    LaunchedEffect(incomingBrowserUrl) {
        if (incomingBrowserUrl != null) {
            navController.navigate(BrowserRoute) {
                popUpTo(BrowserRoute) { inclusive = false }
                launchSingleTop = true
            }
        }
    }

    LaunchedEffect(incomingSharedUri) {
        val uri = incomingSharedUri ?: return@LaunchedEffect
        onConsumeSharedUri()
        viewModel.onVideoUriSelected(uri) {
            navController.navigate(ConfigureRoute) {
                launchSingleTop = true
            }
        }
    }

    var pendingStartAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var pendingOverlayAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        pendingStartAction?.invoke()
        pendingStartAction = null
    }

    val overlayPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        if (Settings.canDrawOverlays(context)) {
            pendingOverlayAction?.invoke()
        }
        pendingOverlayAction = null
    }

    fun launchWithOptionalNotificationPermission(action: () -> Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (granted) {
                action()
            } else {
                pendingStartAction = action
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        } else {
            action()
        }
    }

    fun ensureOverlayAndRun(onGranted: () -> Unit) {
        if (Settings.canDrawOverlays(context)) {
            onGranted()
        } else {
            pendingOverlayAction = onGranted
            val overlayIntent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:${context.packageName}")
            )
            overlayPermissionLauncher.launch(overlayIntent)
        }
    }

    fun handleToggleRecorderOverlay(enable: Boolean) {
        if (enable) {
            ensureOverlayAndRun {
                FloatingOverlayService.show(context)
            }
        } else {
            FloatingOverlayService.hide(context)
        }
    }

    fun handleStartOrStopRecording() {
        when (recordingState) {
            is ScreenRecordingState.Recording -> {
                ScreenRecordingService.stopRecording(context)
            }
            is ScreenRecordingState.Idle -> {
                launchWithOptionalNotificationPermission {
                    if (Settings.canDrawOverlays(context)) {
                        FloatingOverlayService.show(context)
                        ScreenCapturePermissionActivity.launch(context)
                    } else {
                        ensureOverlayAndRun {
                            FloatingOverlayService.show(context)
                            ScreenCapturePermissionActivity.launch(context)
                        }
                    }
                }
            }
            is ScreenRecordingState.Finalizing,
            is ScreenRecordingState.CompressionDone -> Unit
        }
    }

    // Launchers for Manual Studio screen
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.onVideoUriSelected(uri) {
                navController.navigate(ConfigureRoute)
            }
        }
    }

    val fileBrowserLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.onVideoUriSelected(uri) {
                navController.navigate(ConfigureRoute)
            }
        }
    }

    // Automatically advance from ProcessingScreen to ResultScreen when manual compression completes
    LaunchedEffect(jobState) {
        if (jobState is CompressionJobState.Completed) {
            navController.navigate(ResultRoute) {
                popUpTo(ProcessingRoute) { inclusive = true }
                launchSingleTop = true
            }
        }
    }

    NavHost(
        navController = navController,
        startDestination = BrowserRoute
    ) {
        composable<BrowserRoute> {
            TaskBrowserScreen(
                prefs = prefs,
                incomingBrowserUrl = incomingBrowserUrl,
                onConsumeIncomingUrl = onConsumeIncomingUrl,
                historyCount = history.size,
                totalBytesSaved = totalBytesSaved,
                galleryVideos = galleryVideos,
                galleryImages = galleryImages,
                videoAlbums = videoAlbums,
                imageAlbums = imageAlbums,
                mediaAccessLevel = mediaAccessLevel,
                isRecorderOverlayVisible = isRecorderOverlayVisible,
                recordingState = recordingState,
                isScanningGallery = isScanningGallery,
                webCompressionState = webCompressionState,
                onAutoCompressChange = viewModel::setAutoCompressEnabled,
                onSelectCodec = viewModel::setGlobalCodec,
                onSelectQualityPreset = viewModel::setGlobalQualityPreset,
                onCustomCrfChange = viewModel::setGlobalCustomCrf,
                onCustomAudioBitrateChange = viewModel::setGlobalCustomAudioBitrate,
                onSelectResolution = viewModel::setGlobalResolutionSetting,
                onCustomTargetMbChange = viewModel::setGlobalCustomTargetMb,
                onCopyMetadataChange = viewModel::setGlobalCopyMetadata,
                onRemoveAudioChange = viewModel::setGlobalRemoveAudio,
                onAudioVolumeChange = viewModel::setGlobalAudioVolume,
                onResetAudioVolume = viewModel::resetGlobalAudioVolume,
                onAutoSaveGalleryChange = viewModel::setAutoSaveToGallery,
                onToggleRecorderOverlay = ::handleToggleRecorderOverlay,
                onStartOrStopScreenRecording = ::handleStartOrStopRecording,
                onSelectScreenRecordResolution = viewModel::setScreenRecordResolution,
                onSelectScreenRecordSizeRate = viewModel::setScreenRecordSizeRate,
                onAllowSingleAppRecordingChange = viewModel::setAllowSingleAppRecording,
                onLiveCompressWhileRecordingChange = viewModel::setLiveCompressWhileRecording,
                onShowLiveCompressPercentChange = viewModel::setShowLiveCompressPercentInBubble,
                onRequestMediaPermission = {
                    mediaPermissionLauncher.launch(InAppMediaRepository.requiredMediaPermissions())
                },
                onOpenDefaultBrowserSettings = ::openDefaultBrowserSettings,
                onOpenAppSettings = {
                    val intent = Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", context.packageName, null)
                    ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                    context.startActivity(intent)
                },
                onRefreshGallery = viewModel::refreshGallery,
                onCompressForWebUpload = viewModel::compressForWebUpload,
                onCancelWebCompression = viewModel::cancelWebCompression,
                onDismissWebCompressionError = viewModel::dismissWebCompressionError,
                onManualVideoSelected = { uri ->
                    viewModel.onVideoUriSelected(uri) {
                        navController.navigate(ConfigureRoute)
                    }
                },
                onOpenHistoryStudio = {
                    navController.navigate(HomeRoute)
                }
            )
        }

        composable<HomeRoute> {
            HomeScreen(
                history = history,
                totalBytesSaved = totalBytesSaved,
                hevcSupported = viewModel.hevcSupported,
                isLoadingVideo = isLoadingVideo,
                onNavigateBack = { navController.popBackStack() },
                onPickVideoGallery = {
                    photoPickerLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                    )
                },
                onBrowseFiles = {
                    fileBrowserLauncher.launch(arrayOf("video/*"))
                },
                onOpenHistoryItem = { entity ->
                    viewModel.openHistoryItem(entity)
                    navController.navigate(ResultRoute)
                },
                onShareHistoryItem = { entity ->
                    viewModel.shareVideo(entity.outputFilePath, entity.outputFileName)
                },
                onDeleteHistoryItem = { entity ->
                    viewModel.deleteHistoryItem(entity)
                }
            )
        }

        composable<ConfigureRoute> {
            val currentConfig = config
            val currentPlan = plan
            if (currentConfig != null && currentPlan != null) {
                SelectResolutionQualityScreen(
                    config = currentConfig,
                    plan = currentPlan,
                    thumbnail = thumbnail,
                    downscalePresets = downscalePresets,
                    hevcSupported = viewModel.hevcSupported,
                    onNavigateBack = { navController.popBackStack() },
                    onOutputFileNameChange = viewModel::updateOutputFileName,
                    onCopyMetadataChange = viewModel::toggleCopyMetadata,
                    onRemoveAudioChange = viewModel::toggleRemoveAudio,
                    onAudioVolumeChange = viewModel::updateAudioVolume,
                    onResetAudioVolume = viewModel::resetAudioVolume,
                    onSelectCodec = viewModel::selectCodec,
                    onSelectQualityPreset = viewModel::selectQualityPreset,
                    onCustomCrfChange = viewModel::updateCustomCrf,
                    onCustomAudioBitrateChange = viewModel::updateCustomAudioBitrate,
                    onSelectResolution = viewModel::selectResolutionOption,
                    onPreviewClick = {
                        launchWithOptionalNotificationPermission {
                            viewModel.startPreviewCompression()
                            navController.navigate(ProcessingRoute)
                        }
                    },
                    onCompressClick = {
                        launchWithOptionalNotificationPermission {
                            viewModel.startFullCompression()
                            navController.navigate(ProcessingRoute)
                        }
                    }
                )
            }
        }

        composable<ProcessingRoute> {
            ProcessingScreen(
                jobState = jobState,
                onCancel = {
                    viewModel.cancelCompression()
                    navController.popBackStack()
                },
                onDismissError = {
                    viewModel.resetJobState()
                    navController.popBackStack()
                }
            )
        }

        composable<ResultRoute> {
            val currentResult = activeResult
            if (currentResult != null) {
                ResultComparisonScreen(
                    result = currentResult,
                    gallerySaveStatus = gallerySaveStatus,
                    onNavigateBack = {
                        viewModel.resetJobState()
                        navController.popBackStack()
                    },
                    onSaveToGallery = viewModel::saveResultToGallery,
                    onShare = {
                        viewModel.shareVideo(currentResult.outputFilePath, currentResult.outputFileName)
                    },
                    onCompressFullFromPreview = {
                        launchWithOptionalNotificationPermission {
                            viewModel.startFullCompression()
                            navController.navigate(ProcessingRoute) {
                                popUpTo(ResultRoute) { inclusive = true }
                            }
                        }
                    },
                    onDoneHome = {
                        viewModel.resetJobState()
                        navController.navigate(BrowserRoute) {
                            popUpTo(BrowserRoute) { inclusive = true }
                        }
                    }
                )
            }
        }
    }
}
