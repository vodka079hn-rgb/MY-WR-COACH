package com.mywrcoach

import android.graphics.Bitmap
import java.util.Locale

enum class CoachTab(val label: String, val badge: String) {
    HOME("الرئيسية", "⌂"),
    ANALYZE("تحليل المباراة", "▶"),
    PROGRESS("سجل التطور", "★"),
    TRAINING("خطة التدريب", "✓")
}

enum class EvidenceKind(val labelAr: String) {
    VIDEO_SIGNAL("دليل بصري من الفيديو"),
    PLAYER_REPORT("تصريح اللاعب"),
    LOCAL_INFERENCE("استنتاج محلي غير مؤكد"),
    INSUFFICIENT_DATA("بيانات غير كافية")
}

enum class MinimapPlacement(val labelAr: String, val shortLabelAr: String) {
    TOP_LEFT_STANDARD("أعلى اليسار (الافتراضي)", "أعلى اليسار"),
    TOP_RIGHT_MIRRORED("أعلى اليمين (معكوس)", "أعلى اليمين")
}

data class PixelRect(
    val left: Int,
    val top: Int,
    val width: Int,
    val height: Int
)

data class LocalVideoMeta(
    val uriString: String,
    val fileName: String,
    val sizeMb: Double,
    val durationSec: Int,
    val width: Int,
    val height: Int,
    val rotationDeg: Int = 0,
    val bitrateKbps: Int,
    val qualityLabel: String,
    val validationWarning: String?,
    val retentionStatus: String = "بانتظار قرارك"
)

data class FrameVisualSignals(
    val timestampSec: Int,
    val averageLuma: Float,
    val averageSaturation: Float,
    val isLikelyBlackFrame: Boolean,
    val isLikelyGrayDeathScreen: Boolean,
    val minimapActiveRatio: Float,
    val minimapCornerUsed: String,
    val frameMotionDelta: Float?
)

data class ExtractedFrameBundle(
    val timestampSec: Int,
    val fullFrame: Bitmap,
    val minimapCrop: Bitmap?,
    val signals: FrameVisualSignals
)

data class SkillScoreItem(
    val skill: String,
    val score: Int?,
    val evidenceKind: EvidenceKind,
    val evidenceLabel: String,
    val note: String
)

data class MatchSituationItem(
    val id: String,
    val timestampSec: Int,
    val title: String,
    val causes: List<String>,
    val attribution: String,
    val evidenceKind: EvidenceKind,
    val evidenceLabel: String,
    val feedback: String,
    val betterAction: String
)

data class MatchCoachReport(
    val id: String,
    val createdAtLabel: String,
    val role: String,
    val champion: String,
    val result: String,
    val kda: String,
    val videoName: String,
    val durationSec: Int,
    val qualityLabel: String,
    val headline: String,
    val uncertaintyNote: String,
    val isFullMatchCapable: Boolean,
    val skills: List<SkillScoreItem>,
    val situations: List<MatchSituationItem>
)

data class MatchInputParams(
    val role: String,
    val champion: String,
    val result: String,
    val kills: Int,
    val deaths: Int,
    val assists: Int,
    val focusTimestampSec: Int,
    val selectedCause: String,
    val attribution: String,
    val playerNote: String
)

data class InputValidationResult(
    val isValid: Boolean,
    val errorMessage: String? = null
)

data class TrainingDrillItem(
    val id: String,
    val title: String,
    val targetCause: String,
    val roleScope: String,
    val durationMin: Int,
    val steps: List<String>
)

data class TierListStatusItem(
    val role: String,
    val patchLabel: String,
    val sourceLabel: String,
    val updatedDate: String,
    val note: String
)

val WR_ROLES = listOf(
    "ADC / Dragon Lane",
    "Mid",
    "Jungle",
    "Baron Lane",
    "Support"
)

fun normalizeWrRole(rawRole: String?): String {
    val trimmed = rawRole?.trim() ?: return WR_ROLES.first()
    return when (trimmed) {
        "Mid Lane", "Mid" -> "Mid"
        in WR_ROLES -> trimmed
        else -> WR_ROLES.first()
    }
}

val WR_CHAMPIONS_BY_ROLE = mapOf(
    "ADC / Dragon Lane" to listOf("Kai'Sa", "Jinx", "Xayah", "Ezreal", "Lucian", "Caitlyn"),
    "Mid" to listOf("Ahri", "Orianna", "Syndra", "Yasuo", "Zed", "Lux"),
    "Jungle" to listOf("Lee Sin", "Viego", "Kha'Zix", "Vi", "Shyvana", "Kayn"),
    "Baron Lane" to listOf("Camille", "Darius", "Aatrox", "Garen", "Fiora", "Sett"),
    "Support" to listOf("Thresh", "Lulu", "Nautilus", "Karma", "Braum", "Leona")
)

val WR_DEATH_CAUSES = listOf(
    "التمركز",
    "الخريطة",
    "التوقيت",
    "القرار",
    "الميكانيكس",
    "خطأ الفريق"
)

val WR_ATTRIBUTION_OPTIONS = listOf(
    "خطأ اللاعب",
    "خطأ الفريق",
    "خطأ مشترك"
)

