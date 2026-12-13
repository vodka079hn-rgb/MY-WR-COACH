package com.mywrcoach

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.util.Locale

@Composable
fun HomeScreenContent(
    selectedRole: String,
    selectedChampion: String,
    latestReport: MatchCoachReport?,
    reportsCount: Int,
    onGoToAnalyze: () -> Unit,
    onGoToDrills: () -> Unit
) {
    Text(
        text = "الرئيسية — معالجة محلية لـ Wild Rift بدون API أو اشتراكات",
        style = MaterialTheme.typography.bodySmall,
        color = Color(0xFF94A3B8)
    )

    Card(
        colors = CardDefaults.cardColors(containerColor = Color(0xFF0D2820)),
        border = BorderStroke(1.dp, Color(0xFF10B981)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("ملفك الحالي: $selectedRole — $selectedChampion", color = Color(0xFF6EE7B7), fontWeight = FontWeight.Bold)
            Text("جهاز الاختبار المستهدف: Samsung Galaxy S24 Ultra", color = Color(0xFFCBD5E1), style = MaterialTheme.typography.bodySmall)
            Text("التقارير المحفوظة محلياً: $reportsCount", color = Color(0xFFCBD5E1), style = MaterialTheme.typography.bodySmall)
        }
    }

    Button(
        onClick = onGoToAnalyze,
        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD49B35), contentColor = Color(0xFF0B0F17)),
        modifier = Modifier.fillMaxWidth().height(50.dp)
    ) {
        Text("ابدأ تحليل مباراة جديدة", fontWeight = FontWeight.Bold)
    }

    if (latestReport != null) {
        Card(
            colors = CardDefaults.cardColors(containerColor = Color(0xFF131A26)),
            border = BorderStroke(1.dp, Color(0xFF334155)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("آخر تقييم: ${latestReport.champion} (${latestReport.result} · ${latestReport.kda})", color = Color(0xFFD49B35), fontWeight = FontWeight.Bold)
                Text(latestReport.headline, color = Color(0xFFF1F5F9))
                TextButton(onClick = onGoToDrills, contentPadding = PaddingValues(0.dp)) {
                    Text("فتح خطة التدريب الموصى بها", color = Color(0xFF38BDF8))
                }
            }
        }
    }

    Text("حالة Tier List لـ Wild Rift:", color = Color(0xFFF1F5F9), fontWeight = FontWeight.Bold)
    val placeholders = remember { unfabricatedTierListPlaceholders() }
    placeholders.forEach { item ->
        Card(
            colors = CardDefaults.cardColors(containerColor = Color(0xFF131A26)),
            border = BorderStroke(1.dp, Color(0xFF283244)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("${item.role} · ${item.patchLabel}", color = Color(0xFFE2E8F0), fontWeight = FontWeight.SemiBold)
                Text("المصدر: ${item.sourceLabel} · التاريخ: ${item.updatedDate}", color = Color(0xFF94A3B8), style = MaterialTheme.typography.bodySmall)
                Text(item.note, color = Color(0xFFFBBF24), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
fun AnalyzeScreenContent(
    selectedRole: String,
    selectedChampion: String,
    minimapPlacement: MinimapPlacement,
    onMinimapPlacementChange: (MinimapPlacement) -> Unit,
    onSelectRole: (String) -> Unit,
    onSelectChampion: (String) -> Unit,
    onSaveProfile: () -> Unit,
    isReadingVideo: Boolean,
    videoMeta: LocalVideoMeta?,
    videoError: String?,
    onPickVideo: () -> Unit,
    onKeepVideo: () -> Unit,
    onRemoveVideo: () -> Unit,
    matchResult: String,
    onResultChange: (String) -> Unit,
    killsText: String,
    onKillsChange: (String) -> Unit,
    deathsText: String,
    onDeathsChange: (String) -> Unit,
    assistsText: String,
    onAssistsChange: (String) -> Unit,
    focusMinText: String,
    onFocusMinChange: (String) -> Unit,
    focusSecText: String,
    onFocusSecChange: (String) -> Unit,
    selectedCause: String,
    onCauseChange: (String) -> Unit,
    selectedAttribution: String,
    onAttributionChange: (String) -> Unit,
    playerNoteText: String,
    onPlayerNoteChange: (String) -> Unit,
    validationError: String?,
    isExtractingFrames: Boolean,
    frameBundles: List<ExtractedFrameBundle>,
    activeReport: MatchCoachReport?,
    onRunLocalAnalysis: () -> Unit
) {
    var showProfileEdit by remember { mutableStateOf(false) }

    Text("تحليل المباراة محلياً", color = Color(0xFF94A3B8), style = MaterialTheme.typography.bodySmall)

    Card(
        colors = CardDefaults.cardColors(containerColor = Color(0xFF131A26)),
        border = BorderStroke(1.dp, Color(0xFF334155)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("الرول والشامبيون: $selectedRole — $selectedChampion", color = Color(0xFF6EE7B7), fontWeight = FontWeight.SemiBold)
            TextButton(onClick = { showProfileEdit = !showProfileEdit }, contentPadding = PaddingValues(0.dp)) {
                Text(if (showProfileEdit) "إخفاء التعديل" else "تعديل الرول أو الشامبيون يدوياً", color = Color(0xFFD49B35))
            }
            if (showProfileEdit) {
                WR_ROLES.chunked(2).forEach { row ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        row.forEach { r ->
                            val active = r == selectedRole
                            OutlinedButton(
                                onClick = { onSelectRole(r) },
                                border = BorderStroke(1.dp, if (active) Color(0xFFD49B35) else Color(0xFF334155)),
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(if (active) "✓ $r" else r, maxLines = 1, color = if (active) Color(0xFFD49B35) else Color.White)
                            }
                        }
                        if (row.size == 1) Spacer(modifier = Modifier.weight(1f))
                    }
                }
                WR_CHAMPIONS_BY_ROLE[selectedRole].orEmpty().chunked(2).forEach { row ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        row.forEach { ch ->
                            val active = ch == selectedChampion
                            OutlinedButton(
                                onClick = { onSelectChampion(ch) },
                                border = BorderStroke(1.dp, if (active) Color(0xFF38BDF8) else Color(0xFF334155)),
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(if (active) "✓ $ch" else ch, maxLines = 1, color = if (active) Color(0xFF38BDF8) else Color.White)
                            }
                        }
                        if (row.size == 1) Spacer(modifier = Modifier.weight(1f))
                    }
                }
                OutlinedButton(
                    onClick = {
                        onSaveProfile()
                        showProfileEdit = false
                    },
                    border = BorderStroke(1.dp, Color(0xFFD49B35)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("حفظ الإعدادات", color = Color(0xFFD49B35))
                }
            }
        }
    }

    Button(
        onClick = onPickVideo,
        enabled = !isReadingVideo,
        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD49B35), contentColor = Color(0xFF0B0F17)),
        modifier = Modifier.fillMaxWidth().height(48.dp)
    ) {
        Text(if (isReadingVideo) "جاري قراءة الفيديو..." else "استيراد فيديو مباراة من الهاتف", fontWeight = FontWeight.Bold)
    }

    if (videoError != null) {
        Text(videoError, color = Color(0xFFFCA5A5), style = MaterialTheme.typography.bodySmall)
    }

    if (videoMeta != null) {
        Card(
            colors = CardDefaults.cardColors(containerColor = Color(0xFF131A26)),
            border = BorderStroke(1.dp, Color(0xFF283244)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(videoMeta.fileName, color = Color(0xFFF1F5F9), fontWeight = FontWeight.SemiBold)
                Text(
                    String.format(
                        Locale.US,
                        "%.1f MB · %s · %dx%d (%s) · %d kbps",
                        videoMeta.sizeMb,
                        formatSecClock(videoMeta.durationSec),
                        videoMeta.width,
                        videoMeta.height,
                        videoMeta.qualityLabel,
                        videoMeta.bitrateKbps
                    ),
                    color = Color(0xFFCBD5E1),
                    style = MaterialTheme.typography.bodySmall
                )
                videoMeta.validationWarning?.let { warn ->
                    Text(warn, color = Color(0xFFFBBF24), style = MaterialTheme.typography.bodySmall)
                }
                Text("مكان الخريطة المصغرة في الفيديو:", color = Color(0xFF94A3B8), style = MaterialTheme.typography.bodySmall)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MinimapPlacement.entries.forEach { pos ->
                        val active = minimapPlacement == pos
                        OutlinedButton(
                            onClick = { onMinimapPlacementChange(pos) },
                            border = BorderStroke(1.dp, if (active) Color(0xFF38BDF8) else Color(0xFF334155)),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(pos.shortLabelAr, maxLines = 1, color = if (active) Color(0xFF38BDF8) else Color.White, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onKeepVideo, modifier = Modifier.weight(1f)) {
                        Text("حفظ محلي", color = Color(0xFF6EE7B7), maxLines = 1)
                    }
                    OutlinedButton(onClick = onRemoveVideo, modifier = Modifier.weight(1f)) {
                        Text("إزالة الفيديو", color = Color(0xFFFCA5A5), maxLines = 1)
                    }
                }
            }
        }
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = Color(0xFF131A26)),
        border = BorderStroke(1.dp, Color(0xFF334155)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("معطيات المباراة وتوقيت الموتة/الموقف:", color = Color(0xFFD49B35), fontWeight = FontWeight.Bold)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("فوز", "خسارة").forEach { res ->
                    val active = matchResult == res
                    OutlinedButton(
                        onClick = { onResultChange(res) },
                        border = BorderStroke(1.dp, if (active) Color(0xFFD49B35) else Color(0xFF334155)),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(res, color = if (active) Color(0xFFD49B35) else Color.White)
                    }
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = killsText,
                    onValueChange = onKillsChange,
                    label = { Text("K") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = deathsText,
                    onValueChange = onDeathsChange,
                    label = { Text("D") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = assistsText,
                    onValueChange = onAssistsChange,
                    label = { Text("A") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f)
                )
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = focusMinText,
                    onValueChange = onFocusMinChange,
                    label = { Text("دقيقة الموقف") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = focusSecText,
                    onValueChange = onFocusSecChange,
                    label = { Text("ثانية الموقف") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f)
                )
            }
            Text("سبب الموت الأبرز:", color = Color(0xFFCBD5E1), style = MaterialTheme.typography.bodySmall)
            WR_DEATH_CAUSES.chunked(3).forEach { row ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEach { cause ->
                        val active = selectedCause == cause
                        OutlinedButton(
                            onClick = { onCauseChange(cause) },
                            border = BorderStroke(1.dp, if (active) Color(0xFFD49B35) else Color(0xFF334155)),
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(cause, maxLines = 1, color = if (active) Color(0xFFD49B35) else Color.White)
                        }
                    }
                }
            }
            Text("المسؤولية:", color = Color(0xFFCBD5E1), style = MaterialTheme.typography.bodySmall)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                WR_ATTRIBUTION_OPTIONS.forEach { attr ->
                    val active = selectedAttribution == attr
                    OutlinedButton(
                        onClick = { onAttributionChange(attr) },
                        border = BorderStroke(1.dp, if (active) Color(0xFF38BDF8) else Color(0xFF334155)),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(attr, maxLines = 1, color = if (active) Color(0xFF38BDF8) else Color.White)
                    }
                }
            }
            OutlinedTextField(
                value = playerNoteText,
                onValueChange = onPlayerNoteChange,
                label = { Text("توضيحك للموقف (اختياري)") },
                maxLines = 2,
                modifier = Modifier.fillMaxWidth()
            )
            if (validationError != null) {
                Text(validationError, color = Color(0xFFFCA5A5), style = MaterialTheme.typography.bodySmall)
            }
            Button(
                onClick = onRunLocalAnalysis,
                enabled = !isExtractingFrames,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981), contentColor = Color(0xFF0B0F17)),
                modifier = Modifier.fillMaxWidth().height(48.dp)
            ) {
                Text(if (isExtractingFrames) "جاري فحص الإطارات محلياً..." else "تشغيل التحليل المحلي وحفظ التقرير", fontWeight = FontWeight.Bold)
            }
        }
    }

    if (frameBundles.isNotEmpty()) {
        Text("لقطات الفيديو والخريطة المصغرة المستخرجة محلياً:", color = Color(0xFFD49B35), fontWeight = FontWeight.Bold)
        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            frameBundles.forEach { bundle ->
                Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF131A26)), border = BorderStroke(1.dp, Color(0xFF334155))) {
                    Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Image(
                            bitmap = bundle.fullFrame.asImageBitmap(),
                            contentDescription = formatSecClock(bundle.timestampSec),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.width(156.dp).height(88.dp)
                        )
                        if (bundle.minimapCrop != null) {
                            Image(
                                bitmap = bundle.minimapCrop.asImageBitmap(),
                                contentDescription = "الخريطة",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.width(72.dp).height(72.dp)
                            )
                        }
                        Text(formatSecClock(bundle.timestampSec), color = Color(0xFFF1F5F9), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodySmall)
                        val sig = bundle.signals
                        val signalText = when {
                            sig.isLikelyBlackFrame -> "لقطة داكنة"
                            sig.isLikelyGrayDeathScreen -> "تشبع منخفض (موت محتمل)"
                            else -> "نشاط خريطة: ${(sig.minimapActiveRatio * 100).toInt()}%"
                        }
                        Text(signalText, color = Color(0xFF94A3B8), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }

    activeReport?.let { rep ->
        Card(
            colors = CardDefaults.cardColors(containerColor = Color(0xFF131A26)),
            border = BorderStroke(1.dp, Color(0xFFD49B35)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("تقرير المباراة: ${rep.role} · ${rep.champion} (${rep.result})", color = Color(0xFFD49B35), fontWeight = FontWeight.Bold)
                Text(rep.headline, color = Color(0xFFF1F5F9), fontWeight = FontWeight.SemiBold)
                Text(rep.uncertaintyNote, color = Color(0xFFFBBF24), style = MaterialTheme.typography.bodySmall)
                HorizontalDivider(color = Color(0xFF283244))
                Text("المواقف والأخطاء المرصودة (${rep.situations.size}):", color = Color(0xFFFCA5A5), fontWeight = FontWeight.Bold)
                rep.situations.forEach { st ->
                    Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF0B0F17)), border = BorderStroke(1.dp, Color(0xFF334155)), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(st.title, color = Color(0xFFFCA5A5), fontWeight = FontWeight.Bold)
                            Text("${st.attribution} · ${st.evidenceLabel} · ${st.confidence.labelAr}", color = Color(0xFF94A3B8), style = MaterialTheme.typography.bodySmall)
                            st.evidenceRefs.firstOrNull()?.let { ref ->
                                Text("الدليل: ${ref.detail}", color = Color(0xFF38BDF8), style = MaterialTheme.typography.bodySmall)
                            }
                            Text(st.feedback, color = Color(0xFFE2E8F0))
                            Text("التصرف الأفضل: ${st.betterAction}", color = Color(0xFF6EE7B7), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                HorizontalDivider(color = Color(0xFF283244))
                Text("تقييم المهارات (مع مستوى الثقة والأدلة):", color = Color(0xFFF1F5F9), fontWeight = FontWeight.Bold)
                rep.skills.forEach { sk ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${sk.displayNameAr} (${sk.skill})", color = Color(0xFFE2E8F0), fontWeight = FontWeight.SemiBold)
                        val scoreDisplay = if (sk.score != null) {
                            "${sk.score}/10 · ${sk.confidence.labelAr}"
                        } else {
                            "غير مُقيّم"
                        }
                        val scoreColor = when {
                            sk.score == null -> Color(0xFF94A3B8)
                            sk.score >= 7 -> Color(0xFF6EE7B7)
                            else -> Color(0xFFFBBF24)
                        }
                        Text(scoreDisplay, color = scoreColor, style = MaterialTheme.typography.bodySmall)
                    }
                    Text("${sk.evidenceLabel} · ${sk.note}", color = Color(0xFF94A3B8), style = MaterialTheme.typography.bodySmall)
                }
                Text(
                    "إصدار القواعد: ${rep.rulesVersion} · البيانات: ${rep.championsDataVersion}",
                    color = Color(0xFF64748B),
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

@Composable
fun ProgressScreenContent(
    reports: List<MatchCoachReport>,
    onOpenReport: (MatchCoachReport) -> Unit
) {
    Text("سجل التطور ومقارنة المباريات", color = Color(0xFF94A3B8), style = MaterialTheme.typography.bodySmall)
    if (reports.isEmpty()) {
        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF131A26)), modifier = Modifier.fillMaxWidth()) {
            Text("لا توجد مباريات محللة بعد. شغّل أول تحليل من تبويب «تحليل المباراة».", color = Color(0xFFCBD5E1), modifier = Modifier.padding(14.dp))
        }
        return
    }

    val causeCounts = mutableMapOf<String, Int>()
    reports.forEach { rep ->
        rep.situations.forEach { st ->
            st.causes.forEach { c -> causeCounts[c] = (causeCounts[c] ?: 0) + 1 }
        }
    }
    val topRecurring = causeCounts.entries.sortedByDescending { it.value }.take(3)

    Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF131A26)), border = BorderStroke(1.dp, Color(0xFFD49B35)), modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("الأخطاء المتكررة عبر ${reports.size} مباراة:", color = Color(0xFFD49B35), fontWeight = FontWeight.Bold)
            topRecurring.forEach { (cause, count) ->
                Text("• $cause: تكرر $count مرات", color = Color(0xFFF1F5F9))
            }
        }
    }

    reports.forEach { rep ->
        val scoredSkills = rep.skills.mapNotNull { it.score }
        val avgText = if (scoredSkills.isNotEmpty()) {
            String.format(Locale.US, "متوسط المُقيّم: %.1f/10", scoredSkills.average())
        } else {
            "غير مُقيّم"
        }
        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF131A26)), border = BorderStroke(1.dp, Color(0xFF334155)), modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("${rep.champion} (${rep.role})", color = Color(0xFFF1F5F9), fontWeight = FontWeight.Bold)
                    Text(avgText, color = Color(0xFF38BDF8), style = MaterialTheme.typography.bodySmall)
                }
                Text("${rep.result} · KDA ${rep.kda} · ${rep.createdAtLabel}", color = Color(0xFF94A3B8), style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { onOpenReport(rep) }, contentPadding = PaddingValues(0.dp)) {
                    Text("فتح التقرير الكامل", color = Color(0xFFD49B35))
                }
            }
        }
    }
}

