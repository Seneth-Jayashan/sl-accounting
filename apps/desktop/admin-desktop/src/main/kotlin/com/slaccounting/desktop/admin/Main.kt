package com.slaccounting.desktop.admin

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.slaccounting.desktop.shared.auth.DesktopTokenStore
import com.slaccounting.desktop.shared.network.DesktopApiClient
import com.slaccounting.desktop.shared.ui.DesktopClassChatPanel
import com.slaccounting.desktop.shared.ui.DesktopLoginScreen
import com.slaccounting.desktop.shared.ui.PrussianBlue
import com.slaccounting.desktop.shared.update.DesktopUpdateGate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import javax.swing.JFileChooser
import javax.swing.filechooser.FileNameExtensionFilter

private enum class AdminNav(val label: String, val icon: ImageVector) {
    DASHBOARD("Dashboard", Icons.Default.Dashboard),
    ENROLLMENTS("Enrollments", Icons.Default.People),
    CLASSES("Classes & Chat", Icons.Default.School),
    PACKS("Lesson Packs", Icons.Default.VideoLibrary),
    QUIZZES("Quizzes", Icons.Default.Quiz),
    ESSAYS("Essays", Icons.Default.Description),
    PAYMENTS("Payments", Icons.Default.Payments),
    TICKETS("Support", Icons.Default.SupportAgent)
}

fun main() = application {
    val tokenStore = remember { DesktopTokenStore("admin-desktop") }
    val apiClient = remember { DesktopApiClient(BuildInfo.API_URL, BuildInfo.ROOT_URL, tokenStore) }

    Window(
        onCloseRequest = ::exitApplication,
        title = "SL Accounting — Admin Portal (v${BuildInfo.VERSION_NAME})",
        state = rememberWindowState(width = 1320.dp, height = 840.dp)
    ) {
        MaterialTheme {
            var isLoggedIn by remember { mutableStateOf(!tokenStore.accessToken.isNullOrBlank()) }

            DesktopUpdateGate(
                appKey = "admin-desktop",
                currentVersionCode = BuildInfo.VERSION_CODE,
                rootBaseUrl = BuildInfo.ROOT_URL
            )

            if (!isLoggedIn) {
                DesktopLoginScreen(
                    appTitle = "SL Accounting Admin",
                    subtitle = "Desktop Native App • Manage Classes, Students, Quizzes & Payments",
                    allowedRoles = setOf("admin", "teacher"),
                    apiClient = apiClient,
                    onLoginSuccess = { isLoggedIn = true }
                )
            } else {
                AdminDesktopShell(apiClient = apiClient, onLoggedOut = { isLoggedIn = false })
            }
        }
    }
}

