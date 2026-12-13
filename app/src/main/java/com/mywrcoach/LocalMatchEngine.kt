package com.mywrcoach

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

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

                if (
                    token.isNotEmpty() &&
                    Regex("\\b${Regex.escape(token)}\\b")
                        .containsMatchIn(normalizedName)
                ) {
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
            return InputValidationResult(
                false,
                "أدخل أرقام K / D / A بشكل صحيح."
            ) to null
        }

        if (
            kills !in 0..99 ||
            deaths !in 0..99 ||
            assists !in 0..99
        ) {
            return InputValidationResult(
                false,
                "قيم K / D / A يجب أن تكون بين 0 و 99."
            ) to null
        }

        if (
            minPart == null ||
            secPart == null ||
            minPart !in 0..180 ||
            secPart !in 0..59
        ) {
            return InputValidationResult(
                false,
                "الثواني يجب أن تكون بين 00 و 59، والدقائق بين 0 و 180."
            ) to null
        }

        val totalFocusSec = (minPart * 60) + secPart

        if (videoMeta != null) {
            val videoCheck = videoMeta.validate()

            if (!videoCheck.isValid) {
                return videoCheck to null
            }

            if (totalFocusSec > videoMeta.durationSec) {
                return InputValidationResult(
                    false,
                    "التوقيت المدخل (${formatSecClock(totalFocusSec)}) يتجاوز مدة الفيديو (${formatSecClock(videoMeta.durationSec)})."
                ) to null
            }
        }

        return InputValidationResult(true, null) to
            Triple(kills, deaths, assists)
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
            champion = WR_CHAMPIONS_BY_ROLE[WR_ROLES.first()]
                ?.firstOrNull()
                .orEmpty(),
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
            .minByOrNull {
                abs(it.timestampSec.toLong() - safeFocusSec.toLong())
            }
            ?.takeIf {
                abs(it.timestampSec.toLong() - safeFocusSec.toLong()) <= 2L
            }

        val focusSignals = focusFrame?.signals

        val hasNote = params.playerNote.isNotBlank()

        val survivalFactor = if (params.deaths == 0) {
            9
        } else {
            (8 - (params.deaths / 2)).coerceIn(2, 8)
        }

        val winBias = if (params.result == "فوز") 1 else 0

        /*
         * لا يتم تحويل K/D/A إلى درجات مهارات.
         * هذه البيانات تستخدم للسياق فقط.
         */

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

        /*
         * اختيار السبب من اللاعب يعتبر تصريحاً منه،
         * وليس دليلاً بصرياً يثبت السبب.
         */

        val primaryEvidenceKind = when {
            hasNote || params.deaths > 0 ->
                EvidenceKind.PLAYER_REPORT

            else ->
                EvidenceKind.INSUFFICIENT_DATA
        }

        val primaryConfidence = when (primaryEvidenceKind) {
            EvidenceKind.VIDEO_SIGNAL ->
                ConfidenceLevel.MEDIUM

            EvidenceKind.PLAYER_REPORT ->
                ConfidenceLevel.LOW

            EvidenceKind.LOCAL_INFERENCE ->
                ConfidenceLevel.LOW

            EvidenceKind.INSUFFICIENT_DATA ->
                ConfidenceLevel.UNVERIFIED
        }

        val primaryRef = EvidenceReference(
            timestampSec = safeFocusSec,
            sourceKind = primaryEvidenceKind,
            detail = if (hasNote) {
                "تصريح اللاعب وملاحظته عند ${formatSecClock(safeFocusSec)}"
            } else {
                "السبب المحدد من اللاعب عند ${formatSecClock(safeFocusSec)}"
            }
        )

        val visualCueText = when {
            focusSignals == null ->
                "لا توجد لقطة فيديو متاحة عند ${formatSecClock(safeFocusSec)}؛ لا يمكن التحقق بصرياً."

            focusSignals.isLikelyBlackFrame ->
                "الإطار عند ${formatSecClock(focusSignals.timestampSec)} داكن جداً؛ تعذر التحقق البصري."

            focusSignals.isLikelyGrayDeathScreen ->
                "ظهرت إشارة بصرية قد تتوافق مع شاشة الموت الرمادية عند ${formatSecClock(focusSignals.timestampSec)}، لكنها لا تثبت سبب الموت."

            else ->
                "تم فحص إطار عند ${formatSecClock(focusSignals.timestampSec)}، مع قراءة إشارات الخريطة فقط. لا تكفي هذه اللقطة وحدها لإثبات سبب الخطأ."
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

        /*
         * فحص الإطارات الأخرى:
         * شاشة الموت الرمادية إشارة محتملة فقط.
         * ثبات الصورة استنتاج محلي وليس إثباتاً لخطأ اللاعب.
         */

        frames
            .filter { it.timestampSec != focusFrame?.timestampSec }
            .forEachIndexed { idx, extra ->

                val sig = extra.signals
                val extraTimestamp = sig.timestampSec.coerceAtLeast(0)

                if (sig.isLikelyGrayDeathScreen) {

                    situations.add(
                        MatchSituationItem(
                            id = "err-visual-${idx + 2}",
                            timestampSec = extraTimestamp,
                            title = "إشارة محتملة لشاشة الموت (${formatSecClock(extraTimestamp)})",
                            causes = listOf("حالة الموت غير مؤكدة"),
                            attribution = "غير مؤكد (يحتاج مراجعة اللاعب)",
                            evidenceKind = EvidenceKind.VIDEO_SIGNAL,
                            evidenceLabel = EvidenceKind.VIDEO_SIGNAL.labelAr,
                            confidence = ConfidenceLevel.MEDIUM,
                            evidenceRefs = listOf(
                                EvidenceReference(
                                    timestampSec = extraTimestamp,
                                    sourceKind = EvidenceKind.VIDEO_SIGNAL,
                                    detail = "انخفاض التشبع اللوني عند ${formatSecClock(extraTimestamp)}",
                                    frameLuma = sig.averageLuma,
                                    minimapActiveRatio = sig.minimapActiveRatio
                                )
                            ),
                            feedback = "انخفاض التشبع اللوني قد يشير إلى شاشة الموت الرمادية، لكنه لا يثبت سبب الموت أو المسؤول عنه.",
                            betterAction = "راجع اللقطة قبل الموت وبعده لتحديد ما حدث فعلياً."
                        )
                    )

                } else if (
                    sig.frameMotionDelta != null &&
                    sig.frameMotionDelta < 0.008f
                ) {

                    situations.add(
                        MatchSituationItem(
                            id = "err-static-${idx + 2}",
                            timestampSec = extraTimestamp,
                            title = "ثبات بصري عالٍ عند ${formatSecClock(extraTimestamp)}",
                            causes = listOf("إشارة حركة غير كافية"),
                            attribution = "استنتاج محلي غير مؤكد",
                            evidenceKind = EvidenceKind.LOCAL_INFERENCE,
                            evidenceLabel = EvidenceKind.LOCAL_INFERENCE.labelAr,
                            confidence = ConfidenceLevel.LOW,
                            evidenceRefs = listOf(
                                EvidenceReference(
                                    timestampSec = extraTimestamp,
                                    sourceKind = EvidenceKind.LOCAL_INFERENCE,
                                    detail = "فارق الحركة البصرية ${sig.frameMotionDelta}",
                                    frameLuma = sig.averageLuma,
                                    minimapActiveRatio = sig.minimapActiveRatio
                                )
                            ),
                            feedback = "الفارق الحركي بين الإطارين ضعيف جداً؛ قد تكون اللقطة قائمة أو انتظار إحياء أو مقطعاً متشابهاً. لا يمكن استنتاج خطأ لعب منها.",
                            betterAction = "استخدم مقطعاً من اشتباك أو مرحلة لعب فعلية للحصول على إشارات أوضح."
                        )
                    )
                }
            }

        val headline = if (params.deaths >= 5) {
            "التركيز الأهم لـ ${params.champion}: مراجعة الوفيات (${params.deaths}) المرتبطة بـ «${params.selectedCause}»."
        } else {
            "ملخص ${params.champion} (${params.kills}/${params.deaths}/${params.assists}): الموقف الذي اخترت مراجعته هو «${params.selectedCause}»."
        }

        /*
         * مدة الفيديو وحدها لا تثبت أنه يغطي مباراة كاملة.
         */

        val isFullMatch = false

        val uncertaintyNote = when {
            roleResolution.resolvedRole == null ->
                "تنبيه مدخلات: الرول «${params.role}» غير معروف؛ تعذر تحديد مهارات الرول."

            videoMeta == null ->
                "تنبيه صدق: لم يُرفق فيديو؛ التقرير يعتمد على K/D/A وتصريح اللاعب، ولا توجد أدلة بصرية لتقييم المهارات."

            videoMeta.durationSec < 300 ->
                "تنبيه: الفيديو قصير (مدته ${formatSecClock(videoMeta.durationSec)}). لا يمكن اعتباره مباراة كاملة، وسيتم تقييم الأدلة المتاحة فقط."

            else ->
                "تنبيه: مدة الفيديو وحدها لا تثبت أنه يغطي مباراة كاملة. التحليل محلي باستخدام قواعد ${CoachDataVersions.ANALYSIS_RULES_VERSION}. المهارات التي لا تملك دليلاً مناسباً تركت غير مُقيّمة."
        }

        val dateStr = SimpleDateFormat(
            "yyyy-MM-dd HH:mm",
            Locale.US
        ).format(Date())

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
            "التمركز" ->
                skill in listOf("Positioning", "Kiting", "Team Fighting")

            "الخريطة" ->
                skill in listOf("Map Awareness", "Vision", "Rotations")

            "التوقيت" ->
                skill in listOf("Wave Management", "Objectives", "Rotations")

            "القرار" ->
                skill in listOf("Target Selection", "Objectives", "Engage")

            "الميكانيكس" ->
                skill in listOf("Kiting", "Positioning", "Peeling")

            "خطأ الفريق" ->
                skill in listOf("Team Fighting", "Peeling")

            else ->
                false
        }

        val targetTime = (
            focusSignals?.timestampSec
                ?: params.focusTimestampSec
            ).coerceAtLeast(0)

        /*
         * السبب الذي يختاره اللاعب لا يكفي لإعطاء درجة مهارة.
         * نسجل التصريح كدليل منخفض الثقة دون اختلاق درجة.
         */

        if (isDirectlyAffectedByCause && (hasNote || params.deaths > 0)) {

            val ref = EvidenceReference(
                timestampSec = targetTime,
                sourceKind = EvidenceKind.PLAYER_REPORT,
                detail = "تصريح اللاعب عن «$cause» عند ${formatSecClock(targetTime)}"
            )

            return SkillScoreItem(
                skill = skill,
                score = null,
                evidenceKind = EvidenceKind.PLAYER_REPORT,
                evidenceLabel = EvidenceKind.PLAYER_REPORT.labelAr,
                confidence = ConfidenceLevel.LOW,
                evidenceTimestampSec = targetTime,
                evidenceRefs = listOf(ref),
                note = "تحتاج هذه المهارة إلى مراجعة الموقف الفعلي. اختيار السبب وبيانات K/D/A لا يكفيان لإعطاء درجة موثوقة."
            )
        }

        /*
         * قراءة الخريطة من لقطة واحدة لا تثبت وعي اللاعب بالخريطة.
         * لذلك لا نمنح Map Awareness درجة اعتماداً على نسبة ألوان الخريطة فقط.
         */

        if (skill == "Map Awareness" && focusSignals != null) {

            val ref = EvidenceReference(
                timestampSec = targetTime,
                sourceKind = EvidenceKind.VIDEO_SIGNAL,
                detail = "إشارات بصرية للخريطة عند ${formatSecClock(targetTime)}",
                frameLuma = focusSignals.averageLuma,
                minimapActiveRatio = focusSignals.minimapActiveRatio
            )

            return SkillScoreItem(
                skill = skill,
                score = null,
                evidenceKind = EvidenceKind.VIDEO_SIGNAL,
                evidenceLabel = EvidenceKind.VIDEO_SIGNAL.labelAr,
                confidence = ConfidenceLevel.LOW,
                evidenceTimestampSec = targetTime,
                evidenceRefs = listOf(ref),
                note = "تم رصد إشارات الخريطة في إطار واحد، لكن لا يمكن إثبات انتباه اللاعب لها أو اتخاذه قراراً بناءً عليها من هذه اللقطة وحدها."
            )
        }

        /*
         * الملاحظات الشخصية تساعد في فهم السياق،
         * لكنها لا تكفي لإعطاء تقييم رقمي للمهارة.
         */

        if (hasNote) {

            val ref = EvidenceReference(
                timestampSec = targetTime,
                sourceKind = EvidenceKind.PLAYER_REPORT,
                detail = "ملاحظة اللاعب عند ${formatSecClock(targetTime)}"
            )

            return SkillScoreItem(
                skill = skill,
                score = null,
                evidenceKind = EvidenceKind.PLAYER_REPORT,
                evidenceLabel = EvidenceKind.PLAYER_REPORT.labelAr,
                confidence = ConfidenceLevel.LOW,
                evidenceTimestampSec = targetTime,
                evidenceRefs = listOf(ref),
                note = "توجد ملاحظة من اللاعب، لكنها لا تحتوي وحدها على دليل كافٍ لإعطاء درجة لهذه المهارة."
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
            note = "غير مُقيّم: لا يوجد دليل كافٍ للحكم على هذه المهارة."
        )
    }

    private fun buildAttributionAdvice(
        params: MatchInputParams
    ): String {

        return when (params.attribution) {

            "خطأ الفريق" ->
                "تم تسجيل المسؤولية حسب اختيارك على أنها «خطأ الفريق». يجب مراجعة تحركات الفريق قبل تأكيد ذلك."

            "خطأ مشترك" ->
                "تم تسجيل المسؤولية على أنها مشتركة حسب إفادتك؛ راجع قرار الدخول أو التراجع قبل اللحظة المذكورة."

            else ->
                "تم تسجيل المسؤولية الفردية حسب إفادتك. مع ${params.deaths} وفيات و K/D/A (${params.kills}/${params.deaths}/${params.assists})، راجع الموقف قبل تأكيد السبب."
        }
    }

    private fun betterActionForCause(
        cause: String
    ): String = when (cause) {

        "الخريطة" ->
            "راقب موقع الجنجلر الخصم على الخريطة المصغرة قبل تجاوز منتصف اللين."

        "التوقيت" ->
            "ادفع الموجة المتاحة وارجع للشراء قبل نافذة ظهور الهدف القادم."

        "التمركز" ->
            "حافظ على مسافة آمنة خلف التانك أو السبورت، ولا تتقدم دون رؤية كافية."

        "القرار" ->
            "قارن بين فرصة الاشتباك والهدف المضمون قبل مطاردة الخصم."

        "خطأ الفريق" ->
            "أرسل إشارة التراجع عندما يكون القتال غير مناسب، ولا تنجر وراء اشتباك خاسر."

        else ->
            "احتفظ بمهارة الهروب أو Flash للتهديد الأخطر، ولا تدخل الاشتباك متأخراً."
    }

    fun prioritizeDrillsForHistory(
        reports: List<MatchCoachReport>,
        activeRole: String? = null
    ): List<Pair<TrainingDrillItem, Int>> {

        val causeCounts = mutableMapOf<String, Int>()

        reports.forEach { report ->

            report.situations.forEach { situation ->

                /*
                 * نعتمد على الأسباب التي أبلغ عنها اللاعب.
                 * لا نعتبر الإشارات البصرية أو الاستنتاجات المحلية
                 * دليلاً مؤكداً على تكرار خطأ معين.
                 */

                if (
                    situation.evidenceKind == EvidenceKind.PLAYER_REPORT
                ) {

                    situation.causes.forEach { cause ->

                        causeCounts[cause] =
                            (causeCounts[cause] ?: 0) + 1
                    }
                }
            }
        }

        return trainingDrillsFor(activeRole)
            .map { drill ->
                drill to (causeCounts[drill.targetCause] ?: 0)
            }
            .sortedByDescending { it.second }
    }
}
