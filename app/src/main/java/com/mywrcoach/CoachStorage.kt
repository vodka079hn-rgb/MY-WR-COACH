package com.mywrcoach

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject

object CoachStorage {
    const val PREFS_NAME = "my_wr_coach_prefs"

    private const val KEY_ROLE = "role"
    private const val KEY_CHAMPION = "champion"
    private const val KEY_MINIMAP_PLACEMENT = "minimap_placement"

    private const val KEY_VIDEO_URI = "video_uri"
    private const val KEY_VIDEO_NAME = "video_name"
    private const val KEY_VIDEO_SIZE = "video_size"
    private const val KEY_VIDEO_DURATION = "video_duration"
    private const val KEY_VIDEO_WIDTH = "video_width"
    private const val KEY_VIDEO_HEIGHT = "video_height"
    private const val KEY_VIDEO_ROTATION = "video_rotation"
    private const val KEY_VIDEO_BITRATE = "video_bitrate"
    private const val KEY_VIDEO_QUALITY = "video_quality"
    private const val KEY_VIDEO_WARNING = "video_warning"

    private const val KEY_REPORTS_JSON = "wr_coach_reports_v2"
    private const val KEY_REPORTS_JSON_LEGACY = "wr_coach_reports_v1"
    private const val KEY_DRILLS_DONE_JSON = "wr_coach_drills_done_v1"

    fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadProfileWithStatus(prefs: SharedPreferences): ProfileLoadResult {
        val rawRole = prefs.getString(KEY_ROLE, null)
        if (rawRole == null) {
            val defaultRole = WR_ROLES.first()
            val defaultChamp = WR_CHAMPIONS_BY_ROLE[defaultRole]?.firstOrNull().orEmpty()
            return ProfileLoadResult(defaultRole, defaultChamp, null)
        }
        val resolution = resolveWrRole(rawRole)
        val resolvedRole = resolution.resolvedRole
        if (resolvedRole == null) {
            return ProfileLoadResult(
                role = rawRole,
                champion = prefs.getString(KEY_CHAMPION, null).orEmpty(),
                warningMessage = resolution.errorMessage ?: "رول محفوظ غير معروف."
            )
        }
        val champions = WR_CHAMPIONS_BY_ROLE[resolvedRole].orEmpty()
        val savedChamp = prefs.getString(KEY_CHAMPION, null)
        val champWarning = if (savedChamp != null && savedChamp !in champions) {
            "الشامبيون المحفوظ «$savedChamp» لا ينتمي إلى $resolvedRole."
        } else {
            null
        }
        val effectiveChamp = savedChamp?.takeIf { it in champions } ?: champions.firstOrNull().orEmpty()
        return ProfileLoadResult(resolvedRole, effectiveChamp, champWarning)
    }

    fun loadSavedProfile(prefs: SharedPreferences): Pair<String, String> {
        val res = loadProfileWithStatus(prefs)
        return res.role to res.champion
    }

    fun saveProfile(prefs: SharedPreferences, role: String, champion: String): InputValidationResult {
        val check = validateRoleAndChampion(role, champion)
        if (!check.isValid) return check
        val normalizedRole = normalizeWrRole(role) ?: return InputValidationResult(false, "رول غير صالح.")
        prefs.edit()
            .putString(KEY_ROLE, normalizedRole)
            .putString(KEY_CHAMPION, champion.trim())
            .apply()
        return InputValidationResult(true, null)
    }

    fun loadMinimapPlacement(prefs: SharedPreferences): MinimapPlacement {
        val raw = prefs.getString(KEY_MINIMAP_PLACEMENT, MinimapPlacement.TOP_LEFT_STANDARD.name)
        return runCatching { MinimapPlacement.valueOf(raw ?: "") }
            .getOrDefault(MinimapPlacement.TOP_LEFT_STANDARD)
    }

