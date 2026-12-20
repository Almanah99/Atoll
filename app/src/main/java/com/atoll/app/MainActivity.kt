package com.atoll.app

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import android.graphics.Bitmap
import java.io.ByteArrayOutputStream
import android.content.pm.PackageManager
import androidx.core.content.FileProvider
import java.io.File
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.SetOptions
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.StorageMetadata
import java.util.UUID

data class Purchase(val id: String, val title: String, val done: Boolean = false)
data class ChatMessage(val id: String, val text: String, val sentAt: Long, val imageUrl: String? = null, val senderId: String = "", val readBy: List<String> = emptyList())

private class AtollCloud {
    private val db = FirebaseFirestore.getInstance()
    private val auth = FirebaseAuth.getInstance()
    private val storage = FirebaseStorage.getInstance()
    val uid: String get() = auth.currentUser?.uid.orEmpty()

    fun signIn(onReady: (Boolean) -> Unit) {
        if (auth.currentUser != null) onReady(true)
        else auth.signInAnonymously().addOnCompleteListener { onReady(it.isSuccessful) }
    }
    fun ensureMember(room: String, onReady: () -> Unit, onError: (String) -> Unit) {
        val memberRef = db.collection("rooms").document(room).collection("members").document(uid)
        memberRef.get()
            .addOnSuccessListener { snapshot ->
                if (snapshot.exists()) {
                    onReady()
                } else {
                    memberRef.set(mapOf("joinedAt" to System.currentTimeMillis()))
                        .addOnSuccessListener { onReady() }
                        .addOnFailureListener { onError("Не удалось войти в комнату: ${it.localizedMessage ?: "ошибка Firebase"}") }
                }
            }
            .addOnFailureListener { onError("Не удалось проверить комнату: ${it.localizedMessage ?: "ошибка Firebase"}") }
    }
    fun registerDevice(room: String, token: String, onError: (String) -> Unit) {
        val devices = db.collection("rooms").document(room).collection("members").document(uid)
            .collection("devices")
        val currentRef = devices.document(token)
        val legacyRef = devices.document(token.take(120))
        val payload = mapOf("token" to token, "updatedAt" to System.currentTimeMillis())
        currentRef.set(payload, SetOptions.merge())
            .addOnSuccessListener {
                if (legacyRef.id != currentRef.id) {
                    legacyRef.get().addOnSuccessListener { snapshot ->
                        if (snapshot.exists() && snapshot.getString("token") == token) {
                            legacyRef.delete()
                        }
                    }
                }
            }
            .addOnFailureListener { onError("Ошибка регистрации уведомлений: ${it.localizedMessage ?: "Firebase"}") }
    }
    fun unregisterDevice(room: String, token: String) {
        db.collection("rooms").document(room).collection("members").document(uid)
            .collection("devices").document(token).delete()
    }
    fun watchPurchases(
        room: String,
        onChange: (List<Purchase>, Boolean, Boolean) -> Unit,
        onError: (String) -> Unit
    ): ListenerRegistration =
        db.collection("rooms").document(room).collection("purchases")
            .addSnapshotListener(com.google.firebase.firestore.MetadataChanges.INCLUDE) { snap, error ->
                if (error != null) {
                    onError(error.localizedMessage ?: "Firestore error")
                    return@addSnapshotListener
                }
                if (snap == null) return@addSnapshotListener
                onChange(
                    snap.documents.mapNotNull { d ->
                        if (d.getBoolean("deleted") == true) return@mapNotNull null
                        d.getString("title")?.let { Purchase(d.id, it, d.getBoolean("done") ?: false) }
                    },
                    snap.metadata.isFromCache,
                    snap.metadata.hasPendingWrites()
                )
            }
    fun createPurchase(room: String, item: Purchase) {
        db.collection("rooms").document(room).collection("purchases").document(item.id)
            .set(mapOf("title" to item.title, "done" to item.done, "updatedAt" to System.currentTimeMillis(), "changedBy" to uid))
    }
    fun updatePurchaseDone(room: String, purchaseId: String, done: Boolean) {
        db.collection("rooms").document(room).collection("purchases").document(purchaseId)
            .update(mapOf("done" to done, "updatedAt" to System.currentTimeMillis(), "changedBy" to uid))
    }
    fun updatePurchaseTitle(room: String, purchaseId: String, title: String) {
        db.collection("rooms").document(room).collection("purchases").document(purchaseId)
            .update(mapOf("title" to title, "updatedAt" to System.currentTimeMillis(), "changedBy" to uid))
    }
    fun deletePurchase(room: String, purchaseId: String) {
        db.collection("rooms").document(room).collection("purchases").document(purchaseId)
            .set(mapOf("deleted" to true, "changedBy" to uid, "updatedAt" to System.currentTimeMillis()), SetOptions.merge())
    }
    fun watchMessages(room: String, order: String, onChange: (List<ChatMessage>) -> Unit, onError: (String) -> Unit): ListenerRegistration =
        db.collection("rooms").document(room).collection("orders").document(order).collection("messages")
            .orderBy("sentAt").addSnapshotListener { snap, error ->
                if (error != null) { onError(error.localizedMessage ?: "Chat sync error"); return@addSnapshotListener }
                onChange(snap?.documents.orEmpty().map { d ->
                    ChatMessage(d.id, d.getString("text").orEmpty(), d.getLong("sentAt") ?: 0L,
                        d.getString("imageUrl"), d.getString("senderId").orEmpty(), (d.get("readBy") as? List<*>)?.filterIsInstance<String>() ?: emptyList())
                }.also { list ->
                    list.filter { it.senderId != uid && uid !in it.readBy }.forEach { markMessageRead(room, order, it.id) }
                })
            }
    fun sendMessage(room: String, order: String, text: String, imageUrl: String? = null) {
        val id = UUID.randomUUID().toString()
        db.collection("rooms").document(room).collection("orders").document(order)
            .collection("messages").document(id).set(mapOf(
                "text" to text, "imageUrl" to imageUrl, "sentAt" to System.currentTimeMillis(), "senderId" to uid
            ))
    }
    fun markMessageRead(room: String, order: String, messageId: String) {
        db.collection("rooms").document(room).collection("orders").document(order)
            .collection("messages").document(messageId)
            .update("readBy", FieldValue.arrayUnion(uid))
    }
    fun editMessage(room: String, order: String, messageId: String, text: String) {
        db.collection("rooms").document(room).collection("orders").document(order)
            .collection("messages").document(messageId)
            .update(mapOf("text" to text, "editedAt" to System.currentTimeMillis()))
    }
    fun deleteMessage(room: String, order: String, messageId: String) {
        db.collection("rooms").document(room).collection("orders").document(order)
            .collection("messages").document(messageId).delete()
    }
    fun uploadImage(context: Context, room: String, uri: Uri, onDone: (String?) -> Unit) {
        val contentType = ImageUploadPolicy.normalizeMimeType(context.contentResolver.getType(uri))
        if (!ImageUploadPolicy.isAllowedMimeType(contentType)) {
            onDone(null)
            return
        }
        val size = runCatching { context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } }.getOrNull()
        if (size != null && !ImageUploadPolicy.isAllowedSize(size)) {
            onDone(null)
            return
        }
        val metadata = StorageMetadata.Builder().setContentType(contentType!!).build()
        val ref = storage.reference.child("rooms/$room/chat-images/$uid/${UUID.randomUUID()}")
        ref.putFile(uri, metadata).continueWithTask { task ->
            if (!task.isSuccessful) throw task.exception ?: IllegalStateException("Upload failed")
            ref.downloadUrl
        }.addOnSuccessListener { onDone(it.toString()) }.addOnFailureListener { onDone(null) }
    }
    fun uploadBitmap(room: String, bitmap: Bitmap, onDone: (String?) -> Unit) {
        val bytes = ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)
            out.toByteArray()
        }
        if (!ImageUploadPolicy.isAllowedSize(bytes.size.toLong())) { onDone(null); return }
        val metadata = StorageMetadata.Builder().setContentType("image/jpeg").build()
        val ref = storage.reference.child("rooms/$room/chat-images/$uid/${UUID.randomUUID()}.jpg")
        ref.putBytes(bytes, metadata).continueWithTask { task ->
            if (!task.isSuccessful) throw task.exception ?: IllegalStateException("Upload failed")
            ref.downloadUrl
        }.addOnSuccessListener { onDone(it.toString()) }.addOnFailureListener { onDone(null) }
    }
}

