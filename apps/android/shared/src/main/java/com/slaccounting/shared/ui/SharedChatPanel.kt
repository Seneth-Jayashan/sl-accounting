package com.slaccounting.shared.ui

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
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*
import java.io.File

@Composable
fun SharedClassChatPanel(classId: String, apiClient: ApiClient) {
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