    fun saveMinimapPlacement(prefs: SharedPreferences, placement: MinimapPlacement) {
        prefs.edit().putString(KEY_MINIMAP_PLACEMENT, placement.name).apply()
    }

    fun saveVideoMeta(prefs: SharedPreferences, meta: LocalVideoMeta): Boolean {
        if (!meta.validate().isValid) return false
        return runCatching {
            prefs.edit()
                .putString(KEY_VIDEO_URI, meta.uriString)
                .putString(KEY_VIDEO_NAME, meta.fileName)
                .putLong(KEY_VIDEO_SIZE, java.lang.Double.doubleToRawLongBits(meta.sizeMb))
                .putInt(KEY_VIDEO_DURATION, meta.durationSec)
                .putInt(KEY_VIDEO_WIDTH, meta.width)
                .putInt(KEY_VIDEO_HEIGHT, meta.height)
                .putInt(KEY_VIDEO_ROTATION, meta.rotationDeg)
                .putInt(KEY_VIDEO_BITRATE, meta.bitrateKbps)
                .putString(KEY_VIDEO_QUALITY, meta.qualityLabel)
                .putString(KEY_VIDEO_WARNING, meta.validationWarning)
                .commit()
        }.getOrDefault(false)
    }

    fun loadSavedVideo(prefs: SharedPreferences): LocalVideoMeta? {
        val uri = prefs.getString(KEY_VIDEO_URI, null) ?: return null
        return runCatching {
            val loaded = LocalVideoMeta(
                uriString = uri,
                fileName = prefs.getString(KEY_VIDEO_NAME, "match_video") ?: "match_video",
                sizeMb = java.lang.Double.longBitsToDouble(prefs.getLong(KEY_VIDEO_SIZE, 0L)),
                durationSec = prefs.getInt(KEY_VIDEO_DURATION, 0),
                width = prefs.getInt(KEY_VIDEO_WIDTH, 0),
                height = prefs.getInt(KEY_VIDEO_HEIGHT, 0),
                rotationDeg = prefs.getInt(KEY_VIDEO_ROTATION, 0),
                bitrateKbps = prefs.getInt(KEY_VIDEO_BITRATE, 0),
                qualityLabel = prefs.getString(KEY_VIDEO_QUALITY, "غير معروف") ?: "غير معروف",
                validationWarning = prefs.getString(KEY_VIDEO_WARNING, null),
                retentionStatus = "محفوظ محلياً"
            )
            if (loaded.validate().isValid) loaded else null
        }.getOrNull()
    }

    fun removeSavedVideo(context: Context, prefs: SharedPreferences, uriString: String) {
        runCatching { releaseVideoPermission(context, Uri.parse(uriString)) }
        prefs.edit()
            .remove(KEY_VIDEO_URI)
            .remove(KEY_VIDEO_NAME)
            .remove(KEY_VIDEO_SIZE)
            .remove(KEY_VIDEO_DURATION)
            .remove(KEY_VIDEO_WIDTH)
            .remove(KEY_VIDEO_HEIGHT)
            .remove(KEY_VIDEO_ROTATION)
            .remove(KEY_VIDEO_BITRATE)
            .remove(KEY_VIDEO_QUALITY)
            .remove(KEY_VIDEO_WARNING)
            .apply()
    }

