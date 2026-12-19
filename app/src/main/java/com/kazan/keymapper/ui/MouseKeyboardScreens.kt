@file:OptIn(ExperimentalMaterial3Api::class)

package com.kazan.keymapper.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kazan.keymapper.data.ControlType
import com.kazan.keymapper.input.Keys

@Composable
fun MouseScreen(vm: AppViewModel) {
    val d by vm.data.collectAsState()
    val m = d.active.mouse
    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Muted("Настройки относятся к активному профилю: ${d.active.name}")
        KCard {
            SectionTitle("МЫШЬ")
            SwitchRow(
                "Захват мыши", "Невидимое окно получает мышь (Pointer Capture) поверх игры. " +
                    "Без него работает только клавиатура.",
                m.enabled
            ) { v -> vm.updateMouse { it.copy(enabled = v) } }
            LabeledSlider("Чувствительность", m.sensitivity, 0.1f, 5f, "×${"%.2f".format(m.sensitivity)}") { v ->
                vm.updateMouse { it.copy(sensitivity = v) }
            }
            LabeledSlider("Скорость курсора", m.speed, 0.1f, 5f, "×${"%.2f".format(m.speed)}") { v ->
                vm.updateMouse { it.copy(speed = v) }
            }
            SwitchRow("Инвертировать ось X", null, m.invertX) { v -> vm.updateMouse { it.copy(invertX = v) } }
            SwitchRow("Инвертировать ось Y", null, m.invertY) { v -> vm.updateMouse { it.copy(invertY = v) } }
        }
        DevicesCard()
        InputTestCard("Нажмите любую кнопку мыши или покрутите колесо, пока это окно открыто.")
        KCard {
            SectionTitle("ВАЖНО")
            Muted(
                "Камера работает так: движение мыши превращается в короткие свайпы пальцем в области «Камера» " +
                    "из редактора. Android не даёт сервису «захватить» мышь без окна в фокусе, поэтому часть игр " +
                    "может ставить паузу — это проверяется только на устройстве."
            )
        }
    }
}

@Composable
fun KeyboardScreen(vm: AppViewModel) {
    val d by vm.data.collectAsState()
    val p = d.active
    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        DevicesCard()
        InputTestCard("Нажмите любую клавишу — здесь появится её имя.")
        KCard {
            SectionTitle("ПРИВЯЗКИ ПРОФИЛЯ «${p.name.uppercase()}»")
            if (p.controls.none { it.type != ControlType.CAMERA }) {
                Muted("В профиле нет элементов. Добавьте их в редакторе управления.")
            }
            p.controls.filter { it.type != ControlType.CAMERA }.forEach { c ->
                if (c.type == ControlType.JOYSTICK) {
                    listOf("вверх", "влево", "вниз", "вправо").forEachIndexed { i, dir ->
                        KeyRow("${c.label}: $dir", c.bindings.getOrNull(i) ?: "") { vm.setBinding(c.id, i, it) }
                    }
                } else {
                    KeyRow(c.label, c.bindings.firstOrNull() ?: "") { vm.setBinding(c.id, 0, it) }
                }
            }
        }
        KCard {
            SectionTitle("ГОРЯЧИЕ КЛАВИШИ")
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("F8", color = K.Accent, fontSize = 16.sp, modifier = Modifier.padding(end = 12.dp))
                Muted("Включить или выключить маппинг в любом приложении")
            }
            Muted("Назначенные клавиши «перехватываются» и не доходят до игры как обычный ввод.")
        }
    }
}

@Composable
private fun KeyRow(label: String, binding: String, onAssigned: (String) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = K.Text, fontSize = 14.sp, modifier = Modifier.weight(1f))
        BindingButton(binding, onAssigned)
    }
}
