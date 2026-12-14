package com.mywrcoach

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                MaterialTheme(
                    colorScheme = darkColorScheme(
                        background = Color(0xFF0B0F17),
                        surface = Color(0xFF131A26),
                        primary = Color(0xFFD49B35),
                        onBackground = Color(0xFFF1F5F9),
                        onSurface = Color(0xFFF1F5F9)
                    )
                ) {
                    MyWrCoachApp()
                }
            }
        }
    }
}

@Composable
fun MyWrCoachApp() {
    val context = LocalContext.current
    val prefs = remember { CoachStorage.prefs(context) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var currentTab by remember { mutableStateOf(CoachTab.HOME) }
    val initialProfile = remember { CoachStorage.loadSavedProfile(prefs) }

    var selectedRole by remember { mutableStateOf(initialProfile.first) }
    var selectedChampion by remember { mutableStateOf(initialProfile.second) }
    var minimapPlacement by remember { mutableStateOf(CoachStorage.loadMinimapPlacement(prefs)) }

    var isReadingVideo by remember { mutableStateOf(false) }
    var videoMeta by remember { mutableStateOf(CoachStorage.loadSavedVideo(prefs)) }
    var videoError by remember { mutableStateOf<String?>(null) }

    var matchResult by remember { mutableStateOf("خسارة") }
    var killsText by remember { mutableStateOf("4") }
    var deathsText by remember { mutableStateOf("5") }
    var assistsText by remember { mutableStateOf("3") }
    var focusMinText by remember { mutableStateOf("00") }
    var focusSecText by remember { mutableStateOf("30") }
    var selectedCause by remember { mutableStateOf(WR_DEATH_CAUSES.first()) }
    var selectedAttribution by remember { mutableStateOf(WR_ATTRIBUTION_OPTIONS.first()) }
    var playerNoteText by remember { mutableStateOf("") }
    var validationError by remember { mutableStateOf<String?>(null) }

    var isExtractingFrames by remember { mutableStateOf(false) }
    var frameBundles by remember { mutableStateOf<List<ExtractedFrameBundle>>(emptyList()) }
    var reportsHistory by remember { mutableStateOf<List<MatchCoachReport>>(emptyList()) }
    var activeReport by remember { mutableStateOf<MatchCoachReport?>(null) }
    var drillCounts by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }

    LaunchedEffect(Unit) {
        val loadedReports = withContext(Dispatchers.IO) { CoachStorage.loadReports(prefs) }
        val loadedDrills = withContext(Dispatchers.IO) { CoachStorage.loadDrillCounts(prefs) }
        reportsHistory = loadedReports
        activeReport = loadedReports.firstOrNull()
        drillCounts = loadedDrills
    }

    val videoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        isReadingVideo = true
        videoError = null
        validationError = null
        frameBundles = emptyList()

        scope.launch {
            val permissionGranted = runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }.isSuccess

            val result = withContext(Dispatchers.IO) {
                VideoFrameProcessor.readLocalVideoMeta(context, uri)
            }
            isReadingVideo = false
            result.onSuccess { meta ->
                videoMeta = meta.copy(retentionStatus = "بانتظار قرارك")
                val detected = LocalMatchEngine.detectRoleAndChampionFromName(meta.fileName)
                if (detected != null) {
                    selectedRole = detected.first
                    selectedChampion = detected.second
                }
                val halfSec = (meta.durationSec / 2).coerceAtLeast(1)
                focusMinText = String.format(Locale.US, "%02d", halfSec / 60)
                focusSecText = String.format(Locale.US, "%02d", halfSec % 60)
                if (!permissionGranted) {
                    videoError = "تعذر تثبيت صلاحية الوصول الدائمة؛ قد تحتاج لإعادة اختيار الفيديو بعد إغلاق التطبيق."
                }
                snackbarHostState.showSnackbar("تمت قراءة الفيديو محلياً")
            }.onFailure { err ->
                videoError = err.localizedMessage ?: "تعذر قراءة ملف الفيديو"
                if (permissionGranted) CoachStorage.releaseVideoPermission(context, uri)
            }
        }
    }

    Scaffold(
        containerColor = Color(0xFF0B0F17),
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        bottomBar = {
            NavigationBar(
                containerColor = Color(0xFF131A26),
                contentColor = Color(0xFFF1F5F9)
            ) {
                CoachTab.entries.forEach { tab ->
                    val selected = currentTab == tab
                    NavigationBarItem(
                        selected = selected,
                        onClick = { currentTab = tab },
                        icon = {
                            Text(
                                text = tab.badge,
                                color = if (selected) Color(0xFFD49B35) else Color(0xFF94A3B8),
                                fontWeight = FontWeight.Bold
                            )
                        },
                        label = {
                            Text(
                                text = tab.label,
                                maxLines = 1,
                                color = if (selected) Color(0xFFD49B35) else Color(0xFF94A3B8)
                            )
                        },
                        colors = NavigationBarItemDefaults.colors(
                            indicatorColor = Color(0xFF261E10)
                        )
                    )
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "MY WR COACH",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = Color(0xFFD49B35)
            )

            when (currentTab) {
                CoachTab.HOME -> HomeScreenContent(
                    selectedRole = selectedRole,
                    selectedChampion = selectedChampion,
                    latestReport = reportsHistory.firstOrNull(),
                    reportsCount = reportsHistory.size,
                    onGoToAnalyze = { currentTab = CoachTab.ANALYZE },
                    onGoToDrills = { currentTab = CoachTab.TRAINING }
                )

                CoachTab.ANALYZE -> AnalyzeScreenContent(
                    selectedRole = selectedRole,
                    selectedChampion = selectedChampion,
                    minimapPlacement = minimapPlacement,
                    onMinimapPlacementChange = { pos ->
                        minimapPlacement = pos
                        CoachStorage.saveMinimapPlacement(prefs, pos)
                    },
                    onSelectRole = { r ->
                        selectedRole = r
                        selectedChampion = WR_CHAMPIONS_BY_ROLE[r]?.firstOrNull().orEmpty()
                    },
                    onSelectChampion = { c -> selectedChampion = c },
                    onSaveProfile = {
                        val check = CoachStorage.saveProfile(prefs, selectedRole, selectedChampion)
                        scope.launch {
                            snackbarHostState.showSnackbar(
                                if (check.isValid) {
                                    "تم حفظ الإعدادات: $selectedRole · $selectedChampion"
                                } else {
                                    check.errorMessage ?: "تعذر حفظ الإعدادات"
                                }
                            )
                        }
                    },
                    isReadingVideo = isReadingVideo,
                    videoMeta = videoMeta,
                    videoError = videoError,
                    onPickVideo = { videoPickerLauncher.launch(arrayOf("video/*")) },
                    onKeepVideo = {
                        videoMeta?.let { meta ->
                            scope.launch {
                                val saved = withContext(Dispatchers.IO) { CoachStorage.saveVideoMeta(prefs, meta) }
                                if (saved) {
                                    videoMeta = meta.copy(retentionStatus = "محفوظ محلياً")
                                    snackbarHostState.showSnackbar("تم حفظ بيانات الفيديو محلياً")
                                }
                            }
                        }
                    },
                    onRemoveVideo = {
                        videoMeta?.let { meta ->
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    CoachStorage.removeSavedVideo(context, prefs, meta.uriString)
                                }
                                videoMeta = null
                                frameBundles = emptyList()
                                snackbarHostState.showSnackbar("تمت إزالة الفيديو من التطبيق")
                            }
                        }
                    },
                    matchResult = matchResult,
                    onResultChange = { matchResult = it },
                    killsText = killsText,
                    onKillsChange = { killsText = it.filter { c -> c.isDigit() }.take(2) },
                    deathsText = deathsText,
                    onDeathsChange = { deathsText = it.filter { c -> c.isDigit() }.take(2) },
                    assistsText = assistsText,
                    onAssistsChange = { assistsText = it.filter { c -> c.isDigit() }.take(2) },
                    focusMinText = focusMinText,
                    onFocusMinChange = { focusMinText = it.filter { c -> c.isDigit() }.take(3) },
                    focusSecText = focusSecText,
                    onFocusSecChange = { focusSecText = it.filter { c -> c.isDigit() }.take(2) },
                    selectedCause = selectedCause,
                    onCauseChange = { selectedCause = it },
                    selectedAttribution = selectedAttribution,
                    onAttributionChange = { selectedAttribution = it },
                    playerNoteText = playerNoteText,
                    onPlayerNoteChange = { playerNoteText = it },
                    validationError = validationError,
                    isExtractingFrames = isExtractingFrames,
                    frameBundles = frameBundles,
                    activeReport = activeReport,
                    onRunLocalAnalysis = {
                        val (check, kda) = LocalMatchEngine.validateMatchInput(
                            role = selectedRole,
                            champion = selectedChampion,
                            killsText = killsText,
                            deathsText = deathsText,
                            assistsText = assistsText,
                            focusMinText = focusMinText,
                            focusSecText = focusSecText,
                            videoMeta = videoMeta
                        )
                        if (!check.isValid || kda == null) {
                            validationError = check.errorMessage
                            return@AnalyzeScreenContent
                        }
                        validationError = null
                        val fSec = ((focusMinText.toIntOrNull() ?: 0) * 60) + (focusSecText.toIntOrNull() ?: 0)
                        val params = MatchInputParams(
                            role = selectedRole,
                            champion = selectedChampion,
                            result = matchResult,
                            kills = kda.first,
                            deaths = kda.second,
                            assists = kda.third,
                            focusTimestampSec = fSec,
                            selectedCause = selectedCause,
                            attribution = selectedAttribution,
                            playerNote = playerNoteText.trim()
                        )

                        isExtractingFrames = true
                        scope.launch {
                            val frames = if (videoMeta != null) {
                                withContext(Dispatchers.IO) {
                                    VideoFrameProcessor.extractMatchFramesWithMinimap(
                                        context = context,
                                        meta = videoMeta!!,
                                        focusSec = fSec,
                                        placement = minimapPlacement
                                    )
                                }
                            } else {
                                emptyList()
                            }
                            frameBundles = frames

                            val rep = LocalMatchEngine.buildLocalMatchReport(
                                params = params,
                                videoMeta = videoMeta,
                                frames = frames
                            )
                            val updatedHistory = withContext(Dispatchers.IO) {
                                CoachStorage.saveReport(prefs, rep)
                            }
                            reportsHistory = updatedHistory
                            activeReport = rep
                            isExtractingFrames = false
                            snackbarHostState.showSnackbar("تم التحليل المحلي وحفظ التقرير")
                        }
                    }
                )

                CoachTab.PROGRESS -> ProgressScreenContent(
                    reports = reportsHistory,
                    onOpenReport = { rep ->
                        activeReport = rep
                        currentTab = CoachTab.ANALYZE
                    }
                )

                CoachTab.TRAINING -> TrainingScreenContent(
                    reports = reportsHistory,
                    selectedRole = selectedRole,
                    drillCounts = drillCounts,
                    onCompleteDrill = { drillId ->
                        scope.launch {
                            drillCounts = withContext(Dispatchers.IO) {
                                CoachStorage.incrementDrillCount(prefs, drillId)
                            }
                            snackbarHostState.showSnackbar("تم تسجيل إتمام التمرين محلياً")
                        }
                    }
                )
            }
        }
    }
}
