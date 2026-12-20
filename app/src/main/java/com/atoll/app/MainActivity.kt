package com.atoll.app

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject

data class Purchase(val id: String, val title: String, val done: Boolean = false)
data class ChatMessage(val id: String, val text: String, val sentAt: Long)

private object LocalStore {
    private const val FILE = "atoll_local"
    fun loadPurchases(context: Context): List<Purchase> = runCatching {
        val array = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString("purchases", "[]")!!
        val json = JSONArray(array)
        (0 until json.length()).map { i ->
            val o = json.getJSONObject(i)
            Purchase(o.getString("id"), o.getString("title"), o.optBoolean("done"))
        }
    }.getOrDefault(emptyList())

    fun savePurchases(context: Context, values: List<Purchase>) {
        val array = JSONArray()
        values.forEach { array.put(JSONObject().put("id", it.id).put("title", it.title).put("done", it.done)) }
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString("purchases", array.toString()).apply()
    }

    fun loadMessages(context: Context, orderId: String): List<ChatMessage> = runCatching {
        val raw = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString("chat_$orderId", "[]")!!
        val json = JSONArray(raw)
        (0 until json.length()).map { i ->
            val o = json.getJSONObject(i)
            ChatMessage(o.getString("id"), o.getString("text"), o.getLong("sentAt"))
        }
    }.getOrDefault(emptyList())

    fun saveMessages(context: Context, orderId: String, values: List<ChatMessage>) {
        val array = JSONArray()
        values.forEach { array.put(JSONObject().put("id", it.id).put("text", it.text).put("sentAt", it.sentAt)) }
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString("chat_$orderId", array.toString()).apply()
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { AtollApp(this) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AtollApp(context: Context) {
    var purchases by remember { mutableStateOf(LocalStore.loadPurchases(context)) }
    var draft by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<Purchase?>(null) }
    MaterialTheme(colorScheme = darkColorScheme(
        primary = Color(0xFFB7A1FF),
        secondary = Color(0xFF9D8BCB),
        surface = Color(0xFF191722),
        background = Color(0xFF111018)
    )) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                TopAppBar(
                    title = { Text(selected?.title ?: "Atoll", style = MaterialTheme.typography.titleLarge) },
                    navigationIcon = {
                        if (selected != null) IconButton(onClick = { selected = null }) {
                            Icon(Icons.Default.ArrowBack, contentDescription = "Назад")
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
                )
            },
            floatingActionButton = {
                if (selected == null) FloatingActionButton(onClick = {
                    if (draft.isNotBlank()) {
                        purchases = purchases + Purchase(System.currentTimeMillis().toString(), draft.trim())
                        LocalStore.savePurchases(context, purchases)
                        draft = ""
                    }
                }) { Icon(Icons.Default.Add, contentDescription = "Добавить покупку") }
            }
        ) { padding ->
            if (selected == null) {
                Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 18.dp)) {
                    Text("ПОКУПКИ", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = draft, onValueChange = { draft = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("Добавить покупку…") },
                        singleLine = true, shape = RoundedCornerShape(18.dp)
                    )
                    Spacer(Modifier.height(16.dp))
                    if (purchases.isEmpty()) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("Список пока пуст", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    } else LazyColumn(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                        items(purchases, key = { it.id }) { item ->
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(18.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                            ) {
                                Row(Modifier.padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(
                                        checked = item.done,
                                        onCheckedChange = { checked ->
                                            purchases = purchases.map { if (it.id == item.id) it.copy(done = checked) else it }
                                            LocalStore.savePurchases(context, purchases)
                                        }
                                    )
                                    Text(
                                        item.title, Modifier.weight(1f),
                                        textDecoration = if (item.done) TextDecoration.LineThrough else TextDecoration.None,
                                        color = if (item.done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                                    )
                                    IconButton(onClick = { selected = item }) {
                                        Icon(Icons.Default.ChatBubbleOutline, contentDescription = "Чат заметки", tint = MaterialTheme.colorScheme.primary)
                                    }
                                }
                            }
                        }
                    }
                }
            } else OrderChat(context, selected!!, Modifier.padding(padding))
        }
    }
}

@Composable
private fun OrderChat(context: Context, order: Purchase, modifier: Modifier = Modifier) {
    var messages by remember(order.id) { mutableStateOf(LocalStore.loadMessages(context, order.id)) }
    var draft by remember(order.id) { mutableStateOf("") }
    Column(modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Text("ЧАТ ЗАМЕТКИ", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(12.dp))
        if (messages.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text("Начните обсуждение этой заметки", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(messages, key = { it.id }) { message ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(18.dp), modifier = Modifier.widthIn(max = 300.dp)) {
                        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                            Text(message.text, color = MaterialTheme.colorScheme.onPrimaryContainer)
                            Text(java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(message.sentAt)),
                                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = .65f),
                                modifier = Modifier.align(Alignment.End))
                        }
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = draft, onValueChange = { draft = it }, modifier = Modifier.weight(1f),
                placeholder = { Text("Сообщение…") }, maxLines = 4, shape = RoundedCornerShape(20.dp)
            )
            IconButton(onClick = {
                if (draft.isNotBlank()) {
                    messages = messages + ChatMessage(System.currentTimeMillis().toString(), draft.trim(), System.currentTimeMillis())
                    LocalStore.saveMessages(context, order.id, messages)
                    draft = ""
                }
            }, enabled = draft.isNotBlank()) {
                Icon(Icons.Default.Send, contentDescription = "Отправить", tint = MaterialTheme.colorScheme.primary)
            }
        }
    }
}
