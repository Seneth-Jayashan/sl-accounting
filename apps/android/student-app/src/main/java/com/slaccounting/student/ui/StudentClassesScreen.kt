package com.slaccounting.student.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.slaccounting.shared.network.ApiClient
import com.slaccounting.shared.theme.*
import com.slaccounting.shared.ui.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*
import java.io.File

@Composable
fun StudentClassesScreen(apiClient: ApiClient) {
    val context = LocalContext.current

    var enrollments by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var selectedClassId by remember { mutableStateOf<String?>(null) }
    var selectedClassName by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        loading = true
        apiClient.getJson("/enrollments/my-enrollments").onSuccess { raw ->
            val arr = runCatching { apiClient.json.parseToJsonElement(raw).jsonArray }.getOrElse { JsonArray(emptyList()) }
            enrollments = arr.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
        }.onFailure { errorMsg = it.message }
        loading = false
    }

    if (selectedClassId != null) {
        StudentClassDetailView(
            classId = selectedClassId!!,
            className = selectedClassName,
            apiClient = apiClient,
            onBack = { selectedClassId = null }
        )
        return
    }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ModernHeroBanner(
            badge = "Active Enrollments",
            title = "My Classes",
            subtitle = "Tap any class to join live Zoom, watch recordings & chat"
        )

        if (!errorMsg.isNullOrBlank()) {
            FeedbackBanner(errorMsg!!, isError = true)
        }

        if (loading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else if (enrollments.isEmpty()) {
            EmptyStateView(
                icon = Icons.Default.School,
                title = "No Enrolled Classes",
                subtitle = "Once enrolled, your classes and recordings will appear here."
            )
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(enrollments) { enr ->
                    val clsObj = enr["class"]?.jsonObject
                    val classId = clsObj?.get("_id")?.jsonPrimitive?.contentOrNull.orEmpty()
                    val name = clsObj?.get("name")?.jsonPrimitive?.contentOrNull ?: "Class"
                    val cover = clsObj?.get("coverImage")?.jsonPrimitive?.contentOrNull
                    val status = enr["paymentStatus"]?.jsonPrimitive?.contentOrNull ?: "pending"
                    val promoVideoId = clsObj?.get("promoVideoId")?.jsonPrimitive?.contentOrNull
                    val isPaid = status == "paid"

                    ModernCard(
                        onClick = {
                            if (classId.isNotBlank()) {
                                selectedClassId = classId
                                selectedClassName = name
                            }
                        }
                    ) {
                        if (!cover.isNullOrBlank()) {
                            val imgUrl = if (cover.startsWith("http")) cover else "${apiClient.rootBaseUrl.trimEnd('/')}/${cover.trimStart('/')}"
                            AsyncImage(
                                model = imgUrl,
                                contentDescription = name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxWidth().height(130.dp)
                            )
                        }
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text(name, style = MaterialTheme.typography.titleMedium, color = PrussianBlue, modifier = Modifier.weight(1f))
                                StatusPill(
                                    text = status.uppercase(),
                                    bgColor = if (isPaid) EmeraldSuccess.copy(0.14f) else AmberWarn.copy(0.15f),
                                    textColor = if (isPaid) Color(0xFF065F46) else Color(0xFF92400E)
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("Open Recordings & Chat →", style = MaterialTheme.typography.labelSmall, color = CeruleanBlue)
                                if (!promoVideoId.isNullOrBlank()) {
                                    TextButton(
                                        onClick = {
                                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=$promoVideoId")))
                                        },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                                    ) {
                                        Icon(Icons.Default.PlayCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Intro Video", fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StudentClassDetailView(
    classId: String,
    className: String,
    apiClient: ApiClient,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var detailTab by remember { mutableStateOf(0) } // 0: Recordings & Live, 1: Chat, 2: Announcements
    var sessions by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var progressMap by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var announcements by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }

    fun loadClassData() {
        scope.launch {
            loading = true
            apiClient.getJson("/classes/$classId").onSuccess { raw ->
                val obj = runCatching { apiClient.json.parseToJsonElement(raw).jsonObject }.getOrNull()
                val arr = obj?.get("sessions")?.jsonArray ?: JsonArray(emptyList())
                sessions = arr.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
            }
            apiClient.getJson("/video-progress?type=recording").onSuccess { raw ->
                val data = runCatching { apiClient.json.parseToJsonElement(raw).jsonObject["data"]?.jsonObject }.getOrNull()
                val map = mutableMapOf<String, String>()
                data?.forEach { (k, v) ->
                    map[k] = runCatching { v.jsonObject["status"]?.jsonPrimitive?.contentOrNull }.getOrNull() ?: ""
                }
                progressMap = map
            }
            apiClient.getJson("/announcements/class/$classId").onSuccess { raw ->
                val arr = runCatching {
                    val el = apiClient.json.parseToJsonElement(raw)
                    if (el is JsonArray) el else el.jsonObject["data"]?.jsonArray ?: JsonArray(emptyList())
                }.getOrElse { JsonArray(emptyList()) }
                announcements = arr.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
            }
            loading = false
        }
    }

    LaunchedEffect(classId) { loadClassData() }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = PrussianBlue) }
            Text(className, style = MaterialTheme.typography.titleMedium, color = PrussianBlue, modifier = Modifier.weight(1f))
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = detailTab == 0, onClick = { detailTab = 0 }, label = { Text("Recordings") })
            FilterChip(selected = detailTab == 1, onClick = { detailTab = 1 }, label = { Text("Class Chat") })
            FilterChip(selected = detailTab == 2, onClick = { detailTab = 2 }, label = { Text("Updates") })
        }

        Spacer(Modifier.height(10.dp))

        when (detailTab) {
            0 -> {
                if (loading) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                } else if (sessions.isEmpty()) {
                    EmptyStateView(Icons.Default.VideoLibrary, "No Recordings Yet", "Class sessions and recordings will appear here.")
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(sessions) { s ->
                            val sid = s["_id"]?.jsonPrimitive?.contentOrNull.orEmpty()
                            val title = s["recordingTitle"]?.jsonPrimitive?.contentOrNull
                                ?: s["title"]?.jsonPrimitive?.contentOrNull
                                ?: "Session ${s["index"]?.jsonPrimitive?.contentOrNull ?: ""}"
                            val ytId = s["youtubeVideoId"]?.jsonPrimitive?.contentOrNull
                            val zoomUrl = s["zoomJoinUrl"]?.jsonPrimitive?.contentOrNull
                            val watchStatus = progressMap[sid] ?: "unwatched"

                            ModernCard {
                                if (!ytId.isNullOrBlank()) {
                                    Box(modifier = Modifier.fillMaxWidth().height(150.dp)) {
                                        AsyncImage(
                                            model = "https://img.youtube.com/vi/$ytId/hqdefault.jpg",
                                            contentDescription = title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                        Box(modifier = Modifier.padding(10.dp).align(Alignment.TopEnd)) {
                                            val (badgeText, badgeBg, badgeFg) = when (watchStatus) {
                                                "completed" -> Triple("Watched ✓✓", Color(0xFF2563EB), Color.White)
                                                "started" -> Triple("Started ✓", SkyAccent, Color.White)
                                                else -> Triple("Unwatched ○", Color.Black.copy(0.65f), Color.White)
                                            }
                                            StatusPill(badgeText, badgeBg, badgeFg)
                                        }
                                    }
                                }
                                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(title, style = MaterialTheme.typography.titleMedium, color = PrussianBlue)
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        if (!zoomUrl.isNullOrBlank()) {
                                            OutlinedButton(
                                                onClick = {
                                                    scope.launch { apiClient.postJson("/attendance/start", """{"sessionId":"$sid"}""") }
                                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(zoomUrl)))
                                                },
                                                shape = RoundedCornerShape(12.dp)
                                            ) { Text("Join Zoom") }
                                        }
                                        if (!ytId.isNullOrBlank()) {
                                            Button(
                                                onClick = {
                                                    scope.launch {
                                                        apiClient.postJson("/video-progress", """{"sessionId":"$sid","status":"started"}""")
                                                        loadClassData()
                                                    }
                                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=$ytId")))
                                                },
                                                shape = RoundedCornerShape(12.dp)
                                            ) { Text("Watch Recording") }
                                            if (watchStatus != "completed") {
                                                TextButton(onClick = {
                                                    scope.launch {
                                                        apiClient.postJson("/video-progress", """{"sessionId":"$sid","status":"completed"}""")
                                                        loadClassData()
                                                    }
                                                }) { Text("Mark ✓✓") }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            1 -> ClassChatPanel(classId = classId, apiClient = apiClient)
            2 -> {
                if (announcements.isEmpty()) {
                    EmptyStateView(Icons.Default.Notifications, "No Updates", "Announcements for this class will show here.")
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(announcements) { ann ->
                            val title = ann["title"]?.jsonPrimitive?.contentOrNull ?: "Announcement"
                            val body = ann["message"]?.jsonPrimitive?.contentOrNull ?: ann["content"]?.jsonPrimitive?.contentOrNull ?: ""
                            ModernCard {
                                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(title, fontWeight = FontWeight.Bold, color = PrussianBlue)
                                    if (body.isNotBlank()) Text(body, style = MaterialTheme.typography.bodySmall, color = TextMuted)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ClassChatPanel(classId: String, apiClient: ApiClient) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val myUserId = apiClient.tokenStore.currentUser?.id.orEmpty()

    var messages by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var inputText by remember { mutableStateOf("") }
    var isSending by remember { mutableStateOf(false) }
    var deleteConfirmId by remember { mutableStateOf<String?>(null) }

    var isRecording by remember { mutableStateOf(false) }
    var recorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var recordedVoiceFile by remember { mutableStateOf<File?>(null) }
    var selectedAttachment by remember { mutableStateOf<Triple<String, ByteArray, String>?>(null) }
    var activePlayer by remember { mutableStateOf<MediaPlayer?>(null) }

    val micPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val filePickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
            val ext = if (mime.startsWith("image/")) "jpg" else if (mime.contains("pdf")) "pdf" else "bin"
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            if (bytes != null) {
                selectedAttachment = Triple("chat-file-${System.currentTimeMillis()}.$ext", bytes, mime)
            }
        }
    }

    fun fetchMessages() {
        scope.launch {
            apiClient.getJson("/class-chats/class/$classId").onSuccess { raw ->
                val arr = runCatching {
                    val el = apiClient.json.parseToJsonElement(raw)
                    if (el is JsonArray) el else el.jsonObject["messages"]?.jsonArray ?: el.jsonObject["data"]?.jsonArray ?: JsonArray(emptyList())
                }.getOrElse { JsonArray(emptyList()) }
                messages = arr.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
            }
        }
    }

    LaunchedEffect(classId) {
        while (true) {
            fetchMessages()
            delay(5000)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { recorder?.release() }
            runCatching { activePlayer?.release() }
        }
    }

    if (deleteConfirmId != null) {
        AlertDialog(
            onDismissRequest = { deleteConfirmId = null },
            title = { Text("Delete Message?", fontWeight = FontWeight.Bold) },
            text = { Text("This action cannot be undone.") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = RoseError),
                    onClick = {
                        val id = deleteConfirmId!!
                        deleteConfirmId = null
                        scope.launch {
                            apiClient.deleteJson("/class-chats/message/$id").onSuccess {
                                messages = messages.filterNot { it["_id"]?.jsonPrimitive?.contentOrNull == id }
                            }
                        }
                    }
                ) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { deleteConfirmId = null }) { Text("Cancel") } }
        )
    }

    Column(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(messages) { msg ->
                val msgId = msg["_id"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val senderId = msg["sender"]?.jsonPrimitive?.contentOrNull
                    ?: msg["sender"]?.jsonObject?.get("_id")?.jsonPrimitive?.contentOrNull
                    ?: ""
                val senderName = msg["senderName"]?.jsonPrimitive?.contentOrNull ?: "Member"
                val text = msg["message"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val attachments = msg["attachments"]?.jsonArray ?: JsonArray(emptyList())
                val isMe = senderId == myUserId

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = if (isMe) Alignment.End else Alignment.Start
                ) {
                    Surface(
                        color = if (isMe) PrussianBlue else Color.White,
                        shape = RoundedCornerShape(
                            topStart = 18.dp,
                            topEnd = 18.dp,
                            bottomStart = if (isMe) 18.dp else 4.dp,
                            bottomEnd = if (isMe) 4.dp else 18.dp
                        ),
                        shadowElevation = 1.dp,
                        modifier = Modifier.widthIn(max = 290.dp)
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(senderName, style = MaterialTheme.typography.labelSmall, color = if (isMe) JasmineGold else CeruleanBlue)
                            attachments.forEach { attEl ->
                                val att = attEl.jsonObject
                                val url = att["url"]?.jsonPrimitive?.contentOrNull.orEmpty()
                                val type = att["fileType"]?.jsonPrimitive?.contentOrNull ?: "file"
                                val fullUrl = if (url.startsWith("http")) url else "${apiClient.rootBaseUrl.trimEnd('/')}$url"
                                if (type == "audio") {
                                    Surface(
                                        onClick = {
                                            runCatching {
                                                activePlayer?.release()
                                                activePlayer = MediaPlayer().apply {
                                                    setDataSource(fullUrl)
                                                    prepareAsync()
                                                    setOnPreparedListener { start() }
                                                }
                                            }
                                        },
                                        shape = RoundedCornerShape(50),
                                        color = if (isMe) Color.White.copy(0.15f) else AliceBlue
                                    ) {
                                        Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Icon(Icons.Default.PlayArrow, contentDescription = null, tint = if (isMe) Color.White else PrussianBlue, modifier = Modifier.size(18.dp))
                                            Text("Voice Message", color = if (isMe) Color.White else PrussianBlue, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                } else if (type == "image") {
                                    AsyncImage(
                                        model = fullUrl,
                                        contentDescription = "Image",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxWidth().height(140.dp).clip(RoundedCornerShape(12.dp))
                                    )
                                } else {
                                    TextButton(onClick = {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(fullUrl)))
                                    }) {
                                        Text(att["originalName"]?.jsonPrimitive?.contentOrNull ?: "Attachment", color = if (isMe) Color.White else CeruleanBlue)
                                    }
                                }
                            }
                            if (text.isNotBlank()) {
                                Text(text, color = if (isMe) Color.White else PrussianBlue, style = MaterialTheme.typography.bodyMedium)
                            }
                            if (isMe && msgId.isNotBlank()) {
                                TextButton(
                                    onClick = { deleteConfirmId = msgId },
                                    contentPadding = PaddingValues(0.dp),
                                    modifier = Modifier.align(Alignment.End)
                                ) {
                                    Text("Delete", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(0.65f))
                                }
                            }
                        }
                    }
                }
            }
        }

        if (recordedVoiceFile != null) {
            Row(
                modifier = Modifier.fillMaxWidth().background(AliceBlue, RoundedCornerShape(14.dp)).padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                TextButton(onClick = {
                    runCatching {
                        activePlayer?.release()
                        activePlayer = MediaPlayer().apply {
                            setDataSource(recordedVoiceFile!!.absolutePath)
                            prepare()
                            start()
                        }
                    }
                }) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null)
                    Text("Preview Voice Note")
                }
                IconButton(onClick = {
                    recordedVoiceFile?.delete()
                    recordedVoiceFile = null
                }) { Icon(Icons.Default.Close, contentDescription = "Discard") }
            }
        }

        if (selectedAttachment != null) {
            Row(
                modifier = Modifier.fillMaxWidth().background(AliceBlue, RoundedCornerShape(14.dp)).padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Attached: ${selectedAttachment!!.first}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                IconButton(onClick = { selectedAttachment = null }) { Icon(Icons.Default.Close, contentDescription = "Remove") }
            }
        }

        Spacer(Modifier.height(8.dp))

        Surface(
            color = Color.White,
            shape = RoundedCornerShape(50),
            shadowElevation = 2.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = {
                    filePickerLauncher.launch(arrayOf("image/*", "application/pdf", "application/msword", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"))
                }) { Icon(Icons.Default.AttachFile, contentDescription = "Attach file", tint = TextMuted) }

                IconButton(onClick = {
                    if (isRecording) {
                        runCatching {
                            recorder?.stop()
                            recorder?.release()
                        }
                        recorder = null
                        isRecording = false
                    } else {
                        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                        if (!granted) {
                            micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        } else {
                            val outFile = File(context.cacheDir, "voice-${System.currentTimeMillis()}.m4a")
                            val rec = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context) else @Suppress("DEPRECATION") MediaRecorder()
                            runCatching {
                                rec.setAudioSource(MediaRecorder.AudioSource.MIC)
                                rec.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                                rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                                rec.setOutputFile(outFile.absolutePath)
                                rec.prepare()
                                rec.start()
                                recorder = rec
                                recordedVoiceFile = outFile
                                isRecording = true
                            }
                        }
                    }
                }) {
                    Icon(
                        if (isRecording) Icons.Default.Stop else Icons.Default.Mic,
                        contentDescription = "Voice Note",
                        tint = if (isRecording) RoseError else CeruleanBlue
                    )
                }

                TextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    placeholder = { Text(if (isRecording) "Recording..." else "Type a message...") },
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent
                    ),
                    modifier = Modifier.weight(1f),
                    singleLine = true
                )

                IconButton(
                    enabled = !isSending && (inputText.isNotBlank() || recordedVoiceFile != null || selectedAttachment != null),
                    modifier = Modifier.clip(CircleShape).background(PrussianBlue),
                    onClick = {
                        isSending = true
                        scope.launch {
                            var attachmentsElement: JsonArray = JsonArray(emptyList())
                            val vf = recordedVoiceFile
                            val att = selectedAttachment
                            if (vf != null && vf.exists()) {
                                apiClient.uploadMultipart("/class-chats/upload", "file", vf.name, vf.readBytes(), "audio/mp4")
                                    .onSuccess { raw ->
                                        val attObj = runCatching { apiClient.json.parseToJsonElement(raw).jsonObject["attachment"] }.getOrNull()
                                        if (attObj != null) attachmentsElement = JsonArray(listOf(attObj))
                                    }
                            } else if (att != null) {
                                apiClient.uploadMultipart("/class-chats/upload", "file", att.first, att.second, att.third)
                                    .onSuccess { raw ->
                                        val attObj = runCatching { apiClient.json.parseToJsonElement(raw).jsonObject["attachment"] }.getOrNull()
                                        if (attObj != null) attachmentsElement = JsonArray(listOf(attObj))
                                    }
                            }
                            val payload = buildJsonObject {
                                put("classId", classId)
                                put("message", inputText)
                                put("attachments", attachmentsElement)
                            }.toString()
                            apiClient.postJson("/class-chats/class", payload)
                                .onSuccess {
                                    inputText = ""
                                    recordedVoiceFile?.delete()
                                    recordedVoiceFile = null
                                    selectedAttachment = null
                                    fetchMessages()
                                }
                            isSending = false
                        }
                    }
                ) { Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send", tint = Color.White, modifier = Modifier.size(18.dp)) }
            }
        }
    }
}
