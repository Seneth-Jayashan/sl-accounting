package com.slaccounting.admin.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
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
fun AdminStudentsAndEnrollmentsScreen(apiClient: ApiClient) {
    val scope = rememberCoroutineScope()
    var enrollments by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var search by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var grantTargetId by remember { mutableStateOf<String?>(null) }
    var grantMonth by remember { mutableStateOf("2026-12") }
    var grantNote by remember { mutableStateOf("") }
    var statusFeedback by remember { mutableStateOf<String?>(null) }

    fun loadEnrollments() {
        scope.launch {
            loading = true
            apiClient.getJson("/enrollments").onSuccess { raw ->
                val arr = runCatching {
                    val el = apiClient.json.parseToJsonElement(raw)
                    if (el is JsonArray) el else el.jsonObject["enrollments"]?.jsonArray ?: JsonArray(emptyList())
                }.getOrElse { JsonArray(emptyList()) }
                enrollments = arr.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
            }
            loading = false
        }
    }

    LaunchedEffect(Unit) { loadEnrollments() }

    if (grantTargetId != null) {
        AlertDialog(
            onDismissRequest = { grantTargetId = null },
            title = { Text("Grant Month Access", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = grantMonth,
                        onValueChange = { grantMonth = it },
                        label = { Text("Month (YYYY-MM)") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = grantNote,
                        onValueChange = { grantNote = it },
                        label = { Text("Note (Optional)") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    val eid = grantTargetId!!
                    val m = grantMonth.trim()
                    val n = grantNote.trim()
                    grantTargetId = null
                    scope.launch {
                        val body = buildJsonObject {
                            put("months", JsonArray(listOf(JsonPrimitive(m))))
                            put("note", n)
                        }.toString()
                        apiClient.postJson("/enrollments/$eid/grant-access", body)
                            .onSuccess {
                                statusFeedback = "Granted access for $m"
                                loadEnrollments()
                            }
                            .onFailure { statusFeedback = it.message }
                    }
                }) { Text("Grant") }
            },
            dismissButton = {
                TextButton(onClick = { grantTargetId = null }) { Text("Cancel") }
            }
        )
    }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Students & Enrollments", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = PrussianBlue)

        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            label = { Text("Search student or class...") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        if (!statusFeedback.isNullOrBlank()) {
            Text(statusFeedback!!, color = CeruleanBlue, style = MaterialTheme.typography.bodySmall)
        }

        val filtered = enrollments.filter { enr ->
            if (search.isBlank()) true
            else enr.toString().contains(search.trim(), ignoreCase = true)
        }

        if (loading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(filtered) { enr ->
                    val eid = enr["_id"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    val stObj = enr["student"]?.jsonObject
                    val studentName = "${stObj?.get("firstName")?.jsonPrimitive?.contentOrNull.orEmpty()} ${stObj?.get("lastName")?.jsonPrimitive?.contentOrNull.orEmpty()}".trim().ifEmpty { stObj?.get("email")?.jsonPrimitive?.contentOrNull ?: "Student" }
                    val className = enr["class"]?.jsonObject?.get("name")?.jsonPrimitive?.contentOrNull
                        ?: enr["lessonPack"]?.jsonObject?.get("title")?.jsonPrimitive?.contentOrNull
                        ?: "Enrollment"
                    val status = enr["paymentStatus"]?.jsonPrimitive?.contentOrNull ?: "unpaid"

                    Card(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(studentName, fontWeight = FontWeight.Bold, color = PrussianBlue)
                                Text(
                                    status.uppercase(),
                                    color = if (status == "paid") EmeraldSuccess else Color(0xFFD97706),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text(className, style = MaterialTheme.typography.bodySmall)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (status != "paid" && eid.isNotBlank()) {
                                    Button(onClick = {
                                        scope.launch {
                                            apiClient.putJson("/enrollments/$eid", """{"paymentStatus":"paid","isActive":true}""")
                                                .onSuccess { loadEnrollments() }
                                        }
                                    }) { Text("Mark Paid") }
                                }
                                if (eid.isNotBlank()) {
                                    OutlinedButton(onClick = {
                                        grantTargetId = eid
                                        grantNote = ""
                                    }) { Text("Grant Month") }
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
fun AdminPaymentsAndSupportScreen(apiClient: ApiClient) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val adminId = apiClient.tokenStore.currentUser?.id.orEmpty()
    var subTab by remember { mutableStateOf(0) } // 0: Payments, 1: Packs, 2: Essays, 3: Tutes, 4: Tickets
    var list by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var feedback by remember { mutableStateOf<String?>(null) }

    // Grade Essay Dialog
    var gradeTargetId by remember { mutableStateOf<String?>(null) }
    var gradeMarks by remember { mutableStateOf("") }
    var gradeFeedback by remember { mutableStateOf("") }

    // Lesson Pack Upload
    var uploadPackId by remember { mutableStateOf<String?>(null) }

    // Ticket Chat
    var openTicket by remember { mutableStateOf<JsonObject?>(null) }
    var ticketChats by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var replyText by remember { mutableStateOf("") }

    fun load() {
        scope.launch {
            loading = true
            list = emptyList()
            when (subTab) {
                0 -> apiClient.getJson("/payments").onSuccess { raw ->
                    val arr = runCatching {
                        val el = apiClient.json.parseToJsonElement(raw)
                        if (el is JsonArray) el else el.jsonObject["payments"]?.jsonArray ?: el.jsonObject["data"]?.jsonArray ?: JsonArray(emptyList())
                    }.getOrElse { JsonArray(emptyList()) }
                    list = arr.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
                }
                1 -> apiClient.getJson("/lesson-packs").onSuccess { raw ->
                    val arr = runCatching { apiClient.json.parseToJsonElement(raw).jsonObject["data"]?.jsonArray }.getOrNull() ?: JsonArray(emptyList())
                    list = arr.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
                }
                2 -> apiClient.getJson("/paper-submissions").onSuccess { raw ->
                    val arr = runCatching {
                        val el = apiClient.json.parseToJsonElement(raw)
                        if (el is JsonArray) el else el.jsonObject["data"]?.jsonArray ?: el.jsonObject["submissions"]?.jsonArray ?: JsonArray(emptyList())
                    }.getOrElse { JsonArray(emptyList()) }
                    list = arr.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
                }
                3 -> apiClient.getJson("/tute-delivery/pending").onSuccess { raw ->
                    val arr = runCatching {
                        val el = apiClient.json.parseToJsonElement(raw)
                        if (el is JsonArray) el else el.jsonObject["deliveries"]?.jsonArray ?: JsonArray(emptyList())
                    }.getOrElse { JsonArray(emptyList()) }
                    list = arr.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
                }
                4 -> apiClient.getJson("/tickets").onSuccess { raw ->
                    val arr = runCatching {
                        val el = apiClient.json.parseToJsonElement(raw)
                        if (el is JsonArray) el else el.jsonObject["tickets"]?.jsonArray ?: JsonArray(emptyList())
                    }.getOrElse { JsonArray(emptyList()) }
                    list = arr.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
                }
            }
            loading = false
        }
    }

    val attPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val pid = uploadPackId
        if (uri != null && !pid.isNullOrBlank()) {
            scope.launch {
                val mime = context.contentResolver.getType(uri) ?: "application/pdf"
                val ext = if (mime.contains("word") || mime.contains("document")) "docx" else "pdf"
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                if (bytes != null) {
                    apiClient.uploadMultipart("/lesson-packs/$pid/attachments", "attachment", "material-${System.currentTimeMillis()}.$ext", bytes, mime)
                        .onSuccess {
                            feedback = "Attachment uploaded to Lesson Pack!"
                            load()
                        }
                        .onFailure { feedback = it.message }
                }
            }
        }
    }

    LaunchedEffect(subTab) {
        openTicket = null
        feedback = null
        load()
    }

    if (gradeTargetId != null) {
        AlertDialog(
            onDismissRequest = { gradeTargetId = null },
            title = { Text("Grade Essay Submission", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = gradeMarks, onValueChange = { gradeMarks = it }, label = { Text("Marks") }, singleLine = true)
                    OutlinedTextField(value = gradeFeedback, onValueChange = { gradeFeedback = it }, label = { Text("Feedback") })
                }
            },
            confirmButton = {
                Button(onClick = {
                    val sid = gradeTargetId!!
                    gradeTargetId = null
                    scope.launch {
                        val body = buildJsonObject {
                            put("marks", gradeMarks.toIntOrNull() ?: 0)
                            put("feedback", gradeFeedback.trim())
                        }.toString()
                        apiClient.putJson("/paper-submissions/$sid/grade", body).onSuccess {
                            feedback = "Essay graded!"
                            load()
                        }
                    }
                }) { Text("Save Grade") }
            },
            dismissButton = { TextButton(onClick = { gradeTargetId = null }) { Text("Cancel") } }
        )
    }

    if (openTicket != null) {
        val tid = openTicket!!["_id"]?.jsonPrimitive?.contentOrNull.orEmpty()
        LaunchedEffect(tid) {
            apiClient.getJson("/chats/$tid").onSuccess { raw ->
                val arr = runCatching {
                    val el = apiClient.json.parseToJsonElement(raw)
                    if (el is JsonArray) el else el.jsonObject["chats"]?.jsonArray ?: JsonArray(emptyList())
                }.getOrElse { JsonArray(emptyList()) }
                ticketChats = arr.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
            }
        }
        Column(Modifier.fillMaxSize()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { openTicket = null }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                Text(openTicket!!["subject"]?.jsonPrimitive?.contentOrNull ?: "Ticket Chat", fontWeight = FontWeight.Bold)
            }
            LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(ticketChats) { c ->
                    Card(shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp)) {
                            Text(c["senderRole"]?.jsonPrimitive?.contentOrNull?.uppercase() ?: "USER", style = MaterialTheme.typography.labelSmall, color = CeruleanBlue)
                            Text(c["message"]?.jsonPrimitive?.contentOrNull ?: "")
                        }
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = replyText, onValueChange = { replyText = it }, placeholder = { Text("Admin reply...") }, modifier = Modifier.weight(1f), singleLine = true)
                IconButton(onClick = {
                    val msg = replyText.trim()
                    if (msg.isNotBlank()) {
                        scope.launch {
                            val body = buildJsonObject {
                                put("ticket", tid)
                                put("sender", adminId)
                                put("senderRole", "admin")
                                put("message", msg)
                            }.toString()
                            apiClient.postJson("/chats", body).onSuccess {
                                replyText = ""
                                apiClient.getJson("/chats/$tid").onSuccess { raw ->
                                    val arr = runCatching {
                                        val el = apiClient.json.parseToJsonElement(raw)
                                        if (el is JsonArray) el else el.jsonObject["chats"]?.jsonArray ?: JsonArray(emptyList())
                                    }.getOrElse { JsonArray(emptyList()) }
                                    ticketChats = arr.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
                                }
                            }
                        }
                    }
                }) { Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send") }
            }
        }
        return
    }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ScrollableTabRow(selectedTabIndex = subTab, edgePadding = 0.dp) {
            Tab(selected = subTab == 0, onClick = { subTab = 0 }, text = { Text("Payments") })
            Tab(selected = subTab == 1, onClick = { subTab = 1 }, text = { Text("Lesson Packs") })
            Tab(selected = subTab == 2, onClick = { subTab = 2 }, text = { Text("Essays") })
            Tab(selected = subTab == 3, onClick = { subTab = 3 }, text = { Text("Tutes") })
            Tab(selected = subTab == 4, onClick = { subTab = 4 }, text = { Text("Tickets") })
        }

        if (!feedback.isNullOrBlank()) {
            Text(feedback!!, color = CeruleanBlue, style = MaterialTheme.typography.bodySmall)
        }

        if (loading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(list) { item ->
                    val id = item["_id"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    val title = when (subTab) {
                        0 -> "LKR ${item["amount"]?.jsonPrimitive?.contentOrNull ?: "0"} • ${item["status"]?.jsonPrimitive?.contentOrNull ?: ""}"
                        1 -> "${item["title"]?.jsonPrimitive?.contentOrNull ?: "Lesson Pack"} (${item["attachments"]?.jsonArray?.size ?: 0} files)"
                        2 -> "${item["paperName"]?.jsonPrimitive?.contentOrNull ?: "Essay"} • ${item["marks"]?.jsonPrimitive?.contentOrNull ?: "Ungraded"}"
                        3 -> item["student"]?.jsonObject?.get("email")?.jsonPrimitive?.contentOrNull ?: "Pending Tute"
                        else -> item["subject"]?.jsonPrimitive?.contentOrNull ?: "Support Ticket"
                    }
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().clickable(enabled = subTab == 4) { openTicket = item }
                    ) {
                        Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(title, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            when {
                                subTab == 0 && item["status"]?.jsonPrimitive?.contentOrNull == "pending" && id.isNotBlank() -> {
                                    Button(onClick = {
                                        scope.launch { apiClient.putJson("/payments/$id", """{"status":"completed"}""").onSuccess { load() } }
                                    }) { Text("Approve") }
                                }
                                subTab == 1 && id.isNotBlank() -> {
                                    OutlinedButton(onClick = {
                                        uploadPackId = id
                                        attPicker.launch(arrayOf("application/pdf", "application/msword", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"))
                                    }) { Text("Add PDF/Word") }
                                }
                                subTab == 2 && id.isNotBlank() -> {
                                    OutlinedButton(onClick = {
                                        gradeTargetId = id
                                        gradeMarks = item["marks"]?.jsonPrimitive?.contentOrNull.orEmpty()
                                        gradeFeedback = item["feedback"]?.jsonPrimitive?.contentOrNull.orEmpty()
                                    }) { Text("Grade") }
                                }
                                subTab == 3 && id.isNotBlank() -> {
                                    Button(onClick = {
                                        scope.launch { apiClient.putJson("/tute-delivery/$id/mark-sent", "{}").onSuccess { load() } }
                                    }) { Text("Mark Sent") }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
