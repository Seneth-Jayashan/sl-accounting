package com.slaccounting.student.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.slaccounting.shared.network.ApiClient
import com.slaccounting.shared.theme.*
import com.slaccounting.shared.ui.*
import com.slaccounting.student.BuildConfig
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*
import java.time.YearMonth

@Composable
fun StudentMoreScreen(apiClient: ApiClient) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    val user = apiClient.tokenStore.currentUser
    var subTab by remember { mutableStateOf(0) } // 0: Payments, 1: Essays, 2: Tickets, 3: Tutes, 4: KB & Review, 5: Profile
    var searchQuery by remember { mutableStateOf("") }
    var itemsList by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var enrollments by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<Pair<String, Boolean>?>(null) }

    val monthChoices = remember {
        val now = YearMonth.now()
        (0..4).map { now.minusMonths(it.toLong()).toString() } + listOf(now.plusMonths(1).toString(), "Lifetime Access")
    }

    // Upload Slip Dialog
    var showSlipDialog by remember { mutableStateOf(false) }
    var slipAmount by remember { mutableStateOf("2500") }
    var slipMonth by remember { mutableStateOf(monthChoices.firstOrNull() ?: "2026-12") }
    var selectedEnrollmentId by remember { mutableStateOf("") }
    var slipFile by remember { mutableStateOf<Triple<String, ByteArray, String>?>(null) }

    // Essay Upload Dialog
    var showEssayDialog by remember { mutableStateOf(false) }
    var paperName by remember { mutableStateOf("") }
    var paperYear by remember { mutableStateOf("2026") }
    var paperDetails by remember { mutableStateOf("") }
    var essayFile by remember { mutableStateOf<Triple<String, ByteArray, String>?>(null) }

    // Ticket Create & Chat
    var showNewTicket by remember { mutableStateOf(false) }
    var ticketSubject by remember { mutableStateOf("") }
    var ticketMessage by remember { mutableStateOf("") }
    var openTicket by remember { mutableStateOf<JsonObject?>(null) }
    var ticketChats by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var chatReply by remember { mutableStateOf("") }

    val slipPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val mime = context.contentResolver.getType(uri) ?: "image/jpeg"
            val ext = if (mime.contains("pdf")) "pdf" else "jpg"
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            if (bytes != null) slipFile = Triple("slip-${System.currentTimeMillis()}.$ext", bytes, mime)
        }
    }
    val essayPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val mime = context.contentResolver.getType(uri) ?: "application/pdf"
            val ext = if (mime.contains("pdf")) "pdf" else "jpg"
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            if (bytes != null) essayFile = Triple("essay-${System.currentTimeMillis()}.$ext", bytes, mime)
        }
    }

    fun loadTab() {
        scope.launch {
            loading = true
            itemsList = emptyList()
            when (subTab) {
                0 -> {
                    apiClient.getJson("/payments/my-payments").onSuccess { raw ->
                        val arr = runCatching {
                            val el = apiClient.json.parseToJsonElement(raw)
                            if (el is JsonArray) el else el.jsonObject["payments"]?.jsonArray ?: el.jsonObject["data"]?.jsonArray ?: JsonArray(emptyList())
                        }.getOrElse { JsonArray(emptyList()) }
                        itemsList = arr.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
                    }
                    apiClient.getJson("/enrollments/my-enrollments").onSuccess { raw ->
                        val arr = runCatching { apiClient.json.parseToJsonElement(raw).jsonArray }.getOrElse { JsonArray(emptyList()) }
                        enrollments = arr.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
                        if (selectedEnrollmentId.isBlank() && enrollments.isNotEmpty()) {
                            selectedEnrollmentId = enrollments.first()["_id"]?.jsonPrimitive?.contentOrNull.orEmpty()
                        }
                    }
                }
                1 -> apiClient.getJson("/paper-submissions/student").onSuccess { raw ->
                    val arr = runCatching {
                        val el = apiClient.json.parseToJsonElement(raw)
                        if (el is JsonArray) el else el.jsonObject["data"]?.jsonArray ?: el.jsonObject["submissions"]?.jsonArray ?: JsonArray(emptyList())
                    }.getOrElse { JsonArray(emptyList()) }
                    itemsList = arr.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
                }
                2 -> {
                    val uid = user?.id.orEmpty()
                    if (uid.isNotBlank()) {
                        apiClient.getJson("/tickets/tickets/$uid").onSuccess { raw ->
                            val arr = runCatching {
                                val el = apiClient.json.parseToJsonElement(raw)
                                if (el is JsonArray) el else el.jsonObject["tickets"]?.jsonArray ?: JsonArray(emptyList())
                            }.getOrElse { JsonArray(emptyList()) }
                            itemsList = arr.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
                        }
                    }
                }
                3 -> apiClient.getJson("/tute-delivery/my-deliveries").onSuccess { raw ->
                    val arr = runCatching {
                        val el = apiClient.json.parseToJsonElement(raw)
                        if (el is JsonArray) el else el.jsonObject["deliveries"]?.jsonArray ?: JsonArray(emptyList())
                    }.getOrElse { JsonArray(emptyList()) }
                    itemsList = arr.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
                }
                4 -> apiClient.getJson("/knowledge").onSuccess { raw ->
                    val arr = runCatching {
                        val el = apiClient.json.parseToJsonElement(raw)
                        if (el is JsonArray) el else el.jsonObject["knowledge"]?.jsonArray ?: el.jsonObject["data"]?.jsonArray ?: JsonArray(emptyList())
                    }.getOrElse { JsonArray(emptyList()) }
                    itemsList = arr.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
                }
                else -> Unit
            }
            loading = false
        }
    }

    LaunchedEffect(subTab) {
        openTicket = null
        searchQuery = ""
        feedback = null
        loadTab()
    }

    if (showSlipDialog) {
        AlertDialog(
            onDismissRequest = { showSlipDialog = false },
            title = { Text("Upload Bank Payment Slip", fontWeight = FontWeight.Bold, color = PrussianBlue) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (enrollments.isNotEmpty()) {
                        Text("Select Class / Pack", style = MaterialTheme.typography.labelMedium, color = TextMuted)
                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            enrollments.forEach { enr ->
                                val eid = enr["_id"]?.jsonPrimitive?.contentOrNull.orEmpty()
                                val title = enr["class"]?.jsonObject?.get("name")?.jsonPrimitive?.contentOrNull
                                    ?: enr["lessonPack"]?.jsonObject?.get("title")?.jsonPrimitive?.contentOrNull
                                    ?: "Enrollment"
                                FilterChip(
                                    selected = selectedEnrollmentId == eid,
                                    onClick = { selectedEnrollmentId = eid },
                                    label = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                )
                            }
                        }
                    } else {
                        OutlinedTextField(value = selectedEnrollmentId, onValueChange = { selectedEnrollmentId = it }, label = { Text("Enrollment ID") }, singleLine = true)
                    }
                    OutlinedTextField(value = slipAmount, onValueChange = { slipAmount = it }, label = { Text("Amount (LKR)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Text("Target Month", style = MaterialTheme.typography.labelMedium, color = TextMuted)
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        monthChoices.forEach { m ->
                            FilterChip(selected = slipMonth == m, onClick = { slipMonth = m }, label = { Text(m) })
                        }
                    }
                    OutlinedButton(onClick = { slipPicker.launch(arrayOf("image/*", "application/pdf")) }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.UploadFile, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(slipFile?.first ?: "Choose Bank Slip Image / PDF")
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = slipFile != null && selectedEnrollmentId.isNotBlank(),
                    onClick = {
                        val file = slipFile!!
                        showSlipDialog = false
                        scope.launch {
                            apiClient.uploadMultipart(
                                path = "/payments/upload-slip",
                                fieldName = "slip",
                                fileName = file.first,
                                bytes = file.second,
                                mimeType = file.third,
                                extraFields = mapOf(
                                    "enrollmentId" to selectedEnrollmentId.trim(),
                                    "amount" to slipAmount.trim(),
                                    "targetMonth" to slipMonth.trim()
                                )
                            ).onSuccess {
                                feedback = "Payment slip uploaded for admin verification!" to false
                                slipFile = null
                                loadTab()
                            }.onFailure { feedback = (it.message ?: "Upload failed") to true }
                        }
                    }
                ) { Text("Upload Slip") }
            },
            dismissButton = { TextButton(onClick = { showSlipDialog = false }) { Text("Cancel") } }
        )
    }

    if (showEssayDialog) {
        AlertDialog(
            onDismissRequest = { showEssayDialog = false },
            title = { Text("Submit Essay Paper", fontWeight = FontWeight.Bold, color = PrussianBlue) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value = paperName, onValueChange = { paperName = it }, label = { Text("Paper Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = paperYear, onValueChange = { paperYear = it }, label = { Text("Exam Year") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = paperDetails, onValueChange = { paperDetails = it }, label = { Text("Notes (Optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedButton(onClick = { essayPicker.launch(arrayOf("application/pdf", "image/*")) }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.UploadFile, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(essayFile?.first ?: "Select Paper PDF / Image")
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = essayFile != null && paperName.isNotBlank(),
                    onClick = {
                        val f = essayFile!!
                        showEssayDialog = false
                        scope.launch {
                            apiClient.uploadMultipart(
                                path = "/paper-submissions",
                                fieldName = "file",
                                fileName = f.first,
                                bytes = f.second,
                                mimeType = f.third,
                                extraFields = mapOf(
                                    "paperName" to paperName.trim(),
                                    "year" to paperYear.trim(),
                                    "examDetails" to paperDetails.trim()
                                )
                            ).onSuccess {
                                feedback = "Essay paper submitted for marking!" to false
                                essayFile = null
                                paperName = ""
                                loadTab()
                            }.onFailure { feedback = (it.message ?: "Submit failed") to true }
                        }
                    }
                ) { Text("Submit") }
            },
            dismissButton = { TextButton(onClick = { showEssayDialog = false }) { Text("Cancel") } }
        )
    }

    if (showNewTicket) {
        AlertDialog(
            onDismissRequest = { showNewTicket = false },
            title = { Text("New Support Ticket", fontWeight = FontWeight.Bold, color = PrussianBlue) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value = ticketSubject, onValueChange = { ticketSubject = it }, label = { Text("Subject") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = ticketMessage, onValueChange = { ticketMessage = it }, label = { Text("Describe your issue") }, minLines = 3, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(
                    enabled = ticketSubject.isNotBlank() && ticketMessage.isNotBlank(),
                    onClick = {
                        val subj = ticketSubject.trim()
                        val msg = ticketMessage.trim()
                        showNewTicket = false
                        scope.launch {
                            val body = buildJsonObject {
                                put("title", subj)
                                put("subject", subj)
                                put("description", msg)
                                put("category", "general")
                            }.toString()
                            apiClient.postJson("/tickets", body).onSuccess {
                                ticketSubject = ""
                                ticketMessage = ""
                                feedback = "Support ticket opened!" to false
                                loadTab()
                            }.onFailure { feedback = (it.message ?: "Failed") to true }
                        }
                    }
                ) { Text("Create Ticket") }
            },
            dismissButton = { TextButton(onClick = { showNewTicket = false }) { Text("Cancel") } }
        )
    }

    if (openTicket != null) {
        val tid = openTicket!!["_id"]?.jsonPrimitive?.contentOrNull.orEmpty()
        LaunchedEffect(tid) {
            apiClient.getJson("/chats/$tid").onSuccess { raw ->
                val arr = runCatching {
                    val el = apiClient.json.parseToJsonElement(raw)
                    if (el is JsonArray) el else el.jsonObject["chats"]?.jsonArray ?: el.jsonObject["data"]?.jsonArray ?: JsonArray(emptyList())
                }.getOrElse { JsonArray(emptyList()) }
                ticketChats = arr.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
            }
        }
        Column(modifier = Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { openTicket = null }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = PrussianBlue) }
                Column {
                    Text(openTicket!!["subject"]?.jsonPrimitive?.contentOrNull ?: openTicket!!["title"]?.jsonPrimitive?.contentOrNull ?: "Ticket Chat", fontWeight = FontWeight.Bold, color = PrussianBlue)
                    Text("Support Conversation", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                }
            }
            LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(ticketChats) { c ->
                    val role = c["senderRole"]?.jsonPrimitive?.contentOrNull ?: "user"
                    val isMe = role == "student"
                    Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = if (isMe) Alignment.End else Alignment.Start) {
                        Surface(
                            color = if (isMe) PrussianBlue else Color.White,
                            shape = RoundedCornerShape(14.dp),
                            border = if (isMe) null else BorderStroke(1.dp, CardBorder),
                            modifier = Modifier.widthIn(max = 310.dp)
                        ) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(role.uppercase(), style = MaterialTheme.typography.labelSmall, color = if (isMe) JasmineGold else CeruleanBlue, fontWeight = FontWeight.Bold)
                                Text(c["message"]?.jsonPrimitive?.contentOrNull ?: "", color = if (isMe) Color.White else PrussianBlue)
                            }
                        }
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = chatReply, onValueChange = { chatReply = it }, placeholder = { Text("Type your reply...") }, modifier = Modifier.weight(1f), singleLine = true, shape = RoundedCornerShape(14.dp))
                FilledIconButton(onClick = {
                    val msg = chatReply.trim()
                    if (msg.isNotBlank()) {
                        scope.launch {
                            val body = buildJsonObject {
                                put("ticket", tid)
                                put("sender", user?.id.orEmpty())
                                put("senderRole", "student")
                                put("message", msg)
                            }.toString()
                            apiClient.postJson("/chats", body).onSuccess {
                                chatReply = ""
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

    val filtered = itemsList.filter { item ->
        if (searchQuery.isBlank()) true else item.toString().contains(searchQuery.trim(), ignoreCase = true)
    }

    Column(modifier = Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ModernHeroBanner(
            badge = "STUDENT HUB",
            title = when (subTab) {
                0 -> "Payments & Bank Slips"
                1 -> "Essay Submissions"
                2 -> "Help & Support Tickets"
                3 -> "Tute Deliveries"
                4 -> "Knowledge Base & Reviews"
                else -> "Student Profile"
            },
            subtitle = "Manage payments, essay grading, physical tute dispatch, support & feedback."
        )

        ScrollableTabRow(selectedTabIndex = subTab, edgePadding = 0.dp, containerColor = Color.Transparent) {
            Tab(selected = subTab == 0, onClick = { subTab = 0 }, text = { Text("Payments") })
            Tab(selected = subTab == 1, onClick = { subTab = 1 }, text = { Text("Essays") })
            Tab(selected = subTab == 2, onClick = { subTab = 2 }, text = { Text("Tickets") })
            Tab(selected = subTab == 3, onClick = { subTab = 3 }, text = { Text("Tutes") })
            Tab(selected = subTab == 4, onClick = { subTab = 4 }, text = { Text("KB & Review") })
            Tab(selected = subTab == 5, onClick = { subTab = 5 }, text = { Text("Profile") })
        }

        feedback?.let { (msg, isErr) ->
            FeedbackBanner(message = msg, isError = isErr)
        }

        if (subTab in 0..4) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search records...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) { Icon(Icons.Default.Close, contentDescription = "Clear") }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
        }

        when (subTab) {
            0 -> Button(onClick = { showSlipDialog = true }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                Icon(Icons.Default.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Upload Bank Payment Slip", fontWeight = FontWeight.Bold)
            }
            1 -> Button(onClick = { showEssayDialog = true }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                Icon(Icons.Default.Description, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Submit Essay Paper", fontWeight = FontWeight.Bold)
            }
            2 -> Button(onClick = { showNewTicket = true }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                Icon(Icons.Default.SupportAgent, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Open New Support Ticket", fontWeight = FontWeight.Bold)
            }
            4 -> {
                var reviewComment by remember { mutableStateOf("") }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = reviewComment,
                        onValueChange = { reviewComment = it },
                        label = { Text("Write a 5★ Review") },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp)
                    )
                    Button(
                        enabled = reviewComment.isNotBlank(),
                        onClick = {
                            scope.launch {
                                val body = buildJsonObject {
                                    put("rating", 5)
                                    put("comment", reviewComment.trim())
                                }.toString()
                                apiClient.postJson("/reviews", body).onSuccess {
                                    reviewComment = ""
                                    feedback = "Review saved! Thank you for your feedback." to false
                                }.onFailure { feedback = (it.message ?: "Review failed") to true }
                            }
                        }
                    ) { Text("Send") }
                }
            }
        }

        if (loading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else if (subTab == 5) {
            ModernCard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(
                        modifier = Modifier.size(52.dp).clip(CircleShape).background(PrussianBlue),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            user?.fullName?.firstOrNull()?.uppercase() ?: "S",
                            color = JasmineGold,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                    Column {
                        Text(user?.fullName ?: "Student", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = PrussianBlue)
                        Text(user?.email ?: "-", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                    }
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = CardBorder)
                Text("Mobile: ${user?.mobile ?: "-"}", style = MaterialTheme.typography.bodyMedium)
                Text("Role: ${user?.role?.uppercase() ?: "STUDENT"}", style = MaterialTheme.typography.bodySmall, color = CeruleanBlue)
                Text("App Version: ${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})", style = MaterialTheme.typography.bodySmall, color = TextMuted)
            }
        } else if (filtered.isEmpty()) {
            EmptyStateView(
                icon = when (subTab) {
                    0 -> Icons.Default.Payments
                    1 -> Icons.Default.Description
                    2 -> Icons.Default.SupportAgent
                    3 -> Icons.Default.LocalShipping
                    else -> Icons.AutoMirrored.Filled.MenuBook
                },
                title = "No Records Found",
                subtitle = "Nothing matches this section or search query."
            )
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(filtered) { item ->
                    val status = item["status"]?.jsonPrimitive?.contentOrNull
                        ?: item["marks"]?.jsonPrimitive?.contentOrNull?.let { "Marks: $it" }
                        ?: item["category"]?.jsonPrimitive?.contentOrNull
                        ?: ""
                    val isGood = status.equals("completed", true) || status.equals("sent", true) || status.equals("resolved", true) || status.startsWith("Marks")

                    ModernCard(
                        onClick = if (subTab == 2) { { openTicket = item } } else null,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            val title = item["paperName"]?.jsonPrimitive?.contentOrNull
                                ?: item["title"]?.jsonPrimitive?.contentOrNull
                                ?: item["subject"]?.jsonPrimitive?.contentOrNull
                                ?: item["amount"]?.jsonPrimitive?.contentOrNull?.let { "Payment • LKR $it" }
                                ?: item["tuteName"]?.jsonPrimitive?.contentOrNull
                                ?: "Record"
                            Text(title, fontWeight = FontWeight.Bold, color = PrussianBlue, modifier = Modifier.weight(1f))
                            if (status.isNotBlank()) {
                                StatusPill(
                                    text = status.uppercase(),
                                    bgColor = if (isGood) EmeraldSuccess.copy(alpha = 0.12f) else AmberWarn.copy(alpha = 0.14f),
                                    textColor = if (isGood) EmeraldSuccess else AmberWarn
                                )
                            }
                        }

                        val sub = when (subTab) {
                            0 -> "Month: ${item["targetMonth"]?.jsonPrimitive?.contentOrNull ?: "-"} • ${item["gateway"]?.jsonPrimitive?.contentOrNull ?: item["method"]?.jsonPrimitive?.contentOrNull ?: "Slip"}"
                            1 -> item["feedback"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }?.let { "Feedback: $it" } ?: "Year: ${item["year"]?.jsonPrimitive?.contentOrNull ?: "-"}"
                            2 -> "Tap to view messages & reply"
                            3 -> item["courierTrackingId"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }?.let { "Tracking: $it" } ?: "Target Month: ${item["targetMonth"]?.jsonPrimitive?.contentOrNull ?: "-"}"
                            else -> item["description"]?.jsonPrimitive?.contentOrNull ?: item["type"]?.jsonPrimitive?.contentOrNull ?: ""
                        }
                        if (sub.isNotBlank()) {
                            Text(sub, style = MaterialTheme.typography.bodySmall, color = TextMuted)
                        }
                        if (subTab == 4) {
                            val kid = item["_id"]?.jsonPrimitive?.contentOrNull.orEmpty()
                            val fileUrl = item["fileUrl"]?.jsonPrimitive?.contentOrNull
                            val dlUrl = if (!fileUrl.isNullOrBlank()) {
                                if (fileUrl.startsWith("http")) fileUrl else "${apiClient.rootBaseUrl.trimEnd('/')}$fileUrl"
                            } else if (kid.isNotBlank()) {
                                "${apiClient.baseApiUrl.trimEnd('/')}/knowledge/$kid/download"
                            } else ""
                            if (dlUrl.isNotBlank()) {
                                TextButton(onClick = { uriHandler.openUri(dlUrl) }, contentPadding = PaddingValues(0.dp)) {
                                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Open / Download Resource")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
