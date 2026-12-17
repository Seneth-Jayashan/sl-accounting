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
            1 -> SharedClassChatPanel(classId = classId, apiClient = apiClient)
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
