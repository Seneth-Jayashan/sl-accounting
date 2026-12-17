package com.slaccounting.desktop.shared.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.slaccounting.desktop.shared.network.DesktopApiClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import java.awt.Desktop
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.URI
import javax.sound.sampled.*
import javax.swing.JFileChooser

fun openUrlInBrowser(url: String) {
    runCatching {
        if (Desktop.isDesktopSupported()) {
            Desktop.getDesktop().browse(URI(url))
        }
    }
}

class DesktopAudioRecorder {
    private var line: TargetDataLine? = null
    private var out: ByteArrayOutputStream? = null
    @Volatile private var recording = false
    private val format = AudioFormat(16000f, 16, 1, true, false)

    fun start(): Boolean {
        return runCatching {
            val info = DataLine.Info(TargetDataLine::class.java, format)
            val dataLine = AudioSystem.getLine(info) as TargetDataLine
            dataLine.open(format)
            dataLine.start()
            line = dataLine
            out = ByteArrayOutputStream()
            recording = true
            Thread {
                val buf = ByteArray(4096)
                while (recording) {
                    val read = dataLine.read(buf, 0, buf.size)
                    if (read > 0) out?.write(buf, 0, read)
                }
            }.start()
            true
        }.getOrDefault(false)
    }

    fun stopToWavFile(): File? {
        recording = false
        runCatching {
            line?.stop()
            line?.close()
        }
        val pcm = out?.toByteArray() ?: return null
        if (pcm.isEmpty()) return null
        val file = File(System.getProperty("java.io.tmpdir"), "voice-${System.currentTimeMillis()}.wav")
        val bais = pcm.inputStream()
        val ais = AudioInputStream(bais, format, (pcm.size / format.frameSize).toLong())
        AudioSystem.write(ais, AudioFileFormat.Type.WAVE, file)
        return file
    }
}

