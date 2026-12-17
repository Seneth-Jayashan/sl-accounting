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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.slaccounting.shared.network.ApiClient
import com.slaccounting.shared.theme.CeruleanBlue
import com.slaccounting.shared.theme.EmeraldSuccess
import com.slaccounting.shared.theme.PrussianBlue
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*
import java.io.File

@Composable
fun StudentClassesScreen(apiClient: ApiClient) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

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
        Text("My Enrolled Classes", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = PrussianBlue)
        if (loading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else if (!errorMsg.isNullOrBlank()) {
            Text(errorMsg!!, color = MaterialTheme.colorScheme.error)
        } else if (enrollments.isEmpty()) {
            Text("No active enrollments found.", color = Color.Gray)
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(enrollments) { enr ->
                    val clsObj = enr["class"]?.jsonObject
                    val classId = clsObj?.get("_id")?.jsonPrimitive?.content.orEmpty()
                    val name = clsObj?.get("name")?.jsonPrimitive?.content ?: "Class"
                    val status = enr["paymentStatus"]?.jsonPrimitive?.content ?: "pending"
                    val promoVideoId = clsObj?.get("promoVideoId")?.jsonPrimitive?.contentOrNull

                    Card(
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = classId.isNotBlank()) {
                                selectedClassId = classId
                                selectedClassName = name
                            }
                    ) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text(name, fontWeight = FontWeight.Bold, color = PrussianBlue, modifier = Modifier.weight(1f))
                                AssistChip(
                                    onClick = {},
                                    label = { Text(status.uppercase()) }
                                )
                            }
                            if (!promoVideoId.isNullOrBlank()) {
                                TextButton(
                                    onClick = {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=$promoVideoId")))
                                    },
                                    contentPadding = PaddingValues(0.dp)
                                ) {
                                    Icon(Icons.Default.PlayCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Watch Class Intro Video")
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
                    map[k] = runCatching { v.jsonObject["status"]?.jsonPrimitive?.content }.getOrNull() ?: ""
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
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
            Text(className, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = PrussianBlue)
        }

        TabRow(selectedTabIndex = detailTab) {
            Tab(selected = detailTab == 0, onClick = { detailTab = 0 }, text = { Text("Recordings & Live") })
            Tab(selected = detailTab == 1, onClick = { detailTab = 1 }, text = { Text("Class Chat") })
            Tab(selected = detailTab == 2, onClick = { detailTab = 2 }, text = { Text("Updates") })
        }

        Spacer(Modifier.height(12.dp))

        when (detailTab) {
            0 -> {
                if (loading) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(sessions) { s ->
                            val sid = s["_id"]?.jsonPrimitive?.content.orEmpty()
                            val title = s["recordingTitle"]?.jsonPrimitive?.contentOrNull
                                ?: s["title"]?.jsonPrimitive?.contentOrNull
                                ?: "Session ${s["index"]?.jsonPrimitive?.contentOrNull ?: ""}"
                            val ytId = s["youtubeVideoId"]?.jsonPrimitive?.contentOrNull
                            val zoomUrl = s["zoomJoinUrl"]?.jsonPrimitive?.contentOrNull
                            val watchStatus = progressMap[sid] ?: "unwatched"

                            Card(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Text(title, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                        val (badgeText, badgeColor) = when (watchStatus) {
                                            "completed" -> "Watched ✓✓" to Color(0xFF2563EB)
                                            "started" -> "Started ✓" to CeruleanBlue
                                            else -> "Unwatched ○" to Color.Gray
                                        }
                                        Text(badgeText, color = badgeColor, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        if (!zoomUrl.isNullOrBlank()) {
                                            OutlinedButton(onClick = {
                                                scope.launch {
                                                    apiClient.postJson("/attendance/start", """{"sessionId":"$sid"}""")
                                                }
                                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(zoomUrl)))
                                            }) {
                                                Text("Join Zoom")
                                            }
                                        }
                                        if (!ytId.isNullOrBlank()) {
                                            Button(onClick = {
                                                scope.launch {
                                                    apiClient.postJson("/video-progress", """{"sessionId":"$sid","status":"started"}""")
                                                    loadClassData()
                                                }
                                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=$ytId")))
                                            }) {
                                                Text("Watch")
                                            }
                                            if (watchStatus != "completed") {
                                                TextButton(onClick = {
                                                    scope.launch {
                                                        apiClient.postJson("/video-progress", """{"sessionId":"$sid","status":"completed"}""")
                                                        loadClassData()
                                                    }
                                                }) {
                                                    Text("Mark Watched")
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
            1 -> ClassChatPanel(classId = classId, apiClient = apiClient)
            2 -> {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(announcements) { ann ->
                        val title = ann["title"]?.jsonPrimitive?.contentOrNull ?: "Announcement"
                        val body = ann["message"]?.jsonPrimitive?.contentOrNull ?: ann["content"]?.jsonPrimitive?.contentOrNull ?: ""
                        Card(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(14.dp)) {
                                Text(title, fontWeight = FontWeight.Bold, color = PrussianBlue)
                                if (body.isNotBlank()) Text(body, style = MaterialTheme.typography.bodySmall)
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

    // Voice Recording & Preview State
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
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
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
            dismissButton = {
                TextButton(onClick = { deleteConfirmId = null }) { Text("Cancel") }
            }
        )
    }

    Column(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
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
                        shape = RoundedCornerShape(16.dp),
                        tonalElevation = 1.dp,
                        modifier = Modifier.widthIn(max = 290.dp)
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(senderName, style = MaterialTheme.typography.labelSmall, color = if (isMe) Color.White.copy(0.75f) else CeruleanBlue)
                            attachments.forEach { attEl ->
                                val att = attEl.jsonObject
                                val url = att["url"]?.jsonPrimitive?.contentOrNull.orEmpty()
                                val type = att["fileType"]?.jsonPrimitive?.contentOrNull ?: "file"
                                val fullUrl = if (url.startsWith("http")) url else "${apiClient.rootBaseUrl.trimEnd('/')}$url"
                                if (type == "audio") {
                                    OutlinedButton(onClick = {
                                        runCatching {
                                            activePlayer?.release()
                                            activePlayer = MediaPlayer().apply {
                                                setDataSource(fullUrl)
                                                prepareAsync()
                                                setOnPreparedListener { start() }
                                            }
                                        }
                                    }) {
                                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Text("Play Voice Note", color = if (isMe) Color.White else PrussianBlue)
                                    }
                                } else {
                                    TextButton(onClick = {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(fullUrl)))
                                    }) {
                                        Text(att["originalName"]?.jsonPrimitive?.contentOrNull ?: "Attachment", color = if (isMe) Color.White else CeruleanBlue)
                                    }
                                }
                            }
                            if (text.isNotBlank()) {
                                Text(text, color = if (isMe) Color.White else Color.Black)
                            }
                            if (isMe && msgId.isNotBlank()) {
                                TextButton(
                                    onClick = { deleteConfirmId = msgId },
                                    contentPadding = PaddingValues(0.dp),
                                    modifier = Modifier.align(Alignment.End)
                                ) {
                                    Text("Delete", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(0.75f))
                                }
                            }
                        }
                    }
                }
            }
        }

        // Voice preview bar before sending
        if (recordedVoiceFile != null) {
            Row(
                modifier = Modifier.fillMaxWidth().background(Color(0xFFE2E8F0), RoundedCornerShape(12.dp)).padding(8.dp),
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
                }) {
                    Icon(Icons.Default.Close, contentDescription = "Discard")
                }
            }
        }

        if (selectedAttachment != null) {
            Row(
                modifier = Modifier.fillMaxWidth().background(Color(0xFFE2E8F0), RoundedCornerShape(12.dp)).padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Attached: ${selectedAttachment!!.first}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                IconButton(onClick = { selectedAttachment = null }) {
                    Icon(Icons.Default.Close, contentDescription = "Remove attachment")
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            IconButton(onClick = {
                filePickerLauncher.launch(arrayOf("image/*", "application/pdf", "application/msword", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"))
            }) {
                Icon(Icons.Default.AttachFile, contentDescription = "Attach file", tint = PrussianBlue)
            }
            IconButton(
                onClick = {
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
                }
            ) {
                Icon(
                    if (isRecording) Icons.Default.Stop else Icons.Default.Mic,
                    contentDescription = "Voice Note",
                    tint = if (isRecording) Color.Red else PrussianBlue
                )
            }

            OutlinedTextField(
                value = inputText,
                onValueChange = { inputText = it },
                placeholder = { Text("Message...") },
                modifier = Modifier.weight(1f),
                singleLine = true
            )

            IconButton(
                enabled = !isSending && (inputText.isNotBlank() || recordedVoiceFile != null || selectedAttachment != null),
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
            ) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send", tint = PrussianBlue)
            }
        }
    }
}
