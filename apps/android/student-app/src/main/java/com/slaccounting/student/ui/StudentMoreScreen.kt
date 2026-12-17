package com.slaccounting.student.ui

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
import androidx.compose.material.icons.filled.UploadFile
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
import com.slaccounting.student.BuildConfig
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*

@Composable
fun StudentMoreScreen(apiClient: ApiClient) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val user = apiClient.tokenStore.currentUser
    var subTab by remember { mutableStateOf(0) } // 0: Payments, 1: Essays, 2: Tickets, 3: Tutes, 4: KB & Review, 5: Profile
    var itemsList by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var enrollments by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<String?>(null) }

    // Upload Slip Dialog
    var showSlipDialog by remember { mutableStateOf(false) }
    var slipAmount by remember { mutableStateOf("2500") }
    var slipMonth by remember { mutableStateOf("2026-12") }
    var selectedEnrollmentId by remember { mutableStateOf("") }
    var slipFile by remember { mutableStateOf<Pair<String, ByteArray>?>(null) }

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
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            if (bytes != null) slipFile = "slip-${System.currentTimeMillis()}.jpg" to bytes
        }
    }
    val essayPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val mime = context.contentResolver.getType(uri) ?: "application/pdf"
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            if (bytes != null) essayFile = Triple("essay-${System.currentTimeMillis()}.pdf", bytes, mime)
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
                            if (el is JsonArray) el else el.jsonObject["payments"]?.jsonArray ?: JsonArray(emptyList())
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
        feedback = null
        loadTab()
    }

    if (showSlipDialog) {
        AlertDialog(
            onDismissRequest = { showSlipDialog = false },
            title = { Text("Upload Bank Payment Slip", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = selectedEnrollmentId, onValueChange = { selectedEnrollmentId = it }, label = { Text("Enrollment ID") }, singleLine = true)
                    OutlinedTextField(value = slipAmount, onValueChange = { slipAmount = it }, label = { Text("Amount (LKR)") }, singleLine = true)
                    OutlinedTextField(value = slipMonth, onValueChange = { slipMonth = it }, label = { Text("Month (YYYY-MM or Lifetime Access)") }, singleLine = true)
                    OutlinedButton(onClick = { slipPicker.launch(arrayOf("image/*", "application/pdf")) }) {
                        Icon(Icons.Default.UploadFile, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text(slipFile?.first ?: "Select Bank Slip")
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
                                mimeType = "image/jpeg",
                                extraFields = mapOf(
                                    "enrollmentId" to selectedEnrollmentId.trim(),
                                    "amount" to slipAmount.trim(),
                                    "targetMonth" to slipMonth.trim()
                                )
                            ).onSuccess {
                                feedback = "Payment slip uploaded for admin review!"
                                slipFile = null
                                loadTab()
                            }.onFailure { feedback = it.message }
                        }
                    }
                ) { Text("Upload") }
            },
            dismissButton = { TextButton(onClick = { showSlipDialog = false }) { Text("Cancel") } }
        )
    }

    if (showEssayDialog) {
        AlertDialog(
            onDismissRequest = { showEssayDialog = false },
            title = { Text("Submit Essay Paper", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = paperName, onValueChange = { paperName = it }, label = { Text("Paper Title") }, singleLine = true)
                    OutlinedTextField(value = paperYear, onValueChange = { paperYear = it }, label = { Text("Exam Year") }, singleLine = true)
                    OutlinedTextField(value = paperDetails, onValueChange = { paperDetails = it }, label = { Text("Notes (Optional)") }, singleLine = true)
                    OutlinedButton(onClick = { essayPicker.launch(arrayOf("application/pdf", "image/*")) }) {
                        Icon(Icons.Default.UploadFile, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text(essayFile?.first ?: "Select Paper PDF/Image")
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
                                feedback = "Essay paper submitted!"
                                essayFile = null
                                paperName = ""
                                loadTab()
                            }.onFailure { feedback = it.message }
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
            title = { Text("New Support Ticket", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = ticketSubject, onValueChange = { ticketSubject = it }, label = { Text("Subject") }, singleLine = true)
                    OutlinedTextField(value = ticketMessage, onValueChange = { ticketMessage = it }, label = { Text("Message") })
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
                                feedback = "Support ticket created!"
                                loadTab()
                            }.onFailure { feedback = it.message }
                        }
                    }
                ) { Text("Create") }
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
        Column(modifier = Modifier.fillMaxSize()) {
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
                OutlinedTextField(value = chatReply, onValueChange = { chatReply = it }, placeholder = { Text("Reply...") }, modifier = Modifier.weight(1f), singleLine = true)
                IconButton(onClick = {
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

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ScrollableTabRow(selectedTabIndex = subTab, edgePadding = 0.dp) {
            Tab(selected = subTab == 0, onClick = { subTab = 0 }, text = { Text("Payments") })
            Tab(selected = subTab == 1, onClick = { subTab = 1 }, text = { Text("Essays") })
            Tab(selected = subTab == 2, onClick = { subTab = 2 }, text = { Text("Tickets") })
            Tab(selected = subTab == 3, onClick = { subTab = 3 }, text = { Text("Tutes") })
            Tab(selected = subTab == 4, onClick = { subTab = 4 }, text = { Text("KB & Review") })
            Tab(selected = subTab == 5, onClick = { subTab = 5 }, text = { Text("Profile") })
        }

        if (!feedback.isNullOrBlank()) {
            Text(feedback!!, color = EmeraldSuccess, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
        }

        when (subTab) {
            0 -> Button(onClick = { showSlipDialog = true }, modifier = Modifier.fillMaxWidth()) { Text("Upload Bank Slip") }
            1 -> Button(onClick = { showEssayDialog = true }, modifier = Modifier.fillMaxWidth()) { Text("Submit Essay Paper") }
            2 -> Button(onClick = { showNewTicket = true }, modifier = Modifier.fillMaxWidth()) { Text("New Support Ticket") }
            4 -> {
                var reviewComment by remember { mutableStateOf("") }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(value = reviewComment, onValueChange = { reviewComment = it }, label = { Text("Write a Review (5★)") }, modifier = Modifier.weight(1f), singleLine = true)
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
                                    feedback = "Review saved!"
                                }
                            }
                        }
                    ) { Text("Save") }
                }
            }
        }

        if (loading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else if (subTab == 5) {
            Card(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Student Profile", fontWeight = FontWeight.Bold, color = PrussianBlue)
                    Text("Name: ${user?.fullName ?: "-"}")
                    Text("Email: ${user?.email ?: "-"}")
                    Text("Mobile: ${user?.mobile ?: "-"}")
                    Text("App Version: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                }
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(itemsList) { item ->
                    val label = item["paperName"]?.jsonPrimitive?.contentOrNull
                        ?: item["title"]?.jsonPrimitive?.contentOrNull
                        ?: item["subject"]?.jsonPrimitive?.contentOrNull
                        ?: item["amount"]?.jsonPrimitive?.contentOrNull?.let { "Payment LKR $it" }
                        ?: "Record"
                    val status = item["status"]?.jsonPrimitive?.contentOrNull
                        ?: item["marks"]?.jsonPrimitive?.contentOrNull?.let { "Marks: $it" }
                        ?: ""
                    Card(
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().clickable(enabled = subTab == 2) { openTicket = item }
                    ) {
                        Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(label, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            if (status.isNotBlank()) Text(status.uppercase(), style = MaterialTheme.typography.labelSmall, color = CeruleanBlue)
                        }
                    }
                }
            }
        }
    }
}
