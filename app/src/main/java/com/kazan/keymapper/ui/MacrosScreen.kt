@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.kazan.keymapper.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kazan.keymapper.data.Macro
import com.kazan.keymapper.data.MacroStep
import com.kazan.keymapper.data.MacroStepType
import com.kazan.keymapper.input.Keys
import kotlin.math.roundToInt

@Composable
fun MacrosScreen(vm: AppViewModel) {
    val d by vm.data.collectAsState()
    val p = d.active
    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Muted(
            "Макрос запускается одним нажатием назначенной клавиши и выполняется один раз. " +
                "Повторы, серийная стрельба и компенсация отдачи не поддерживаются намеренно."
        )
        Button(
            onClick = { vm.addMacro() },
            colors = ButtonDefaults.buttonColors(containerColor = K.Accent)
        ) { Text("+ Новый макрос") }

        if (p.macros.isEmpty()) {
            KCard { Muted("Макросов пока нет. Пример: нажать «Присесть», подождать 200 мс, нажать «Перезарядка».") }
        }
        p.macros.forEach { m -> MacroCard(vm, m, expanded = vm.selectedMacro == m.id) }
    }
}

@Composable
private fun MacroCard(vm: AppViewModel, m: Macro, expanded: Boolean) {
    KCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(
                Modifier
                    .weight(1f)
                    .clickable { vm.selectedMacro = if (expanded) null else m.id }
            ) {
                Text(m.name, color = K.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "Клавиша: ${Keys.pretty(m.trigger)} · шагов: ${m.steps.size}",
                    color = K.Muted, fontSize = 12.sp
                )
            }
            Switch(
                checked = m.enabled,
                onCheckedChange = { v -> vm.updateMacro(m.id) { it.copy(enabled = v) } },
                colors = SwitchDefaults.colors(checkedTrackColor = K.Accent, checkedThumbColor = K.Text)
            )
        }
        if (!expanded) return@KCard

        OutlinedTextField(
            value = m.name, onValueChange = { v -> vm.updateMacro(m.id) { it.copy(name = v) } },
            label = { Text("Название") }, singleLine = true,
            modifier = Modifier.fillMaxWidth(), colors = fieldColors()
        )
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Запуск по клавише", color = K.Text, fontSize = 14.sp, modifier = Modifier.weight(1f))
            BindingButton(m.trigger) { b -> vm.updateMacro(m.id) { it.copy(trigger = b) } }
        }

        SectionTitle("ШАГИ")
        if (m.steps.isEmpty()) Muted("Добавьте первый шаг.")
        m.steps.forEachIndexed { i, s -> StepRow(vm, m.id, i, s) }

        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MacroStepType.entries.forEach { t ->
                AssistChip(
                    onClick = {
                        vm.addStep(m.id, MacroStep(t, ms = if (t == MacroStepType.WAIT) 200 else 100))
                    },
                    label = { Text("+ ${t.title}") },
                    colors = AssistChipDefaults.assistChipColors(labelColor = K.Text, containerColor = K.Surface2)
                )
            }
        }
        TextButton(onClick = { vm.deleteMacro(m.id) }) {
            Text("Удалить макрос", color = K.Danger)
        }
    }
}

@Composable
private fun StepRow(vm: AppViewModel, macroId: Int, index: Int, s: MacroStep) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${index + 1}.", color = K.Accent, fontSize = 14.sp, modifier = Modifier.padding(end = 8.dp))
            FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                MacroStepType.entries.forEach { t ->
                    FilterChip(
                        selected = s.type == t,
                        onClick = { vm.updateStep(macroId, index) { it.copy(type = t) } },
                        label = { Text(t.title, fontSize = 12.sp) }
                    )
                }
            }
        }
        when (s.type) {
            MacroStepType.PRESS -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Клавиша", color = K.Muted, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    BindingButton(s.binding) { b -> vm.updateStep(macroId, index) { it.copy(binding = b) } }
                }
                LabeledSlider("Удержание", s.ms.toFloat(), 30f, 2000f, "${s.ms} мс") { v ->
                    vm.updateStep(macroId, index) { it.copy(ms = v.roundToInt()) }
                }
            }
            MacroStepType.WAIT -> LabeledSlider("Пауза", s.ms.toFloat(), 0f, 3000f, "${s.ms} мс") { v ->
                vm.updateStep(macroId, index) { it.copy(ms = v.roundToInt()) }
            }
            MacroStepType.TAP_AT -> {
                LabeledSlider("X", s.x, 0f, 1f, "${(s.x * 100).roundToInt()}%") { v ->
                    vm.updateStep(macroId, index) { it.copy(x = v) }
                }
                LabeledSlider("Y", s.y, 0f, 1f, "${(s.y * 100).roundToInt()}%") { v ->
                    vm.updateStep(macroId, index) { it.copy(y = v) }
                }
                LabeledSlider("Длительность", s.ms.toFloat(), 30f, 1000f, "${s.ms} мс") { v ->
                    vm.updateStep(macroId, index) { it.copy(ms = v.roundToInt()) }
                }
            }
        }
        Row {
            TextButton(onClick = { vm.moveStep(macroId, index, -1) }) { Text("↑") }
            TextButton(onClick = { vm.moveStep(macroId, index, 1) }) { Text("↓") }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { vm.deleteStep(macroId, index) }) { Text("Удалить шаг", color = K.Danger, fontSize = 12.sp) }
        }
    }
}
