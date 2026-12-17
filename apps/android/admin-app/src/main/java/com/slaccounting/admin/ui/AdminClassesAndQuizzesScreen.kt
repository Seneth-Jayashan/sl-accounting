package com.slaccounting.admin.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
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
fun AdminClassesAndQuizzesScreen(apiClient: ApiClient, isQuizzes: Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var itemsList by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var batches by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var search by remember { mutableStateOf("") }
    var filterChip by remember { mutableStateOf("All") }
    var loading by remember { mutableStateOf(true) }
    var feedback by remember { mutableStateOf<Pair<String, Boolean>?>(null) }

    // Promo Video Dialog State
    var promoTargetId by remember { mutableStateOf<String?>(null) }
    var promoUrlInput by remember { mutableStateOf("") }

    // Create Class Dialog
    var showCreateClass by remember { mutableStateOf(false) }

    // Open Class Community Chat
    var chatClass by remember { mutableStateOf<Pair<String, String>?>(null) }

    // Quiz Analytics Dialog
    var analyticsText by remember { mutableStateOf<String?>(null) }

    fun load() {
        scope.launch {
            loading = true
            if (isQuizzes) {
                apiClient.getJson("/quizzes/all").onSuccess { raw ->
                    val arr = runCatching { apiClient.json.parseToJsonElement(raw).jsonObject["data"]?.jsonArray }.getOrNull() ?: JsonArray(emptyList())
                    itemsList = arr.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
                }.onFailure { feedback = (it.message ?: "Failed to load quizzes") to true }
            } else {
                apiClient.getJson("/classes").onSuccess { raw ->
                    val arr = runCatching {
                        val el = apiClient.json.parseToJsonElement(raw)
                        if (el is JsonArray) el else el.jsonObject["classes"]?.jsonArray ?: el.jsonObject["data"]?.jsonArray ?: JsonArray(emptyList())
                    }.getOrElse { JsonArray(emptyList()) }
                    itemsList = arr.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
                }.onFailure { feedback = (it.message ?: "Failed to load classes") to true }
                apiClient.getJson("/batches/public").onSuccess { raw ->
                    val arr = runCatching {
                        val el = apiClient.json.parseToJsonElement(raw)
                        if (el is JsonArray) el else el.jsonObject["batches"]?.jsonArray ?: el.jsonObject["data"]?.jsonArray ?: JsonArray(emptyList())
                    }.getOrElse { JsonArray(emptyList()) }
                    batches = arr.mapNotNull {
                        val o = runCatching { it.jsonObject }.getOrNull() ?: return@mapNotNull null
                        val id = o["_id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                        id to (o["name"]?.jsonPrimitive?.contentOrNull ?: "Batch")
                    }
                }
            }
            loading = false
        }
    }

    LaunchedEffect(isQuizzes) {
        search = ""
        filterChip = "All"
        chatClass = null
        load()
    }

    val wordPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                if (bytes != null) {
                    apiClient.uploadMultipart(
                        path = "/quizzes/import-word",
                        fieldName = "file",
                        fileName = "quiz-import-${System.currentTimeMillis()}.docx",
                        bytes = bytes,
                        mimeType = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                    ).onSuccess {
                        feedback = "Word quiz imported as Draft! You can now toggle Public Exam & Publish." to false
                        load()
                    }.onFailure { err ->
                        feedback = (err.message ?: "Import failed") to true
                    }
                }
            }
        }
    }

    if (chatClass != null) {
        Column(modifier = Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { chatClass = null }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = PrussianBlue) }
                Column {
                    Text(chatClass!!.second, fontWeight = FontWeight.Bold, color = PrussianBlue)
                    Text("Class Community Chat (Voice & Files)", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                }
            }
            SharedClassChatPanel(classId = chatClass!!.first, apiClient = apiClient)
        }
        return
    }

    if (promoTargetId != null) {
        AlertDialog(
            onDismissRequest = { promoTargetId = null },
            title = { Text("Update About-Class YouTube Video", fontWeight = FontWeight.Bold, color = PrussianBlue) },
            text = {
                OutlinedTextField(
                    value = promoUrlInput,
                    onValueChange = { promoUrlInput = it },
                    label = { Text("YouTube Video URL") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    val cid = promoTargetId!!
                    val u = promoUrlInput.trim()
                    promoTargetId = null
                    scope.launch {
                        val body = buildJsonObject { put("promoVideoUrl", u) }.toString()
                        apiClient.patchJson("/classes/$cid", body)
                            .onSuccess {
                                feedback = "Promo YouTube video saved!" to false
                                load()
                            }
                            .onFailure { feedback = (it.message ?: "Save failed") to true }
                    }
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { promoTargetId = null }) { Text("Cancel") } }
        )
    }

    if (showCreateClass) {
        var name by remember { mutableStateOf("") }
        var desc by remember { mutableStateOf("") }
        var price by remember { mutableStateOf("2500") }
        var type by remember { mutableStateOf("theory") }
        var batchId by remember { mutableStateOf(batches.firstOrNull()?.first.orEmpty()) }
        var promo by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { showCreateClass = false },
            title = { Text("Create New Class", fontWeight = FontWeight.Bold, color = PrussianBlue) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Class Name") }, singleLine = true)
                    OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Description") }, singleLine = true)
                    OutlinedTextField(value = price, onValueChange = { price = it }, label = { Text("Monthly Fee (LKR)") }, singleLine = true)
                    OutlinedTextField(value = promo, onValueChange = { promo = it }, label = { Text("Promo YouTube URL (Optional)") }, singleLine = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("theory", "revision", "paper").forEach { t ->
                            FilterChip(selected = type == t, onClick = { type = t }, label = { Text(t.uppercase()) })
                        }
                    }
                    if (batches.isNotEmpty()) {
                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            batches.forEach { (bid, bname) ->
                                FilterChip(selected = batchId == bid, onClick = { batchId = bid }, label = { Text(bname) })
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = name.isNotBlank(),
                    onClick = {
                        showCreateClass = false
                        scope.launch {
                            val body = buildJsonObject {
                                put("name", name.trim())
                                put("description", desc.trim())
                                put("price", price.toDoubleOrNull() ?: 0.0)
                                put("type", type)
                                if (batchId.isNotBlank()) put("batch", batchId)
                                if (promo.isNotBlank()) put("promoVideoUrl", promo.trim())
                                put("isPublished", true)
                            }.toString()
                            apiClient.postJson("/classes", body)
                                .onSuccess {
                                    feedback = "Class created!" to false
                                    load()
                                }
                                .onFailure { feedback = (it.message ?: "Create failed") to true }
                        }
                    }
                ) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showCreateClass = false }) { Text("Cancel") } }
        )
    }

    if (analyticsText != null) {
        AlertDialog(
            onDismissRequest = { analyticsText = null },
            title = { Text("Quiz Analytics", fontWeight = FontWeight.Bold, color = PrussianBlue) },
            text = { Text(analyticsText!!) },
            confirmButton = { Button(onClick = { analyticsText = null }) { Text("Close") } }
        )
    }

    val filtered = itemsList.filter { obj ->
        val matchesSearch = search.isBlank() || obj.toString().contains(search.trim(), ignoreCase = true)
        val matchesFilter = if (isQuizzes) {
            val pub = obj["isPublished"]?.jsonPrimitive?.booleanOrNull == true
            val isPublic = obj["isPublic"]?.jsonPrimitive?.booleanOrNull == true
            when (filterChip) {
                "Published" -> pub
                "Draft" -> !pub
                "Public Exam" -> isPublic
                else -> true
            }
        } else {
            val t = obj["type"]?.jsonPrimitive?.contentOrNull.orEmpty()
            filterChip == "All" || t.equals(filterChip, ignoreCase = true)
        }
        matchesSearch && matchesFilter
    }

    Column(modifier = Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ModernHeroBanner(
            badge = if (isQuizzes) "ASSESSMENT BUILDER" else "CLASS MANAGEMENT",
            title = if (isQuizzes) "Quizzes & Word Import" else "Classes & Promo Videos",
            subtitle = if (isQuizzes) "Import .docx Word exams, toggle Public Exam access, publish & inspect scores." else "Manage class visibility, YouTube promo videos & community voice chat."
        )

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                placeholder = { Text(if (isQuizzes) "Search quizzes..." else "Search classes...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    if (search.isNotEmpty()) IconButton(onClick = { search = "" }) { Icon(Icons.Default.Close, contentDescription = "Clear") }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1f)
            )
            if (isQuizzes) {
                Button(
                    onClick = { wordPickerLauncher.launch(arrayOf("application/vnd.openxmlformats-officedocument.wordprocessingml.document")) },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.height(54.dp)
                ) {
                    Icon(Icons.Default.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Word")
                }
            } else {
                Button(
                    onClick = { showCreateClass = true },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.height(54.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("New")
                }
            }
        }

        val chips = if (isQuizzes) listOf("All", "Published", "Draft", "Public Exam") else listOf("All", "Theory", "Revision", "Paper")
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            chips.forEach { c ->
                FilterChip(selected = filterChip == c, onClick = { filterChip = c }, label = { Text(c) })
            }
        }

        feedback?.let { (msg, isErr) -> FeedbackBanner(message = msg, isError = isErr) }

        if (loading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else if (filtered.isEmpty()) {
            EmptyStateView(
                icon = if (isQuizzes) Icons.Default.Quiz else Icons.Default.School,
                title = "Nothing Found",
                subtitle = "No records match this search or filter."
            )
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(filtered) { obj ->
                    val id = obj["_id"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    if (isQuizzes) {
                        val title = obj["title"]?.jsonPrimitive?.contentOrNull ?: "Quiz"
                        val published = obj["isPublished"]?.jsonPrimitive?.booleanOrNull == true
                        val isPublic = obj["isPublic"]?.jsonPrimitive?.booleanOrNull == true
                        val qCount = obj["questions"]?.jsonArray?.size ?: 0
                        val dur = obj["duration"]?.jsonPrimitive?.intOrNull ?: 30

                        ModernCard(modifier = Modifier.fillMaxWidth()) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text(title, fontWeight = FontWeight.Bold, color = PrussianBlue, modifier = Modifier.weight(1f))
                                StatusPill(
                                    text = if (published) "PUBLISHED" else "DRAFT",
                                    bgColor = if (published) EmeraldSuccess.copy(alpha = 0.12f) else AmberWarn.copy(alpha = 0.14f),
                                    textColor = if (published) EmeraldSuccess else AmberWarn
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                StatusPill(text = "$qCount Questions • ${dur}m")
                                if (isPublic) {
                                    StatusPill(text = "PUBLIC EXAM", bgColor = JasmineGold.copy(alpha = 0.25f), textColor = PrussianBlue)
                                }
                            }
                            if (id.isNotBlank()) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onClick = {
                                        scope.launch {
                                            apiClient.patchJson("/quizzes/$id/publish", "{}").onSuccess { load() }
                                        }
                                    }, shape = RoundedCornerShape(10.dp)) { Text(if (published) "Unpublish" else "Publish") }
                                    OutlinedButton(onClick = {
                                        scope.launch {
                                            val body = buildJsonObject { put("isPublic", !isPublic) }.toString()
                                            apiClient.putJson("/quizzes/$id", body).onSuccess { load() }
                                        }
                                    }, shape = RoundedCornerShape(10.dp)) { Text(if (isPublic) "Make Private" else "Make Public") }
                                    IconButton(onClick = {
                                        scope.launch {
                                            apiClient.getJson("/submissions/quiz/$id/analytics").onSuccess { raw ->
                                                analyticsText = raw.take(600)
                                            }.onFailure { analyticsText = it.message ?: "Analytics unavailable" }
                                        }
                                    }) { Icon(Icons.Default.Analytics, contentDescription = "Analytics", tint = CeruleanBlue) }
                                }
                            }
                        }
                    } else {
                        val name = obj["name"]?.jsonPrimitive?.contentOrNull ?: "Class"
                        val promo = obj["promoVideoUrl"]?.jsonPrimitive?.contentOrNull.orEmpty()
                        val price = obj["price"]?.jsonPrimitive?.contentOrNull ?: "0"
                        val cover = obj["coverImage"]?.jsonPrimitive?.contentOrNull
                        val fullCover = if (!cover.isNullOrBlank()) "${apiClient.rootBaseUrl.trimEnd('/')}/${cover.trimStart('/')}" else null

                        ModernCard(modifier = Modifier.fillMaxWidth()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(110.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Brush.linearGradient(listOf(PrussianBlue, CeruleanBlue)))
                            ) {
                                if (fullCover != null) {
                                    AsyncImage(model = fullCover, contentDescription = name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                }
                                Box(modifier = Modifier.align(Alignment.BottomStart).padding(10.dp)) {
                                    StatusPill(text = "LKR $price", bgColor = Color.Black.copy(alpha = 0.65f), textColor = Color.White)
                                }
                            }
                            Text(name, fontWeight = FontWeight.Bold, color = PrussianBlue)
                            Text(if (promo.isNotBlank()) "YouTube Promo Video Linked" else "No Promo Video Set", style = MaterialTheme.typography.bodySmall, color = if (promo.isNotBlank()) EmeraldSuccess else TextMuted)
                            if (id.isNotBlank()) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onClick = { chatClass = id to name }, shape = RoundedCornerShape(10.dp)) {
                                        Icon(Icons.Default.Chat, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Chat")
                                    }
                                    OutlinedButton(onClick = {
                                        promoTargetId = id
                                        promoUrlInput = promo
                                    }, shape = RoundedCornerShape(10.dp)) { Text("Promo Video") }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
