package com.mywrcoach

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
import kotlinx.coroutines.launch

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
                    CoachStageOneScreen()
                }
            }
        }
    }
}

@Composable
fun CoachStageOneScreen() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("my_wr_coach_prefs", Context.MODE_PRIVATE) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val roles = listOf(
        "ADC / Dragon Lane",
        "Mid Lane",
        "Jungle",
        "Baron Lane",
        "Support"
    )
    val championsByRole = mapOf(
        "ADC / Dragon Lane" to listOf("Kai'Sa", "Jinx", "Xayah", "Ezreal", "Lucian"),
        "Mid Lane" to listOf("Orianna", "Ahri", "Syndra", "Yasuo"),
        "Jungle" to listOf("Lee Sin", "Viego", "Kha'Zix", "Vi"),
        "Baron Lane" to listOf("Camille", "Darius", "Aatrox", "Garen"),
        "Support" to listOf("Thresh", "Lulu", "Nautilus", "Karma")
    )

    var savedRole by remember {
        mutableStateOf(prefs.getString("role", roles.first()) ?: roles.first())
    }
    var savedChampion by remember {
        mutableStateOf(prefs.getString("champion", "Kai'Sa") ?: "Kai'Sa")
    }
    var hasSavedBefore by remember {
        mutableStateOf(prefs.contains("role") && prefs.contains("champion"))
    }

    var selectedRole by remember { mutableStateOf(savedRole) }
    var selectedChampion by remember { mutableStateOf(savedChampion) }

    Scaffold(
        containerColor = Color(0xFF0B0F17),
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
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
            Text(
                text = "نموذج المرحلة 1 — Samsung Galaxy S24 Ultra (حفظ محلي)",
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFF94A3B8)
            )

            Card(
                colors = CardDefaults.cardColors(
                    containerColor = if (hasSavedBefore) Color(0xFF0D2820) else Color(0xFF131A26)
                ),
                border = BorderStroke(
                    1.dp,
                    if (hasSavedBefore) Color(0xFF10B981) else Color(0xFF283244)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = if (hasSavedBefore) {
                            "المحفوظ حالياً على جهازك: $savedRole — $savedChampion"
                        } else {
                            "لم يتم الحفظ بعد — اختر الرول والشامبيون ثم اضغط حفظ"
                        },
                        color = if (hasSavedBefore) Color(0xFF6EE7B7) else Color(0xFFCBD5E1),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            Text("اختر الرول:", fontWeight = FontWeight.SemiBold, color = Color(0xFFF1F5F9))
            val primaryRole = roles.first()
            val primaryActive = primaryRole == selectedRole
            OutlinedButton(
                onClick = {
                    selectedRole = primaryRole
                    selectedChampion = championsByRole[primaryRole]?.firstOrNull() ?: ""
                },
                border = BorderStroke(
                    1.dp,
                    if (primaryActive) Color(0xFFD49B35) else Color(0xFF334155)
                ),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = if (primaryActive) Color(0xFF261E10) else Color.Transparent,
                    contentColor = if (primaryActive) Color(0xFFD49B35) else Color(0xFFE2E8F0)
                ),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(text = if (primaryActive) "✓ $primaryRole" else primaryRole)
            }
            roles.drop(1).chunked(2).forEach { rowRoles ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    rowRoles.forEach { role ->
                        val active = role == selectedRole
                        OutlinedButton(
                            onClick = {
                                selectedRole = role
                                selectedChampion = championsByRole[role]?.firstOrNull() ?: ""
                            },
                            border = BorderStroke(
                                1.dp,
                                if (active) Color(0xFFD49B35) else Color(0xFF334155)
                            ),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = if (active) Color(0xFF261E10) else Color.Transparent,
                                contentColor = if (active) Color(0xFFD49B35) else Color(0xFFE2E8F0)
                            ),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = if (active) "✓ $role" else role,
                                maxLines = 1
                            )
                        }
                    }
                    if (rowRoles.size == 1) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }

            Text("اختر الشامبيون:", fontWeight = FontWeight.SemiBold, color = Color(0xFFF1F5F9))
            val champs = championsByRole[selectedRole].orEmpty()
            champs.chunked(2).forEach { rowChamps ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    rowChamps.forEach { champ ->
                        val active = champ == selectedChampion
                        OutlinedButton(
                            onClick = { selectedChampion = champ },
                            border = BorderStroke(
                                1.dp,
                                if (active) Color(0xFF38BDF8) else Color(0xFF334155)
                            ),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = if (active) Color(0xFF0F2537) else Color(0xFF131A26),
                                contentColor = if (active) Color(0xFF38BDF8) else Color(0xFFE2E8F0)
                            ),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = if (active) "✓ $champ" else champ,
                                maxLines = 1
                            )
                        }
                    }
                    if (rowChamps.size == 1) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }

            Button(
                onClick = {
                    prefs.edit()
                        .putString("role", selectedRole)
                        .putString("champion", selectedChampion)
                        .apply()
                    savedRole = selectedRole
                    savedChampion = selectedChampion
                    hasSavedBefore = true
                    scope.launch {
                        snackbarHostState.showSnackbar("تم الحفظ محلياً: $selectedRole · $selectedChampion")
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFFD49B35),
                    contentColor = Color(0xFF0B0F17)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
            ) {
                Text(
                    text = "حفظ الإعدادات محلياً",
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
