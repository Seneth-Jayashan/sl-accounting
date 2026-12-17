package com.slaccounting.student.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.slaccounting.shared.network.ApiClient
import com.slaccounting.shared.theme.CeruleanBlue
import com.slaccounting.shared.theme.EmeraldSuccess
import com.slaccounting.shared.theme.PrussianBlue
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*

@Composable
fun StudentLessonPacksScreen(apiClient: ApiClient) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var packs by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var selectedPack by remember { mutableStateOf<JsonObject?>(null) }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        loading = true
        apiClient.getJson("/lesson-packs").onSuccess { raw ->
            val arr = runCatching { apiClient.json.parseToJsonElement(raw).jsonObject["data"]?.jsonArray }.getOrNull() ?: JsonArray(emptyList())
            packs = arr.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
        }
        loading = false
    }

    if (selectedPack != null) {
        val pack = selectedPack!!
        val title = pack["title"]?.jsonPrimitive?.contentOrNull ?: "Lesson Pack"
        val hasAccess = pack["hasAccess"]?.jsonPrimitive?.booleanOrNull == true || (pack["price"]?.jsonPrimitive?.intOrNull ?: 0) == 0
        val videos = pack["videos"]?.jsonArray ?: JsonArray(emptyList())
        val attachments = pack["attachments"]?.jsonArray ?: JsonArray(emptyList())

        Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { selectedPack = null }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = PrussianBlue)
            }

            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item { Text("Videos (${videos.size})", fontWeight = FontWeight.Bold, color = PrussianBlue) }
                items(videos.toList()) { vidEl ->
                    val vid = vidEl.jsonObject
                    val vTitle = vid["title"]?.jsonPrimitive?.contentOrNull ?: "Video"
                    val ytId = vid["youtubeId"]?.jsonPrimitive?.contentOrNull
                    val vidId = vid["_id"]?.jsonPrimitive?.contentOrNull ?: ytId.orEmpty()
                    Card(shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(vTitle, modifier = Modifier.weight(1f), fontWeight = FontWeight.Medium)
                            if (hasAccess && !ytId.isNullOrBlank()) {
                                Button(onClick = {
                                    scope.launch {
                                        apiClient.postJson("/video-progress", """{"videoId":"$vidId","status":"completed"}""")
                                    }
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=$ytId")))
                                }) {
                                    Icon(Icons.Default.PlayCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Watch")
                                }
                            } else {
                                Icon(Icons.Default.Lock, contentDescription = "Locked", tint = Color.Gray)
                            }
                        }
                    }
                }

                if (attachments.isNotEmpty()) {
                    item {
                        Spacer(Modifier.height(6.dp))
                        Text("Study Materials & Attachments", fontWeight = FontWeight.Bold, color = PrussianBlue)
                    }
                    items(attachments.toList()) { attEl ->
                        val att = attEl.jsonObject
                        val name = att["name"]?.jsonPrimitive?.contentOrNull ?: "Document"
                        val fileUrl = att["fileUrl"]?.jsonPrimitive?.contentOrNull.orEmpty()
                        Card(shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(name, modifier = Modifier.weight(1f))
                                if (hasAccess && fileUrl.isNotBlank()) {
                                    TextButton(onClick = {
                                        val fullUrl = if (fileUrl.startsWith("http")) fileUrl else "${apiClient.rootBaseUrl.trimEnd('/')}$fileUrl"
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(fullUrl)))
                                    }) {
                                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Download", color = CeruleanBlue)
                                    }
                                } else {
                                    Text("Locked", color = Color.Gray, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
            }
        }
        return
    }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Lesson Packs", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = PrussianBlue)
        if (loading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(packs) { pack ->
                    val title = pack["title"]?.jsonPrimitive?.contentOrNull ?: "Lesson Pack"
                    val price = pack["price"]?.jsonPrimitive?.intOrNull ?: 0
                    val hasAccess = pack["hasAccess"]?.jsonPrimitive?.booleanOrNull == true || price == 0
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth().clickable { selectedPack = pack }
                    ) {
                        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(title, fontWeight = FontWeight.Bold, color = PrussianBlue)
                                Text(if (price == 0) "Free" else "LKR $price", style = MaterialTheme.typography.bodySmall)
                            }
                            Text(
                                if (hasAccess) "UNLOCKED" else "LOCKED",
                                color = if (hasAccess) EmeraldSuccess else Color.Gray,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

