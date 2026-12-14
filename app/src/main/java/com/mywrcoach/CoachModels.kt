package com.mywrcoach

import android.graphics.Bitmap
import java.util.Locale
import kotlin.math.abs

object CoachDataVersions {
    const val MODELS_SCHEMA_VERSION = "models-v2.1"
    const val CHAMPIONS_DATA_VERSION = "champs-wr-2026.12"
    const val TRAINING_DRILLS_VERSION = "drills-wr-2026.12"
    const val ANALYSIS_RULES_VERSION = "rules-local-2.0"
    const val IS_PATCH_TAG_CONFIRMED = false
    const val PROVISIONAL_PATCH_LABEL = "تصنيف تدريبي مؤقت (رقم الباتش غير مؤكّد محلياً)"
    const val CURRENT_PATCH_TAG = PROVISIONAL_PATCH_LABEL
}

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

enum class ConfidenceLevel(val labelAr: String) {
    HIGH("ثقة عالية"),
    MEDIUM("ثقة متوسطة"),
    LOW("ثقة منخفضة"),
    UNVERIFIED("غير مؤكّد")
}

enum class MinimapPlacement(val labelAr: String, val shortLabelAr: String) {
    TOP_LEFT_STANDARD("أعلى اليسار (الافتراضي)", "أعلى اليسار"),
    TOP_RIGHT_MIRRORED("أعلى اليمين (معكوس)", "أعلى اليمين")
}

data class InputValidationResult(
    val isValid: Boolean,
    val errorMessage: String? = null
)

data class RoleResolutionResult(
    val resolvedRole: String?,
    val wasMigrated: Boolean,
    val errorMessage: String? = null
)

data class ProfileLoadResult(
    val role: String,
    val champion: String,
    val warningMessage: String? = null
)

data class PixelRect(
    val left: Int,
    val top: Int,
    val width: Int,
    val height: Int
) {
    init {
        require(left >= 0) { "إحداثي left يجب أن يكون >= 0" }
        require(top >= 0) { "إحداثي top يجب أن يكون >= 0" }
        require(width > 0) { "العرض width يجب أن يكون > 0" }
        require(height > 0) { "الارتفاع height يجب أن يكون > 0" }
    }
}

fun PixelRect.validateWithinFrame(frameWidth: Int, frameHeight: Int): InputValidationResult {
    if (frameWidth <= 0 || frameHeight <= 0) {
        return InputValidationResult(false, "أبعاد الإطار غير صالحة (${frameWidth}×${frameHeight}).")
    }
    val rightEdge: Long = left.toLong() + width.toLong()
    val bottomEdge: Long = top.toLong() + height.toLong()
    if (rightEdge > frameWidth.toLong() || bottomEdge > frameHeight.toLong()) {
        return InputValidationResult(
            false,
            "منطقة القص ($rightEdge, $bottomEdge) تتجاوز حدود الإطار (${frameWidth}×${frameHeight})."
        )
    }
    return InputValidationResult(true, null)
}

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
) {
    fun validate(): InputValidationResult {
        if (uriString.isBlank()) return InputValidationResult(false, "مسار الفيديو فارغ.")
        if (fileName.isBlank()) return InputValidationResult(false, "اسم ملف الفيديو غير صالح.")
        if (!sizeMb.isFinite() || sizeMb < 0.0) return InputValidationResult(false, "حجم ملف الفيديو غير صالح.")
        if (durationSec <= 0) return InputValidationResult(false, "مدة الفيديو يجب أن تكون أكبر من صفر.")
        if (width <= 0 || height <= 0) return InputValidationResult(false, "أبعاد الفيديو (${width}×${height}) غير صالحة.")
        if (rotationDeg !in setOf(0, 90, 180, 270)) {
            return InputValidationResult(false, "زاوية دوران الفيديو غير صالحة ($rotationDeg).")
        }
        if (bitrateKbps < 0) return InputValidationResult(false, "معدل البت غير صالح.")
        return InputValidationResult(true, null)
    }
}

fun LocalVideoMeta.validateMeta(): InputValidationResult = validate()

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