val WR_ALL_14_SKILLS = listOf(
    "Positioning",
    "Map Awareness",
    "Laning",
    "Wave Management",
    "Rotations",
    "Farming",
    "Kiting",
    "Target Selection",
    "Team Fighting",
    "Objectives",
    "Jungle Pathing",
    "Vision",
    "Peeling",
    "Engage"
)

fun roleSkillsFor(role: String): List<String> = when (normalizeWrRole(role)) {
    "ADC / Dragon Lane" -> listOf(
        "Positioning", "Kiting", "Target Selection", "Laning",
        "Wave Management", "Farming", "Map Awareness", "Team Fighting", "Objectives"
    )
    "Mid" -> listOf(
        "Laning", "Wave Management", "Rotations", "Map Awareness",
        "Positioning", "Team Fighting", "Objectives", "Vision"
    )
    "Jungle" -> listOf(
        "Jungle Pathing", "Objectives", "Map Awareness", "Rotations",
        "Vision", "Team Fighting", "Target Selection"
    )
    "Baron Lane" -> listOf(
        "Laning", "Wave Management", "Farming", "Map Awareness",
        "Rotations", "Team Fighting", "Objectives", "Engage"
    )
    else -> listOf(
        "Peeling", "Engage", "Vision", "Positioning",
        "Map Awareness", "Laning", "Rotations", "Objectives"
    )
}

fun defaultTrainingDrills(): List<TrainingDrillItem> = listOf(
    TrainingDrillItem(
        id = "drill-positioning",
        title = "تمرين المسافة الآمنة والـ Kiting في التيم فايت",
        targetCause = "التمركز",
        roleScope = "ADC / Dragon Lane",
        durationMin = 10,
        steps = listOf(
            "افتح وضع التدريب وضع دميتين بمسافة متوسطة.",
            "تحرك بين كل ضربة (Move-Attack) لمدة دقيقتين بدون دخول دائرة الضرب.",
            "في المباراة القادمة لا تبدأ الهجوم إلا بعد ما يصرف خصمك مهارات التعطيل."
        )
    ),
    TrainingDrillItem(
        id = "drill-map-3s",
        title = "قاعدة لمحة الخريطة المصغرة كل 3 ثوانٍ",
        targetCause = "الخريطة",
        roleScope = "الكل",
        durationMin = 12,
        steps = listOf(
            "بعد كل موجة مينيون ألقِ نظرة سريعة على زاوية الخريطة المصغرة.",
            "تأكد من مكان الجنجلر والميد الخصم قبل تجاوز منتصف اللين.",
            "ضع Ward في النهر قبل الدفع نحو برج الخصم."
        )
    ),
    TrainingDrillItem(
        id = "drill-wave-timing",
        title = "إدارة الموجة وتوقيت الرجوع قبل التنين",
        targetCause = "التوقيت",
        roleScope = "الكل",
        durationMin = 15,
        steps = listOf(
            "قبل ظهور التنين بـ 35 ثانية ادفع الموجة بسرعة ثم ارجع للشراء.",
            "تجنب القتال بنقص دم أو ذهب غير مصروف قبل الهدف مباشرة."
        )
    ),
    TrainingDrillItem(
        id = "drill-decision",
        title = "الانفصال الذكي عن قرارات الفريق المتهورة",
        targetCause = "خطأ الفريق",
        roleScope = "الكل",
        durationMin = 10,
        steps = listOf(
            "إذا بدأ زميل قتالاً بدون رؤية لا تلحق به لموتة ثانية مجانية.",
            "استخدم إشارة التراجع وادفع لين آمن أو خذ موارد قريبة."
        )
    ),
    TrainingDrillItem(
        id = "drill-mechanics",
        title = "ضبط توقيت مهارات الهروب والـ Flash",
        targetCause = "الميكانيكس",
        roleScope = "الكل",
        durationMin = 10,
        steps = listOf(
            "تدرّب 5 دقائق على تفعيل Flash أو مهارة الهروب فور رؤية مؤشر التهديد.",
            "لا تحتفظ بـ Flash وأنت تحت ضغط قاتل."
        )
    ),
    TrainingDrillItem(
        id = "drill-macro-choice",
        title = "اختيار الهدف المضمون بعد الفوز في القتال",
        targetCause = "القرار",
        roleScope = "الكل",
        durationMin = 10,
        steps = listOf(
            "بعد كل Kill ناجح حوّل نظرك فوراً لأقرب برج أو تنين أو هيرالد.",
            "تجنب مطاردة الخصوم داخل أدغال بدون رؤية."
        )
    )
)

fun unfabricatedTierListPlaceholders(): List<TierListStatusItem> = WR_ROLES.map { roleName ->
    TierListStatusItem(
        role = roleName,
        patchLabel = "بانتظار مصدر باتش موثّق",
        sourceLabel = "غير محمّل (وضع محلي بدون أرقام حية)",
        updatedDate = "—",
        note = "حسب سياسة التطبيق: لا نخترع نسب فوز أو ترتيب شامبيونز بدون مصدر موثّق وتاريخ واضح."
    )
}

fun formatSecClock(totalSec: Int): String {
    if (totalSec <= 0) return "00:00"
    val hours = totalSec / 3600
    val minutes = (totalSec % 3600) / 60
    val seconds = totalSec % 60
    return if (hours > 0) {
        String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
}