@Composable
fun TrainingScreenContent(
    reports: List<MatchCoachReport>,
    selectedRole: String,
    drillCounts: Map<String, Int>,
    onCompleteDrill: (String) -> Unit
) {
    Text("خطة التدريب المخصصة (${CoachDataVersions.TRAINING_DRILLS_VERSION})", color = Color(0xFF94A3B8), style = MaterialTheme.typography.bodySmall)
    val orderedDrills = remember(reports, selectedRole) {
        LocalMatchEngine.prioritizeDrillsForHistory(reports, selectedRole)
    }

    orderedDrills.forEach { (drill, priority) ->
        val doneCount = drillCounts[drill.id] ?: 0
        Card(
            colors = CardDefaults.cardColors(containerColor = Color(0xFF131A26)),
            border = BorderStroke(1.dp, if (priority > 0) Color(0xFFD49B35) else Color(0xFF334155)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(drill.title, color = Color(0xFFF1F5F9), fontWeight = FontWeight.Bold)
                val priorityBadge = if (priority > 0) " · أولوية (تكرر $priority)" else ""
                Text("الهدف: ${drill.targetCause} · ${drill.durationMin} دقيقة · نُفّذ $doneCount مرة$priorityBadge", color = Color(0xFF94A3B8), style = MaterialTheme.typography.bodySmall)
                Text("${drill.patchTag} · ${drill.timingFlexibilityNote}", color = Color(0xFF38BDF8), style = MaterialTheme.typography.bodySmall)
                drill.steps.forEachIndexed { idx, step ->
                    Text("${idx + 1}. $step", color = Color(0xFFCBD5E1), style = MaterialTheme.typography.bodySmall)
                }
                OutlinedButton(
                    onClick = { onCompleteDrill(drill.id) },
                    border = BorderStroke(1.dp, Color(0xFF10B981)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("تم تنفيذ التمرين (+1)", color = Color(0xFF6EE7B7))
                }
            }
        }
    }
}