data class EvidenceReference(
    val timestampSec: Int?,
    val sourceKind: EvidenceKind,
    val detail: String,
    val frameLuma: Float? = null,
    val minimapActiveRatio: Float? = null
) {
    init {
        if (timestampSec != null) {
            require(timestampSec >= 0) { "توقيت الدليل يجب أن يكون >= 0 ثانية." }
        }
        if (sourceKind == EvidenceKind.VIDEO_SIGNAL) {
            require(timestampSec != null && timestampSec >= 0) {
                "الدليل من نوع VIDEO_SIGNAL يتطلب توقيت فيديو صالحاً (>= 0 ثانية)."
            }
        }
        if (frameLuma != null) {
            require(frameLuma.isFinite()) { "قيمة إضاءة الإطار frameLuma غير صالحة." }
        }
        if (minimapActiveRatio != null) {
            require(minimapActiveRatio.isFinite() && minimapActiveRatio in 0f..1f) {
                "نسبة نشاط الخريطة minimapActiveRatio يجب أن تكون بين 0.0 و 1.0."
            }
        }
    }

    fun hasVideoTimestamp(): Boolean =
        sourceKind == EvidenceKind.VIDEO_SIGNAL && timestampSec != null && timestampSec >= 0
}

data class SkillDefinition(
    val id: String,
    val labelAr: String,
    val summaryAr: String
)

data class SkillScoreItem(
    val skill: String,
    val score: Int?,
    val evidenceKind: EvidenceKind,
    val evidenceLabel: String,
    val confidence: ConfidenceLevel,
    val evidenceTimestampSec: Int?,
    val evidenceRefs: List<EvidenceReference> = emptyList(),
    val note: String
) {
    init {
        if (score != null) {
            require(score in 0..10) { "درجة المهارة يجب أن تكون بين 0 و 10." }
            require(evidenceKind != EvidenceKind.INSUFFICIENT_DATA) {
                "لا يمكن إعطاء درجة رقمية لـ $skill عندما تكون الأدلة غير كافية."
            }
            require(confidence != ConfidenceLevel.UNVERIFIED) {
                "لا يمكن إعطاء درجة رقمية لـ $skill عندما يكون مستوى الثقة غير مؤكّد."
            }
        }
        if (evidenceTimestampSec != null) {
            require(evidenceTimestampSec >= 0) { "طابع توقيت الدليل للمهارة $skill يجب أن يكون >= 0 ثانية." }
        }
        if (evidenceKind == EvidenceKind.VIDEO_SIGNAL) {
            require(evidenceTimestampSec != null && evidenceTimestampSec >= 0) {
                "تقييم المهارة $skill من نوع VIDEO_SIGNAL يتطلب توقيت فيديو صالحاً."
            }
            require(evidenceRefs.any { it.hasVideoTimestamp() }) {
                "تقييم المهارة $skill من نوع VIDEO_SIGNAL يتطلب مرجع EvidenceReference بصرياً صالحاً."
            }

            val skillTimestamp = requireNotNull(evidenceTimestampSec).toLong()

            require(
                evidenceRefs.any { ref ->
                    ref.hasVideoTimestamp() &&
                        abs(ref.timestampSec!!.toLong() - skillTimestamp) <= 2L
                }
            ) {
                "توقيت المرجع البصري للمهارة $skill لا يتطابق مع توقيت التقييم ($evidenceTimestampSec ثانية)."
            }
        }
    }

    val displayNameAr: String
        get() = skillDisplayNameAr(skill)
}

