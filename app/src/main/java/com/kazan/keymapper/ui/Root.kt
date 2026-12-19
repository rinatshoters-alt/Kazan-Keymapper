@file:OptIn(ExperimentalMaterial3Api::class)

package com.kazan.keymapper.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.kazan.keymapper.input.CaptureBus

@Composable
fun KazanRoot(vm: AppViewModel) {
    var page by rememberSaveable { mutableStateOf(Page.HOME) }
    val loaded by vm.loaded.collectAsState()

    BackHandler(enabled = page != Page.HOME) { page = Page.HOME }

    Box(
        Modifier
            .fillMaxSize()
            .background(K.Bg)
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        Column(Modifier.fillMaxSize()) {
            if (page != Page.HOME) KTopBar(page.title) { page = Page.HOME }
            if (!loaded) return@Column
            AnimatedContent(
                targetState = page,
                transitionSpec = {
                    (fadeIn(tween(220)) + slideInHorizontally(tween(220)) { it / 12 }) togetherWith fadeOut(tween(120))
                },
                label = "page"
            ) { p ->
                when (p) {
                    Page.HOME -> HomeScreen(vm) { page = it }
                    Page.GAMES -> GamesScreen(vm)
                    Page.EDITOR -> EditorScreen(vm)
                    Page.MOUSE -> MouseScreen(vm)
                    Page.KEYBOARD -> KeyboardScreen(vm)
                    Page.MACROS -> MacrosScreen(vm)
                    Page.PROFILES -> ProfilesScreen(vm)
                    Page.SETTINGS -> SettingsScreen(vm)
                }
            }
        }
        CaptureOverlay()
    }
}

/** Затемнение «нажмите клавишу». Не Dialog — иначе клавиши не дойдут до Activity. */
@Composable
private fun CaptureOverlay() {
    if (!CaptureBus.armed) return
    Box(
        Modifier
            .fillMaxSize()
            .zIndex(10f)
            .background(Color(0xDD000000))
            .clickable(interactionSource = MutableInteractionSource(), indication = null) {},
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier
                .padding(24.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(K.Surface)
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text("Нажмите клавишу", color = K.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text(
                "или кнопку мыши, или покрутите колесо.\nBack на клавиатуре — отмена.",
                color = K.Muted, fontSize = 14.sp, textAlign = TextAlign.Center
            )
            OutlinedButton(onClick = { CaptureBus.cancel() }) { Text("Отмена") }
        }
    }
}
