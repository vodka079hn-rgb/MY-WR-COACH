package com.mywrcoach

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object LocalMatchEngine {

    fun detectRoleAndChampionFromName(fileName: String): Pair<String, String>? {
        val normalizedName = fileName
            .lowercase(Locale.US)
            .replace("'", "")
            .replace(Regex("[^a-z0-9]+"), " ")
        for ((role, champions) in WR_CHAMPIONS_BY_ROLE) {
            for (champion in champions) {
                val token = champion
                    .lowercase(Locale.US)
                    .replace("'", "")
                    .replace(Regex("[^a-z0-9]+"), " ")
                    .trim()
                if (token.isNotEmpty() && Regex("\\b${Regex.escape(token)}\\b").containsMatchIn(normalizedName)) {
                    return role to champion
                }
            }
        }
        return null
    }

    fun validateMatchInput(
        role: String,
        champion: String,
        killsText: String,
        deathsText: String,
        assistsText: String,
        focusMinText: String,
        focusSecText: String,
        videoMeta: LocalVideoMeta?
    ): Pair<InputValidationResult, Triple<Int, Int, Int>?> {
        val roleChampCheck = validateRoleAndChampion(role, champion)
        if (!roleChampCheck.isValid) {
            return roleChampCheck to null
        }

        val kills = killsText.toIntOrNull()
        val deaths = deathsText.toIntOrNull()
        val assists = assistsText.toIntOrNull()
        val minPart = focusMinText.toIntOrNull()
        val secPart = focusSecText.toIntOrNull()

        if (kills == null || deaths == null || assists == null) {
            return InputValidationResult(false, "أدخل أرقام K / D / A بشكل صحيح.") to null
        }
        if (kills !in 0..99 || deaths !in 0..99 || assists !in 0..99) {
            return InputValidationResult(false, "قيم K / D / A يجب أن تكون بين 0 و 99.") to null
        }
        if (minPart == null || secPart == null || minPart !in 0..180 || secPart !in 0..59) {
            return InputValidationResult(false, "الثواني يجب أن تكون بين 00 و 59، والدقائق بين 0 و 180.") to null
        }

        val totalFocusSec = (minPart * 60) + secPart
        if (videoMeta != null) {
            val videoCheck = videoMeta.validate()
            if (!videoCheck.isValid) return videoCheck to null
            if (totalFocusSec > videoMeta.durationSec) {
                return InputValidationResult(
                    false,
                    "التوقيت المدخل (${formatSecClock(totalFocusSec)}) يتجاوز مدة الفيديو (${formatSecClock(videoMeta.durationSec)})."
                ) to null
            }
        }

        return InputValidationResult(true, null) to Triple(kills, deaths, assists)
    }

    fun validateMatchInput(
        killsText: String,
        deathsText: String,
        assistsText: String,
        focusMinText: String,
        focusSecText: String,
        videoMeta: LocalVideoMeta?
    ): Pair<InputValidationResult, Triple<Int, Int, Int>?> =
        validateMatchInput(
            role = WR_ROLES.first(),
            champion = WR_CHAMPIONS_BY_ROLE[WR_ROLES.first()]?.firstOrNull().orEmpty(),
            killsText = killsText,
            deathsText = deathsText,
            assistsText = assistsText,
            focusMinText = focusMinText,
            focusSecText = focusSecText,
            videoMeta = videoMeta
        )

    fun buildLocalMatchReport(
        params: MatchInputParams,
        videoMeta: LocalVideoMeta?,
        frames: List<ExtractedFrameBundle>
    ): MatchCoachReport {
        val roleResolution = resolveWrRole(params.role)
        val effectiveRole = roleResolution.resolvedRole ?: params.role
        val safeFocusSec = params.focusTimestampSec.coerceAtLeast(0)
        val hasVideo = videoMeta != null && frames.isNotEmpty()
        val focusFrame = frames
            .minByOrNull { kotlin.math.abs(it.timestampSec.toLong() - safeFocusSec.toLong()) }
            ?.takeIf { kotlin.math.abs(it.timestampSec.toLong() - safeFocusSec.toLong()) <= 2L }
        val focusSignals = focusFrame?.signals
        val isFullMatch = (videoMeta?.durationSec ?: 0) >= 300
        val hasNote = params.playerNote.isNotBlank()

        val survivalFactor = if (params.deaths == 0) 9 else (8 - (params.deaths / 2)).coerceIn(2, 8)
        val winBias = if (params.result == "فوز") 1 else 0

        val skills = roleSkillsFor(effectiveRole).map { skill ->
            evaluateSingleSkillHonestly(
                skill = skill,
                params = params,
                focusSignals = focusSignals,
                hasVideo = hasVideo,
                hasNote = hasNote,
                survivalFactor = survivalFactor,
                winBias = winBias
            )
        }

        val situations = mutableListOf<MatchSituationItem>()

        val primaryEvidenceKind = when {
            focusSignals != null && !focusSignals.isLikelyBlackFrame -> EvidenceKind.VIDEO_SIGNAL
            hasNote || params.deaths > 0 -> EvidenceKind.PLAYER_REPORT
            else -> EvidenceKind.INSUFFICIENT_DATA
        }

        val primaryConfidence = when (primaryEvidenceKind) {
            EvidenceKind.VIDEO_SIGNAL -> if (hasNote) ConfidenceLevel.HIGH else ConfidenceLevel.MEDIUM
            EvidenceKind.PLAYER_REPORT -> ConfidenceLevel.LOW
            EvidenceKind.LOCAL_INFERENCE -> ConfidenceLevel.LOW
            EvidenceKind.INSUFFICIENT_DATA -> ConfidenceLevel.UNVERIFIED
        }

        val primaryRef = EvidenceReference(
            timestampSec = focusSignals?.timestampSec ?: safeFocusSec,
            sourceKind = primaryEvidenceKind,
            detail = if (focusSignals != null) {
                "إطار ${formatSecClock(focusSignals.timestampSec)} · الخريطة ${(focusSignals.minimapActiveRatio * 100).toInt()}%"
            } else {
                "تصريح اللاعب عند ${formatSecClock(safeFocusSec)}"
            },
            frameLuma = focusSignals?.averageLuma,
            minimapActiveRatio = focusSignals?.minimapActiveRatio
        )

        val visualCueText = when {
            focusSignals == null -> "لا توجد لقطة فيديو مرفقة عند ${formatSecClock(safeFocusSec)}؛ الاعتماد على تصريحك."
            focusSignals.isLikelyBlackFrame -> "اللقطة عند ${formatSecClock(focusSignals.timestampSec)} داكنة جداً — تعذّر التحقق البصري."
            focusSignals.isLikelyGrayDeathScreen -> "إشارة بصرية عند ${formatSecClock(focusSignals.timestampSec)}: تشبع لوني منخفض يرجّح شاشة الموت الرمادية."
            else -> "تم فحص لقطة ${formatSecClock(focusSignals.timestampSec)} مع قص الخريطة (نشاط الخريطة: ${(focusSignals.minimapActiveRatio * 100).toInt()}%)."
        }

        situations.add(
            MatchSituationItem(
                id = "sit-primary",
                timestampSec = safeFocusSec,
                title = "تحليل اللحظة المختارة: ${params.selectedCause}",
                causes = listOf(params.selectedCause),
                attribution = params.attribution,
                evidenceKind = primaryEvidenceKind,
                evidenceLabel = primaryEvidenceKind.labelAr,
                confidence = primaryConfidence,
                evidenceRefs = listOf(primaryRef),
                feedback = "${visualCueText} المسؤولية المصرح بها: «${params.attribution}». ${buildAttributionAdvice(params)}",
                betterAction = betterActionForCause(params.selectedCause)
            )
        )

        if (focusSignals != null && focusSignals.minimapActiveRatio < 0.05f && !focusSignals.isLikelyBlackFrame) {
            val mapRef = EvidenceReference(
                timestampSec = focusSignals.timestampSec,
                sourceKind = EvidenceKind.VIDEO_SIGNAL,
                detail = "نشاط الخريطة ${(focusSignals.minimapActiveRatio * 100).toInt()}% عند ${formatSecClock(focusSignals.timestampSec)}",
                frameLuma = focusSignals.averageLuma,
                minimapActiveRatio = focusSignals.minimapActiveRatio
            )
            situations.add(
                MatchSituationItem(
                    id = "sit-minimap-blind",
                    timestampSec = focusSignals.timestampSec,
                    title = "ملاحظة بصرية: نشاط خريطة منخفض",
                    causes = listOf("الخريطة"),
                    attribution = "خطأ اللاعب",
                    evidenceKind = EvidenceKind.VIDEO_SIGNAL,
                    evidenceLabel = EvidenceKind.VIDEO_SIGNAL.labelAr,
                    confidence = ConfidenceLevel.MEDIUM,
                    evidenceRefs = listOf(mapRef),
                    feedback = "منطقة الخريطة المصغرة في اللقطة لا تظهر عناصر ملونة واضحة؛ تأكد من التموضع والرؤية قبل الاشتباك.",
                    betterAction = "ألقِ نظرة سريعة على زاوية الخريطة قبل التوغل في النهر أو الدفع بدون رؤية."
                )
            )
        }

        val headline = when {
            params.deaths == 0 -> "أداء متميز بثبات عالٍ وبدون أي وفيات بـ ${params.champion}."
            params.deaths >= 6 -> "مباراة صعبة بـ ${params.champion}؛ التركيز الأساسي يجب أن ينصب على تقليل السقوط المتكرر."
            params.result == "فوز" -> "فوز مستحق مع مساهمة جيدة؛ معالجة سبب «${params.selectedCause}» ترفع ثباتك."
            else -> "مباراة قابلة للتعويض بـ ${params.champion}؛ التركيز على «${params.selectedCause}» يمنع ضياع الميزة."
        }

        val uncertaintyNote = when {
            !hasVideo -> "تحليل محلي صريح مبني على مدخلاتك وتصريحك فقط، لعدم إرفاق مقطع فيديو."
            !isFullMatch -> "تم استخراج الإطارات حول التوقيت ${formatSecClock(safeFocusSec)} محلياً؛ الفيديو أقل من 5 دقائق لذلك التقييم مركّز على هذه اللحظة."
            else -> "تم فحص إطارات الفيديو محلياً حول التوقيت ${formatSecClock(safeFocusSec)} مع قص الخريطة."
        }

        val dateStr = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())

        return MatchCoachReport(
            id = "rep-${System.currentTimeMillis()}",
            createdAtLabel = dateStr,
            role = effectiveRole,
            champion = params.champion,
            result = params.result,
            kda = "${params.kills} / ${params.deaths} / ${params.assists}",
            videoName = videoMeta?.fileName ?: "بدون فيديو",
            durationSec = videoMeta?.durationSec ?: 0,
            qualityLabel = videoMeta?.qualityLabel ?: "—",
            headline = headline,
            uncertaintyNote = uncertaintyNote,
            isFullMatchCapable = isFullMatch,
            skills = skills,
            situations = situations
        )
    }

    private fun evaluateSingleSkillHonestly(
        skill: String,
        params: MatchInputParams,
        focusSignals: FrameVisualSignals?,
        hasVideo: Boolean,
        hasNote: Boolean,
        survivalFactor: Int,
        winBias: Int
    ): SkillScoreItem {
        val cause = params.selectedCause
        val isDirectlyAffectedByCause = when (cause) {
            "التمركز" -> skill in listOf("Positioning", "Kiting", "Team Fighting")
            "الخريطة" -> skill in listOf("Map Awareness", "Vision", "Rotations")
            "التوقيت" -> skill in listOf("Wave Management", "Objectives", "Rotations")
            "القرار" -> skill in listOf("Target Selection", "Objectives", "Engage")
            "الميكانيكس" -> skill in listOf("Kiting", "Positioning", "Peeling")
            "خطأ الفريق" -> skill in listOf("Team Fighting", "Peeling")
            else -> false
        }

        val targetTime = (focusSignals?.timestampSec ?: params.focusTimestampSec).coerceAtLeast(0)

        if (isDirectlyAffectedByCause) {
            val penalty = if (params.attribution == "خطأ الفريق") 1 else 2
            val computed = (survivalFactor + winBias - penalty).coerceIn(2, 9)
            val hasUsableVideo = hasVideo && focusSignals != null && !focusSignals.isLikelyBlackFrame
            val evKind = if (hasUsableVideo) EvidenceKind.VIDEO_SIGNAL else EvidenceKind.PLAYER_REPORT
            val conf = if (hasUsableVideo && hasNote) ConfidenceLevel.HIGH else if (hasUsableVideo) ConfidenceLevel.MEDIUM else ConfidenceLevel.LOW
            val ref = EvidenceReference(
                timestampSec = targetTime,
                sourceKind = evKind,
                detail = "ربط السبب «$cause» بتوقيت ${formatSecClock(targetTime)}",
                frameLuma = focusSignals?.averageLuma,
                minimapActiveRatio = focusSignals?.minimapActiveRatio
            )
            return SkillScoreItem(
                skill = skill,
                score = computed,
                evidenceKind = evKind,
                evidenceLabel = evKind.labelAr,
                confidence = conf,
                evidenceTimestampSec = targetTime,
                evidenceRefs = listOf(ref),
                note = "مرتبطة عند ${formatSecClock(targetTime)} بالسبب المحدّد («$cause») وعدد الوفيات (${params.deaths})."
            )
        }

        if (skill == "Map Awareness" && focusSignals != null && !focusSignals.isLikelyBlackFrame) {
            val mapScore = if (focusSignals.minimapActiveRatio >= 0.08f) 6 + winBias else 5
            val ref = EvidenceReference(
                timestampSec = focusSignals.timestampSec,
                sourceKind = EvidenceKind.VIDEO_SIGNAL,
                detail = "نشاط الخريطة ${(focusSignals.minimapActiveRatio * 100).toInt()}% عند ${formatSecClock(focusSignals.timestampSec)}",
                frameLuma = focusSignals.averageLuma,
                minimapActiveRatio = focusSignals.minimapActiveRatio
            )
            return SkillScoreItem(
                skill = skill,
                score = mapScore.coerceIn(3, 8),
                evidenceKind = EvidenceKind.VIDEO_SIGNAL,
                evidenceLabel = EvidenceKind.VIDEO_SIGNAL.labelAr,
                confidence = ConfidenceLevel.MEDIUM,
                evidenceTimestampSec = focusSignals.timestampSec,
                evidenceRefs = listOf(ref),
                note = "مستخلص من قص الخريطة عند ${formatSecClock(focusSignals.timestampSec)} (نسبة إشارات ملونة ${(focusSignals.minimapActiveRatio * 100).toInt()}%)."
            )
        }

        if (hasNote && skill in listOf("Laning", "Team Fighting")) {
            val ref = EvidenceReference(
                timestampSec = targetTime,
                sourceKind = EvidenceKind.LOCAL_INFERENCE,
                detail = "استناداً لشرح اللاعب حول توقيت ${formatSecClock(targetTime)}"
            )
            return SkillScoreItem(
                skill = skill,
                score = (survivalFactor + winBias).coerceIn(3, 8),
                evidenceKind = EvidenceKind.LOCAL_INFERENCE,
                evidenceLabel = EvidenceKind.LOCAL_INFERENCE.labelAr,
                confidence = ConfidenceLevel.LOW,
                evidenceTimestampSec = targetTime,
                evidenceRefs = listOf(ref),
                note = "استنتاج أولي عند ${formatSecClock(targetTime)} اعتماداً على شرحك و K/D/A؛ يحتاج مراجعة الفيديو الكامل للتأكيد."
            )
        }

        return SkillScoreItem(
            skill = skill,
            score = null,
            evidenceKind = EvidenceKind.INSUFFICIENT_DATA,
            evidenceLabel = EvidenceKind.INSUFFICIENT_DATA.labelAr,
            confidence = ConfidenceLevel.UNVERIFIED,
            evidenceTimestampSec = null,
            evidenceRefs = emptyList(),
            note = "غير مُقيّم: لا يوجد دليل بصري موثوق عند ${formatSecClock(targetTime)}."
        )
    }

    private fun buildAttributionAdvice(params: MatchInputParams): String {
        return when (params.attribution) {
            "خطأ الفريق" ->
                "تم تصنيف المسؤولية كـ «خطأ الفريق»؛ ركّز على عدم الانجرار لقتال خاسر بـ ${params.champion}."
            "خطأ مشترك" ->
                "مسؤولية مشتركة؛ راجع قرار الدخول أو التراجع قبيل اللحظة المذكورة."
            else ->
                "مع ${params.deaths} وفيات و K/D/A (${params.kills}/${params.deaths}/${params.assists}) معالجة هذا الخطأ الفردي ترفع ثباتك."
        }
    }

    private fun betterActionForCause(cause: String): String = when (cause) {
        "الخريطة" -> "تأكد من موقع الجنجلر الخصم على الخريطة المصغرة قبل تجاوز منتصف اللين."
        "التوقيت" -> "ادفع الموجة المتاحة وارجع للشراء قبيل نافذة ظهور الهدف القادم."
        "التمركز" -> "حافظ على مسافة الضرب الآمنة خلف التانك أو السبورت."
        "القرار" -> "ركّز على البرج أو الهدف المضمون بدل مطاردة خصم بدون رؤية."
        "خطأ الفريق" -> "أرسل إشارة التراجع ولا تلحق بقرار عشوائي بلا رؤية."
        else -> "احتفظ بمهارة الهروب أو Flash للتهديد الأخطر ولا تدخل متأخراً."
    }

    fun prioritizeDrillsForHistory(
        reports: List<MatchCoachReport>,
        activeRole: String? = null
    ): List<Pair<TrainingDrillItem, Int>> {
        val causeCounts = mutableMapOf<String, Int>()
        for (r in reports) {
            for (s in r.situations) {
                for (c in s.causes) {
                    val count = causeCounts[c] ?: 0
                    causeCounts[c] = count + 1
                }
            }
        }
        val list = ArrayList<Pair<TrainingDrillItem, Int>>()
        for (drill in trainingDrillsFor(activeRole)) {
            val count: Int = causeCounts[drill.targetCause] ?: 0
            list.add(Pair(drill, count))
        }
        list.sortByDescending { p: Pair<TrainingDrillItem, Int> -> p.second }
        return list
    }
}
