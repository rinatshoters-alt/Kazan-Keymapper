@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.kazan.keymapper.ui

import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kazan.keymapper.data.Profile
import com.kazan.keymapper.service.Runtime

@Composable
fun ProfilesScreen(vm: AppViewModel) {
    val d by vm.data.collectAsState()
    val ctx = LocalContext.current

    var showNew by remember { mutableStateOf(false) }
    var showPaste by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<Profile?>(null) }
    var deleting by remember { mutableStateOf<Profile?>(null) }
    var exportId by remember { mutableStateOf<String?>(null) }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val ok = vm.readFrom(uri)?.let { vm.importText(it) } ?: false
            Toast.makeText(ctx, if (ok) "Профиль импортирован" else "Файл не похож на профиль", Toast.LENGTH_SHORT).show()
        }
    }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val id = exportId
        if (uri != null && id != null) vm.exportJson(id)?.let { vm.writeTo(uri, it) }
    }

    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { showNew = true }, colors = ButtonDefaults.buttonColors(containerColor = K.Accent)) {
                Text("+ Новый профиль")
            }
            OutlinedButton(onClick = { importLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) }) {
                Text("Импорт из файла")
            }
            OutlinedButton(onClick = { showPaste = true }) { Text("Импорт из текста") }
        }

        d.profiles.forEach { p ->
            KCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(
                        selected = p.id == d.activeId,
                        onClick = { vm.setActive(p.id) },
                        colors = RadioButtonDefaults.colors(selectedColor = K.Accent, unselectedColor = K.Muted)
                    )
                    Column(Modifier.weight(1f)) {
                        Text(p.name, color = K.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            (p.packageName ?: "любое приложение") + " · элементов: ${p.controls.size} · макросов: ${p.macros.size}",
                            color = K.Muted, fontSize = 12.sp
                        )
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { renaming = p }) { Text("Переименовать") }
                    TextButton(onClick = { vm.duplicateProfile(p.id) }) { Text("Копия") }
                    TextButton(onClick = {
                        exportId = p.id
                        exportLauncher.launch("${p.name.replace(Regex("[^\\p{L}\\p{N}_-]+"), "_")}.kazan.json")
                    }) { Text("Экспорт") }
                    TextButton(onClick = {
                        vm.exportJson(p.id)?.let { text ->
                            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                            ctx.startActivity(Intent.createChooser(send, "Поделиться профилем").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }
                    }) { Text("Поделиться") }
                    TextButton(onClick = { deleting = p }) { Text("Удалить", color = K.Danger) }
                }
            }
        }
    }

    if (showNew) NameDialog("Новый профиль", "", { showNew = false }) { vm.newProfile(it); showNew = false }
    renaming?.let { p -> NameDialog("Переименовать", p.name, { renaming = null }) { vm.renameProfile(p.id, it); renaming = null } }
    if (showPaste) PasteDialog({ showPaste = false }) { text ->
        val ok = vm.importText(text)
        Toast.makeText(ctx, if (ok) "Профиль импортирован" else "Текст не похож на профиль", Toast.LENGTH_SHORT).show()
        if (ok) showPaste = false
    }
    deleting?.let { p ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Удалить «${p.name}»?") },
            text = { Text("Раскладка и макросы профиля будут удалены безвозвратно.") },
            confirmButton = { TextButton(onClick = { vm.deleteProfile(p.id); deleting = null }) { Text("Удалить", color = K.Danger) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Отмена") } }
        )
    }
}

@Composable
private fun NameDialog(title: String, initial: String, onDismiss: () -> Unit, onOk: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text, onValueChange = { text = it }, singleLine = true,
                label = { Text("Название") }, colors = fieldColors()
            )
        },
        confirmButton = { TextButton(onClick = { onOk(text) }) { Text("Готово") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } }
    )
}

@Composable
private fun PasteDialog(onDismiss: () -> Unit, onOk: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Импорт из текста") },
        text = {
            OutlinedTextField(
                value = text, onValueChange = { text = it },
                label = { Text("Вставьте JSON профиля") }, colors = fieldColors(),
                modifier = Modifier.fillMaxWidth(), minLines = 4, maxLines = 8
            )
        },
        confirmButton = { TextButton(onClick = { onOk(text) }) { Text("Импортировать") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } }
    )
}

@Composable
fun SettingsScreen(vm: AppViewModel) {
    val d by vm.data.collectAsState()
    val connected by Runtime.serviceConnected.collectAsState()
    val fg by Runtime.foregroundPackage.collectAsState()
    val overlay by Runtime.overlayOn.collectAsState()
    val rootStatus by Runtime.rootStatus.collectAsState()
    val rootDevices by Runtime.rootDevices.collectAsState()
    val ctx = LocalContext.current
    var confirmReset by remember { mutableStateOf(false) }

    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        KCard {
            SectionTitle("СЕРВИС")
            Text(
                if (connected) "Служба специальных возможностей включена" else "Служба выключена",
                color = if (connected) K.Ok else K.Danger, fontSize = 15.sp
            )
            Muted("Приложение на переднем плане: ${fg.ifEmpty { "—" }} · окно мыши: ${if (overlay) "активно" else "нет"}")
            OutlinedButton(onClick = {
                ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }) { Text("Настройки специальных возможностей") }
        }
        KCard {
            SectionTitle("ПОВЕДЕНИЕ")
            SwitchRow("Маппинг включён", "То же, что горячая клавиша F8", d.mappingEnabled) { vm.setMapping(it) }
            SwitchRow(
                "Автовыбор профиля", "Переключать профиль, когда открывается игра, к которой он привязан",
                d.autoSelect
            ) { vm.setAutoSelect(it) }
        }
        KCard {
            SectionTitle("ROOT-РЕЖИМ")
            SwitchRow(
                "Root-режим (экспериментально)",
                "Клавиатура и мышь читаются напрямую из системы, касания идут через виртуальный сенсорный экран. " +
                    "Окно-перехватчик не нужно, моргания нет. Нужен root.",
                d.rootMode
            ) { vm.setRootMode(it) }
            if (!connected) Muted("Сначала включите службу специальных возможностей: она нужна, чтобы узнать, какая игра запущена.")
            Muted(rootStatus)
            if (rootDevices.isNotEmpty()) Muted("Найдены устройства: " + rootDevices.distinct().joinToString(", "))
        }
        KCard {
            SectionTitle("ОГРАНИЧЕНИЯ ANDROID")
            Muted(
                "• Приложение не root-инжектор: касания создаются через API жестов специальных возможностей, " +
                    "их максимум — 9 одновременных пальцев.\n" +
                    "• Если вы коснётесь экрана пальцем во время жеста, система может отменить текущие касания.\n" +
                    "• Раскладка хранится для ландшафта; в портрете маппинг не работает.\n" +
                    "• Совместимость с конкретными играми (в том числе PUBG Mobile) не проверена. " +
                    "Правила игры могут запрещать сторонние средства управления — риск санкций на вашей стороне.\n" +
                    "• Автострельбы и компенсации отдачи в приложении нет и не будет."
            )
        }
        KCard {
            SectionTitle("ДАННЫЕ")
            OutlinedButton(onClick = { confirmReset = true }) { Text("Сбросить всё к стандартным", color = K.Danger) }
        }
    }
    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text("Сбросить всё?") },
            text = { Text("Все профили, раскладки и макросы будут заменены стандартными.") },
            confirmButton = { TextButton(onClick = { vm.resetAll(); confirmReset = false }) { Text("Сбросить", color = K.Danger) } },
            dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("Отмена") } }
        )
    }
}