class MainActivity : ComponentActivity() {
    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }
    private var notificationTarget by mutableStateOf<Pair<String, String>?>(null)

    private fun readNotificationTarget(intent: Intent?) {
        val targetRoom = intent?.getStringExtra("roomId")
        val targetItem = intent?.getStringExtra("orderId") ?: intent?.getStringExtra("purchaseId")
        notificationTarget = if (!targetRoom.isNullOrBlank() && !targetItem.isNullOrBlank()) targetRoom to targetItem else null
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readNotificationTarget(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (NotificationPermissionPolicy.shouldRequest(
                Build.VERSION.SDK_INT,
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            )) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        readNotificationTarget(intent)
        setContent { AtollApp(this, notificationTarget) { notificationTarget = null } }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AtollApp(context: Context, notificationTarget: Pair<String, String>?, onNotificationTargetHandled: () -> Unit) {
    val cloudAvailable = remember { FirebaseApp.getApps(context).isNotEmpty() }
    val cloud = remember(cloudAvailable) { if (cloudAvailable) AtollCloud() else null }
    var room by remember { mutableStateOf(context.getSharedPreferences("atoll", Context.MODE_PRIVATE).getString("room", "").orEmpty()) }
    var roomInput by remember { mutableStateOf("") }
    var purchases by remember { mutableStateOf(emptyList<Purchase>()) }
    var purchasesRoom by remember { mutableStateOf("") }
    var draft by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<Purchase?>(null) }
    var editingPurchase by remember { mutableStateOf<Purchase?>(null) }
    var editPurchaseTitle by remember { mutableStateOf("") }
    var deletingPurchase by remember { mutableStateOf<Purchase?>(null) }
    var status by remember { mutableStateOf(if (cloudAvailable) "Подключение…" else "Добавьте app/google-services.json") }
    var ready by remember { mutableStateOf(false) }

    LaunchedEffect(cloud) {
        if (cloud != null) cloud.signIn { ok -> ready = ok; status = if (ok) "Firebase подключён" else "Ошибка входа Firebase" }
    }
    LaunchedEffect(cloud, room, ready) {
        if (cloud != null && ready && room.isNotBlank()) {
            // Device rules require the member document to exist before token registration.
            cloud.ensureMember(room, {
                com.google.firebase.messaging.FirebaseMessaging.getInstance().token
                    .addOnSuccessListener { token ->
                        cloud.registerDevice(room, token) { error -> status = error }
                    }
                    .addOnFailureListener { error ->
                        status = "Не удалось получить FCM-токен: ${error.localizedMessage ?: "ошибка"}"
                    }
            }, { error -> status = error })
        }
    }
    DisposableEffect(cloud, room, ready) {
        var registration: ListenerRegistration? = null
        if (cloud != null && ready && room.isNotBlank()) {
            registration = cloud.watchPurchases(room, { items, fromCache, pendingWrites ->
                purchases = items
                purchasesRoom = room
                status = when {
                    pendingWrites -> "Сохранение изменений…"
                    fromCache -> "Локальные данные · ожидание сети"
                    else -> "Синхронизировано"
                }
            }, { status = "Нет связи: $it" })
        }
        onDispose { registration?.remove() }
    }

    LaunchedEffect(notificationTarget, room, purchases) {
        val target = notificationTarget
        if (target != null) {
            if (room != target.first) {
                room = target.first
                context.getSharedPreferences("atoll", Context.MODE_PRIVATE).edit()
                    .putString("room", target.first).apply()
            } else if (purchasesRoom == target.first) {
                purchases.firstOrNull { it.id == target.second }?.let { item ->
                    selected = item
                    onNotificationTargetHandled()
                }
            }
        }
    }

    MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFFB7A1FF), secondary = Color(0xFF9D8BCB),
        surface = Color(0xFF191722), background = Color(0xFF111018))) {
        if (room.isBlank()) {
            AlertDialog(onDismissRequest = {}, title = { Text("Комната Atoll") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Введите общий код комнаты на обоих устройствах или создайте новый.")
                        OutlinedTextField(roomInput, { roomInput = it.uppercase().filter(Char::isLetterOrDigit).take(16) },
                            label = { Text("Код комнаты") }, singleLine = true)
                        Text(status, style = MaterialTheme.typography.labelSmall)
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        if (roomInput.length >= 6) {
                            room = roomInput
                            context.getSharedPreferences("atoll", Context.MODE_PRIVATE).edit().putString("room", room).apply()
                        }
                    }, enabled = roomInput.length >= 6) { Text("Войти") }
                },
                dismissButton = {
                    TextButton(onClick = {
                        room = UUID.randomUUID().toString().replace("-", "").take(16).uppercase()
                        roomInput = room
                        context.getSharedPreferences("atoll", Context.MODE_PRIVATE).edit().putString("room", room).apply()
                    }) { Text("Создать комнату") }
                })
        } else {
            Scaffold(containerColor = MaterialTheme.colorScheme.background, topBar = {
                TopAppBar(title = { Column {
                    Text(selected?.title ?: "Atoll")
                    Text("Комната $room · $status", style = MaterialTheme.typography.labelSmall)
                } }, navigationIcon = {
                    if (selected != null) IconButton(onClick = { selected = null }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") }
                }, actions = {
                    TextButton(onClick = {
                        if (Settings.canDrawOverlays(context)) {
                            androidx.core.content.ContextCompat.startForegroundService(context, Intent(context, AtollOverlayService::class.java).putExtra(AtollOverlayService.EXTRA_ROOM, room))
                            Toast.makeText(context, "Остров Atoll включён", Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(context, "Разрешите Atoll отображаться поверх других окон", Toast.LENGTH_LONG).show()
                            context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")))
                        }
                    }) { Text("Остров") }
                    TextButton(onClick = {
                    val previousRoom = room
                    val finishSwitch = {
                        context.getSharedPreferences("atoll", Context.MODE_PRIVATE).edit()
                            .putBoolean("overlay_enabled", false).remove("room").apply()
                        context.stopService(Intent(context, AtollOverlayService::class.java))
                        room = ""; selected = null; purchases = emptyList()
                    }
                    if (cloud != null && ready) {
                        com.google.firebase.messaging.FirebaseMessaging.getInstance().token
                            .addOnSuccessListener { token ->
                                cloud.unregisterDevice(previousRoom, token)
                                finishSwitch()
                            }
                            .addOnFailureListener { finishSwitch() }
                    } else {
                        finishSwitch()
                    }
                }) { Text("Сменить") }
                }, colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background))
            }, floatingActionButton = {
                if (selected == null) FloatingActionButton(onClick = {
                    if (draft.isNotBlank() && cloud != null && ready) {
                        cloud.createPurchase(room, Purchase(UUID.randomUUID().toString(), draft.trim()))
                        draft = ""
                    }
                }) { Icon(Icons.Default.Add, "Добавить") }
            }) { padding ->
                if (selected == null) {
                    Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 18.dp)) {
                        OutlinedTextField(draft, { draft = it }, Modifier.fillMaxWidth(),
                            placeholder = { Text("Добавить покупку…") }, singleLine = true, shape = RoundedCornerShape(18.dp))
                        Spacer(Modifier.height(14.dp))
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                            items(purchases, key = { it.id }) { item ->
                                Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                                    Row(Modifier.padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Checkbox(item.done, { checked -> cloud?.updatePurchaseDone(room, item.id, checked) })
                                        Text(item.title, Modifier.weight(1f),
                                            textDecoration = if (item.done) TextDecoration.LineThrough else TextDecoration.None)
                                        IconButton(onClick = { selected = item }) { Icon(Icons.Default.ChatBubbleOutline, "Чат") }
                                        var menuExpanded by remember(item.id) { mutableStateOf(false) }
                                        Box {
                                            IconButton(onClick = { menuExpanded = true }) { Icon(Icons.Default.MoreVert, "Действия") }
                                            DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                                                DropdownMenuItem(text = { Text("Изменить") }, onClick = {
                                                    editingPurchase = item
                                                    editPurchaseTitle = item.title
                                                    menuExpanded = false
                                                })
                                                DropdownMenuItem(text = { Text("Удалить") }, onClick = {
                                                    deletingPurchase = item
                                                    menuExpanded = false
                                                })
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else if (cloud != null && ready) OrderChat(cloud, room, selected!!, Modifier.padding(padding))
                else Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) { Text(status) }
            }
        }
        editingPurchase?.let { item ->
            AlertDialog(
                onDismissRequest = { editingPurchase = null },
                title = { Text("Изменить покупку") },
                text = { OutlinedTextField(editPurchaseTitle, { editPurchaseTitle = it }, label = { Text("Название") }, singleLine = true) },
                confirmButton = {
                    TextButton(onClick = {
                        if (editPurchaseTitle.isNotBlank()) cloud?.updatePurchaseTitle(room, item.id, editPurchaseTitle.trim())
                        editingPurchase = null
                    }) { Text("Сохранить") }
                },
                dismissButton = { TextButton(onClick = { editingPurchase = null }) { Text("Отмена") } }
            )
        }
        deletingPurchase?.let { item ->
            AlertDialog(
                onDismissRequest = { deletingPurchase = null },
                title = { Text("Удалить покупку?") },
                text = { Text(item.title) },
                confirmButton = {
                    TextButton(onClick = {
                        cloud?.deletePurchase(room, item.id)
                        deletingPurchase = null
                    }) { Text("Удалить") }
                },
                dismissButton = { TextButton(onClick = { deletingPurchase = null }) { Text("Отмена") } }
            )
        }
    }
}

@Composable
private fun OrderChat(cloud: AtollCloud, room: String, order: Purchase, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var messages by remember(order.id, room) { mutableStateOf(emptyList<ChatMessage>()) }
    var draft by remember(order.id) { mutableStateOf("") }
    var uploading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var editingMessage by remember { mutableStateOf<ChatMessage?>(null) }
    var editDraft by remember { mutableStateOf("") }
    var cameraPhotoUri by remember { mutableStateOf<Uri?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val uri = cameraPhotoUri
        cameraPhotoUri = null
        if (success && uri != null) {
            uploading = true
            cloud.uploadImage(context, room, uri) { url ->
                uploading = false
                if (url != null) cloud.sendMessage(room, order.id, "", url) else error = "Не удалось загрузить фото. Проверьте формат и размер (до 10 МБ)."
            }
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            uploading = true
            cloud.uploadImage(context, room, uri) { url ->
                uploading = false
                if (url != null) cloud.sendMessage(room, order.id, "", url) else error = "Не удалось загрузить фото. Проверьте формат и размер (до 10 МБ)."
            }
        }
    }
    DisposableEffect(room, order.id) {
        val listener = cloud.watchMessages(room, order.id, { messages = it }, { error = it })
        onDispose { listener.remove() }
    }
    Column(modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Text("ЧАТ ЗАМЕТКИ", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
        if (messages.isEmpty()) Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            Text("Начните обсуждение этой заметки", color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(messages, key = { it.id }) { message ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = if (message.senderId == cloud.uid) Arrangement.End else Arrangement.Start) {
                    Surface(color = if (message.senderId == cloud.uid) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(18.dp), modifier = Modifier.widthIn(max = 300.dp)) {
                        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                            if (message.imageUrl != null) AsyncImage(
                                model = message.imageUrl,
                                contentDescription = "Вложенное фото",
                                modifier = Modifier.fillMaxWidth().heightIn(max = 240.dp)
                            )
                            if (message.text.isNotBlank()) Text(message.text)
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = Modifier.align(Alignment.End)) {
                                Text(java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(message.sentAt)),
                                    style = MaterialTheme.typography.labelSmall)
                                if (message.senderId == cloud.uid) Text(
                                    if (message.readBy.any { it != message.senderId }) "✓✓" else "✓",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (message.readBy.any { it != message.senderId }) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    if (message.senderId == cloud.uid) {
                        var menuExpanded by remember(message.id) { mutableStateOf(false) }
                        Box {
                            IconButton(onClick = { menuExpanded = true }) { Icon(Icons.Default.MoreVert, "Действия") }
                            DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                                if (message.text.isNotBlank()) DropdownMenuItem(
                                    text = { Text("Изменить") },
                                    onClick = {
                                        editingMessage = message
                                        editDraft = message.text
                                        menuExpanded = false
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Удалить") },
                                    onClick = {
                                        cloud.deleteMessage(room, order.id, message.id)
                                        menuExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
        if (uploading) LinearProgressIndicator(Modifier.fillMaxWidth())
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            IconButton(onClick = {
                try {
                    val photoDir = File(context.cacheDir, "camera").apply { mkdirs() }
                    val photoFile = File.createTempFile("atoll_", ".jpg", photoDir)
                    val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", photoFile)
                    cameraPhotoUri = uri
                    camera.launch(uri)
                } catch (_: Exception) {
                    error = "Не удалось открыть камеру"
                }
            }) { Icon(Icons.Default.PhotoCamera, "Сделать фото") }
            IconButton(onClick = { picker.launch("image/*") }) { Icon(Icons.Default.Image, "Выбрать фото") }
            OutlinedTextField(draft, { draft = it }, Modifier.weight(1f), placeholder = { Text("Сообщение…") }, maxLines = 4)
            IconButton(onClick = {
                if (draft.isNotBlank()) { cloud.sendMessage(room, order.id, draft.trim()); draft = "" }
            }, enabled = draft.isNotBlank()) { Icon(Icons.AutoMirrored.Filled.Send, "Отправить") }
        }
    }
    editingMessage?.let { message ->
        AlertDialog(
            onDismissRequest = { editingMessage = null },
            title = { Text("Изменить сообщение") },
            text = { OutlinedTextField(editDraft, { editDraft = it }, label = { Text("Сообщение") }, minLines = 2) },
            confirmButton = {
                TextButton(onClick = {
                    if (editDraft.isNotBlank()) cloud.editMessage(room, order.id, message.id, editDraft.trim())
                    editingMessage = null
                }) { Text("Сохранить") }
            },
            dismissButton = { TextButton(onClick = { editingMessage = null }) { Text("Отмена") } }
        )
    }
}
