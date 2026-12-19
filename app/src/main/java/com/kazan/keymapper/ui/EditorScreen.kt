@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.kazan.keymapper.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Image
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.ImageBitmap
import com.kazan.keymapper.data.ControlItem
import com.kazan.keymapper.data.ControlType
import com.kazan.keymapper.input.Keys
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

private fun baseDiameterPx(c: ControlItem, canvasH: Int): Float = when (c.type) {
    ControlType.TAP, ControlType.HOLD -> canvasH * 0.13f * c.size
    ControlType.JOYSTICK, ControlType.CAMERA -> 2f * c.radius * canvasH
}

private fun hitTest(controls: List<ControlItem>, size: IntSize, density: Float, px: Float, py: Float): Int? {
    if (size.width == 0) return null
    return controls
        .map { c ->
            val cx = c.x * size.width
            val cy = c.y * size.height
            val r = max(baseDiameterPx(c, size.height) / 2f, 22f * density)
            Triple(c, hypot(px - cx, py - cy), r)
        }
        .filter { it.second <= it.third }
        .minByOrNull { it.third }   // из перекрывающихся берём самый маленький
        ?.first?.id
}

@Composable
fun EditorScreen(vm: AppViewModel) {
    val d by vm.data.collectAsState()
    val profile = d.active
    val selected = vm.selectedControl
    val ctx = LocalContext.current
    val density = LocalDensity.current.density

    val dm = ctx.resources.displayMetrics
    val ratio = max(dm.widthPixels, dm.heightPixels).toFloat() / minOf(dm.widthPixels, dm.heightPixels)

    var bg by remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(profile.id, vm.bgVersion) {
        bg = withContext(Dispatchers.IO) { vm.loadBackground(profile.id) }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) vm.saveBackground(profile.id, uri)
    }

    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    val controlsNow by rememberUpdatedState(profile.controls)
    val sizeNow by rememberUpdatedState(canvasSize)

    Column(
        Modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            "Профиль: ${profile.name}",
            color = K.Text, fontSize = 15.sp, fontWeight = FontWeight.Medium
        )

        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            ControlType.entries.forEach { t ->
                AssistChip(
                    onClick = { vm.addControl(t) },
                    label = { Text("+ ${t.title}") },
                    colors = AssistChipDefaults.assistChipColors(labelColor = K.Text, containerColor = K.Surface2)
                )
            }
            AssistChip(
                onClick = { picker.launch("image/*") },
                label = { Text(if (bg == null) "Фон: скриншот" else "Сменить фон") },
                leadingIcon = { Icon(Icons.Filled.Image, null, tint = K.Accent) },
                colors = AssistChipDefaults.assistChipColors(labelColor = K.Text, containerColor = K.Surface2)
            )
            if (bg != null) {
                AssistChip(
                    onClick = { vm.removeBackground(profile.id) },
                    label = { Text("Убрать фон") },
                    colors = AssistChipDefaults.assistChipColors(labelColor = K.Muted, containerColor = K.Surface2)
                )
            }
        }

        // ---------- холст ----------
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(ratio)
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF05080F))
                .border(1.dp, K.Outline, RoundedCornerShape(12.dp))
                .onSizeChanged { canvasSize = it }
                .pointerInput(Unit) {
                    detectTapGestures { off ->
                        vm.selectedControl = hitTest(controlsNow, sizeNow, density, off.x, off.y)
                    }
                }
                .pointerInput(Unit) {
                    var dragId: Int? = null
                    detectDragGestures(
                        onDragStart = { off ->
                            dragId = hitTest(controlsNow, sizeNow, density, off.x, off.y)
                            vm.selectedControl = dragId
                        },
                        onDrag = { change, amount ->
                            change.consume()
                            val s = sizeNow
                            val id = dragId
                            if (id != null && s.width > 0) vm.moveControl(id, amount.x / s.width, amount.y / s.height)
                        },
                        onDragEnd = { dragId = null },
                        onDragCancel = { dragId = null }
                    )
                }
        ) {
            val image = bg
            if (image != null) {
                Image(
                    bitmap = image, contentDescription = null,
                    contentScale = ContentScale.FillBounds, modifier = Modifier.matchParentSize()
                )
            } else {
                Text(
                    "Выберите скриншот игры в ландшафте — «Фон: скриншот»",
                    color = K.Muted, fontSize = 12.sp, modifier = Modifier.align(Alignment.Center).padding(24.dp)
                )
            }
            if (canvasSize.width > 0) {
                profile.controls.forEach { c ->
                    ControlShape(c, canvasSize, density, c.id == selected)
                }
            }
        }
        Text(
            "Перетаскивайте элементы пальцем. Положение — это точка на экране игры, куда приложение будет нажимать.",
            color = K.Muted, fontSize = 12.sp, lineHeight = 16.sp
        )

        // ---------- свойства выбранного ----------
        val sel = profile.controls.firstOrNull { it.id == selected }
        if (sel == null) {
            KCard {
                Muted("Нажмите на элемент на холсте, чтобы настроить его, или добавьте новый кнопкой выше.")
            }
        } else {
            ControlProperties(vm, sel)
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun ControlShape(c: ControlItem, size: IntSize, density: Float, selected: Boolean) {
    val diaPx = baseDiameterPx(c, size.height)
    val diaDp = (diaPx / density).dp
    val color = when (c.type) {
        ControlType.TAP -> K.Accent
        ControlType.HOLD -> Color(0xFFB36DFF)
        ControlType.JOYSTICK -> K.Ok
        ControlType.CAMERA -> K.Warn
    }.copy(alpha = c.alpha)
    val cx = (c.x * size.width - diaPx / 2f).roundToInt()
    val cy = (c.y * size.height - diaPx / 2f).roundToInt()

    Box(
        Modifier
            .offset { IntOffset(cx, cy) }
            .size(diaDp),
        contentAlignment = Alignment.Center
    ) {
        if (c.type == ControlType.CAMERA) {
            Canvas(Modifier.size(diaDp)) {
                drawCircle(
                    color = color,
                    style = Stroke(
                        width = (if (selected) 3.dp else 2.dp).toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(18f, 12f))
                    )
                )
            }
        } else {
            Box(
                Modifier
                    .size(diaDp)
                    .background(color.copy(alpha = 0.18f * c.alpha), CircleShape)
                    .border(if (selected) 3.dp else 2.dp, color, CircleShape)
            )
        }
        val text = when (c.type) {
            ControlType.TAP, ControlType.HOLD -> Keys.short(c.bindings.firstOrNull() ?: "")
            ControlType.JOYSTICK -> c.bindings.joinToString(" ") { Keys.short(it) }
            ControlType.CAMERA -> "МЫШЬ"
        }
        Text(
            text, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold,
            maxLines = 2
        )
    }
}

