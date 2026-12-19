@file:OptIn(ExperimentalMaterial3Api::class)

package com.kazan.keymapper.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Mouse
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Tune
import com.kazan.keymapper.service.Runtime

enum class Page(val title: String, val subtitle: String, val icon: ImageVector) {
    HOME("Главная", "", Icons.Filled.Home),
    GAMES("Мои игры", "Привязка профилей к играм", Icons.Filled.SportsEsports),
    EDITOR("Редактор управления", "Кнопки на экране игры", Icons.Filled.Tune),
    MOUSE("Настройка мыши", "Чувствительность и оси", Icons.Filled.Mouse),
    KEYBOARD("Настройка клавиатуры", "Привязки и тест", Icons.Filled.Keyboard),
    MACROS("Редактор макросов", "Последовательности действий", Icons.Filled.PlayArrow),
    PROFILES("Профили", "Экспорт и импорт", Icons.Filled.Person),
    SETTINGS("Настройки", "Сервис и сброс", Icons.Filled.Settings)
}

@Composable
fun HomeScreen(vm: AppViewModel, go: (Page) -> Unit) {
    val d by vm.data.collectAsState()
    val connected by Runtime.serviceConnected.collectAsState()
    val live by Runtime.mappingLive.collectAsState()
    val status by Runtime.status.collectAsState()
    val ctx = LocalContext.current
    val dot by animateColorAsState(
        when {
            !connected -> K.Danger
            live -> K.Ok
            else -> K.Warn
        }, label = "dot"
    )

    Column(
        Modifier
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column {
            Text("Kazan Keymapper", color = K.Text, fontSize = 28.sp, fontWeight = FontWeight.Bold)
            Text("Клавиатура и мышь для мобильных игр", color = K.Muted, fontSize = 14.sp)
        }

        KCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(12.dp).clip(CircleShape).background(dot))
                Spacer(Modifier.size(10.dp))
                Text(
                    if (connected) status else "Сервис выключен",
                    color = K.Text, fontSize = 16.sp, fontWeight = FontWeight.Medium
                )
            }
            if (!connected) {
                Muted(
                    "Чтобы приложение могло нажимать на экран игры, включите «Kazan Keymapper» в " +
                        "Настройки → Специальные возможности → Установленные службы."
                )
                Button(
                    onClick = {
                        ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = K.Accent)
                ) { Text("Открыть настройки доступности") }
            }
            SwitchRow(
                "Маппинг включён", "Горячая клавиша F8 включает и выключает его в любом приложении",
                d.mappingEnabled
            ) { vm.setMapping(it) }
        }

        KCard(Modifier.clickable { go(Page.PROFILES) }) {
            SectionTitle("АКТИВНЫЙ ПРОФИЛЬ")
            Text(d.active.name, color = K.Text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            Muted(
                (d.active.packageName?.let { "Игра: $it" } ?: "Для любого приложения") +
                    " · элементов: ${d.active.controls.size} · макросов: ${d.active.macros.size}"
            )
        }

        Page.entries.filter { it != Page.HOME }.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { p -> Tile(p, Modifier.weight(1f)) { go(p) } }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun Tile(page: Page, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(K.Surface)
            .border(1.dp, K.Outline, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(page.icon, contentDescription = null, tint = K.Accent, modifier = Modifier.size(26.dp))
        Text(page.title, color = K.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Text(page.subtitle, color = K.Muted, fontSize = 12.sp, lineHeight = 16.sp)
    }
}
