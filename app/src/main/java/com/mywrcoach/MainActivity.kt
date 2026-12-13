package com.mywrcoach

import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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

private const val PREFS_NAME = "my_wr_coach_prefs"

private const val KEY_VIDEO_URI = "video_uri"
private const val KEY_VIDEO_NAME = "video_name"
private const val KEY_VIDEO_SIZE = "video_size"
private const val KEY_VIDEO_DURATION = "video_duration"
private const val KEY_VIDEO_WIDTH = "video_width"
private const val KEY_VIDEO_HEIGHT = "video_height"
private const val KEY_VIDEO_BITRATE = "video_bitrate"
private const val KEY_VIDEO_QUALITY = "video_quality"
private const val KEY_VIDEO_WARNING = "video_warning"

data class LocalVideoMeta(
    val uriString: String,
    val fileName: String,
    val sizeMb: Double,
    val durationSec: Int,
    val width: Int,
    val height: Int,
    val bitrateKbps: Int,
    val qualityLabel: String,
    val validationWarning: String?,
    val retentionStatus: String = "بانتظار قرارك"
)

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            CompositionLocalProvider(
                LocalLayoutDirection provides LayoutDirection.Rtl
            ) {
                MaterialTheme(
                    colorScheme = darkColorScheme(
                        background = Color(0xFF0B0F17),
                        surface = Color(0xFF131A26),
                        primary = Color(0xFFD49B35),
                        onBackground = Color(0xFFF1F5F9),
                        onSurface = Color(0xFFF1F5F9)
                    )
                ) {
                    CoachStageTwoScreen()
                }
            }
        }
    }
}

