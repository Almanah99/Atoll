package com.atoll.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

data class Purchase(val id: String, val title: String, val done: Boolean = false)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { AtollApp() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AtollApp() {
    var purchases by remember { mutableStateOf(listOf<Purchase>()) }
    var draft by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<Purchase?>(null) }
    MaterialTheme(colorScheme = darkColorScheme()) {
        Scaffold(topBar = {
            TopAppBar(title = { Text(selected?.title ?: "Atoll · Покупки") },
                navigationIcon = { if (selected != null) TextButton(onClick = { selected = null }) { Text("Назад") } })
        }, floatingActionButton = {
            if (selected == null) FloatingActionButton(onClick = {
                if (draft.isNotBlank()) { purchases = purchases + Purchase(System.currentTimeMillis().toString(), draft.trim()); draft = "" }
            }) { Icon(Icons.Default.Add, contentDescription = "Добавить") }
        }) { padding ->
            if (selected == null) {
                Column(Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
                    OutlinedTextField(draft, { draft = it }, Modifier.fillMaxWidth(), label = { Text("Новая покупка") }, singleLine = true)
                    Spacer(Modifier.height(12.dp))
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(purchases, key = { it.id }) { item ->
                            Card(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth(), onClick = { selected = item }) {
                                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(item.title, Modifier.weight(1f))
                                    IconButton(onClick = { purchases = purchases.map { if (it.id == item.id) it.copy(done = !it.done) else it } }) {
                                        Icon(Icons.Default.Check, contentDescription = "Готово")
                                    }
                                    Icon(Icons.Default.Chat, contentDescription = "Открыть чат")
                                }
                            }
                        }
                    }
                }
            } else OrderChatPlaceholder(selected!!, Modifier.padding(padding))
        }
    }
}

@Composable
private fun OrderChatPlaceholder(order: Purchase, modifier: Modifier = Modifier) {
    var message by remember(order.id) { mutableStateOf("") }
    Column(modifier.fillMaxSize().padding(16.dp)) {
        Text("Чат заметки", style = MaterialTheme.typography.titleLarge)
        Text(order.title, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.weight(1f))
        OutlinedTextField(message, { message = it }, Modifier.fillMaxWidth(), label = { Text("Сообщение") })
        Text("Синхронизация Firebase — следующий этап", style = MaterialTheme.typography.labelSmall)
    }
}