    fun releaseVideoPermission(context: Context, uri: Uri) {
        runCatching {
            context.contentResolver.releasePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
    }

    fun saveReport(prefs: SharedPreferences, report: MatchCoachReport): List<MatchCoachReport> {
        val updated = (listOf(report) + loadReports(prefs).filterNot { it.id == report.id }).take(30)
        val arr = JSONArray()
        updated.forEach { r ->
            val obj = JSONObject()
                .put("id", r.id)
                .put("createdAtLabel", r.createdAtLabel)
                .put("role", r.role)
                .put("champion", r.champion)
                .put("result", r.result)
                .put("kda", r.kda)
                .put("videoName", r.videoName)
                .put("durationSec", r.durationSec)
                .put("qualityLabel", r.qualityLabel)
                .put("headline", r.headline)
                .put("uncertaintyNote", r.uncertaintyNote)
                .put("isFullMatchCapable", r.isFullMatchCapable)
                .put("rulesVersion", r.rulesVersion)
                .put("championsDataVersion", r.championsDataVersion)
                .put("trainingDrillsVersion", r.trainingDrillsVersion)

            val skArr = JSONArray()
            r.skills.forEach { sk ->
                skArr.put(
                    JSONObject()
                        .put("skill", sk.skill)
                        .put("score", sk.score ?: JSONObject.NULL)
                        .put("evidenceKind", sk.evidenceKind.name)
                        .put("evidenceLabel", sk.evidenceLabel)
                        .put("confidence", sk.confidence.name)
                        .put("evidenceTimestampSec", sk.evidenceTimestampSec ?: JSONObject.NULL)
                        .put("evidenceRefs", encodeEvidenceRefs(sk.evidenceRefs))
                        .put("note", sk.note)
                )
            }
            obj.put("skills", skArr)

            val sitArr = JSONArray()
            r.situations.forEach { st ->
                val cArr = JSONArray()
                st.causes.forEach { cArr.put(it) }
                sitArr.put(
                    JSONObject()
                        .put("id", st.id)
                        .put("timestampSec", st.timestampSec)
                        .put("title", st.title)
                        .put("causes", cArr)
                        .put("attribution", st.attribution)
                        .put("evidenceKind", st.evidenceKind.name)
                        .put("evidenceLabel", st.evidenceLabel)
                        .put("confidence", st.confidence.name)
                        .put("evidenceRefs", encodeEvidenceRefs(st.evidenceRefs))
                        .put("feedback", st.feedback)
                        .put("betterAction", st.betterAction)
                )
            }
            obj.put("situations", sitArr)
            arr.put(obj)
        }
        prefs.edit().putString(KEY_REPORTS_JSON, arr.toString()).apply()
        return updated
    }

    fun loadReports(prefs: SharedPreferences): List<MatchCoachReport> {
        val raw = prefs.getString(KEY_REPORTS_JSON, null)
            ?: prefs.getString(KEY_REPORTS_JSON_LEGACY, null)
            ?: return emptyList()

        return runCatching {
            val arr = JSONArray(raw)
            val out = mutableListOf<MatchCoachReport>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val skArr = obj.optJSONArray("skills") ?: JSONArray()
                val skills = mutableListOf<SkillScoreItem>()
                for (j in 0 until skArr.length()) {
                    val s = skArr.getJSONObject(j)
                    val kind = parseEvidenceKind(s.optString("evidenceKind"))
                    val conf = parseConfidenceLevel(s.optString("confidence"), kind)
                    val rawScore = if (s.isNull("score")) null else s.optInt("score").takeIf { it in 0..10 }
                    val safeScore = if (kind == EvidenceKind.INSUFFICIENT_DATA || conf == ConfidenceLevel.UNVERIFIED) {
                        null
                    } else {
                        rawScore
                    }
                    val ts = if (s.isNull("evidenceTimestampSec")) null else s.optInt("evidenceTimestampSec").takeIf { it >= 0 }
                    val decodedSkillRefs = decodeEvidenceRefs(s.optJSONArray("evidenceRefs"))
                    val hasMatchingSkillRef = ts != null && decodedSkillRefs.any { ref ->
                        ref.hasVideoTimestamp() && kotlin.math.abs(ref.timestampSec!!.toLong() - ts.toLong()) <= 2L
                    }
                    val safeSkillKind = if (kind == EvidenceKind.VIDEO_SIGNAL && !hasMatchingSkillRef) {
                        EvidenceKind.LOCAL_INFERENCE
                    } else {
                        kind
                    }
                    val safeSkillConf = if (safeSkillKind != kind) ConfidenceLevel.LOW else conf
                    val safeScore2 = if (safeSkillKind == EvidenceKind.INSUFFICIENT_DATA || safeSkillConf == ConfidenceLevel.UNVERIFIED) {
                        null
                    } else {
                        safeScore
                    }
                    val label = s.optString("evidenceLabel").ifBlank {
                        s.optString("evidence").ifBlank { safeSkillKind.labelAr }
                    }
                    skills.add(
                        SkillScoreItem(
                            skill = s.optString("skill"),
                            score = safeScore2,
                            evidenceKind = safeSkillKind,
                            evidenceLabel = label,
                            confidence = safeSkillConf,
                            evidenceTimestampSec = ts,
                            evidenceRefs = decodedSkillRefs,
                            note = s.optString("note")
                        )
                    )
                }

                val sitArr = obj.optJSONArray("situations") ?: JSONArray()
                val sits = mutableListOf<MatchSituationItem>()
                for (k in 0 until sitArr.length()) {
                    val st = sitArr.getJSONObject(k)
                    val cArr = st.optJSONArray("causes") ?: JSONArray()
                    val causes = mutableListOf<String>()
                    for (c in 0 until cArr.length()) causes.add(cArr.optString(c))
                    val safeTs = st.optInt("timestampSec", 0).coerceAtLeast(0)
                    val kind = parseEvidenceKind(st.optString("evidenceKind"))
                    val conf = parseConfidenceLevel(st.optString("confidence"), kind)
                    val decodedRefs = decodeEvidenceRefs(st.optJSONArray("evidenceRefs"))
                    val hasMatchingVideoRef = decodedRefs.any { ref ->
                        ref.hasVideoTimestamp() && kotlin.math.abs(ref.timestampSec!!.toLong() - safeTs.toLong()) <= 2L
                    }
                    val safeKind = if (kind == EvidenceKind.VIDEO_SIGNAL && !hasMatchingVideoRef) {
                        EvidenceKind.LOCAL_INFERENCE
                    } else {
                        kind
                    }
                    val safeConf = when {
                        safeKind == EvidenceKind.INSUFFICIENT_DATA -> ConfidenceLevel.UNVERIFIED
                        safeKind != EvidenceKind.VIDEO_SIGNAL && conf == ConfidenceLevel.HIGH -> ConfidenceLevel.LOW
                        safeKind == EvidenceKind.VIDEO_SIGNAL && conf == ConfidenceLevel.UNVERIFIED -> ConfidenceLevel.MEDIUM
                        else -> conf
                    }
                    val label = st.optString("evidenceLabel").ifBlank {
                        st.optString("evidence").ifBlank { safeKind.labelAr }
                    }
                    sits.add(
                        MatchSituationItem(
                            id = st.optString("id"),
                            timestampSec = safeTs,
                            title = st.optString("title"),
                            causes = causes,
                            attribution = st.optString("attribution"),
                            evidenceKind = safeKind,
                            evidenceLabel = label,
                            confidence = safeConf,
                            evidenceRefs = decodedRefs,
                            feedback = st.optString("feedback"),
                            betterAction = st.optString("betterAction")
                        )
                    )
                }

                val rawRole = obj.optString("role")
                out.add(
                    MatchCoachReport(
                        id = obj.optString("id"),
                        createdAtLabel = obj.optString("createdAtLabel"),
                        role = normalizeWrRole(rawRole) ?: rawRole,
                        champion = obj.optString("champion"),
                        result = obj.optString("result"),
                        kda = obj.optString("kda"),
                        videoName = obj.optString("videoName"),
                        durationSec = obj.optInt("durationSec", 0),
                        qualityLabel = obj.optString("qualityLabel"),
                        headline = obj.optString("headline"),
                        uncertaintyNote = obj.optString("uncertaintyNote"),
                        isFullMatchCapable = obj.optBoolean("isFullMatchCapable", false),
                        rulesVersion = obj.optString("rulesVersion", CoachDataVersions.ANALYSIS_RULES_VERSION),
                        championsDataVersion = obj.optString("championsDataVersion", CoachDataVersions.CHAMPIONS_DATA_VERSION),
                        trainingDrillsVersion = obj.optString("trainingDrillsVersion", CoachDataVersions.TRAINING_DRILLS_VERSION),
                        skills = skills,
                        situations = sits
                    )
                )
            }
            out
        }.getOrDefault(emptyList())
    }