data class MatchSituationItem(
    val id: String,
    val timestampSec: Int,
    val title: String,
    val causes: List<String>,
    val attribution: String,
    val evidenceKind: EvidenceKind,
    val evidenceLabel: String,
    val confidence: ConfidenceLevel,
    val evidenceRefs: List<EvidenceReference> = emptyList(),
    val feedback: String,
    val betterAction: String
) {
    init {
        require(timestampSec >= 0) {
            "الطابع الزمني للموقف ($id) يجب أن يكون >= 0 ثانية."
        }
        if (evidenceKind == EvidenceKind.INSUFFICIENT_DATA) {
            require(confidence == ConfidenceLevel.UNVERIFIED) {
                "الموقف ($id) ذو الدليل غير الكافي يجب أن يكون بمستوى ثقة UNVERIFIED."
            }
        }
        if (confidence == ConfidenceLevel.HIGH) {
            require(evidenceKind == EvidenceKind.VIDEO_SIGNAL) {
                "مستوى الثقة HIGH للموقف ($id) يتطلب دليلاً بصرياً مباشراً من الفيديو."
            }
        }
        if (evidenceKind == EvidenceKind.VIDEO_SIGNAL) {
            require(confidence != ConfidenceLevel.UNVERIFIED) {
                "الموقف ($id) المبني على دليل فيديو لا يمكن أن يكون بمستوى ثقة UNVERIFIED."
            }
            require(evidenceRefs.any { it.hasVideoTimestamp() }) {
                "الموقف ($id) من نوع VIDEO_SIGNAL يتطلب مرجع فيديو صالحاً بتوقيت محدد."
            }

            val situationTimestamp = timestampSec.toLong()

            require(
                evidenceRefs.any { ref ->
                    ref.hasVideoTimestamp() &&
                        abs(ref.timestampSec!!.toLong() - situationTimestamp) <= 2L
                }
            ) {
                "توقيت المرجع البصري للموقف ($id) لا يتطابق مع الطابع الزمني للموقف ($timestampSec ثانية)."
            }
        }
    }
}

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
    val rulesVersion: String = CoachDataVersions.ANALYSIS_RULES_VERSION,
    val championsDataVersion: String = CoachDataVersions.CHAMPIONS_DATA_VERSION,
    val trainingDrillsVersion: String = CoachDataVersions.TRAINING_DRILLS_VERSION,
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

data class TrainingDrillItem(
    val id: String,
    val title: String,
    val targetCause: String,
    val roleScope: String,
    val durationMin: Int,
    val patchTag: String = CoachDataVersions.CURRENT_PATCH_TAG,
    val catalogVersion: String = CoachDataVersions.TRAINING_DRILLS_VERSION,
    val timingFlexibilityNote: String = "يُطبّق حسب إيقاع الموجة والأهداف؛ يُحدّث عند توفر بيانات باتش موثوقة.",
    val steps: List<String>
)

