package com.mywrcoach

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
                    Surface(modifier = Modifier.fillMaxSize()) {
                        CoachStageOneScreen()
                    }
                }
            }
        }
    }
}

@Composable
fun CoachStageOneScreen() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("my_wr_coach_prefs", Context.MODE_PRIVATE) }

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

    var selectedRole by remember {
        mutableStateOf(prefs.getString("role", roles.first()) ?: roles.first())
    }
    var selectedChampion by remember {
        mutableStateOf(
            prefs.getString("champion", "Kai'Sa") ?: "Kai'Sa"
        )
    }
    var savedMessage by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "MY WR COACH",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = Color(0xFFD49B35)
        )
        Text(
            text = "نموذج المرحلة 1 — Samsung Galaxy S24 Ultra (حفظ محلي بدون إنترنت)",
            style = MaterialTheme.typography.bodyMedium,
            color = Color(0xFF94A3B8)
        )

        Text("اختر الرول:", fontWeight = FontWeight.SemiBold)
        roles.forEach { role ->
            val active = role == selectedRole
            OutlinedButton(
                onClick = {
                    selectedRole = role
                    selectedChampion = championsByRole[role]?.firstOrNull() ?: ""
                    savedMessage = ""
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (active) "✓ $role" else role)
            }
        }

        Text("اختر الشامبيون:", fontWeight = FontWeight.SemiBold)
        val champs = championsByRole[selectedRole].orEmpty()
        champs.forEach { champ ->
            val active = champ == selectedChampion
            FilledTonalButton(
                onClick = {
                    selectedChampion = champ
                    savedMessage = ""
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (active) "✓ $champ" else champ)
            }
        }

        Button(
            onClick = {
                prefs.edit()
                    .putString("role", selectedRole)
                    .putString("champion", selectedChampion)
                    .apply()
                savedMessage = "تم حفظ اختيارك محلياً: $selectedRole · $selectedChampion"
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
        ) {
            Text("حفظ الإعدادات محلياً")
        }

        if (savedMessage.isNotEmpty()) {
            Text(text = savedMessage, color = Color(0xFF10B981))
        }
    }
}