@Composable
fun DesktopClassChatPanel(classId: String, apiClient: DesktopApiClient) {
    val scope = rememberCoroutineScope()
    val myUserId = apiClient.tokenStore.currentUser?.id.orEmpty()
    var messages by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var inputText by remember { mutableStateOf("") }
    var isSending by remember { mutableStateOf(false) }
    var deleteConfirmId by remember { mutableStateOf<String?>(null) }

    val recorder = remember { DesktopAudioRecorder() }
    var isRecording by remember { mutableStateOf(false) }
    var recordedFile by remember { mutableStateOf<File?>(null) }
    var attachedFile by remember { mutableStateOf<File?>(null) }

    fun loadMessages() {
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
            loadMessages()
            delay(5000)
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
        LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(messages) { msg ->
                val msgId = msg["_id"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val senderId = msg["sender"]?.jsonPrimitive?.contentOrNull
                    ?: msg["sender"]?.jsonObject?.get("_id")?.jsonPrimitive?.contentOrNull
                    ?: ""
                val senderName = msg["senderName"]?.jsonPrimitive?.contentOrNull ?: "Member"
                val text = msg["message"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val attachments = msg["attachments"]?.jsonArray ?: JsonArray(emptyList())
                val isMe = senderId == myUserId

                Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = if (isMe) Alignment.End else Alignment.Start) {
                    Surface(
                        color = if (isMe) PrussianBlue else Color.White,
                        shape = RoundedCornerShape(14.dp),
                        tonalElevation = 1.dp,
                        modifier = Modifier.widthIn(max = 420.dp)
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(senderName, style = MaterialTheme.typography.labelSmall, color = if (isMe) Color.White.copy(0.75f) else Color(0xFF1E6B9E))
                            attachments.forEach { attEl ->
                                val att = attEl.jsonObject
                                val url = att["url"]?.jsonPrimitive?.contentOrNull.orEmpty()
                                val type = att["fileType"]?.jsonPrimitive?.contentOrNull ?: "file"
                                val fullUrl = if (url.startsWith("http")) url else "${apiClient.rootBaseUrl.trimEnd('/')}$url"
                                TextButton(onClick = { openUrlInBrowser(fullUrl) }) {
                                    Text(
                                        if (type == "audio") "Play Voice Message" else (att["originalName"]?.jsonPrimitive?.contentOrNull ?: "Attachment"),
                                        color = if (isMe) Color.White else Color(0xFF1E6B9E)
                                    )
                                }
                            }
                            if (text.isNotBlank()) Text(text, color = if (isMe) Color.White else Color.Black)
                            if (isMe && msgId.isNotBlank()) {
                                TextButton(onClick = { deleteConfirmId = msgId }, modifier = Modifier.align(Alignment.End)) {
                                    Text("Delete", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(0.75f))
                                }
                            }
                        }
                    }
                }
            }
        }

        if (recordedFile != null) {
            Row(
                modifier = Modifier.fillMaxWidth().background(Color(0xFFE2E8F0), RoundedCornerShape(12.dp)).padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                TextButton(onClick = {
                    scope.launch(Dispatchers.IO) {
                        runCatching {
                            val clip = AudioSystem.getClip()
                            clip.open(AudioSystem.getAudioInputStream(recordedFile))
                            clip.start()
                        }
                    }
                }) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null)
                    Text("Preview Voice Note")
                }
                IconButton(onClick = {
                    recordedFile?.delete()
                    recordedFile = null
                }) { Icon(Icons.Default.Close, contentDescription = "Discard") }
            }
        }

        if (attachedFile != null) {
            Row(
                modifier = Modifier.fillMaxWidth().background(Color(0xFFE2E8F0), RoundedCornerShape(12.dp)).padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Attached: ${attachedFile!!.name}", style = MaterialTheme.typography.bodySmall)
                IconButton(onClick = { attachedFile = null }) { Icon(Icons.Default.Close, contentDescription = "Remove") }
            }
        }

        Spacer(Modifier.height(8.dp))

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IconButton(onClick = {
                scope.launch {
                    val chosen = withContext(Dispatchers.IO) {
                        val fc = JFileChooser()
                        if (fc.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) fc.selectedFile else null
                    }
                    if (chosen != null) attachedFile = chosen
                }
            }) { Icon(Icons.Default.AttachFile, contentDescription = "Attach file", tint = PrussianBlue) }

            IconButton(onClick = {
                if (isRecording) {
                    recordedFile = recorder.stopToWavFile()
                    isRecording = false
                } else {
                    if (recorder.start()) {
                        recordedFile = null
                        isRecording = true
                    }
                }
            }) {
                Icon(
                    if (isRecording) Icons.Default.Stop else Icons.Default.Mic,
                    contentDescription = "Voice Note",
                    tint = if (isRecording) Color.Red else PrussianBlue
                )
            }

            OutlinedTextField(
                value = inputText,
                onValueChange = { inputText = it },
                placeholder = { Text("Type a message...") },
                modifier = Modifier.weight(1f),
                singleLine = true
            )

            IconButton(
                enabled = !isSending && (inputText.isNotBlank() || recordedFile != null || attachedFile != null),
                onClick = {
                    isSending = true
                    scope.launch {
                        var attachmentsElement: JsonArray = JsonArray(emptyList())
                        val vf = recordedFile
                        val af = attachedFile
                        if (vf != null && vf.exists()) {
                            val bytes = withContext(Dispatchers.IO) { vf.readBytes() }
                            apiClient.uploadMultipart("/class-chats/upload", "file", vf.name, bytes, "audio/wav")
                                .onSuccess { raw ->
                                    val attObj = runCatching { apiClient.json.parseToJsonElement(raw).jsonObject["attachment"] }.getOrNull()
                                    if (attObj != null) attachmentsElement = JsonArray(listOf(attObj))
                                }
                        } else if (af != null && af.exists()) {
                            val bytes = withContext(Dispatchers.IO) { af.readBytes() }
                            val mime = if (af.name.endsWith(".pdf", true)) "application/pdf" else "image/jpeg"
                            apiClient.uploadMultipart("/class-chats/upload", "file", af.name, bytes, mime)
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
                                recordedFile?.delete()
                                recordedFile = null
                                attachedFile = null
                                loadMessages()
                            }
                        isSending = false
                    }
                }
            ) { Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send", tint = PrussianBlue) }
        }
    }
}