data class TrainingCatalog(
    val version: String,
    val patchTag: String,
    val drills: List<TrainingDrillItem>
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

fun resolveWrRole(rawRole: String?): RoleResolutionResult {
    val trimmed = rawRole?.trim()
    if (trimmed.isNullOrEmpty()) {
        return RoleResolutionResult(null, false, "لم يتم تحديد الرول.")
    }
    if (trimmed == "Mid Lane") {
        return RoleResolutionResult("Mid", true, null)
    }
    if (trimmed in WR_ROLES) {
        return RoleResolutionResult(trimmed, false, null)
    }
    return RoleResolutionResult(null, false, "رول غير معروف: $trimmed")
}

fun normalizeWrRole(rawRole: String?): String? = resolveWrRole(rawRole).resolvedRole

val WR_CHAMPIONS_BY_ROLE = mapOf(
    "ADC / Dragon Lane" to listOf("Kai'Sa", "Jinx", "Xayah", "Ezreal", "Lucian", "Caitlyn"),
    "Mid" to listOf("Ahri", "Orianna", "Syndra", "Yasuo", "Zed", "Lux"),
    "Jungle" to listOf("Lee Sin", "Viego", "Kha'Zix", "Vi", "Shyvana", "Kayn"),
    "Baron Lane" to listOf("Camille", "Darius", "Aatrox", "Garen", "Fiora", "Sett"),
    "Support" to listOf("Thresh", "Lulu", "Nautilus", "Karma", "Braum", "Leona")
)

fun validateRoleAndChampion(role: String?, champion: String?): InputValidationResult {
    val roleResolution = resolveWrRole(role)
    val resolvedRole = roleResolution.resolvedRole
        ?: return InputValidationResult(false, roleResolution.errorMessage ?: "رول غير صالح.")

    val trimmedChamp = champion?.trim().orEmpty()
    if (trimmedChamp.isEmpty()) {
        return InputValidationResult(false, "يرجى اختيار الشامبيون للرول $resolvedRole.")
    }
    val validChampions = WR_CHAMPIONS_BY_ROLE[resolvedRole].orEmpty()
    if (trimmedChamp !in validChampions) {
        return InputValidationResult(false, "الشامبيون «$trimmedChamp» غير مسجّل ضمن رول $resolvedRole في إصدار البيانات الحالي (${CoachDataVersions.CHAMPIONS_DATA_VERSION}).")
    }
    return InputValidationResult(true, null)
}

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

val WR_SKILL_DEFINITIONS = listOf(
    SkillDefinition("Positioning", "التمركز", "مسافة الأمان وموقعك بالنسبة للفريق والخصوم"),
    SkillDefinition("Map Awareness", "الوعي بالخريطة", "قراءة الخريطة المصغرة ومواقع الخصوم الغائبين"),
    SkillDefinition("Laning", "إدارة اللين", "التبادل وضغط اللين في المرحلة المبكرة"),
    SkillDefinition("Wave Management", "إدارة الموجات", "توقيت الدفع والتجميد والارتداد"),
    SkillDefinition("Rotations", "التحركات والدوران", "الانتقال بين اللينات والأهداف في التوقيت الصحيح"),
    SkillDefinition("Farming", "الفارم وجمع الذهب", "ثبات جمع الموارد دون ضياع موجات"),
    SkillDefinition("Kiting", "الضرب والحركة (Kiting)", "الحفاظ على مسافة الضرب أثناء الحركة"),
    SkillDefinition("Target Selection", "اختيار الهدف", "توجيه الضرر للأولوية الأنسب داخل القتال"),
    SkillDefinition("Team Fighting", "القتال الجماعي", "توقيت الدخول والخروج داخل التيم فايت"),
    SkillDefinition("Objectives", "الأهداف (تنين/بارون)", "الاستعداد والتموضع حول الأهداف الرئيسية"),
    SkillDefinition("Jungle Pathing", "مسار الجنجل", "كفاءة التصفية والتوقيت للجانك والأهداف"),
    SkillDefinition("Vision", "الرؤية والـ Wards", "تأمين الرؤية وكشف الكمائن قبل التحرك"),
    SkillDefinition("Peeling", "حماية الكاري (Peeling)", "حماية أصحاب الضرر ومنع اندفاع الخصوم"),
    SkillDefinition("Engage", "بدء الاشتباك", "تقدير فرص فتح القتال مع جاهزية الفريق")
)

val WR_ALL_14_SKILLS: List<String> = WR_SKILL_DEFINITIONS.map { it.id }

private val SKILL_AR_BY_ID: Map<String, String> = WR_SKILL_DEFINITIONS.associate { it.id to it.labelAr }

fun skillDisplayNameAr(skillId: String): String = SKILL_AR_BY_ID[skillId] ?: skillId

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
    "Support" -> listOf(
        "Peeling", "Engage", "Vision", "Positioning",
        "Map Awareness", "Laning", "Rotations", "Objectives"
    )
    else -> emptyList()
}