@Composable
fun CoachStageTwoScreen() {

    val context = LocalContext.current

    val prefs = remember {
        context.getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE
        )
    }

    val snackbarHostState = remember {
        SnackbarHostState()
    }

    val scope = rememberCoroutineScope()

    val roles = listOf(
        "ADC / Dragon Lane",
        "Mid Lane",
        "Jungle",
        "Baron Lane",
        "Support"
    )

    val championsByRole = mapOf(
        "ADC / Dragon Lane" to listOf(
            "Kai'Sa", "Jinx", "Xayah", "Ezreal", "Lucian"
        ),
        "Mid Lane" to listOf(
            "Orianna", "Ahri", "Syndra", "Yasuo"
        ),
        "Jungle" to listOf(
            "Lee Sin", "Viego", "Kha'Zix", "Vi"
        ),
        "Baron Lane" to listOf(
            "Camille", "Darius", "Aatrox", "Garen"
        ),
        "Support" to listOf(
            "Thresh", "Lulu", "Nautilus", "Karma"
        )
    )

    val initialRole = prefs.getString(
        "role",
        roles.first()
    ) ?: roles.first()

    val validInitialRole = initialRole.takeIf {
        it in roles
    } ?: roles.first()

    val initialChampion = prefs.getString(
        "champion",
        championsByRole[validInitialRole]?.first()
    ) ?: championsByRole[validInitialRole]?.first().orEmpty()

    var selectedRole by remember {
        mutableStateOf(validInitialRole)
    }

    var selectedChampion by remember {
        mutableStateOf(
            initialChampion.takeIf {
                it in championsByRole[validInitialRole].orEmpty()
            } ?: championsByRole[validInitialRole]?.first().orEmpty()
        )
    }

    var showProfileEditor by remember {
        mutableStateOf(false)
    }

    var isReadingVideo by remember {
        mutableStateOf(false)
    }

    var videoMeta by remember {
        mutableStateOf(loadSavedVideo(prefs))
    }

    var videoError by remember {
        mutableStateOf<String?>(null)
    }

    // اختيار فيديو مع صلاحية وصول دائمة

    val videoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->

        if (uri == null) return@rememberLauncherForActivityResult

        isReadingVideo = true
        videoError = null

        scope.launch {

            val permissionGranted = runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }.isSuccess

            val result = withContext(Dispatchers.IO) {
                readLocalVideoMeta(context, uri)
            }

            isReadingVideo = false

            result.onSuccess { meta ->

                videoMeta = meta.copy(
                    retentionStatus = "بانتظار قرارك"
                )

                val detected = detectRoleAndChampionFromName(
                    meta.fileName,
                    championsByRole
                )

                if (detected != null) {
                    selectedRole = detected.first
                    selectedChampion = detected.second
                }

                if (!permissionGranted) {
                    videoError =
                        "تعذر تثبيت صلاحية الوصول الدائمة. قد تحتاج إلى اختيار الفيديو مجدداً بعد إغلاق التطبيق."
                }

                snackbarHostState.showSnackbar(
                    "تمت قراءة بيانات الفيديو محلياً"
                )
            }.onFailure { error ->

                videoError = error.localizedMessage
                    ?: "تعذر قراءة الفيديو"

                if (permissionGranted) {
                    releaseVideoPermission(context, uri)
                }
            }
        }
    }

    Scaffold(
        containerColor = Color(0xFF0B0F17),
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = {
            SnackbarHost(hostState = snackbarHostState)
        }
    ) { innerPadding ->

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {

            Text(
                text = "MY WR COACH",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = Color(0xFFD49B35)
            )

            Text(
                text = "المرحلة 2 — إدارة فيديوهات المباريات محلياً",
                color = Color(0xFF94A3B8)
            )

            // بطاقة اللاعب

            Card(
                colors = CardDefaults.cardColors(
                    containerColor = Color(0xFF0D2820)
                ),
                border = BorderStroke(
                    1.dp,
                    Color(0xFF10B981)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {

                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {

                    Text(
                        text = "الرول: $selectedRole",
                        color = Color(0xFF6EE7B7),
                        fontWeight = FontWeight.Bold
                    )

                    Text(
                        text = "الشامبيون: $selectedChampion",
                        color = Color(0xFF6EE7B7)
                    )

                    TextButton(
                        onClick = {
                            showProfileEditor = !showProfileEditor
                        }
                    ) {
                        Text(
                            if (showProfileEditor)
                                "إخفاء الإعدادات"
                            else
                                "تعديل الرول والشامبيون",
                            color = Color(0xFFD49B35)
                        )
                    }
                }
            }

            // تعديل الرول والشامبيون

            if (showProfileEditor) {

                Text(
                    "اختر الرول",
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )

                roles.forEach { role ->

                    val active = role == selectedRole

                    OutlinedButton(
                        onClick = {
                            selectedRole = role
                            selectedChampion =
                                championsByRole[role]?.firstOrNull().orEmpty()
                        },
                        modifier = Modifier.fillMaxWidth(),
                        border = BorderStroke(
                            1.dp,
                            if (active)
                                Color(0xFFD49B35)
                            else
                                Color(0xFF334155)
                        )
                    ) {

                        Text(
                            if (active) "✓ $role" else role,
                            color = if (active)
                                Color(0xFFD49B35)
                            else
                                Color.White
                        )
                    }
                }

                Text(
                    "اختر الشامبيون",
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )

                championsByRole[selectedRole]
                    .orEmpty()
                    .chunked(2)
                    .forEach { row ->

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {

                            row.forEach { champ ->

                                val active = champ == selectedChampion

                                OutlinedButton(
                                    onClick = {
                                        selectedChampion = champ
                                    },
                                    modifier = Modifier.weight(1f),
                                    border = BorderStroke(
                                        1.dp,
                                        if (active)
                                            Color(0xFF38BDF8)
                                        else
                                            Color(0xFF334155)
                                    )
                                ) {

                                    Text(
                                        if (active) "✓ $champ" else champ,
                                        color = if (active)
                                            Color(0xFF38BDF8)
                                        else
                                            Color.White
                                    )
                                }
                            }

                            if (row.size == 1) {
                                Spacer(
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

                Button(
                    onClick = {

                        prefs.edit()
                            .putString("role", selectedRole)
                            .putString("champion", selectedChampion)
                            .apply()

                        showProfileEditor = false

                        scope.launch {
                            snackbarHostState.showSnackbar(
                                "تم حفظ إعدادات اللاعب"
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("حفظ الإعدادات")
                }
            }

            HorizontalDivider(
                color = Color(0xFF334155)
            )

            // اختيار الفيديو

            Text(
                "فيديو المباراة",
                color = Color(0xFFD49B35),
                fontWeight = FontWeight.Bold
            )

            Button(
                onClick = {
                    videoPickerLauncher.launch(
                        arrayOf("video/*")
                    )
                },
                enabled = !isReadingVideo,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFFD49B35),
                    contentColor = Color(0xFF0B0F17)
                )
            ) {

                Text(
                    if (isReadingVideo)
                        "جاري قراءة الفيديو..."
                    else
                        "اختيار فيديو مباراة من الجهاز",
                    fontWeight = FontWeight.Bold
                )
            }

            if (isReadingVideo) {

                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = Color(0xFFD49B35)
                )
            }

            // الأخطاء

            if (videoError != null) {

                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = Color(0xFF2D1216)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {

                    Text(
                        text = videoError!!,
                        color = Color(0xFFFCA5A5),
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            // بيانات الفيديو

            videoMeta?.let { meta ->

                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = Color(0xFF131A26)
                    ),
                    border = BorderStroke(
                        1.dp,
                        Color(0xFF334155)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {

                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {

                        Text(
                            "بيانات الفيديو",
                            color = Color(0xFFD49B35),
                            fontWeight = FontWeight.Bold
                        )

                        Text(
                            "الملف: ${meta.fileName}",
                            color = Color.White
                        )

                        Text(
                            String.format(
                                Locale.US,
                                "الحجم: %.1f MB",
                                meta.sizeMb
                            ),
                            color = Color.LightGray
                        )

                        Text(
                            "المدة: ${formatDuration(meta.durationSec)}",
                            color = Color.LightGray
                        )

                        Text(
                            "الدقة: ${meta.width} × ${meta.height}",
                            color = Color.LightGray
                        )

                        Text(
                            "الجودة: ${meta.qualityLabel}",
                            color = Color.LightGray
                        )

                        if (meta.bitrateKbps > 0) {

                            Text(
                                "معدل البت: ${meta.bitrateKbps} kbps",
                                color = Color.LightGray
                            )
                        }

                        if (meta.validationWarning != null) {

                            Text(
                                meta.validationWarning,
                                color = Color(0xFFFBBF24),
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        HorizontalDivider(
                            color = Color(0xFF334155)
                        )

                        Text(
                            "حالة الحفظ: ${meta.retentionStatus}",
                            color = Color(0xFF93C5FD)
                        )

                        // حفظ بيانات الفيديو

                        Button(
                            onClick = {

                                if (saveVideoMeta(prefs, meta)) {

                                    videoMeta = meta.copy(
                                        retentionStatus = "محفوظ محلياً"
                                    )

                                    scope.launch {
                                        snackbarHostState.showSnackbar(
                                            "تم حفظ بيانات الفيديو محلياً"
                                        )
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF065F46)
                            )
                        ) {

                            Text(
                                "اعتماد الحفظ المحلي",
                                color = Color.White
                            )
                        }

                        // إزالة الفيديو من التطبيق

                        OutlinedButton(
                            onClick = {

                                removeSavedVideo(
                                    context,
                                    prefs,
                                    meta.uriString
                                )

                                videoMeta = null

                                scope.launch {
                                    snackbarHostState.showSnackbar(
                                        "تمت إزالة الفيديو من التطبيق. الملف الأصلي لم يُحذف."
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            border = BorderStroke(
                                1.dp,
                                Color(0xFFEF4444)
                            )
                        ) {

                            Text(
                                "إزالة الفيديو من التطبيق",
                                color = Color(0xFFFCA5A5)
                            )
                        }
                    }
                }
            }

            Text(
                text = "جميع عمليات قراءة البيانات والحفظ تتم محلياً على جهازك. لا يتم رفع الفيديو إلى الإنترنت.",
                color = Color(0xFF64748B),
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

// قراءة بيانات الفيديو

private fun readLocalVideoMeta(
    context: Context,
    uri: Uri
): Result<LocalVideoMeta> {

    return runCatching {

        var displayName = "match_video"
        var sizeBytes = 0L

        context.contentResolver.query(
            uri,
            arrayOf(
                OpenableColumns.DISPLAY_NAME,
                OpenableColumns.SIZE
            ),
            null,
            null,
            null
        )?.use { cursor ->

            if (cursor.moveToFirst()) {

                val nameIndex = cursor.getColumnIndex(
                    OpenableColumns.DISPLAY_NAME
                )

                val sizeIndex = cursor.getColumnIndex(
                    OpenableColumns.SIZE
                )

                if (nameIndex >= 0) {
                    displayName =
                        cursor.getString(nameIndex) ?: displayName
                }

                if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) {
                    sizeBytes = cursor.getLong(sizeIndex)
                }
            }
        }

        val retriever = MediaMetadataRetriever()

        var durationMs = 0L
        var width = 0
        var height = 0
        var bitrate = 0

        try {

            retriever.setDataSource(context, uri)

            durationMs = retriever.extractMetadata(
                MediaMetadataRetriever.METADATA_KEY_DURATION
            )?.toLongOrNull() ?: 0L

            width = retriever.extractMetadata(
                MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH
            )?.toIntOrNull() ?: 0

            height = retriever.extractMetadata(
                MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT
            )?.toIntOrNull() ?: 0

            bitrate = retriever.extractMetadata(
                MediaMetadataRetriever.METADATA_KEY_BITRATE
            )?.toIntOrNull() ?: 0

        } finally {

            runCatching {
                retriever.release()
            }
        }

        val durationSec = (durationMs / 1000L).toInt()

        val sizeMb = sizeBytes / (1024.0 * 1024.0)

        val minDim = minOf(width, height)

        val qualityLabel = when {

            minDim >= 2160 -> "4K"

            minDim >= 1440 -> "1440p"

            minDim >= 1080 -> "1080p"

            minDim >= 720 -> "720p"

            minDim >= 540 -> "540p"

            minDim >= 480 -> "480p"

            minDim > 0 -> "${minDim}p"

            else -> "غير معروف"
        }

        val warning = when {

            durationSec <= 0 ->
                "تعذر تحديد مدة الفيديو."

            durationSec < 15 ->
                "المقطع قصير جداً. قد لا يكفي لتحليل المباراة."

            sizeBytes == 0L ->
                "تعذر تحديد حجم الملف."

            sizeMb > 2500 ->
                "حجم الملف كبير. يفضل استخدام 720p و30fps."

            durationSec > 2700 ->
                "مدة الفيديو تتجاوز 45 دقيقة."

            else -> null
        }

        LocalVideoMeta(
            uriString = uri.toString(),
            fileName = displayName,
            sizeMb = sizeMb,
            durationSec = durationSec,
            width = width,
            height = height,
            bitrateKbps = bitrate / 1000,
            qualityLabel = qualityLabel,
            validationWarning = warning
        )
    }
}

// حفظ بيانات الفيديو

private fun saveVideoMeta(
    prefs: android.content.SharedPreferences,
    meta: LocalVideoMeta
): Boolean {

    return runCatching {

        prefs.edit()
            .putString(KEY_VIDEO_URI, meta.uriString)
            .putString(KEY_VIDEO_NAME, meta.fileName)
            .putLong(
                KEY_VIDEO_SIZE,
                java.lang.Double.doubleToRawLongBits(meta.sizeMb)
            )
            .putInt(KEY_VIDEO_DURATION, meta.durationSec)
            .putInt(KEY_VIDEO_WIDTH, meta.width)
            .putInt(KEY_VIDEO_HEIGHT, meta.height)
            .putInt(KEY_VIDEO_BITRATE, meta.bitrateKbps)
            .putString(KEY_VIDEO_QUALITY, meta.qualityLabel)
            .putString(KEY_VIDEO_WARNING, meta.validationWarning)
            .commit()

    }.getOrDefault(false)
}

// استعادة الفيديو المحفوظ

private fun loadSavedVideo(
    prefs: android.content.SharedPreferences
): LocalVideoMeta? {

    val uri = prefs.getString(KEY_VIDEO_URI, null)
        ?: return null

    return runCatching {

        val sizeBits = prefs.getLong(KEY_VIDEO_SIZE, 0L)

        LocalVideoMeta(
            uriString = uri,
            fileName = prefs.getString(KEY_VIDEO_NAME, "match_video")
                ?: "match_video",
            sizeMb = java.lang.Double.longBitsToDouble(sizeBits),
            durationSec = prefs.getInt(KEY_VIDEO_DURATION, 0),
            width = prefs.getInt(KEY_VIDEO_WIDTH, 0),
            height = prefs.getInt(KEY_VIDEO_HEIGHT, 0),
            bitrateKbps = prefs.getInt(KEY_VIDEO_BITRATE, 0),
            qualityLabel = prefs.getString(KEY_VIDEO_QUALITY, "غير معروف")
                ?: "غير معروف",
            validationWarning = prefs.getString(KEY_VIDEO_WARNING, null),
            retentionStatus = "محفوظ محلياً"
        )

    }.getOrNull()
}

// إزالة الفيديو المحفوظ وصلاحية الوصول

private fun removeSavedVideo(
    context: Context,
    prefs: android.content.SharedPreferences,
    uriString: String
) {

    releaseVideoPermission(
        context,
        Uri.parse(uriString)
    )

    prefs.edit()
        .remove(KEY_VIDEO_URI)
        .remove(KEY_VIDEO_NAME)
        .remove(KEY_VIDEO_SIZE)
        .remove(KEY_VIDEO_DURATION)
        .remove(KEY_VIDEO_WIDTH)
        .remove(KEY_VIDEO_HEIGHT)
        .remove(KEY_VIDEO_BITRATE)
        .remove(KEY_VIDEO_QUALITY)
        .remove(KEY_VIDEO_WARNING)
        .apply()
}

// تحرير صلاحية الوصول

private fun releaseVideoPermission(
    context: Context,
    uri: Uri
) {

    runCatching {

        context.contentResolver.releasePersistableUriPermission(
            uri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION
        )
    }
}

// اكتشاف الشامبيون من اسم الفيديو

private fun detectRoleAndChampionFromName(
    fileName: String,
    championsByRole: Map<String, List<String>>
): Pair<String, String>? {

    val lower = fileName.lowercase(Locale.US)

    for ((role, champions) in championsByRole) {

        for (champion in champions) {

            val normalized = champion
                .lowercase(Locale.US)
                .replace("'", "")

            if (lower.contains(normalized)) {
                return role to champion
            }
        }
    }

    return null
}

// تنسيق مدة الفيديو

private fun formatDuration(totalSec: Int): String {

    if (totalSec <= 0) return "00:00"

    val hours = totalSec / 3600
    val minutes = (totalSec % 3600) / 60
    val seconds = totalSec % 60

    return if (hours > 0) {

        String.format(
            Locale.US,
            "%02d:%02d:%02d",
            hours,
            minutes,
            seconds
        )

    } else {

        String.format(
            Locale.US,
            "%02d:%02d",
            minutes,
            seconds
        )
    }
}
