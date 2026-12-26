package com.sara.assistant

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        setContent { MaterialTheme(colorScheme = darkColorScheme()) { Surface(Modifier.fillMaxSize()) { Screen() } } }
    }

    @Composable private fun Screen() {
        var key by remember { mutableStateOf(prefs(this).getString("key", "")!!) }
        var current by remember { mutableStateOf(mode(this)) }
        var input by remember { mutableStateOf("") }
        var busy by remember { mutableStateOf(false) }
        val chat = remember { mutableStateListOf<String>() }
        val scope = rememberCoroutineScope()
        val mic = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            if (it[Manifest.permission.RECORD_AUDIO] == true) startForegroundService(Intent(this, WakeService::class.java))
        }
        fun open(action: String) = startActivity(Intent(action, Uri.parse("package:$packageName")))

        Column(Modifier.safeDrawingPadding().padding(12.dp)) {
            OutlinedTextField(key, { key = it; prefs(this@MainActivity).edit().putString("key", it.trim()).apply() },
                label = { Text("Gemini API key") }, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
            Row {
                Mode.entries.forEach { m ->
                    FilterChip(current == m, { current = m; prefs(this@MainActivity).edit().putString("mode", m.name).apply() },
                        label = { Text(if (m == Mode.JARVIS_MODE) "Jarvis" else "Caring") }, modifier = Modifier.padding(end = 8.dp))
                }
            }
            Row {
                TextButton({ mic.launch(arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS)) }) { Text("শোনা চালু") }
                TextButton({ stopService(Intent(this@MainActivity, WakeService::class.java)) }) { Text("বন্ধ") }
                TextButton({ open(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS) }) { Text("Battery") }
                TextButton({ open(Settings.ACTION_MANAGE_OVERLAY_PERMISSION) }) { Text("Overlay") }
            }
            LazyColumn(Modifier.weight(1f)) { items(chat) { Text(it, Modifier.padding(6.dp)) } }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            OutlinedTextField(input, { input = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Sara-কে লিখুন") })
            Button({
                val q = input; input = ""; busy = true; chat.add("আপনি: $q")
                scope.launch { chat.add("Sara: " + ask(this@MainActivity, q)); busy = false }
            }, enabled = !busy && input.isNotBlank()) { Text("পাঠান") }
        }
    }
}
