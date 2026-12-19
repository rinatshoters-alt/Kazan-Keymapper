@file:OptIn(ExperimentalMaterial3Api::class)

package com.kazan.keymapper.ui

import android.content.Intent
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class AppEntry(val label: String, val pkg: String)

@Composable
fun GamesScreen(vm: AppViewModel) {
    val ctx = LocalContext.current
    val d by vm.data.collectAsState()
    var apps by remember { mutableStateOf<List<AppEntry>>(emptyList()) }
    var query by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        apps = withContext(Dispatchers.Default) {
            val pm = ctx.packageManager
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
                .map { AppEntry(it.loadLabel(pm).toString(), it.activityInfo.packageName) }
                .filter { it.pkg != ctx.packageName }
                .distinctBy { it.pkg }
                .sortedBy { it.label.lowercase() }
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            "Профиль привязывается к игре по имени пакета. Когда вы открываете игру, " +
                "приложение само переключается на её профиль (если включено в настройках).",
            color = K.Muted, fontSize = 13.sp, lineHeight = 18.sp
        )
        OutlinedTextField(
            value = query, onValueChange = { query = it },
            label = { Text("Поиск приложения") }, singleLine = true,
            modifier = Modifier.fillMaxWidth(), colors = fieldColors()
        )
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
            items(apps.filter { query.isBlank() || it.label.contains(query, true) || it.pkg.contains(query, true) }, key = { it.pkg }) { app ->
                val bound = d.profiles.firstOrNull { it.packageName == app.pkg }
                KCard {
                    Text(app.label, color = K.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Text(app.pkg, color = K.Muted, fontSize = 11.sp)
                    if (bound != null) Text("Профиль: ${bound.name}", color = K.Ok, fontSize = 13.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (bound == null) {
                            OutlinedButton(onClick = { vm.newProfile(app.label, app.pkg) }) { Text("Новый профиль") }
                            OutlinedButton(onClick = { vm.setPackage(d.activeId, app.pkg) }) { Text("Привязать активный") }
                        } else {
                            OutlinedButton(onClick = { vm.setPackage(bound.id, null) }) { Text("Отвязать") }
                        }
                        TextButton(onClick = {
                            val li = ctx.packageManager.getLaunchIntentForPackage(app.pkg)
                            if (li != null) ctx.startActivity(li)
                            else Toast.makeText(ctx, "Не удалось запустить", Toast.LENGTH_SHORT).show()
                        }) { Text("Запустить") }
                    }
                }
            }
        }
    }
}