    fun loadDrillCounts(prefs: SharedPreferences): Map<String, Int> {
        val raw = prefs.getString(KEY_DRILLS_DONE_JSON, null) ?: return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            val map = mutableMapOf<String, Int>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                map[k] = obj.optInt(k, 0)
            }
            map
        }.getOrDefault(emptyMap())
    }

    fun incrementDrillCount(prefs: SharedPreferences, drillId: String): Map<String, Int> {
        val current = loadDrillCounts(prefs).toMutableMap()
        current[drillId] = (current[drillId] ?: 0) + 1
        val obj = JSONObject()
        current.forEach { (k, v) -> obj.put(k, v) }
        prefs.edit().putString(KEY_DRILLS_DONE_JSON, obj.toString()).apply()
        return current
    }

    private fun parseEvidenceKind(raw: String): EvidenceKind {
        return runCatching { EvidenceKind.valueOf(raw) }.getOrDefault(EvidenceKind.LOCAL_INFERENCE)
    }

    private fun parseConfidenceLevel(raw: String, fallbackKind: EvidenceKind): ConfidenceLevel {
        return runCatching { ConfidenceLevel.valueOf(raw) }.getOrElse {
            when (fallbackKind) {
                EvidenceKind.VIDEO_SIGNAL -> ConfidenceLevel.MEDIUM
                EvidenceKind.PLAYER_REPORT -> ConfidenceLevel.LOW
                EvidenceKind.LOCAL_INFERENCE -> ConfidenceLevel.LOW
                EvidenceKind.INSUFFICIENT_DATA -> ConfidenceLevel.UNVERIFIED
            }
        }
    }

    private fun encodeEvidenceRefs(refs: List<EvidenceReference>): JSONArray {
        val arr = JSONArray()
        refs.forEach { ref ->
            arr.put(
                JSONObject()
                    .put("timestampSec", ref.timestampSec ?: JSONObject.NULL)
                    .put("sourceKind", ref.sourceKind.name)
                    .put("detail", ref.detail)
                    .put("frameLuma", ref.frameLuma?.toDouble() ?: JSONObject.NULL)
                    .put("minimapActiveRatio", ref.minimapActiveRatio?.toDouble() ?: JSONObject.NULL)
            )
        }
        return arr
    }

    private fun decodeEvidenceRefs(arr: JSONArray?): List<EvidenceReference> {
        if (arr == null) return emptyList()
        val list = mutableListOf<EvidenceReference>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val ts = if (obj.isNull("timestampSec")) null else obj.optInt("timestampSec").takeIf { it >= 0 }
            val rawKind = parseEvidenceKind(obj.optString("sourceKind"))
            val safeKind = if (rawKind == EvidenceKind.VIDEO_SIGNAL && ts == null) {
                EvidenceKind.LOCAL_INFERENCE
            } else {
                rawKind
            }
            val safeLuma = if (obj.isNull("frameLuma")) null else obj.optDouble("frameLuma").toFloat().takeIf { it.isFinite() }
            val safeMapRatio = if (obj.isNull("minimapActiveRatio")) null else obj.optDouble("minimapActiveRatio").toFloat().takeIf { it.isFinite() && it in 0f..1f }
            runCatching {
                EvidenceReference(
                    timestampSec = ts,
                    sourceKind = safeKind,
                    detail = obj.optString("detail"),
                    frameLuma = safeLuma,
                    minimapActiveRatio = safeMapRatio
                )
            }.getOrNull()?.let { list.add(it) }
        }
        return list
    }
}