@Composable
private fun ControlProperties(vm: AppViewModel, c: ControlItem) {
    KCard {
        SectionTitle("ЭЛЕМЕНТ")
        OutlinedTextField(
            value = c.label,
            onValueChange = { v -> vm.updateControl(c.id) { it.copy(label = v) } },
            label = { Text("Название") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            colors = fieldColors()
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ControlType.entries.forEach { t ->
                FilterChip(
                    selected = c.type == t,
                    onClick = { vm.changeType(c.id, t) },
                    label = { Text(t.title) }
                )
            }
        }
        Muted(c.type.hint)

        when (c.type) {
            ControlType.TAP, ControlType.HOLD -> BindingRow("Клавиша", c.bindings.firstOrNull() ?: "") {
                vm.setBinding(c.id, 0, it)
            }
            ControlType.JOYSTICK -> listOf("Вверх", "Влево", "Вниз", "Вправо").forEachIndexed { i, name ->
                BindingRow(name, c.bindings.getOrNull(i) ?: "") { vm.setBinding(c.id, i, it) }
            }
            ControlType.CAMERA -> Muted("Управляется движением мыши. Включите мышь в разделе «Настройка мыши».")
        }

        if (c.type == ControlType.TAP || c.type == ControlType.HOLD) {
            LabeledSlider("Размер", c.size, 0.5f, 2.5f, "×${"%.1f".format(c.size)}") { v ->
                vm.updateControl(c.id) { it.copy(size = v) }
            }
        } else {
            LabeledSlider("Радиус", c.radius, 0.05f, 0.35f, "${(c.radius * 100).roundToInt()}% высоты") { v ->
                vm.updateControl(c.id) { it.copy(radius = v) }
            }
        }
        LabeledSlider("Прозрачность", c.alpha, 0.2f, 1f, "${(c.alpha * 100).roundToInt()}%") { v ->
            vm.updateControl(c.id) { it.copy(alpha = v) }
        }
        TextButton(onClick = { vm.deleteControl(c.id) }) {
            Icon(Icons.Filled.Delete, null, tint = K.Danger)
            Spacer(Modifier.size(6.dp))
            Text("Удалить элемент", color = K.Danger)
        }
    }
}

@Composable
private fun BindingRow(label: String, binding: String, onAssigned: (String) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = K.Text, fontSize = 14.sp, modifier = Modifier.weight(1f))
        BindingButton(binding, onAssigned)
    }
}

@Composable
fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = K.Accent,
    unfocusedBorderColor = K.Outline,
    focusedTextColor = K.Text,
    unfocusedTextColor = K.Text,
    focusedLabelColor = K.Accent,
    unfocusedLabelColor = K.Muted,
    cursorColor = K.Accent
)
