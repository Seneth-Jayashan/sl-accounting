package com.slaccounting.student.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.slaccounting.shared.network.ApiClient
import com.slaccounting.shared.theme.*
import com.slaccounting.shared.ui.*
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*

@Composable
fun StudentLessonPacksScreen(apiClient: ApiClient) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var packs by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var selectedPack by remember { mutableStateOf<JsonObject?>(null) }
    var filterMode by remember { mutableStateOf(0) } // 0: All, 1: Unlocked, 2: Locked
    var search by remember { mutableStateOf("") }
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
                IconButton(onClick = { selectedPack = null }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = PrussianBlue) }
                Text(title, style = MaterialTheme.typography.titleMedium, color = PrussianBlue, modifier = Modifier.weight(1f))
            }

            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item { Text("Videos (${videos.size})", style = MaterialTheme.typography.titleMedium, color = PrussianBlue) }
                items(videos.toList().mapIndexed { idx, el -> idx to el.jsonObject }) { (idx, vid) ->
                    val vTitle = vid["title"]?.jsonPrimitive?.contentOrNull ?: "Lesson ${idx + 1}"
                    val ytId = vid["youtubeId"]?.jsonPrimitive?.contentOrNull
                    val vidId = vid["_id"]?.jsonPrimitive?.contentOrNull ?: ytId.orEmpty()
                    ModernCard {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            Column(Modifier.weight(1f)) {
                                Text("${idx + 1}. $vTitle", fontWeight = FontWeight.SemiBold, color = PrussianBlue)
                            }
                            if (hasAccess && !ytId.isNullOrBlank()) {
                                Button(
                                    onClick = {
                                        scope.launch { apiClient.postJson("/video-progress", """{"videoId":"$vidId","status":"completed"}""") }
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=$ytId")))
                                    },
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(Icons.Default.PlayCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Watch")
                                }
                            } else {
                                StatusPill("LOCKED", SurfaceBg, TextMuted, Icons.Default.Lock)
                            }
                        }
                    }
                }

                if (attachments.isNotEmpty()) {
                    item {
                        Spacer(Modifier.height(6.dp))
                        Text("Study Materials & Attachments", style = MaterialTheme.typography.titleMedium, color = PrussianBlue)
                    }
                    items(attachments.toList()) { attEl ->
                        val att = attEl.jsonObject
                        val name = att["name"]?.jsonPrimitive?.contentOrNull ?: "Document"
                        val fileUrl = att["fileUrl"]?.jsonPrimitive?.contentOrNull.orEmpty()
                        ModernCard {
                            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(name, modifier = Modifier.weight(1f), fontWeight = FontWeight.Medium, color = PrussianBlue)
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
                                    StatusPill("LOCKED", SurfaceBg, TextMuted, Icons.Default.Lock)
                                }
                            }
                        }
                    }
                }
            }
        }
        return
    }

    val filtered = packs.filter { p ->
        val price = p["price"]?.jsonPrimitive?.intOrNull ?: 0
        val unlocked = p["hasAccess"]?.jsonPrimitive?.booleanOrNull == true || price == 0
        val matchesTab = when (filterMode) {
            1 -> unlocked
            2 -> !unlocked
            else -> true
        }
        val title = p["title"]?.jsonPrimitive?.contentOrNull.orEmpty()
        matchesTab && (search.isBlank() || title.contains(search.trim(), ignoreCase = true))
    }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ModernHeroBanner(
            badge = "Revision Archives",
            title = "Lesson Packs",
            subtitle = "${packs.size} total packs • Video bundles & downloadable PDF/Word notes"
        )

        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            placeholder = { Text("Search lesson packs...") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = filterMode == 0, onClick = { filterMode = 0 }, label = { Text("All (${packs.size})") })
            FilterChip(selected = filterMode == 1, onClick = { filterMode = 1 }, label = { Text("Unlocked") })
            FilterChip(selected = filterMode == 2, onClick = { filterMode = 2 }, label = { Text("Locked") })
        }

        if (loading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else if (filtered.isEmpty()) {
            EmptyStateView(Icons.Default.VideoLibrary, "No Lesson Packs", "Try adjusting your search or filter.")
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(filtered) { pack ->
                    val title = pack["title"]?.jsonPrimitive?.contentOrNull ?: "Lesson Pack"
                    val price = pack["price"]?.jsonPrimitive?.intOrNull ?: 0
                    val hasAccess = pack["hasAccess"]?.jsonPrimitive?.booleanOrNull == true || price == 0
                    val cover = pack["coverImage"]?.jsonPrimitive?.contentOrNull
                    val firstYt = pack["videos"]?.jsonArray?.firstOrNull()?.jsonObject?.get("youtubeId")?.jsonPrimitive?.contentOrNull
                    val thumbUrl = when {
                        !cover.isNullOrBlank() -> if (cover.startsWith("http")) cover else "${apiClient.rootBaseUrl.trimEnd('/')}/${cover.trimStart('/')}"
                        !firstYt.isNullOrBlank() -> "https://img.youtube.com/vi/$firstYt/hqdefault.jpg"
                        else -> null
                    }
                    val vidCount = pack["videos"]?.jsonArray?.size ?: 0
                    val attCount = pack["attachments"]?.jsonArray?.size ?: 0

                    ModernCard(onClick = { selectedPack = pack }) {
                        if (thumbUrl != null) {
                            Box(modifier = Modifier.fillMaxWidth().height(150.dp)) {
                                AsyncImage(
                                    model = thumbUrl,
                                    contentDescription = title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                Box(modifier = Modifier.padding(10.dp).align(Alignment.TopEnd)) {
                                    StatusPill(
                                        text = if (hasAccess) "UNLOCKED" else "LKR $price",
                                        bgColor = if (hasAccess) EmeraldSuccess else PrussianBlue,
                                        textColor = Color.White
                                    )
                                }
                            }
                        }
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(title, style = MaterialTheme.typography.titleMedium, color = PrussianBlue)
                            Text("$vidCount Videos • $attCount Study Files", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                        }
                    }
                }
            }
        }
    }
}