fun buildTrainingCatalog(
    patchTag: String = CoachDataVersions.CURRENT_PATCH_TAG
): TrainingCatalog {
    val drills = listOf(
        TrainingDrillItem(
            id = "drill-positioning",
            title = "تمرين المسافة الآمنة والـ Kiting في التيم فايت",
            targetCause = "التمركز",
            roleScope = "ADC / Dragon Lane",
            durationMin = 10,
            patchTag = patchTag,
            timingFlexibilityNote = "يُطبّق حسب مدى أبطال الخصم ومهارات الاندفاع في التشكيلة الحالية.",
            steps = listOf(
                "في وضع التدريب حافظ على أقصى مدى هجوم أثناء الحركة المستمرة بين الضربات.",
                "لا تبدأ التقدم في الاشتباك قبل استهلاك الخصم مهارات التعطيل الخطيرة.",
                "قيّم موقعك بعد كل سقوط: هل كنت أمام خط التانك والسبورت؟"
            )
        ),
        TrainingDrillItem(
            id = "drill-map-awareness",
            title = "ربط لمحات الخريطة المصغرة بإيقاع الموجات",
            targetCause = "الخريطة",
            roleScope = "الكل",
            durationMin = 12,
            patchTag = patchTag,
            timingFlexibilityNote = "يتكيّف مع سرعة الدوران وحركة الجنجلر (قواعد إرشادية قابلة للتحديث مع الباتش).",
            steps = listOf(
                "بعد نهاية كل موجة مينيون مباشرة، افحص زاوية الخريطة المصغرة قبل التقدم.",
                "إذا اختفى الجنجلر أو الميد الخصم عن الرؤية فتراجع نحو جهة الـ Ward الآمنة.",
                "ضع الرؤية في مداخل النهر قبل الدفع العميق نحو برج الخصم."
            )
        ),
        TrainingDrillItem(
            id = "drill-wave-timing",
            title = "ضبط الموجة والرجوع قبل نافذة الأهداف الرئيسية",
            targetCause = "التوقيت",
            roleScope = "الكل",
            durationMin = 15,
            patchTag = patchTag,
            timingFlexibilityNote = "يتبع مؤقت ظهور التنين أو الهيرالد/البارون الفعلي داخل المباراة.",
            steps = listOf(
                "ادفع الموجة المتاحة أولاً قبل نافذة الهدف القادم لتأمين أولوية التحرك.",
                "ارجع للقاعدة لصرف الذهب المتراكم وتعبئة الدم قبل تجمع الفريق عند النهر.",
                "تجنب القتال بنقص واضح في الموارد أو المانا قبيل فتح الهدف."
            )
        ),
        TrainingDrillItem(
            id = "drill-decision",
            title = "الانفصال الذكي عن قرارات الفريق المتهورة",
            targetCause = "خطأ الفريق",
            roleScope = "الكل",
            durationMin = 10,
            patchTag = patchTag,
            timingFlexibilityNote = "يعتمد على قراءة الأعداد والرؤية الفعلية في اللحظة نفسها.",
            steps = listOf(
                "إذا بدأ زميل قتالاً بنقص عددي أو بلا رؤية فلا تلحق به لموتة مجانية إضافية.",
                "استخدم إشارة التراجع الواضحة وحوّل انتباهك إلى دفع آمن أو موارد مضمونة."
            )
        ),
        TrainingDrillItem(
            id = "drill-mechanics",
            title = "توقيت مهارات الهروب والـ Flash تحت الضغط",
            targetCause = "الميكانيكس",
            roleScope = "الكل",
            durationMin = 10,
            patchTag = patchTag,
            timingFlexibilityNote = "مرتبط بتوقيت مهارات التهديد في مواجهة الشامبيونز المختارين.",
            steps = listOf(
                "حدّد مسبقاً أخطر مهارة تعطيل عند الخصم واجعل ردّك عليها جاهزاً.",
                "فعّل مهارة الهروب مبكراً عند بداية الانقضاض بدل التأخر حتى هبوط الدم للحرج."
            )
        ),
        TrainingDrillItem(
            id = "drill-macro-choice",
            title = "تحويل المكاسب القتالية إلى أهداف مضمونة",
            targetCause = "القرار",
            roleScope = "الكل",
            durationMin = 10,
            patchTag = patchTag,
            timingFlexibilityNote = "يتحدد وفق أطوال الإحياء المتاحة وحالة الأبراج.",
            steps = listOf(
                "بعد أي تفوق عددي اتجه فوراً إلى أقرب برج أو هدف رئيسي حسب زمن الإحياء المتاح.",
                "تجنب المطاردة العميقة داخل أدغال الخصم دون رؤية."
            )
        )
    )
    return TrainingCatalog(
        version = CoachDataVersions.TRAINING_DRILLS_VERSION,
        patchTag = patchTag,
        drills = drills
    )
}

fun defaultTrainingDrills(): List<TrainingDrillItem> = buildTrainingCatalog().drills

fun trainingDrillsFor(
    role: String?,
    patchTag: String = CoachDataVersions.CURRENT_PATCH_TAG
): List<TrainingDrillItem> {
    val resolved = normalizeWrRole(role)
    return buildTrainingCatalog(patchTag).drills.filter { drill ->
        drill.roleScope == "الكل" || (resolved != null && drill.roleScope == resolved)
    }
}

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
