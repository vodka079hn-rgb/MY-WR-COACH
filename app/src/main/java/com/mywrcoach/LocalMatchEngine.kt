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
                id = "err-confirmed-1",
                timestampSec = safeFocusSec,
                title = "الموقف الرئيسي المبلّغ عنه — ${params.selectedCause} (${formatSecClock(safeFocusSec)})",
                causes = listOf(params.selectedCause),
                attribution = params.attribution,
                evidenceKind = primaryEvidenceKind,
                evidenceLabel = primaryEvidenceKind.labelAr,
                confidence = primaryConfidence,
                evidenceRefs = listOf(primaryRef),
                feedback = "$visualCueText ${buildAttributionAdvice(params)}",
                betterAction = betterActionForCause(params.selectedCause)
            )
        )

        frames.filter { it.timestampSec != focusFrame?.timestampSec }.forEachIndexed { idx, extra ->
            val sig = extra.signals
            if (sig.isLikelyGrayDeathScreen) {
                situations.add(
                    MatchSituationItem(
                        id = "err-visual-${idx + 2}",
                        timestampSec = sig.timestampSec,
                        title = "إشارة بصرية في لقطة أخرى (${formatSecClock(sig.timestampSec)})",
                        causes = listOf(params.selectedCause),
                        attribution = "غير مؤكد (يحتاج تأكيدك)",
                        evidenceKind = EvidenceKind.VIDEO_SIGNAL,
                        evidenceLabel = EvidenceKind.VIDEO_SIGNAL.labelAr,
                        confidence = ConfidenceLevel.MEDIUM,
                        evidenceRefs = listOf(
                            EvidenceReference(
                                timestampSec = sig.timestampSec,
                                sourceKind = EvidenceKind.VIDEO_SIGNAL,
                                detail = "انخفاض التشبع اللوني عند ${formatSecClock(sig.timestampSec)}",
                                frameLuma = sig.averageLuma,
                                minimapActiveRatio = sig.minimapActiveRatio
                            )
                        ),
                        feedback = "انخفاض التشبع اللوني في هذه اللقطة قد يشير لحالة موت أو شاشة رمادية؛ راجع اللقطة لتحديد السبب الفعلي.",
                        betterAction = "تأكد من زاوية الخريطة المستخرجة في هذه الثانية قبل أي اشتباك."
                    )
                )
            } else if (sig.frameMotionDelta != null && sig.frameMotionDelta < 0.008f) {
                situations.add(
                    MatchSituationItem(
                        id = "err-static-${idx + 2}",
                        timestampSec = sig.timestampSec,
                        title = "ثبات بصري عالٍ عند ${formatSecClock(sig.timestampSec)}",
                        causes = listOf("التوقيت"),
                        attribution = "استنتاج محلي غير مؤكد",
                        evidenceKind = EvidenceKind.LOCAL_INFERENCE,
                        evidenceLabel = EvidenceKind.LOCAL_INFERENCE.labelAr,
                        confidence = ConfidenceLevel.LOW,
                        evidenceRefs = listOf(
                            EvidenceReference(
                                timestampSec = sig.timestampSec,
                                sourceKind = EvidenceKind.LOCAL_INFERENCE,
                                detail = "فارق الحركة البصرية ${sig.frameMotionDelta}",
                                frameLuma = sig.averageLuma,
                                minimapActiveRatio = sig.minimapActiveRatio
                            )
                        ),
                        feedback = "الفارق الحركي بين الإطارين ضعيف جداً؛ قد تكون اللقطة لقائمة أو انتظار إحياء أو مقطع قصير متشابه.",
                        betterAction = "استخدم فيديو من منتصف اشتباك أو لين فعلي لتحصل على قراءة أدق."
                    )
                )
            }
        }

        val headline = if (params.deaths >= 5) {
            "التركيز الأهم لـ ${params.champion}: خفض الوفيات (${params.deaths}) المرتبطة بـ «${params.selectedCause}»."
        } else {
            "ملخص ${params.champion} (${params.kills}/${params.deaths}/${params.assists}): النقطة المرصودة هي «${params.selectedCause}»."
        }

        val uncertaintyNote = when {
            roleResolution.resolvedRole == null ->
                "تنبيه خطأ مدخلات: الرول «${params.role}» غير معروف؛ تعذر تقييم مهارات الرول."
            videoMeta == null ->
                "تنبيه صدق: لم يُرفق فيديو؛ الدرجات المحدودة مبنية على K/D/A وتصريحك فقط، وبقية المهارات غير مُقيّمة."
            !isFullMatch ->
                "تنبيه عدم يقين: مدة الفيديو (${formatSecClock(videoMeta.durationSec)}) لا تغطي مباراة كاملة (أقل من 5 دقائق)، لذلك تم تقييم ما له دليل فقط وترك الباقي غير مُقيّم."
            focusSignals?.isLikelyBlackFrame == true ->
                "تنبيه عدم يقين: الإطار عند التوقيت المحدد داكن أو غير واضح بصرياً."
            else ->
                "التحليل تم محلياً على جهازك دون إنترنت (قواعد ${CoachDataVersions.ANALYSIS_RULES_VERSION}). المهارات التي لا تملك قياساً بصرياً مباشراً تركت «غير مُقيّمة»."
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
                frameLuma = focusSignals?.averageLuma,
                minimapActiveRatio = focusSignals?.minimapActiveRatio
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

fun trainingDrillsFor(
    role: String?,
    patchTag: String = CoachDataVersions.CURRENT_PATCH_TAG
): List<TrainingDrillItem> {
    val resolved = normalizeWrRole(role)
    val drills = listOf(
        TrainingDrillItem(
            id = "drill-positioning",
            title = "تمرين المسافة الآمنة والـ Kiting في التيم فايت",
            targetCause = "التمركز",
            roleScope = "ADC / Dragon Lane",
            durationMin = 10,
            patchTag = patchTag,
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
            steps = listOf(
                "بعد أي تفوق عددي اتجه فوراً إلى أقرب برج أو هدف رئيسي حسب زمن الإحياء المتاح.",
                "تجنب المطاردة العميقة داخل أدغال الخصم دون رؤية."
            )
        )
    )
    return drills.filter { drill ->
        drill.roleScope == "الكل" || (resolved != null && drill.roleScope == resolved)
    }
}
