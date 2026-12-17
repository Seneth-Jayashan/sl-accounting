package com.slaccounting.admin.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.slaccounting.shared.network.ApiClient
import com.slaccounting.shared.theme.*
import com.slaccounting.shared.ui.*
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*
import java.time.YearMonth

@Composable
fun AdminStudentsAndEnrollmentsScreen(apiClient: ApiClient) {
    val scope = rememberCoroutineScope()
    var mode by remember { mutableStateOf(0) } // 0: Enrollments, 1: Users
    var enrollments by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var usersList by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var search by remember { mutableStateOf("") }
    var filterChip by remember { mutableStateOf("All") }
    var loading by remember { mutableStateOf(true) }
    var statusFeedback by remember { mutableStateOf<Pair<String, Boolean>?>(null) }

    val monthChoices = remember {
        val now = YearMonth.now()
        (0..11).map { now.minusMonths(it.toLong()).toString() }
    }

    var grantTargetId by remember { mutableStateOf<String?>(null) }
    var grantMonth by remember { mutableStateOf(monthChoices.firstOrNull() ?: "2026-12") }
    var grantNote by remember { mutableStateOf("") }

    var showCreateUser by remember { mutableStateOf(false) }

    fun loadData() {
        scope.launch {
            loading = true
            if (mode == 0) {
                apiClient.getJson("/enrollments").onSuccess { raw ->
                    val arr = runCatching {
                        val el = apiClient.json.parseToJsonElement(raw)
                        if (el is JsonArray) el else el.jsonObject["enrollments"]?.jsonArray ?: JsonArray(emptyList())
                    }.getOrElse { JsonArray(emptyList()) }
                    enrollments = arr.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
                }.onFailure { statusFeedback = (it.message ?: "Failed to load enrollments") to true }
            } else {
                apiClient.getJson("/admin/users?limit=100").onSuccess { raw ->
                    val arr = runCatching { apiClient.json.parseToJsonElement(raw).jsonObject["users"]?.jsonArray }.getOrNull() ?: JsonArray(emptyList())
                    usersList = arr.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
                }.onFailure { statusFeedback = (it.message ?: "Failed to load users") to true }
            }
            loading = false
        }
    }

    LaunchedEffect(mode) {
        search = ""
        filterChip = "All"
        loadData()
    }

    if (grantTargetId != null) {
        AlertDialog(
            onDismissRequest = { grantTargetId = null },
            title = { Text("Grant Month Access", fontWeight = FontWeight.Bold, color = PrussianBlue) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Tap a month to grant manual access without payment:", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        monthChoices.forEach { m ->
                            FilterChip(selected = grantMonth == m, onClick = { grantMonth = m }, label = { Text(m) })
                        }
                    }
                    OutlinedTextField(value = grantMonth, onValueChange = { grantMonth = it }, label = { Text("Selected Month (YYYY-MM)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = grantNote, onValueChange = { grantNote = it }, label = { Text("Admin Reason / Note") }, singleLine = true, modifier = Modifier.fillMaxWidth())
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
                                statusFeedback = "Granted manual access for $m" to false
                                loadData()
                            }
                            .onFailure { statusFeedback = (it.message ?: "Grant failed") to true }
                    }
                }) { Text("Grant Access") }
            },
            dismissButton = { TextButton(onClick = { grantTargetId = null }) { Text("Cancel") } }
        )
    }

    if (showCreateUser) {
        var firstName by remember { mutableStateOf("") }
        var lastName by remember { mutableStateOf("") }
        var email by remember { mutableStateOf("") }
        var phone by remember { mutableStateOf("") }
        var password by remember { mutableStateOf("") }
        var role by remember { mutableStateOf("student") }
        AlertDialog(
            onDismissRequest = { showCreateUser = false },
            title = { Text("Create User Account", fontWeight = FontWeight.Bold, color = PrussianBlue) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = firstName, onValueChange = { firstName = it }, label = { Text("First Name") }, singleLine = true)
                    OutlinedTextField(value = lastName, onValueChange = { lastName = it }, label = { Text("Last Name") }, singleLine = true)
                    OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Email") }, singleLine = true)
                    OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Phone") }, singleLine = true)
                    OutlinedTextField(value = password, onValueChange = { password = it }, label = { Text("Password") }, visualTransformation = PasswordVisualTransformation(), singleLine = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("student", "teacher", "admin").forEach { r ->
                            FilterChip(selected = role == r, onClick = { role = r }, label = { Text(r.uppercase()) })
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = firstName.isNotBlank() && email.isNotBlank() && password.length >= 6,
                    onClick = {
                        showCreateUser = false
                        scope.launch {
                            val body = buildJsonObject {
                                put("firstName", firstName.trim())
                                put("lastName", lastName.trim())
                                put("email", email.trim())
                                put("phoneNumber", phone.trim())
                                put("password", password)
                                put("role", role)
                            }.toString()
                            apiClient.postJson("/admin/users", body)
                                .onSuccess {
                                    statusFeedback = "User created!" to false
                                    loadData()
                                }
                                .onFailure { statusFeedback = (it.message ?: "Create failed") to true }
                        }
                    }
                ) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showCreateUser = false }) { Text("Cancel") } }
        )
    }

    Column(modifier = Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ModernHeroBanner(
            badge = "USER & ENROLLMENT CONTROL",
            title = if (mode == 0) "Student Enrollments" else "Users Directory",
            subtitle = if (mode == 0) "Approve payments, grant previous/custom months manually, or revoke access." else "Create accounts, lock/unlock users, and manage roles."
        )

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = mode == 0, onClick = { mode = 0 }, label = { Text("Enrollments") }, modifier = Modifier.weight(1f))
            FilterChip(selected = mode == 1, onClick = { mode = 1 }, label = { Text("All Users") }, modifier = Modifier.weight(1f))
            if (mode == 1) {
                Button(onClick = { showCreateUser = true }, shape = RoundedCornerShape(12.dp)) {
                    Icon(Icons.Default.PersonAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Add")
                }
            }
        }

        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            placeholder = { Text(if (mode == 0) "Search student, email, or class..." else "Search name, email, or phone...") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            trailingIcon = {
                if (search.isNotEmpty()) IconButton(onClick = { search = "" }) { Icon(Icons.Default.Close, contentDescription = "Clear") }
            },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        )

        val chips = if (mode == 0) listOf("All", "Paid", "Unpaid", "Manual Grant") else listOf("All", "Student", "Teacher", "Admin")
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            chips.forEach { c ->
                FilterChip(selected = filterChip == c, onClick = { filterChip = c }, label = { Text(c) })
            }
        }

        statusFeedback?.let { (msg, isErr) -> FeedbackBanner(message = msg, isError = isErr) }

        if (loading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else if (mode == 0) {
            val filtered = enrollments.filter { enr ->
                val matchesSearch = search.isBlank() || enr.toString().contains(search.trim(), ignoreCase = true)
                val status = enr["paymentStatus"]?.jsonPrimitive?.contentOrNull ?: "unpaid"
                val manualCount = enr["grantedMonths"]?.jsonArray?.size ?: 0
                val matchesChip = when (filterChip) {
                    "Paid" -> status == "paid"
                    "Unpaid" -> status != "paid"
                    "Manual Grant" -> manualCount > 0
                    else -> true
                }
                matchesSearch && matchesChip
            }

            if (filtered.isEmpty()) {
                EmptyStateView(Icons.Default.People, "No Enrollments Match", "Adjust your search or status filter.")
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(filtered) { enr ->
                        val eid = enr["_id"]?.jsonPrimitive?.contentOrNull.orEmpty()
                        val stObj = enr["student"]?.jsonObject
                        val studentName = "${stObj?.get("firstName")?.jsonPrimitive?.contentOrNull.orEmpty()} ${stObj?.get("lastName")?.jsonPrimitive?.contentOrNull.orEmpty()}".trim().ifEmpty { stObj?.get("email")?.jsonPrimitive?.contentOrNull ?: "Student" }
                        val emailText = stObj?.get("email")?.jsonPrimitive?.contentOrNull.orEmpty()
                        val className = enr["class"]?.jsonObject?.get("name")?.jsonPrimitive?.contentOrNull
                            ?: enr["lessonPack"]?.jsonObject?.get("title")?.jsonPrimitive?.contentOrNull
                            ?: "Enrollment"
                        val status = enr["paymentStatus"]?.jsonPrimitive?.contentOrNull ?: "unpaid"
                        val grantedMonths = enr["grantedMonths"]?.jsonArray?.mapNotNull { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull() } ?: emptyList()

                        ModernCard(modifier = Modifier.fillMaxWidth()) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(studentName, fontWeight = FontWeight.Bold, color = PrussianBlue)
                                    if (emailText.isNotBlank()) Text(emailText, style = MaterialTheme.typography.labelSmall, color = TextMuted)
                                }
                                StatusPill(
                                    text = status.uppercase(),
                                    bgColor = if (status == "paid") EmeraldSuccess.copy(alpha = 0.12f) else AmberWarn.copy(alpha = 0.15f),
                                    textColor = if (status == "paid") EmeraldSuccess else AmberWarn
                                )
                            }
                            Text(className, style = MaterialTheme.typography.bodyMedium, color = CeruleanBlue, fontWeight = FontWeight.SemiBold)
                            if (grantedMonths.isNotEmpty()) {
                                Text("Granted Months (tap to revoke):", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    grantedMonths.forEach { gm ->
                                        AssistChip(
                                            onClick = {
                                                scope.launch {
                                                    val body = buildJsonObject { put("months", JsonArray(listOf(JsonPrimitive(gm)))) }.toString()
                                                    apiClient.patchJson("/enrollments/$eid/revoke-access", body)
                                                        .onSuccess {
                                                            statusFeedback = "Revoked access for $gm" to false
                                                            loadData()
                                                        }
                                                }
                                            },
                                            label = { Text("$gm ✕", fontSize = 11.sp) }
                                        )
                                    }
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (status != "paid" && eid.isNotBlank()) {
                                    Button(onClick = {
                                        scope.launch {
                                            apiClient.putJson("/enrollments/$eid", """{"paymentStatus":"paid","isActive":true}""")
                                                .onSuccess {
                                                    statusFeedback = "Marked as paid!" to false
                                                    loadData()
                                                }
                                        }
                                    }, shape = RoundedCornerShape(10.dp)) { Text("Mark Paid") }
                                }
                                if (eid.isNotBlank()) {
                                    OutlinedButton(onClick = {
                                        grantTargetId = eid
                                        grantNote = ""
                                    }, shape = RoundedCornerShape(10.dp)) {
                                        Icon(Icons.Default.CalendarMonth, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Grant Month")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            val filteredUsers = usersList.filter { u ->
                val matchesSearch = search.isBlank() || u.toString().contains(search.trim(), ignoreCase = true)
                val r = u["role"]?.jsonPrimitive?.contentOrNull ?: "student"
                val matchesChip = filterChip == "All" || r.equals(filterChip, ignoreCase = true)
                matchesSearch && matchesChip
            }
            if (filteredUsers.isEmpty()) {
                EmptyStateView(Icons.Default.People, "No Users Match", "Try another search term or role.")
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(filteredUsers) { u ->
                        val uid = u["_id"]?.jsonPrimitive?.contentOrNull.orEmpty()
                        val fullName = "${u["firstName"]?.jsonPrimitive?.contentOrNull.orEmpty()} ${u["lastName"]?.jsonPrimitive?.contentOrNull.orEmpty()}".trim().ifEmpty { "User" }
                        val email = u["email"]?.jsonPrimitive?.contentOrNull.orEmpty()
                        val role = u["role"]?.jsonPrimitive?.contentOrNull ?: "student"
                        val isLocked = u["isLocked"]?.jsonPrimitive?.booleanOrNull == true
                        val isActive = u["isActive"]?.jsonPrimitive?.booleanOrNull != false

                        ModernCard(modifier = Modifier.fillMaxWidth()) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(fullName, fontWeight = FontWeight.Bold, color = PrussianBlue)
                                    Text(email, style = MaterialTheme.typography.bodySmall, color = TextMuted)
                                }
                                StatusPill(text = role.uppercase())
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = {
                                    scope.launch {
                                        val action = if (isLocked) "unlock" else "lock"
                                        apiClient.patchJson("/admin/users/$uid/$action", "{}")
                                            .onSuccess {
                                                statusFeedback = "Account ${action}ed!" to false
                                                loadData()
                                            }
                                    }
                                }, shape = RoundedCornerShape(10.dp)) {
                                    Text(if (isLocked) "Unlock" else "Lock")
                                }
                                OutlinedButton(onClick = {
                                    scope.launch {
                                        val action = if (isActive) "deactivate" else "activate"
                                        apiClient.patchJson("/admin/users/$uid/$action", "{}")
                                            .onSuccess {
                                                statusFeedback = "Account ${action}d!" to false
                                                loadData()
                                            }
                                    }
                                }, shape = RoundedCornerShape(10.dp)) {
                                    Text(if (isActive) "Deactivate" else "Activate")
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
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    val adminId = apiClient.tokenStore.currentUser?.id.orEmpty()
    var subTab by remember { mutableStateOf(0) } // 0: Payments, 1: Lesson Packs, 2: Essays, 3: Tutes, 4: Tickets
    var search by remember { mutableStateOf("") }
    var filterChip by remember { mutableStateOf("All") }
    var list by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var batches by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var feedback by remember { mutableStateOf<Pair<String, Boolean>?>(null) }

    var gradeTargetId by remember { mutableStateOf<String?>(null) }
    var gradeMarks by remember { mutableStateOf("") }
    var gradeFeedback by remember { mutableStateOf("") }

    var uploadPackId by remember { mutableStateOf<String?>(null) }
    var showCreatePack by remember { mutableStateOf(false) }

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
                1 -> {
                    apiClient.getJson("/lesson-packs").onSuccess { raw ->
                        val arr = runCatching { apiClient.json.parseToJsonElement(raw).jsonObject["data"]?.jsonArray }.getOrNull() ?: JsonArray(emptyList())
                        list = arr.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
                    }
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
                2 -> apiClient.getJson("/paper-submissions").onSuccess { raw ->
                    val arr = runCatching {
                        val el = apiClient.json.parseToJsonElement(raw)
                        if (el is JsonArray) el else el.jsonObject["data"]?.jsonArray ?: el.jsonObject["submissions"]?.jsonArray ?: JsonArray(emptyList())
                    }.getOrElse { JsonArray(emptyList()) }
                    list = arr.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
                }
                3 -> apiClient.getJson("/tute-delivery").onSuccess { raw ->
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
                    apiClient.uploadMultipart("/lesson-packs/$pid/attachments", "attachment", "pack-material-${System.currentTimeMillis()}.$ext", bytes, mime)
                        .onSuccess {
                            feedback = "Attachment uploaded to Lesson Pack!" to false
                            load()
                        }
                        .onFailure { feedback = (it.message ?: "Upload failed") to true }
                }
            }
        }
    }

    LaunchedEffect(subTab) {
        openTicket = null
        search = ""
        filterChip = "All"
        feedback = null
        load()
    }

    if (showCreatePack) {
        var packTitle by remember { mutableStateOf("") }
        var packDesc by remember { mutableStateOf("") }
        var packPrice by remember { mutableStateOf("2500") }
        var selectedBatchIds by remember { mutableStateOf(setOf<String>()) }
        var publishNow by remember { mutableStateOf(true) }
        AlertDialog(
            onDismissRequest = { showCreatePack = false },
            title = { Text("Create Lesson Pack", fontWeight = FontWeight.Bold, color = PrussianBlue) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = packTitle, onValueChange = { packTitle = it }, label = { Text("Pack Title") }, singleLine = true)
                    OutlinedTextField(value = packDesc, onValueChange = { packDesc = it }, label = { Text("Description") }, singleLine = true)
                    OutlinedTextField(value = packPrice, onValueChange = { packPrice = it }, label = { Text("Price (LKR)") }, singleLine = true)
                    if (batches.isNotEmpty()) {
                        Text("Select One or More Batches:", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            batches.forEach { (bid, bname) ->
                                FilterChip(
                                    selected = bid in selectedBatchIds,
                                    onClick = { selectedBatchIds = if (bid in selectedBatchIds) selectedBatchIds - bid else selectedBatchIds + bid },
                                    label = { Text(bname) }
                                )
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = publishNow, onCheckedChange = { publishNow = it })
                        Text("Publish immediately")
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = packTitle.isNotBlank(),
                    onClick = {
                        showCreatePack = false
                        scope.launch {
                            val body = buildJsonObject {
                                put("title", packTitle.trim())
                                put("description", packDesc.trim())
                                put("price", packPrice.toDoubleOrNull() ?: 0.0)
                                put("isPublished", publishNow)
                                put("batches", JsonArray(selectedBatchIds.map { JsonPrimitive(it) }).toString())
                            }.toString()
                            apiClient.postJson("/lesson-packs", body)
                                .onSuccess {
                                    feedback = "Lesson Pack created!" to false
                                    load()
                                }
                                .onFailure { feedback = (it.message ?: "Failed") to true }
                        }
                    }
                ) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showCreatePack = false }) { Text("Cancel") } }
        )
    }

    if (gradeTargetId != null) {
        AlertDialog(
            onDismissRequest = { gradeTargetId = null },
            title = { Text("Grade Essay Submission", fontWeight = FontWeight.Bold, color = PrussianBlue) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = gradeMarks, onValueChange = { gradeMarks = it }, label = { Text("Marks") }, singleLine = true)
                    OutlinedTextField(value = gradeFeedback, onValueChange = { gradeFeedback = it }, label = { Text("Feedback") }, minLines = 2)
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
                            feedback = "Essay graded!" to false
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
        Column(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { openTicket = null }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = PrussianBlue) }
                Text(openTicket!!["subject"]?.jsonPrimitive?.contentOrNull ?: openTicket!!["title"]?.jsonPrimitive?.contentOrNull ?: "Ticket Chat", fontWeight = FontWeight.Bold, color = PrussianBlue)
            }
            LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(ticketChats) { c ->
                    val role = c["senderRole"]?.jsonPrimitive?.contentOrNull ?: "user"
                    val isAdmin = role == "admin" || role == "teacher"
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = if (isAdmin) Alignment.End else Alignment.Start) {
                        Surface(
                            color = if (isAdmin) PrussianBlue else Color.White,
                            shape = RoundedCornerShape(14.dp),
                            border = if (isAdmin) null else BorderStroke(1.dp, CardBorder),
                            modifier = Modifier.widthIn(max = 310.dp)
                        ) {
                            Column(Modifier.padding(12.dp)) {
                                Text(role.uppercase(), style = MaterialTheme.typography.labelSmall, color = if (isAdmin) JasmineGold else CeruleanBlue, fontWeight = FontWeight.Bold)
                                Text(c["message"]?.jsonPrimitive?.contentOrNull ?: "", color = if (isAdmin) Color.White else PrussianBlue)
                            }
                        }
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = replyText, onValueChange = { replyText = it }, placeholder = { Text("Admin reply...") }, modifier = Modifier.weight(1f), singleLine = true, shape = RoundedCornerShape(14.dp))
                FilledIconButton(onClick = {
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

    val filtered = list.filter { item ->
        val matchesSearch = search.isBlank() || item.toString().contains(search.trim(), ignoreCase = true)
        val status = item["status"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val matchesChip = when {
            filterChip == "All" -> true
            subTab == 0 && filterChip == "Pending" -> status.equals("pending", true)
            subTab == 0 && filterChip == "Completed" -> status.equals("completed", true)
            subTab == 3 && filterChip == "Pending" -> !status.equals("sent", true)
            subTab == 3 && filterChip == "Sent" -> status.equals("sent", true)
            else -> true
        }
        matchesSearch && matchesChip
    }

    Column(modifier = Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ModernHeroBanner(
            badge = "OPERATIONS CENTER",
            title = when (subTab) {
                0 -> "Payments & Bank Slips"
                1 -> "Lesson Packs & Documents"
                2 -> "Essay Paper Marking"
                3 -> "Tute Dispatch Queue"
                else -> "Support Tickets"
            },
            subtitle = "Review slips, attach PDF/Word files, grade essays, dispatch tutes & reply to students."
        )

        ScrollableTabRow(selectedTabIndex = subTab, edgePadding = 0.dp, containerColor = Color.Transparent) {
            Tab(selected = subTab == 0, onClick = { subTab = 0 }, text = { Text("Payments") })
            Tab(selected = subTab == 1, onClick = { subTab = 1 }, text = { Text("Lesson Packs") })
            Tab(selected = subTab == 2, onClick = { subTab = 2 }, text = { Text("Essays") })
            Tab(selected = subTab == 3, onClick = { subTab = 3 }, text = { Text("Tutes") })
            Tab(selected = subTab == 4, onClick = { subTab = 4 }, text = { Text("Tickets") })
        }

        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            placeholder = { Text("Search records...") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            trailingIcon = {
                if (search.isNotEmpty()) IconButton(onClick = { search = "" }) { Icon(Icons.Default.Close, contentDescription = "Clear") }
            },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        )

        if (subTab == 0 || subTab == 3) {
            val opts = if (subTab == 0) listOf("All", "Pending", "Completed") else listOf("All", "Pending", "Sent")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                opts.forEach { o -> FilterChip(selected = filterChip == o, onClick = { filterChip = o }, label = { Text(o) }) }
            }
        }

        if (subTab == 1) {
            Button(onClick = { showCreatePack = true }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Create New Lesson Pack", fontWeight = FontWeight.Bold)
            }
        }

        feedback?.let { (msg, isErr) -> FeedbackBanner(message = msg, isError = isErr) }

        if (loading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else if (filtered.isEmpty()) {
            EmptyStateView(Icons.Default.Inbox, "Nothing Found", "No records matched your search or filter.")
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(filtered) { item ->
                    val id = item["_id"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    ModernCard(
                        onClick = if (subTab == 4) { { openTicket = item } } else null,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        when (subTab) {
                            0 -> {
                                val st = item["status"]?.jsonPrimitive?.contentOrNull ?: "pending"
                                val student = item["enrollment"]?.jsonObject?.get("student")?.jsonObject
                                val studentName = "${student?.get("firstName")?.jsonPrimitive?.contentOrNull.orEmpty()} ${student?.get("lastName")?.jsonPrimitive?.contentOrNull.orEmpty()}".trim().ifEmpty { student?.get("email")?.jsonPrimitive?.contentOrNull ?: "Student" }
                                val slip = item["slipUrl"]?.jsonPrimitive?.contentOrNull ?: item["receiptUrl"]?.jsonPrimitive?.contentOrNull
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(studentName, fontWeight = FontWeight.Bold, color = PrussianBlue)
                                        Text("LKR ${item["amount"]?.jsonPrimitive?.contentOrNull ?: "0"} • Month: ${item["targetMonth"]?.jsonPrimitive?.contentOrNull ?: "-"}", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                                    }
                                    StatusPill(
                                        text = st.uppercase(),
                                        bgColor = if (st == "completed") EmeraldSuccess.copy(alpha = 0.12f) else AmberWarn.copy(alpha = 0.15f),
                                        textColor = if (st == "completed") EmeraldSuccess else AmberWarn
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (!slip.isNullOrBlank()) {
                                        OutlinedButton(onClick = {
                                            val url = if (slip.startsWith("http")) slip else "${apiClient.rootBaseUrl.trimEnd('/')}$slip"
                                            uriHandler.openUri(url)
                                        }) { Text("View Slip") }
                                    }
                                    if (st == "pending" && id.isNotBlank()) {
                                        Button(onClick = {
                                            scope.launch {
                                                apiClient.putJson("/payments/$id", """{"status":"completed"}""").onSuccess {
                                                    feedback = "Payment approved!" to false
                                                    load()
                                                }
                                            }
                                        }) { Text("Approve") }
                                    }
                                }
                            }
                            1 -> {
                                val title = item["title"]?.jsonPrimitive?.contentOrNull ?: "Lesson Pack"
                                val attachments = item["attachments"]?.jsonArray ?: JsonArray(emptyList())
                                val isPub = item["isPublished"]?.jsonPrimitive?.booleanOrNull == true
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text(title, fontWeight = FontWeight.Bold, color = PrussianBlue, modifier = Modifier.weight(1f))
                                    StatusPill(text = if (isPub) "PUBLISHED" else "DRAFT")
                                }
                                Text("LKR ${item["price"]?.jsonPrimitive?.contentOrNull ?: "0"} • ${attachments.size} PDF/Word attachments", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                                if (attachments.isNotEmpty()) {
                                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        attachments.forEach { attEl ->
                                            val att = attEl.jsonObject
                                            val aid = att["_id"]?.jsonPrimitive?.contentOrNull.orEmpty()
                                            val aname = att["name"]?.jsonPrimitive?.contentOrNull ?: att["originalName"]?.jsonPrimitive?.contentOrNull ?: "File"
                                            AssistChip(
                                                onClick = {
                                                    if (aid.isNotBlank()) {
                                                        scope.launch {
                                                            apiClient.deleteJson("/lesson-packs/$id/attachments/$aid").onSuccess {
                                                                feedback = "Removed attachment '$aname'" to false
                                                                load()
                                                            }
                                                        }
                                                    }
                                                },
                                                label = { Text("$aname ✕", fontSize = 11.sp) }
                                            )
                                        }
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(onClick = {
                                        uploadPackId = id
                                        attPicker.launch(arrayOf("application/pdf", "application/msword", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"))
                                    }) {
                                        Icon(Icons.Default.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Upload PDF/Word")
                                    }
                                    OutlinedButton(onClick = {
                                        scope.launch {
                                            apiClient.patchJson("/lesson-packs/$id/publish", "{}").onSuccess { load() }
                                        }
                                    }) { Text(if (isPub) "Unpublish" else "Publish") }
                                }
                            }
                            2 -> {
                                val paper = item["paperName"]?.jsonPrimitive?.contentOrNull ?: "Essay"
                                val marks = item["marks"]?.jsonPrimitive?.contentOrNull
                                val fileUrl = item["fileUrl"]?.jsonPrimitive?.contentOrNull
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text(paper, fontWeight = FontWeight.Bold, color = PrussianBlue, modifier = Modifier.weight(1f))
                                    StatusPill(
                                        text = if (marks != null) "MARKS: $marks" else "UNGRADED",
                                        bgColor = if (marks != null) EmeraldSuccess.copy(alpha = 0.12f) else AmberWarn.copy(alpha = 0.15f),
                                        textColor = if (marks != null) EmeraldSuccess else AmberWarn
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (!fileUrl.isNullOrBlank()) {
                                        OutlinedButton(onClick = {
                                            val url = if (fileUrl.startsWith("http")) fileUrl else "${apiClient.rootBaseUrl.trimEnd('/')}$fileUrl"
                                            uriHandler.openUri(url)
                                        }) { Text("Open Paper") }
                                    }
                                    Button(onClick = {
                                        gradeTargetId = id
                                        gradeMarks = marks.orEmpty()
                                        gradeFeedback = item["feedback"]?.jsonPrimitive?.contentOrNull.orEmpty()
                                    }) { Text("Grade") }
                                }
                            }
                            3 -> {
                                val st = item["status"]?.jsonPrimitive?.contentOrNull ?: "pending"
                                val email = item["student"]?.jsonObject?.get("email")?.jsonPrimitive?.contentOrNull ?: "Student"
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(item["tuteName"]?.jsonPrimitive?.contentOrNull ?: "Monthly Tute", fontWeight = FontWeight.Bold, color = PrussianBlue)
                                        Text("$email • Month: ${item["targetMonth"]?.jsonPrimitive?.contentOrNull ?: "-"}", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                                    }
                                    StatusPill(text = st.uppercase())
                                }
                                if (st != "sent" && id.isNotBlank()) {
                                    Button(onClick = {
                                        scope.launch {
                                            apiClient.putJson("/tute-delivery/$id/mark-sent", "{}").onSuccess {
                                                feedback = "Tute marked as sent!" to false
                                                load()
                                            }
                                        }
                                    }) { Text("Mark Sent") }
                                }
                            }
                            else -> {
                                val subj = item["subject"]?.jsonPrimitive?.contentOrNull ?: item["title"]?.jsonPrimitive?.contentOrNull ?: "Support Ticket"
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(subj, fontWeight = FontWeight.Bold, color = PrussianBlue)
                                        Text("Tap to open student conversation", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                                    }
                                    StatusPill(text = item["status"]?.jsonPrimitive?.contentOrNull?.uppercase() ?: "OPEN")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
