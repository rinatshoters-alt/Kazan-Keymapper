@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.kazan.keymapper.ui

import android.content.Context
import android.hardware.input.InputManager
import android.os.Handler
import android.os.Looper
import android.view.InputDevice
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kazan.keymapper.input.CaptureBus
import com.kazan.keymapper.input.Keys

@Composable
fun KCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(K.Surface)
            .border(1.dp, K.Outline, RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = content
    )
}

@Composable
fun SectionTitle(text: String) {
    Text(text, color = K.Accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.8.sp)
}

@Composable
fun Muted(text: String) {
    Text(text, color = K.Muted, fontSize = 13.sp, lineHeight = 18.sp)
}

@Composable
fun KTopBar(title: String, onBack: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад", tint = K.Text)
        }
        Text(title, color = K.Text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun SwitchRow(title: String, subtitle: String? = null, checked: Boolean, onChecked: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = K.Text, fontSize = 15.sp)
            if (subtitle != null) Text(subtitle, color = K.Muted, fontSize = 12.sp, lineHeight = 16.sp)
        }
        Spacer(Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onChecked,
            colors = SwitchDefaults.colors(checkedTrackColor = K.Accent, checkedThumbColor = K.Text)
        )
    }
}

@Composable
fun LabeledSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    valueText: String,
    onChange: (Float) -> Unit
) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth()) {
            Text(label, color = K.Text, fontSize = 14.sp, modifier = Modifier.weight(1f))
            Text(valueText, color = K.Muted, fontSize = 13.sp)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(thumbColor = K.Accent, activeTrackColor = K.Accent, inactiveTrackColor = K.AccentDim)
        )
    }
}

/** Кнопка назначения: показывает текущую привязку, по нажатию ждёт клавишу/кнопку мыши. */
@Composable
fun BindingButton(binding: String, onAssigned: (String) -> Unit, modifier: Modifier = Modifier) {
    OutlinedButton(
        onClick = { CaptureBus.arm(onAssigned) },
        border = BorderStroke(1.dp, if (binding.isEmpty()) K.Warn else K.Accent),
        modifier = modifier
    ) {
        Text(Keys.pretty(binding), color = if (binding.isEmpty()) K.Warn else K.Text)
    }
}

@Composable
fun rememberInputDevices(): List<String> {
    val ctx = LocalContext.current
    var list by remember { mutableStateOf(scanDevices()) }
    DisposableEffect(Unit) {
        val im = ctx.getSystemService(Context.INPUT_SERVICE) as InputManager
        val l = object : InputManager.InputDeviceListener {
            override fun onInputDeviceAdded(deviceId: Int) { list = scanDevices() }
            override fun onInputDeviceRemoved(deviceId: Int) { list = scanDevices() }
            override fun onInputDeviceChanged(deviceId: Int) { list = scanDevices() }
        }
        im.registerInputDeviceListener(l, Handler(Looper.getMainLooper()))
        onDispose { im.unregisterInputDeviceListener(l) }
    }
    return list
}

private fun scanDevices(): List<String> =
    InputDevice.getDeviceIds().mapNotNull { InputDevice.getDevice(it) }
        .filter { d ->
            !d.isVirtual && (
                d.supportsSource(InputDevice.SOURCE_MOUSE) ||
                    ((d.sources and InputDevice.SOURCE_KEYBOARD) == InputDevice.SOURCE_KEYBOARD &&
                        d.keyboardType == InputDevice.KEYBOARD_TYPE_ALPHABETIC)
                )
        }
        .map { d ->
            val kind = if (d.supportsSource(InputDevice.SOURCE_MOUSE)) "мышь" else "клавиатура"
            "${d.name} — $kind"
        }

@Composable
fun DevicesCard() {
    val devices = rememberInputDevices()
    KCard {
        SectionTitle("ПОДКЛЮЧЁННЫЕ УСТРОЙСТВА")
        if (devices.isEmpty()) {
            Muted("Клавиатура и мышь не найдены. Подключите по USB-OTG или Bluetooth.")
        } else {
            devices.forEach { Text("• $it", color = K.Text, fontSize = 14.sp) }
        }
    }
}

@Composable
fun InputTestCard(hint: String) {
    KCard {
        SectionTitle("ТЕСТ ВВОДА")
        Muted(hint)
        Spacer(Modifier.height(2.dp))
        val last = CaptureBus.lastInput
        Text(
            if (last.isEmpty()) "—" else Keys.pretty(last),
            color = K.Accent, fontSize = 26.sp, fontWeight = FontWeight.Bold
        )
    }
}