@Composable
private fun AdminDesktopShell(apiClient: DesktopApiClient, onLoggedOut: () -> Unit) {
    val scope = rememberCoroutineScope()
    var active by remember { mutableStateOf(AdminNav.DASHBOARD) }
    val user = apiClient.tokenStore.currentUser
    var itemsList by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<String?>(null) }

    // Grant Month Dialog
    var grantTargetId by remember { mutableStateOf<String?>(null) }
    var grantMonth by remember { mutableStateOf("2026-12") }
    var grantNote by remember { mutableStateOf("") }

    // Class Community Chat Drawer
    var chatClass by remember { mutableStateOf<Pair<String, String>?>(null) }

    // Essay Grade Dialog
    var gradeTargetId by remember { mutableStateOf<String?>(null) }
    var gradeMarks by remember { mutableStateOf("") }
    var gradeFeedback by remember { mutableStateOf("") }

    // Ticket Chat Drawer
    var openTicket by remember { mutableStateOf<JsonObject?>(null) }
    var ticketChats by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var ticketReply by remember { mutableStateOf("") }

    // Batch / Announcement Dialog
    var showCreateBatch by remember { mutableStateOf(false) }
    var newBatchName by remember { mutableStateOf("") }
    var showCreateAnnouncement by remember { mutableStateOf(false) }
    var annTitle by remember { mutableStateOf("") }
    var annContent by remember { mutableStateOf("") }

    fun loadTab(nav: AdminNav) {
        scope.launch {
            loading = true
            itemsList = emptyList()
            when (nav) {
                AdminNav.CLASSES -> apiClient.getJson("/classes").onSuccess { raw ->
                    val arr = runCatching { apiClient.json.parseToJsonElement(raw).jsonArray }.getOrElse { JsonArray(emptyList()) }
                    itemsList = arr.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
                }
                AdminNav.PACKS -> apiClient.getJson("/lesson-packs").onSuccess { raw ->
                    val arr = runCatching { apiClient.json.parseToJsonElement(raw).jsonObject["data"]?.jsonArray }.getOrNull() ?: JsonArray(emptyList())
                    itemsList = arr.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
                }
                AdminNav.QUIZZES -> apiClient.getJson("/quizzes/all").onSuccess { raw ->
                    val arr = runCatching { apiClient.json.parseToJsonElement(raw).jsonObject["data"]?.jsonArray }.getOrNull() ?: JsonArray(emptyList())
                    itemsList = arr.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
                }
                AdminNav.ESSAYS -> apiClient.getJson("/paper-submissions").onSuccess { raw ->
                    val arr = runCatching {
                        val el = apiClient.json.parseToJsonElement(raw)
                        if (el is JsonArray) el else el.jsonObject["data"]?.jsonArray ?: el.jsonObject["submissions"]?.jsonArray ?: JsonArray(emptyList())
                    }.getOrElse { JsonArray(emptyList()) }
                    itemsList = arr.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
                }
                AdminNav.TICKETS -> apiClient.getJson("/tickets").onSuccess { raw ->
                    val arr = runCatching {
                        val el = apiClient.json.parseToJsonElement(raw)
                        if (el is JsonArray) el else el.jsonObject["tickets"]?.jsonArray ?: JsonArray(emptyList())
                    }.getOrElse { JsonArray(emptyList()) }
                    itemsList = arr.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
                }
                AdminNav.ENROLLMENTS -> apiClient.getJson("/enrollments").onSuccess { raw ->
                    val arr = runCatching {
                        val el = apiClient.json.parseToJsonElement(raw)
                        if (el is JsonArray) el else el.jsonObject["enrollments"]?.jsonArray ?: JsonArray(emptyList())
                    }.getOrElse { JsonArray(emptyList()) }
                    itemsList = arr.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
                }
                AdminNav.PAYMENTS -> apiClient.getJson("/payments").onSuccess { raw ->
                    val arr = runCatching {
                        val el = apiClient.json.parseToJsonElement(raw)
                        if (el is JsonArray) el else el.jsonObject["payments"]?.jsonArray ?: el.jsonObject["data"]?.jsonArray ?: JsonArray(emptyList())
                    }.getOrElse { JsonArray(emptyList()) }
                    itemsList = arr.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
                }
                else -> Unit
            }
            loading = false
        }
    }

    LaunchedEffect(active) {
        chatClass = null
        openTicket = null
        feedback = null
        loadTab(active)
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
                            loadTab(AdminNav.ESSAYS)
                        }
                    }
                }) { Text("Save Grade") }
            },
            dismissButton = { TextButton(onClick = { gradeTargetId = null }) { Text("Cancel") } }
        )
    }

    if (showCreateBatch) {
        AlertDialog(
            onDismissRequest = { showCreateBatch = false },
            title = { Text("Create New Batch", fontWeight = FontWeight.Bold) },
            text = { OutlinedTextField(value = newBatchName, onValueChange = { newBatchName = it }, label = { Text("Batch Name (e.g. 2027 A/L)") }, singleLine = true) },
            confirmButton = {
                Button(enabled = newBatchName.isNotBlank(), onClick = {
                    val bName = newBatchName.trim()
                    showCreateBatch = false
                    scope.launch {
                        val body = buildJsonObject { put("name", bName) }.toString()
                        apiClient.postJson("/batches", body).onSuccess {
                            newBatchName = ""
                            feedback = "Batch '$bName' created!"
                        }
                    }
                }) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showCreateBatch = false }) { Text("Cancel") } }
        )
    }

    if (showCreateAnnouncement) {
        AlertDialog(
            onDismissRequest = { showCreateAnnouncement = false },
            title = { Text("Publish Announcement", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = annTitle, onValueChange = { annTitle = it }, label = { Text("Title") }, singleLine = true)
                    OutlinedTextField(value = annContent, onValueChange = { annContent = it }, label = { Text("Message") })
                }
            },
            confirmButton = {
                Button(enabled = annTitle.isNotBlank() && annContent.isNotBlank(), onClick = {
                    val t = annTitle.trim()
                    val c = annContent.trim()
                    showCreateAnnouncement = false
                    scope.launch {
                        val body = buildJsonObject {
                            put("title", t)
                            put("content", c)
                            put("isPublished", true)
                        }.toString()
                        apiClient.postJson("/announcements", body).onSuccess {
                            annTitle = ""
                            annContent = ""
                            feedback = "Announcement published!"
                        }
                    }
                }) { Text("Publish") }
            },
            dismissButton = { TextButton(onClick = { showCreateAnnouncement = false }) { Text("Cancel") } }
        )
    }

    if (grantTargetId != null) {
        AlertDialog(
            onDismissRequest = { grantTargetId = null },
            title = { Text("Grant Month Access", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value = grantMonth, onValueChange = { grantMonth = it }, label = { Text("Month (YYYY-MM)") }, singleLine = true)
                    OutlinedTextField(value = grantNote, onValueChange = { grantNote = it }, label = { Text("Note (Optional)") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(onClick = {
                    val eid = grantTargetId!!
                    grantTargetId = null
                    scope.launch {
                        val body = buildJsonObject {
                            put("months", JsonArray(listOf(JsonPrimitive(grantMonth.trim()))))
                            put("note", grantNote.trim())
                        }.toString()
                        apiClient.postJson("/enrollments/$eid/grant-access", body)
                            .onSuccess {
                                feedback = "Granted access for ${grantMonth.trim()}"
                                loadTab(AdminNav.ENROLLMENTS)
                            }
                    }
                }) { Text("Grant") }
            },
            dismissButton = { TextButton(onClick = { grantTargetId = null }) { Text("Cancel") } }
        )
    }

    Row(modifier = Modifier.fillMaxSize()) {
        NavigationRail(
            containerColor = PrussianBlue,
            contentColor = Color.White,
            modifier = Modifier.width(108.dp)
        ) {
            Spacer(Modifier.height(16.dp))
            AdminNav.entries.forEach { nav ->
                NavigationRailItem(
                    selected = active == nav,
                    onClick = { active = nav },
                    icon = { Icon(nav.icon, contentDescription = nav.label) },
                    label = { Text(nav.label) },
                    colors = NavigationRailItemDefaults.colors(
                        selectedIconColor = PrussianBlue,
                        selectedTextColor = Color.White,
                        unselectedIconColor = Color.White.copy(alpha = 0.75f),
                        unselectedTextColor = Color.White.copy(alpha = 0.75f),
                        indicatorColor = Color.White
                    )
                )
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = {
                scope.launch {
                    apiClient.logout()
                    onLoggedOut()
                }
            }) { Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = "Sign out", tint = Color.White) }
            Spacer(Modifier.height(16.dp))
        }

        Box(modifier = Modifier.fillMaxSize().background(Color(0xFFF8FAFC)).padding(24.dp)) {
            if (chatClass != null) {
                Column(Modifier.fillMaxSize()) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Community Chat • ${chatClass!!.second}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = PrussianBlue)
                        TextButton(onClick = { chatClass = null }) { Text("Back to Classes") }
                    }
                    Spacer(Modifier.height(10.dp))
                    DesktopClassChatPanel(classId = chatClass!!.first, apiClient = apiClient)
                }
            } else if (openTicket != null) {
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
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(openTicket!!["subject"]?.jsonPrimitive?.contentOrNull ?: "Ticket Chat", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = PrussianBlue)
                        TextButton(onClick = { openTicket = null }) { Text("Back to Tickets") }
                    }
                    LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(ticketChats) { c ->
                            Card(shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(12.dp)) {
                                    Text(c["senderRole"]?.jsonPrimitive?.contentOrNull?.uppercase() ?: "USER", style = MaterialTheme.typography.labelSmall, color = Color(0xFF1E6B9E))
                                    Text(c["message"]?.jsonPrimitive?.contentOrNull ?: "")
                                }
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = ticketReply, onValueChange = { ticketReply = it }, placeholder = { Text("Admin reply...") }, modifier = Modifier.weight(1f), singleLine = true)
                        Button(onClick = {
                            val msg = ticketReply.trim()
                            if (msg.isNotBlank()) {
                                scope.launch {
                                    val body = buildJsonObject {
                                        put("ticket", tid)
                                        put("sender", user?.id.orEmpty())
                                        put("senderRole", "admin")
                                        put("message", msg)
                                    }.toString()
                                    apiClient.postJson("/chats", body).onSuccess {
                                        ticketReply = ""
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
                        }) { Text("Reply") }
                    }
                }
            } else if (loading) {
                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(active.label, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = PrussianBlue)
                        if (active == AdminNav.QUIZZES) {
                            Button(onClick = {
                                scope.launch {
                                    val selectedFile = withContext(Dispatchers.IO) {
                                        val chooser = JFileChooser().apply {
                                            fileFilter = FileNameExtensionFilter("Word Documents (*.docx)", "docx")
                                        }
                                        if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) chooser.selectedFile else null
                                    }
                                    if (selectedFile != null) {
                                        val bytes = withContext(Dispatchers.IO) { selectedFile.readBytes() }
                                        apiClient.uploadMultipart(
                                            "/quizzes/import-word",
                                            "file",
                                            selectedFile.name,
                                            bytes,
                                            "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                                        ).onSuccess {
                                            feedback = "Imported ${selectedFile.name} as Draft!"
                                            loadTab(AdminNav.QUIZZES)
                                        }.onFailure { feedback = it.message }
                                    }
                                }
                            }) { Text("Import Word (.docx)") }
                        }
                    }

                    if (!feedback.isNullOrBlank()) {
                        Text(feedback!!, color = Color(0xFF1E6B9E), fontWeight = FontWeight.Medium)
                    }

                    if (active == AdminNav.DASHBOARD) {
                        Card(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("Welcome, ${user?.fullName ?: "Admin"}", fontWeight = FontWeight.Bold)
                                Text("Native Desktop Admin App • v${BuildInfo.VERSION_NAME} • Connected to ${BuildInfo.ROOT_URL}", style = MaterialTheme.typography.bodySmall)
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Button(onClick = { showCreateBatch = true }) { Text("New Batch") }
                                    OutlinedButton(onClick = { showCreateAnnouncement = true }) { Text("New Announcement") }
                                }
                            }
                        }
                    } else {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(itemsList) { obj ->
                                val id = obj["_id"]?.jsonPrimitive?.contentOrNull.orEmpty()
                                Card(shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                                    Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        when (active) {
                                            AdminNav.ENROLLMENTS -> {
                                                val st = obj["student"]?.jsonObject
                                                val name = st?.get("email")?.jsonPrimitive?.contentOrNull ?: "Student"
                                                val status = obj["paymentStatus"]?.jsonPrimitive?.contentOrNull ?: "unpaid"
                                                Column(Modifier.weight(1f)) {
                                                    Text(name, fontWeight = FontWeight.SemiBold)
                                                    Text("Status: ${status.uppercase()}", style = MaterialTheme.typography.bodySmall)
                                                }
                                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    if (status != "paid") {
                                                        Button(onClick = {
                                                            scope.launch {
                                                                apiClient.putJson("/enrollments/$id", """{"paymentStatus":"paid","isActive":true}""").onSuccess { loadTab(AdminNav.ENROLLMENTS) }
                                                            }
                                                        }) { Text("Mark Paid") }
                                                    }
                                                    OutlinedButton(onClick = { grantTargetId = id; grantNote = "" }) { Text("Grant Month") }
                                                }
                                            }
                                            AdminNav.CLASSES -> {
                                                val name = obj["name"]?.jsonPrimitive?.contentOrNull ?: "Class"
                                                Text(name, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                                OutlinedButton(onClick = { chatClass = id to name }) { Text("Open Community Chat") }
                                            }
                                            AdminNav.PACKS -> {
                                                val title = obj["title"]?.jsonPrimitive?.contentOrNull ?: "Lesson Pack"
                                                val count = obj["attachments"]?.jsonArray?.size ?: 0
                                                Column(Modifier.weight(1f)) {
                                                    Text(title, fontWeight = FontWeight.SemiBold)
                                                    Text("$count attachment(s)", style = MaterialTheme.typography.bodySmall)
                                                }
                                                OutlinedButton(onClick = {
                                                    scope.launch {
                                                        val chosen = withContext(Dispatchers.IO) {
                                                            val fc = JFileChooser().apply {
                                                                fileFilter = FileNameExtensionFilter("PDF & Word Documents", "pdf", "doc", "docx")
                                                            }
                                                            if (fc.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) fc.selectedFile else null
                                                        }
                                                        if (chosen != null) {
                                                            val bytes = withContext(Dispatchers.IO) { chosen.readBytes() }
                                                            val mime = if (chosen.name.endsWith(".pdf", true)) "application/pdf" else "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                                                            apiClient.uploadMultipart("/lesson-packs/$id/attachments", "attachment", chosen.name, bytes, mime)
                                                                .onSuccess {
                                                                    feedback = "Uploaded ${chosen.name}"
                                                                    loadTab(AdminNav.PACKS)
                                                                }
                                                        }
                                                    }
                                                }) { Text("Add PDF/Word") }
                                            }
                                            AdminNav.ESSAYS -> {
                                                val paper = obj["paperName"]?.jsonPrimitive?.contentOrNull ?: "Essay Paper"
                                                val marks = obj["marks"]?.jsonPrimitive?.contentOrNull ?: "Ungraded"
                                                Text("$paper • Marks: $marks", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                                OutlinedButton(onClick = {
                                                    gradeTargetId = id
                                                    gradeMarks = obj["marks"]?.jsonPrimitive?.contentOrNull.orEmpty()
                                                    gradeFeedback = obj["feedback"]?.jsonPrimitive?.contentOrNull.orEmpty()
                                                }) { Text("Grade") }
                                            }
                                            AdminNav.TICKETS -> {
                                                val subj = obj["subject"]?.jsonPrimitive?.contentOrNull ?: "Support Ticket"
                                                val st = obj["status"]?.jsonPrimitive?.contentOrNull ?: "open"
                                                Text("$subj (${st.uppercase()})", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                                OutlinedButton(onClick = { openTicket = obj }) { Text("Reply") }
                                            }
                                            AdminNav.QUIZZES -> {
                                                val title = obj["title"]?.jsonPrimitive?.contentOrNull ?: "Quiz"
                                                val pub = obj["isPublished"]?.jsonPrimitive?.booleanOrNull == true
                                                Column(Modifier.weight(1f)) {
                                                    Text(title, fontWeight = FontWeight.SemiBold)
                                                    Text(if (pub) "Published" else "Draft", style = MaterialTheme.typography.bodySmall)
                                                }
                                                OutlinedButton(onClick = {
                                                    scope.launch {
                                                        apiClient.patchJson("/quizzes/$id/publish", "{}").onSuccess { loadTab(AdminNav.QUIZZES) }
                                                    }
                                                }) { Text(if (pub) "Unpublish" else "Publish") }
                                            }
                                            AdminNav.PAYMENTS -> {
                                                val amt = obj["amount"]?.jsonPrimitive?.contentOrNull ?: "0"
                                                val st = obj["status"]?.jsonPrimitive?.contentOrNull ?: ""
                                                Text("LKR $amt • ${st.uppercase()}", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                                if (st == "pending") {
                                                    Button(onClick = {
                                                        scope.launch {
                                                            apiClient.putJson("/payments/$id", """{"status":"completed"}""").onSuccess { loadTab(AdminNav.PAYMENTS) }
                                                        }
                                                    }) { Text("Approve") }
                                                }
                                            }
                                            else -> Unit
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
}
