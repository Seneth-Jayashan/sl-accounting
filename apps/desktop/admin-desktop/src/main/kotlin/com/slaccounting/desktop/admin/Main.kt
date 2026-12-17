package com.slaccounting.desktop.admin

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.slaccounting.desktop.shared.auth.DesktopTokenStore
import com.slaccounting.desktop.shared.network.DesktopApiClient
import com.slaccounting.desktop.shared.ui.*
import com.slaccounting.desktop.shared.update.DesktopUpdateGate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import java.time.YearMonth
import javax.swing.JFileChooser
import javax.swing.filechooser.FileNameExtensionFilter

private enum class AdminNav(val label: String, val icon: ImageVector) {
    DASHBOARD("Dashboard", Icons.Default.Dashboard),
    ENROLLMENTS("Enrollments", Icons.Default.People),
    USERS("Users", Icons.Default.ManageAccounts),
    CLASSES("Classes & Chat", Icons.Default.School),
    PACKS("Lesson Packs", Icons.Default.VideoLibrary),
    QUIZZES("Quizzes & Word", Icons.Default.Quiz),
    ESSAYS("Essays", Icons.Default.Description),
    PAYMENTS("Payments", Icons.Default.Payments),
    TUTES("Tute Dispatch", Icons.Default.LocalShipping),
    TICKETS("Support", Icons.Default.SupportAgent),
    CONTENT("Batches & Updates", Icons.Default.Campaign)
}

fun main() = application {
    val tokenStore = remember { DesktopTokenStore("admin-desktop") }
    val apiClient = remember { DesktopApiClient(BuildInfo.API_URL, BuildInfo.ROOT_URL, tokenStore) }

    Window(
        onCloseRequest = ::exitApplication,
        title = "SL Accounting — Admin Portal (v${BuildInfo.VERSION_NAME})",
        icon = rememberAppWindowIcon(),
        state = rememberWindowState(width = 1360.dp, height = 860.dp)
    ) {
        DesktopTheme {
            var isLoggedIn by remember { mutableStateOf(!tokenStore.accessToken.isNullOrBlank()) }

            DesktopUpdateGate(
                appKey = "admin-desktop",
                currentVersionCode = BuildInfo.VERSION_CODE,
                rootBaseUrl = BuildInfo.ROOT_URL
            )

            if (!isLoggedIn) {
                DesktopLoginScreen(
                    appTitle = "SL Accounting Admin",
                    subtitle = "Native Desktop Portal • Manage Students, Enrollments, Classes, Quizzes, Payments & Support",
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
    val adminId = user?.id.orEmpty()

    var searchQuery by remember { mutableStateOf("") }
    var filterChip by remember { mutableStateOf("All") }
    var itemsList by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var batches by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<Pair<String, Boolean>?>(null) }

    // Dashboard KPIs
    var kpiStudents by remember { mutableStateOf("-") }
    var kpiClasses by remember { mutableStateOf("-") }
    var kpiRevenue by remember { mutableStateOf("-") }
    var kpiPendingSlips by remember { mutableStateOf("-") }
    var recentActivity by remember { mutableStateOf<List<JsonObject>>(emptyList()) }

    val monthChoices = remember {
        val now = YearMonth.now()
        (0..11).map { now.minusMonths(it.toLong()).toString() }
    }

    // Dialog states
    var grantTargetId by remember { mutableStateOf<String?>(null) }
    var grantMonth by remember { mutableStateOf(monthChoices.first()) }
    var grantNote by remember { mutableStateOf("") }

    var chatClass by remember { mutableStateOf<Pair<String, String>?>(null) }

    var promoTargetId by remember { mutableStateOf<String?>(null) }
    var promoUrlInput by remember { mutableStateOf("") }
    var showCreateClass by remember { mutableStateOf(false) }

    var showCreatePack by remember { mutableStateOf(false) }
    var showCreateUser by remember { mutableStateOf(false) }
    var showCreateBatch by remember { mutableStateOf(false) }
    var showCreateAnn by remember { mutableStateOf(false) }
    var analyticsText by remember { mutableStateOf<String?>(null) }

    var gradeTargetId by remember { mutableStateOf<String?>(null) }
    var gradeMarks by remember { mutableStateOf("") }
    var gradeFeedback by remember { mutableStateOf("") }

    var openTicket by remember { mutableStateOf<JsonObject?>(null) }
    var ticketChats by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var replyText by remember { mutableStateOf("") }

    fun fetchBatches() {
        scope.launch {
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
    }

    fun loadTab(nav: AdminNav) {
        scope.launch {
            loading = true
            itemsList = emptyList()
            when (nav) {
                AdminNav.DASHBOARD -> {
                    apiClient.getJson("/admin/dashboard/summary").onSuccess { raw ->
                        val obj = runCatching { apiClient.json.parseToJsonElement(raw).jsonObject }.getOrNull()
                        val stats = obj?.get("stats")?.jsonObject
                        kpiStudents = stats?.get("totalStudents")?.jsonPrimitive?.contentOrNull ?: "-"
                        kpiClasses = stats?.get("activeClasses")?.jsonPrimitive?.contentOrNull ?: "-"
                        kpiRevenue = stats?.get("totalRevenue")?.jsonPrimitive?.contentOrNull ?: "-"
                        recentActivity = obj?.get("recentActivity")?.jsonArray?.mapNotNull { runCatching { it.jsonObject }.getOrNull() } ?: emptyList()
                    }
                    apiClient.getJson("/payments?status=pending").onSuccess { raw ->
                        val arr = runCatching {
                            val el = apiClient.json.parseToJsonElement(raw)
                            if (el is JsonArray) el else el.jsonObject["payments"]?.jsonArray ?: JsonArray(emptyList())
                        }.getOrElse { JsonArray(emptyList()) }
                        kpiPendingSlips = arr.size.toString()
                    }
                    fetchBatches()
                }
                AdminNav.ENROLLMENTS -> {
                    apiClient.getJson("/enrollments").onSuccess { raw ->
                        val arr = runCatching {
                            val el = apiClient.json.parseToJsonElement(raw)
                            if (el is JsonArray) el else el.jsonObject["enrollments"]?.jsonArray ?: JsonArray(emptyList())
                        }.getOrElse { JsonArray(emptyList()) }
                        itemsList = arr.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
                    }.onFailure { feedback = (it.message ?: "Failed to load enrollments") to true }
                }
                AdminNav.USERS -> {
                    apiClient.getJson("/admin/users?limit=150").onSuccess { raw ->
                        val arr = runCatching { apiClient.json.parseToJsonElement(raw).jsonObject["users"]?.jsonArray }.getOrNull() ?: JsonArray(emptyList())
                        itemsList = arr.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
                    }
                    fetchBatches()
                }
                AdminNav.CLASSES -> {
                    apiClient.getJson("/classes").onSuccess { raw ->
                        val arr = runCatching {
                            val el = apiClient.json.parseToJsonElement(raw)
                            if (el is JsonArray) el else el.jsonObject["classes"]?.jsonArray ?: JsonArray(emptyList())
                        }.getOrElse { JsonArray(emptyList()) }
                        itemsList = arr.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
                    }
                    fetchBatches()
                }
                AdminNav.PACKS -> {
                    apiClient.getJson("/lesson-packs").onSuccess { raw ->
                        val arr = runCatching { apiClient.json.parseToJsonElement(raw).jsonObject["data"]?.jsonArray }.getOrNull() ?: JsonArray(emptyList())
                        itemsList = arr.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
                    }
                    fetchBatches()
                }
                AdminNav.QUIZZES -> {
                    apiClient.getJson("/quizzes/all").onSuccess { raw ->
                        val arr = runCatching { apiClient.json.parseToJsonElement(raw).jsonObject["data"]?.jsonArray }.getOrNull() ?: JsonArray(emptyList())
                        itemsList = arr.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
                    }
                }
                AdminNav.ESSAYS -> {
                    apiClient.getJson("/paper-submissions").onSuccess { raw ->
                        val arr = runCatching {
                            val el = apiClient.json.parseToJsonElement(raw)
                            if (el is JsonArray) el else el.jsonObject["data"]?.jsonArray ?: el.jsonObject["submissions"]?.jsonArray ?: JsonArray(emptyList())
                        }.getOrElse { JsonArray(emptyList()) }
                        itemsList = arr.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
                    }
                }
                AdminNav.PAYMENTS -> {
                    apiClient.getJson("/payments").onSuccess { raw ->
                        val arr = runCatching {
                            val el = apiClient.json.parseToJsonElement(raw)
                            if (el is JsonArray) el else el.jsonObject["payments"]?.jsonArray ?: JsonArray(emptyList())
                        }.getOrElse { JsonArray(emptyList()) }
                        itemsList = arr.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
                    }
                }
                AdminNav.TUTES -> {
                    apiClient.getJson("/tute-delivery").onSuccess { raw ->
                        val arr = runCatching {
                            val el = apiClient.json.parseToJsonElement(raw)
                            if (el is JsonArray) el else el.jsonObject["deliveries"]?.jsonArray ?: JsonArray(emptyList())
                        }.getOrElse { JsonArray(emptyList()) }
                        itemsList = arr.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
                    }
                }
                AdminNav.TICKETS -> {
                    apiClient.getJson("/tickets").onSuccess { raw ->
                        val arr = runCatching {
                            val el = apiClient.json.parseToJsonElement(raw)
                            if (el is JsonArray) el else el.jsonObject["tickets"]?.jsonArray ?: JsonArray(emptyList())
                        }.getOrElse { JsonArray(emptyList()) }
                        itemsList = arr.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
                    }
                }
                AdminNav.CONTENT -> {
                    apiClient.getJson("/announcements").onSuccess { raw ->
                        val arr = runCatching {
                            val el = apiClient.json.parseToJsonElement(raw)
                            if (el is JsonArray) el else el.jsonObject["announcements"]?.jsonArray ?: el.jsonObject["data"]?.jsonArray ?: JsonArray(emptyList())
                        }.getOrElse { JsonArray(emptyList()) }
                        itemsList = arr.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
                    }
                    fetchBatches()
                }
            }
            loading = false
        }
    }

    LaunchedEffect(active) {
        searchQuery = ""
        filterChip = "All"
        chatClass = null
        openTicket = null
        feedback = null
        loadTab(active)
    }

    // Dialogs
    if (grantTargetId != null) {
        AlertDialog(
            onDismissRequest = { grantTargetId = null },
            title = { Text("Grant Month Access Manually", fontWeight = FontWeight.Bold, color = PrussianBlue) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Click a month chip below (YYYY-MM):", fontSize = 12.sp, color = TextMuted)
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        monthChoices.forEach { m ->
                            FilterChip(selected = grantMonth == m, onClick = { grantMonth = m }, label = { Text(m) })
                        }
                    }
                    OutlinedTextField(value = grantMonth, onValueChange = { grantMonth = it }, label = { Text("Month (YYYY-MM)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = grantNote, onValueChange = { grantNote = it }, label = { Text("Note (Optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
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
                                feedback = "Granted manual month access for $m!" to false
                                loadTab(AdminNav.ENROLLMENTS)
                            }
                            .onFailure { feedback = (it.message ?: "Grant failed") to true }
                    }
                }) { Text("Grant Access") }
            },
            dismissButton = { TextButton(onClick = { grantTargetId = null }) { Text("Cancel") } }
        )
    }

    if (promoTargetId != null) {
        AlertDialog(
            onDismissRequest = { promoTargetId = null },
            title = { Text("Update About-Class YouTube Video", fontWeight = FontWeight.Bold, color = PrussianBlue) },
            text = {
                OutlinedTextField(value = promoUrlInput, onValueChange = { promoUrlInput = it }, label = { Text("YouTube URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())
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
                                feedback = "Class promo video saved!" to false
                                loadTab(AdminNav.CLASSES)
                            }
                            .onFailure { feedback = (it.message ?: "Save failed") to true }
                    }
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { promoTargetId = null }) { Text("Cancel") } }
        )
    }

    if (showCreateClass) {
        var cName by remember { mutableStateOf("") }
        var cDesc by remember { mutableStateOf("") }
        var cPrice by remember { mutableStateOf("2500") }
        var cType by remember { mutableStateOf("theory") }
        var cBatch by remember { mutableStateOf(batches.firstOrNull()?.first.orEmpty()) }
        var cPromo by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateClass = false },
            title = { Text("Create New Class", fontWeight = FontWeight.Bold, color = PrussianBlue) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = cName, onValueChange = { cName = it }, label = { Text("Class Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = cDesc, onValueChange = { cDesc = it }, label = { Text("Description") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = cPrice, onValueChange = { cPrice = it }, label = { Text("Monthly Fee (LKR)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = cPromo, onValueChange = { cPromo = it }, label = { Text("Promo YouTube URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("theory", "revision", "paper").forEach { t -> FilterChip(selected = cType == t, onClick = { cType = t }, label = { Text(t.uppercase()) }) }
                    }
                    if (batches.isNotEmpty()) {
                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            batches.forEach { (id, name) -> FilterChip(selected = cBatch == id, onClick = { cBatch = id }, label = { Text(name) }) }
                        }
                    }
                }
            },
            confirmButton = {
                Button(enabled = cName.isNotBlank(), onClick = {
                    showCreateClass = false
                    scope.launch {
                        val body = buildJsonObject {
                            put("name", cName.trim()); put("description", cDesc.trim())
                            put("price", cPrice.toDoubleOrNull() ?: 0.0); put("type", cType)
                            if (cBatch.isNotBlank()) put("batch", cBatch)
                            if (cPromo.isNotBlank()) put("promoVideoUrl", cPromo.trim())
                            put("isPublished", true)
                        }.toString()
                        apiClient.postJson("/classes", body).onSuccess {
                            feedback = "Class created!" to false
                            loadTab(AdminNav.CLASSES)
                        }.onFailure { feedback = (it.message ?: "Create failed") to true }
                    }
                }) { Text("Create Class") }
            },
            dismissButton = { TextButton(onClick = { showCreateClass = false }) { Text("Cancel") } }
        )
    }

    if (showCreatePack) {
        var pTitle by remember { mutableStateOf("") }
        var pDesc by remember { mutableStateOf("") }
        var pPrice by remember { mutableStateOf("2500") }
        var pBatches by remember { mutableStateOf(setOf<String>()) }
        var pPub by remember { mutableStateOf(true) }
        AlertDialog(
            onDismissRequest = { showCreatePack = false },
            title = { Text("Create Lesson Pack", fontWeight = FontWeight.Bold, color = PrussianBlue) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = pTitle, onValueChange = { pTitle = it }, label = { Text("Pack Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = pDesc, onValueChange = { pDesc = it }, label = { Text("Description") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = pPrice, onValueChange = { pPrice = it }, label = { Text("Price (LKR)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    if (batches.isNotEmpty()) {
                        Text("Select Batches (multi-select):", fontSize = 12.sp, color = TextMuted)
                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            batches.forEach { (id, name) ->
                                FilterChip(
                                    selected = id in pBatches,
                                    onClick = { pBatches = if (id in pBatches) pBatches - id else pBatches + id },
                                    label = { Text(name) }
                                )
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = pPub, onCheckedChange = { pPub = it })
                        Text("Publish immediately")
                    }
                }
            },
            confirmButton = {
                Button(enabled = pTitle.isNotBlank(), onClick = {
                    showCreatePack = false
                    scope.launch {
                        val body = buildJsonObject {
                            put("title", pTitle.trim()); put("description", pDesc.trim())
                            put("price", pPrice.toDoubleOrNull() ?: 0.0)
                            put("isPublished", pPub)
                            put("batches", JsonArray(pBatches.map { JsonPrimitive(it) }).toString())
                        }.toString()
                        apiClient.postJson("/lesson-packs", body).onSuccess {
                            feedback = "Lesson Pack created!" to false
                            loadTab(AdminNav.PACKS)
                        }.onFailure { feedback = (it.message ?: "Create failed") to true }
                    }
                }) { Text("Create Pack") }
            },
            dismissButton = { TextButton(onClick = { showCreatePack = false }) { Text("Cancel") } }
        )
    }

    if (showCreateUser) {
        var fn by remember { mutableStateOf("") }
        var ln by remember { mutableStateOf("") }
        var em by remember { mutableStateOf("") }
        var ph by remember { mutableStateOf("") }
        var pw by remember { mutableStateOf("") }
        var role by remember { mutableStateOf("student") }
        AlertDialog(
            onDismissRequest = { showCreateUser = false },
            title = { Text("Add User Account", fontWeight = FontWeight.Bold, color = PrussianBlue) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = fn, onValueChange = { fn = it }, label = { Text("First Name") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = ln, onValueChange = { ln = it }, label = { Text("Last Name") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    OutlinedTextField(value = em, onValueChange = { em = it }, label = { Text("Email") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = ph, onValueChange = { ph = it }, label = { Text("Phone") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = pw, onValueChange = { pw = it }, label = { Text("Password") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("student", "teacher", "admin").forEach { r -> FilterChip(selected = role == r, onClick = { role = r }, label = { Text(r.uppercase()) }) }
                    }
                }
            },
            confirmButton = {
                Button(enabled = fn.isNotBlank() && em.isNotBlank() && pw.length >= 6, onClick = {
                    showCreateUser = false
                    scope.launch {
                        val body = buildJsonObject {
                            put("firstName", fn.trim()); put("lastName", ln.trim())
                            put("email", em.trim()); put("phoneNumber", ph.trim())
                            put("password", pw); put("role", role)
                        }.toString()
                        apiClient.postJson("/admin/users", body).onSuccess {
                            feedback = "User account created!" to false
                            loadTab(active)
                        }.onFailure { feedback = (it.message ?: "Failed") to true }
                    }
                }) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showCreateUser = false }) { Text("Cancel") } }
        )
    }

    if (showCreateBatch) {
        var bName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateBatch = false },
            title = { Text("Create Batch", fontWeight = FontWeight.Bold, color = PrussianBlue) },
            text = { OutlinedTextField(value = bName, onValueChange = { bName = it }, label = { Text("Batch Name (e.g. 2027 A/L)") }, singleLine = true, modifier = Modifier.fillMaxWidth()) },
            confirmButton = {
                Button(enabled = bName.isNotBlank(), onClick = {
                    val n = bName.trim(); showCreateBatch = false
                    scope.launch {
                        apiClient.postJson("/batches", buildJsonObject { put("name", n) }.toString()).onSuccess {
                            feedback = "Batch '$n' created!" to false
                            loadTab(active)
                        }
                    }
                }) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showCreateBatch = false }) { Text("Cancel") } }
        )
    }

    if (showCreateAnn) {
        var aTitle by remember { mutableStateOf("") }
        var aContent by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateAnn = false },
            title = { Text("Publish Announcement", fontWeight = FontWeight.Bold, color = PrussianBlue) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = aTitle, onValueChange = { aTitle = it }, label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = aContent, onValueChange = { aContent = it }, label = { Text("Message") }, minLines = 3, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(enabled = aTitle.isNotBlank() && aContent.isNotBlank(), onClick = {
                    val t = aTitle.trim(); val c = aContent.trim(); showCreateAnn = false
                    scope.launch {
                        apiClient.postJson("/announcements", buildJsonObject { put("title", t); put("content", c); put("isPublished", true) }.toString())
                            .onSuccess {
                                feedback = "Announcement published!" to false
                                loadTab(active)
                            }
                    }
                }) { Text("Publish") }
            },
            dismissButton = { TextButton(onClick = { showCreateAnn = false }) { Text("Cancel") } }
        )
    }

    if (gradeTargetId != null) {
        AlertDialog(
            onDismissRequest = { gradeTargetId = null },
            title = { Text("Grade Essay Paper", fontWeight = FontWeight.Bold, color = PrussianBlue) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = gradeMarks, onValueChange = { gradeMarks = it }, label = { Text("Marks") }, singleLine = true)
                    OutlinedTextField(value = gradeFeedback, onValueChange = { gradeFeedback = it }, label = { Text("Teacher Feedback") }, minLines = 2)
                }
            },
            confirmButton = {
                Button(onClick = {
                    val sid = gradeTargetId!!; gradeTargetId = null
                    scope.launch {
                        apiClient.putJson("/paper-submissions/$sid/grade", buildJsonObject {
                            put("marks", gradeMarks.toIntOrNull() ?: 0); put("feedback", gradeFeedback.trim())
                        }.toString()).onSuccess {
                            feedback = "Essay graded!" to false
                            loadTab(AdminNav.ESSAYS)
                        }
                    }
                }) { Text("Save Grade") }
            },
            dismissButton = { TextButton(onClick = { gradeTargetId = null }) { Text("Cancel") } }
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

    Row(modifier = Modifier.fillMaxSize().background(SurfaceBg)) {
        // Admin Dark Sidebar
        Surface(color = PrussianBlue, modifier = Modifier.width(248.dp).fillMaxHeight()) {
            Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp)
                ) {
                    Box(modifier = Modifier.size(38.dp).clip(RoundedCornerShape(10.dp)).background(JasmineGold), contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.AdminPanelSettings, contentDescription = null, tint = PrussianBlue, modifier = Modifier.size(22.dp))
                    }
                    Column {
                        Text("SL Accounting", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                        Text("ADMIN COMMAND", color = JasmineGold, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }

                HorizontalDivider(color = Color.White.copy(alpha = 0.12f), modifier = Modifier.padding(vertical = 6.dp))

                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    AdminNav.entries.forEach { nav ->
                        val isSelected = active == nav
                        Surface(
                            onClick = { active = nav },
                            color = if (isSelected) CeruleanBlue else Color.Transparent,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(nav.icon, contentDescription = nav.label, tint = if (isSelected) JasmineGold else Color.White.copy(0.72f), modifier = Modifier.size(18.dp))
                                Text(nav.label, color = if (isSelected) Color.White else Color.White.copy(0.8f), fontSize = 13.sp, fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium)
                            }
                        }
                    }
                }

                Surface(color = Color.White.copy(alpha = 0.08f), shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(user?.fullName ?: "Admin", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("v${BuildInfo.VERSION_NAME}", color = Color.White.copy(0.6f), fontSize = 11.sp)
                        TextButton(
                            onClick = {
                                scope.launch { apiClient.logout(); onLoggedOut() }
                            },
                            contentPadding = PaddingValues(0.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = null, tint = JasmineGold, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Sign Out", color = JasmineGold, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // Main Workspace
        Box(modifier = Modifier.weight(1f).fillMaxHeight().padding(24.dp)) {
            if (chatClass != null) {
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(onClick = { chatClass = null }, shape = RoundedCornerShape(12.dp)) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Back to Classes")
                        }
                        Text("${chatClass!!.second} — Community Chat (Voice & Files)", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = PrussianBlue)
                    }
                    DesktopClassChatPanel(classId = chatClass!!.first, apiClient = apiClient)
                }
                return@Row
            }

            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                DesktopHeroBanner(
                    badge = "ADMIN PORTAL • ${active.label.uppercase()}",
                    title = when (active) {
                        AdminNav.DASHBOARD -> "Operations Overview"
                        AdminNav.ENROLLMENTS -> "Student Enrollments & Manual Access"
                        AdminNav.USERS -> "Users Directory"
                        AdminNav.CLASSES -> "Classes, Promo Videos & Community Chat"
                        AdminNav.PACKS -> "Lesson Packs & PDF / Word Attachments"
                        AdminNav.QUIZZES -> "Quizzes, Public Exams & Word Import"
                        AdminNav.ESSAYS -> "Essay Papers & Grading"
                        AdminNav.PAYMENTS -> "Payments & Bank Slip Verification"
                        AdminNav.TUTES -> "Tute Dispatch Center"
                        AdminNav.TICKETS -> "Student Support Desk"
                        AdminNav.CONTENT -> "Exam Batches & Announcements"
                    },
                    subtitle = "Desktop Native Admin Console v${BuildInfo.VERSION_NAME}",
                    trailing = {
                        OutlinedButton(
                            onClick = { loadTab(active) },
                            border = BorderStroke(1.dp, Color.White.copy(0.4f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Refresh")
                        }
                    }
                )

                feedback?.let { (msg, isErr) -> DesktopFeedbackBanner(msg, isErr, onDismiss = { feedback = null }) }

                if (active != AdminNav.DASHBOARD && active != AdminNav.CONTENT) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        DesktopSearchBar(searchQuery, { searchQuery = it }, "Search ${active.label.lowercase()}...", Modifier.weight(1f))
                        val chips = when (active) {
                            AdminNav.ENROLLMENTS -> listOf("All", "Paid", "Unpaid", "Manual Grant")
                            AdminNav.USERS -> listOf("All", "Student", "Teacher", "Admin")
                            AdminNav.CLASSES -> listOf("All", "Theory", "Revision", "Paper")
                            AdminNav.PACKS -> listOf("All", "Published", "Draft")
                            AdminNav.QUIZZES -> listOf("All", "Published", "Draft", "Public Exam")
                            AdminNav.PAYMENTS -> listOf("All", "Pending", "Completed")
                            AdminNav.TUTES -> listOf("All", "Pending", "Sent")
                            else -> emptyList()
                        }
                        if (chips.isNotEmpty()) DesktopFilterRow(chips, filterChip, { filterChip = it })

                        when (active) {
                            AdminNav.USERS -> Button(onClick = { showCreateUser = true }) { Text("+ Add User") }
                            AdminNav.CLASSES -> Button(onClick = { showCreateClass = true }) { Text("+ New Class") }
                            AdminNav.PACKS -> Button(onClick = { showCreatePack = true }) { Text("+ New Pack") }
                            AdminNav.QUIZZES -> Button(onClick = {
                                scope.launch {
                                    val chosen = withContext(Dispatchers.IO) {
                                        val fc = JFileChooser()
                                        fc.fileFilter = FileNameExtensionFilter("Word Documents (*.docx)", "docx")
                                        if (fc.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) fc.selectedFile else null
                                    }
                                    if (chosen != null) {
                                        val bytes = withContext(Dispatchers.IO) { chosen.readBytes() }
                                        apiClient.uploadMultipart(
                                            "/quizzes/import-word",
                                            "file",
                                            chosen.name,
                                            bytes,
                                            "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                                        ).onSuccess {
                                            feedback = "Word quiz imported as Draft!" to false
                                            loadTab(AdminNav.QUIZZES)
                                        }.onFailure { feedback = (it.message ?: "Import failed") to true }
                                    }
                                }
                            }) { Text("Import Word (.docx)") }
                            else -> Unit
                        }
                    }
                }

                when (active) {
                    AdminNav.DASHBOARD -> {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            DesktopStatCard("Total Students", kpiStudents, "Registered learners", Icons.Default.People, CeruleanBlue, Modifier.weight(1f))
                            DesktopStatCard("Active Classes", kpiClasses, "Published courses", Icons.Default.School, EmeraldSuccess, Modifier.weight(1f))
                            DesktopStatCard("Total Revenue", "LKR $kpiRevenue", "Recorded payments", Icons.Default.Payments, PrussianBlue, Modifier.weight(1f))
                            DesktopStatCard("Pending Slips", kpiPendingSlips, "Need review", Icons.Default.PendingActions, AmberWarn, Modifier.weight(1f))
                        }
                        DesktopModernCard(Modifier.fillMaxWidth()) {
                            Text("Quick Admin Actions", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = PrussianBlue)
                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(onClick = { showCreateUser = true }) { Text("Add Student") }
                                OutlinedButton(onClick = { showCreateBatch = true }) { Text("Create Batch") }
                                OutlinedButton(onClick = { showCreateAnn = true }) { Text("Publish Announcement") }
                                OutlinedButton(onClick = { active = AdminNav.QUIZZES }) { Text("Import Quiz (.docx)") }
                                OutlinedButton(onClick = { active = AdminNav.ENROLLMENTS }) { Text("Grant Month Access") }
                            }
                        }
                        if (recentActivity.isNotEmpty()) {
                            Text("Recent Student Registrations", fontWeight = FontWeight.Bold, color = PrussianBlue)
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(recentActivity) { a ->
                                    DesktopModernCard(Modifier.fillMaxWidth()) {
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                            Column {
                                                Text(a["targetName"]?.jsonPrimitive?.contentOrNull ?: "Student", fontWeight = FontWeight.Bold, color = PrussianBlue)
                                                Text(a["action"]?.jsonPrimitive?.contentOrNull ?: "Registered", fontSize = 12.sp, color = TextMuted)
                                            }
                                            DesktopStatusPill("NEW", EmeraldSuccess.copy(0.12f), EmeraldSuccess)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    AdminNav.CONTENT -> {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(onClick = { showCreateBatch = true }) { Text("+ Create Exam Batch") }
                            OutlinedButton(onClick = { showCreateAnn = true }) { Text("+ Publish Announcement") }
                        }
                        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            DesktopModernCard(Modifier.weight(1f).fillMaxHeight()) {
                                Text("Exam Batches (${batches.size})", fontWeight = FontWeight.Bold, color = PrussianBlue)
                                Spacer(Modifier.height(8.dp))
                                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(batches) { (_, bName) ->
                                        DesktopModernCard(Modifier.fillMaxWidth()) {
                                            Text(bName, fontWeight = FontWeight.SemiBold, color = PrussianBlue)
                                        }
                                    }
                                }
                            }
                            DesktopModernCard(Modifier.weight(1.4f).fillMaxHeight()) {
                                Text("Published Announcements (${itemsList.size})", fontWeight = FontWeight.Bold, color = PrussianBlue)
                                Spacer(Modifier.height(8.dp))
                                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(itemsList) { ann ->
                                        val aid = ann["_id"]?.jsonPrimitive?.contentOrNull.orEmpty()
                                        DesktopModernCard(Modifier.fillMaxWidth()) {
                                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                                Column(Modifier.weight(1f)) {
                                                    Text(ann["title"]?.jsonPrimitive?.contentOrNull ?: "Announcement", fontWeight = FontWeight.Bold, color = PrussianBlue)
                                                    Text(ann["content"]?.jsonPrimitive?.contentOrNull ?: ann["message"]?.jsonPrimitive?.contentOrNull ?: "", fontSize = 12.sp, color = TextMuted)
                                                }
                                                if (aid.isNotBlank()) {
                                                    TextButton(onClick = {
                                                        scope.launch { apiClient.deleteJson("/announcements/$aid").onSuccess { loadTab(AdminNav.CONTENT) } }
                                                    }) { Text("Delete", color = RoseError) }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    AdminNav.TICKETS -> {
                        val filtered = itemsList.filter { searchQuery.isBlank() || it.toString().contains(searchQuery.trim(), true) }
                        if (loading) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                        } else {
                            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(filtered) { t ->
                                        DesktopModernCard(Modifier.fillMaxWidth(), onClick = {
                                            openTicket = t
                                            val tid = t["_id"]?.jsonPrimitive?.contentOrNull.orEmpty()
                                            scope.launch {
                                                apiClient.getJson("/chats/$tid").onSuccess { raw ->
                                                    val arr = runCatching {
                                                        val el = apiClient.json.parseToJsonElement(raw)
                                                        if (el is JsonArray) el else el.jsonObject["chats"]?.jsonArray ?: JsonArray(emptyList())
                                                    }.getOrElse { JsonArray(emptyList()) }
                                                    ticketChats = arr.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
                                                }
                                            }
                                        }) {
                                            Text(t["subject"]?.jsonPrimitive?.contentOrNull ?: t["title"]?.jsonPrimitive?.contentOrNull ?: "Ticket", fontWeight = FontWeight.Bold, color = PrussianBlue)
                                            Text(t["status"]?.jsonPrimitive?.contentOrNull?.uppercase() ?: "OPEN", fontSize = 11.sp, color = CeruleanBlue)
                                        }
                                    }
                                }
                                DesktopModernCard(Modifier.weight(1.4f).fillMaxHeight()) {
                                    if (openTicket == null) {
                                        DesktopEmptyState(Icons.Default.SupportAgent, "Select a Ticket", "Pick any student ticket on the left to read & reply.")
                                    } else {
                                        val tid = openTicket!!["_id"]?.jsonPrimitive?.contentOrNull.orEmpty()
                                        Text(openTicket!!["subject"]?.jsonPrimitive?.contentOrNull ?: "Conversation", fontWeight = FontWeight.Bold, color = PrussianBlue)
                                        Spacer(Modifier.height(8.dp))
                                        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            items(ticketChats) { c ->
                                                val role = c["senderRole"]?.jsonPrimitive?.contentOrNull ?: "user"
                                                DesktopModernCard(Modifier.fillMaxWidth()) {
                                                    Text(role.uppercase(), fontSize = 10.sp, fontWeight = FontWeight.Bold, color = CeruleanBlue)
                                                    Text(c["message"]?.jsonPrimitive?.contentOrNull ?: "")
                                                }
                                            }
                                        }
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            OutlinedTextField(value = replyText, onValueChange = { replyText = it }, placeholder = { Text("Admin reply...") }, modifier = Modifier.weight(1f), singleLine = true)
                                            Button(onClick = {
                                                val m = replyText.trim()
                                                if (m.isNotBlank()) {
                                                    scope.launch {
                                                        val body = buildJsonObject {
                                                            put("ticket", tid); put("sender", adminId); put("senderRole", "admin"); put("message", m)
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
                                }
                            }
                        }
                    }
                    else -> {
                        val filtered = itemsList.filter { item ->
                            val matchesSearch = searchQuery.isBlank() || item.toString().contains(searchQuery.trim(), ignoreCase = true)
                            val matchesChip = when (active) {
                                AdminNav.ENROLLMENTS -> {
                                    val st = item["paymentStatus"]?.jsonPrimitive?.contentOrNull ?: "unpaid"
                                    val gm = item["grantedMonths"]?.jsonArray?.size ?: 0
                                    when (filterChip) {
                                        "Paid" -> st == "paid"
                                        "Unpaid" -> st != "paid"
                                        "Manual Grant" -> gm > 0
                                        else -> true
                                    }
                                }
                                AdminNav.USERS -> filterChip == "All" || item["role"]?.jsonPrimitive?.contentOrNull.equals(filterChip, true)
                                AdminNav.CLASSES -> filterChip == "All" || item["type"]?.jsonPrimitive?.contentOrNull.equals(filterChip, true)
                                AdminNav.PACKS -> when (filterChip) {
                                    "Published" -> item["isPublished"]?.jsonPrimitive?.booleanOrNull == true
                                    "Draft" -> item["isPublished"]?.jsonPrimitive?.booleanOrNull != true
                                    else -> true
                                }
                                AdminNav.QUIZZES -> when (filterChip) {
                                    "Published" -> item["isPublished"]?.jsonPrimitive?.booleanOrNull == true
                                    "Draft" -> item["isPublished"]?.jsonPrimitive?.booleanOrNull != true
                                    "Public Exam" -> item["isPublic"]?.jsonPrimitive?.booleanOrNull == true
                                    else -> true
                                }
                                AdminNav.PAYMENTS -> filterChip == "All" || item["status"]?.jsonPrimitive?.contentOrNull.equals(filterChip, true)
                                AdminNav.TUTES -> when (filterChip) {
                                    "Sent" -> item["status"]?.jsonPrimitive?.contentOrNull.equals("sent", true)
                                    "Pending" -> !item["status"]?.jsonPrimitive?.contentOrNull.equals("sent", true)
                                    else -> true
                                }
                                else -> true
                            }
                            matchesSearch && matchesChip
                        }

                        if (loading) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                        } else if (filtered.isEmpty()) {
                            DesktopEmptyState(Icons.Default.Inbox, "Nothing Found", "Adjust your search query or filters.")
                        } else {
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(filtered) { item ->
                                    val id = item["_id"]?.jsonPrimitive?.contentOrNull.orEmpty()
                                    DesktopModernCard(Modifier.fillMaxWidth()) {
                                        when (active) {
                                            AdminNav.ENROLLMENTS -> {
                                                val st = item["paymentStatus"]?.jsonPrimitive?.contentOrNull ?: "unpaid"
                                                val stObj = item["student"]?.jsonObject
                                                val sName = "${stObj?.get("firstName")?.jsonPrimitive?.contentOrNull.orEmpty()} ${stObj?.get("lastName")?.jsonPrimitive?.contentOrNull.orEmpty()}".trim().ifEmpty { stObj?.get("email")?.jsonPrimitive?.contentOrNull ?: "Student" }
                                                val cName = item["class"]?.jsonObject?.get("name")?.jsonPrimitive?.contentOrNull ?: item["lessonPack"]?.jsonObject?.get("title")?.jsonPrimitive?.contentOrNull ?: "Enrollment"
                                                val granted = item["grantedMonths"]?.jsonArray?.mapNotNull { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull() } ?: emptyList()

                                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                                    Column(Modifier.weight(1f)) {
                                                        Text(sName, fontWeight = FontWeight.Bold, color = PrussianBlue)
                                                        Text("$cName • ${stObj?.get("email")?.jsonPrimitive?.contentOrNull ?: ""}", fontSize = 12.sp, color = TextMuted)
                                                        if (granted.isNotEmpty()) {
                                                            Spacer(Modifier.height(4.dp))
                                                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                                granted.forEach { gm ->
                                                                    AssistChip(onClick = {
                                                                        scope.launch {
                                                                            apiClient.patchJson("/enrollments/$id/revoke-access", buildJsonObject { put("months", JsonArray(listOf(JsonPrimitive(gm)))) }.toString())
                                                                                .onSuccess { feedback = "Revoked $gm" to false; loadTab(AdminNav.ENROLLMENTS) }
                                                                        }
                                                                    }, label = { Text("Granted: $gm ✕", fontSize = 11.sp) })
                                                                }
                                                            }
                                                        }
                                                    }
                                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                                        DesktopStatusPill(st.uppercase(), if (st == "paid") EmeraldSuccess.copy(0.12f) else AmberWarn.copy(0.15f), if (st == "paid") EmeraldSuccess else AmberWarn)
                                                        if (st != "paid" && id.isNotBlank()) {
                                                            Button(onClick = {
                                                                scope.launch { apiClient.putJson("/enrollments/$id", """{"paymentStatus":"paid","isActive":true}""").onSuccess { loadTab(AdminNav.ENROLLMENTS) } }
                                                            }) { Text("Mark Paid") }
                                                        }
                                                        if (id.isNotBlank()) {
                                                            OutlinedButton(onClick = { grantTargetId = id; grantNote = "" }) { Text("Grant Month") }
                                                        }
                                                    }
                                                }
                                            }
                                            AdminNav.USERS -> {
                                                val fullName = "${item["firstName"]?.jsonPrimitive?.contentOrNull.orEmpty()} ${item["lastName"]?.jsonPrimitive?.contentOrNull.orEmpty()}".trim().ifEmpty { "User" }
                                                val locked = item["isLocked"]?.jsonPrimitive?.booleanOrNull == true
                                                val activeUser = item["isActive"]?.jsonPrimitive?.booleanOrNull != false
                                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                                    Column {
                                                        Text(fullName, fontWeight = FontWeight.Bold, color = PrussianBlue)
                                                        Text("${item["email"]?.jsonPrimitive?.contentOrNull ?: "-"} • Role: ${item["role"]?.jsonPrimitive?.contentOrNull ?: "student"}", fontSize = 12.sp, color = TextMuted)
                                                    }
                                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                        OutlinedButton(onClick = {
                                                            val act = if (locked) "unlock" else "lock"
                                                            scope.launch { apiClient.patchJson("/admin/users/$id/$act", "{}").onSuccess { loadTab(AdminNav.USERS) } }
                                                        }) { Text(if (locked) "Unlock" else "Lock") }
                                                        OutlinedButton(onClick = {
                                                            val act = if (activeUser) "deactivate" else "activate"
                                                            scope.launch { apiClient.patchJson("/admin/users/$id/$act", "{}").onSuccess { loadTab(AdminNav.USERS) } }
                                                        }) { Text(if (activeUser) "Deactivate" else "Activate") }
                                                    }
                                                }
                                            }
                                            AdminNav.CLASSES -> {
                                                val name = item["name"]?.jsonPrimitive?.contentOrNull ?: "Class"
                                                val promo = item["promoVideoUrl"]?.jsonPrimitive?.contentOrNull.orEmpty()
                                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                                    DesktopNetworkImage(
                                                        url = item["coverImage"]?.jsonPrimitive?.contentOrNull,
                                                        rootBaseUrl = apiClient.rootBaseUrl,
                                                        contentDescription = name,
                                                        modifier = Modifier.width(120.dp).height(72.dp).clip(RoundedCornerShape(10.dp)),
                                                        fallbackIcon = Icons.Default.School
                                                    )
                                                    Column(Modifier.weight(1f)) {
                                                        Text(name, fontWeight = FontWeight.Bold, color = PrussianBlue, fontSize = 15.sp)
                                                        Text("LKR ${item["price"]?.jsonPrimitive?.contentOrNull ?: "0"} • ${if (promo.isNotBlank()) "YouTube Promo Set" else "No Promo Video"}", fontSize = 12.sp, color = TextMuted)
                                                    }
                                                    Button(onClick = { chatClass = id to name }) { Text("Open Chat") }
                                                    OutlinedButton(onClick = { promoTargetId = id; promoUrlInput = promo }) { Text("Promo Video") }
                                                }
                                            }
                                            AdminNav.PACKS -> {
                                                val title = item["title"]?.jsonPrimitive?.contentOrNull ?: "Pack"
                                                val atts = item["attachments"]?.jsonArray ?: JsonArray(emptyList())
                                                val pub = item["isPublished"]?.jsonPrimitive?.booleanOrNull == true
                                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                                            DesktopNetworkImage(
                                                                url = item["coverImage"]?.jsonPrimitive?.contentOrNull,
                                                                rootBaseUrl = apiClient.rootBaseUrl,
                                                                contentDescription = title,
                                                                modifier = Modifier.width(110.dp).height(66.dp).clip(RoundedCornerShape(10.dp)),
                                                                fallbackIcon = Icons.Default.VideoLibrary
                                                            )
                                                            Column {
                                                                Text(title, fontWeight = FontWeight.Bold, color = PrussianBlue)
                                                                Text("LKR ${item["price"]?.jsonPrimitive?.contentOrNull ?: "0"} • ${atts.size} PDF/Word files", fontSize = 12.sp, color = TextMuted)
                                                            }
                                                        }
                                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                            DesktopStatusPill(if (pub) "PUBLISHED" else "DRAFT")
                                                            OutlinedButton(onClick = {
                                                                scope.launch {
                                                                    val chosen = withContext(Dispatchers.IO) {
                                                                        val fc = JFileChooser()
                                                                        if (fc.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) fc.selectedFile else null
                                                                    }
                                                                    if (chosen != null) {
                                                                        val bytes = withContext(Dispatchers.IO) { chosen.readBytes() }
                                                                        val mime = if (chosen.name.endsWith(".pdf", true)) "application/pdf" else "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                                                                        apiClient.uploadMultipart("/lesson-packs/$id/attachments", "attachment", chosen.name, bytes, mime)
                                                                            .onSuccess { feedback = "Attachment uploaded!" to false; loadTab(AdminNav.PACKS) }
                                                                    }
                                                                }
                                                            }) { Text("Upload PDF/Word") }
                                                            OutlinedButton(onClick = {
                                                                scope.launch { apiClient.patchJson("/lesson-packs/$id/publish", "{}").onSuccess { loadTab(AdminNav.PACKS) } }
                                                            }) { Text(if (pub) "Unpublish" else "Publish") }
                                                        }
                                                    }
                                                    if (atts.isNotEmpty()) {
                                                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                            atts.forEach { aEl ->
                                                                val a = aEl.jsonObject
                                                                val aid = a["_id"]?.jsonPrimitive?.contentOrNull.orEmpty()
                                                                val aname = a["name"]?.jsonPrimitive?.contentOrNull ?: a["originalName"]?.jsonPrimitive?.contentOrNull ?: "File"
                                                                AssistChip(onClick = {
                                                                    if (aid.isNotBlank()) {
                                                                        scope.launch { apiClient.deleteJson("/lesson-packs/$id/attachments/$aid").onSuccess { loadTab(AdminNav.PACKS) } }
                                                                    }
                                                                }, label = { Text("$aname ✕", fontSize = 11.sp) })
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                            AdminNav.QUIZZES -> {
                                                val title = item["title"]?.jsonPrimitive?.contentOrNull ?: "Quiz"
                                                val pub = item["isPublished"]?.jsonPrimitive?.booleanOrNull == true
                                                val isPublic = item["isPublic"]?.jsonPrimitive?.booleanOrNull == true
                                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                                    Column(Modifier.weight(1f)) {
                                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                                            Text(title, fontWeight = FontWeight.Bold, color = PrussianBlue)
                                                            if (isPublic) DesktopStatusPill("PUBLIC EXAM", JasmineGold.copy(0.25f), PrussianBlue)
                                                        }
                                                        Text("${item["questions"]?.jsonArray?.size ?: 0} Questions • Status: ${if (pub) "Published" else "Draft"}", fontSize = 12.sp, color = TextMuted)
                                                    }
                                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                        Button(onClick = {
                                                            scope.launch { apiClient.patchJson("/quizzes/$id/publish", "{}").onSuccess { loadTab(AdminNav.QUIZZES) } }
                                                        }) { Text(if (pub) "Unpublish" else "Publish") }
                                                        OutlinedButton(onClick = {
                                                            scope.launch { apiClient.putJson("/quizzes/$id", buildJsonObject { put("isPublic", !isPublic) }.toString()).onSuccess { loadTab(AdminNav.QUIZZES) } }
                                                        }) { Text(if (isPublic) "Make Private" else "Make Public") }
                                                        OutlinedButton(onClick = {
                                                            scope.launch {
                                                                apiClient.getJson("/submissions/quiz/$id/analytics").onSuccess { analyticsText = it.take(800) }
                                                                    .onFailure { analyticsText = it.message ?: "Unavailable" }
                                                            }
                                                        }) { Text("Analytics") }
                                                    }
                                                }
                                            }
                                            AdminNav.ESSAYS -> {
                                                val paper = item["paperName"]?.jsonPrimitive?.contentOrNull ?: "Essay"
                                                val marks = item["marks"]?.jsonPrimitive?.contentOrNull
                                                val fUrl = item["fileUrl"]?.jsonPrimitive?.contentOrNull
                                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                                    Column {
                                                        Text(paper, fontWeight = FontWeight.Bold, color = PrussianBlue)
                                                        Text("Marks: ${marks ?: "Pending"}", fontSize = 12.sp, color = TextMuted)
                                                    }
                                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                        if (!fUrl.isNullOrBlank()) {
                                                            OutlinedButton(onClick = { resolveMediaUrl(fUrl, apiClient.rootBaseUrl)?.let { openUrlInBrowser(it) } }) { Text("Open Paper") }
                                                        }
                                                        Button(onClick = {
                                                            gradeTargetId = id; gradeMarks = marks.orEmpty(); gradeFeedback = item["feedback"]?.jsonPrimitive?.contentOrNull.orEmpty()
                                                        }) { Text("Grade") }
                                                    }
                                                }
                                            }
                                            AdminNav.PAYMENTS -> {
                                                val st = item["status"]?.jsonPrimitive?.contentOrNull ?: "pending"
                                                val slip = item["slipUrl"]?.jsonPrimitive?.contentOrNull ?: item["receiptUrl"]?.jsonPrimitive?.contentOrNull
                                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                                    Column {
                                                        Text("LKR ${item["amount"]?.jsonPrimitive?.contentOrNull ?: "0"} • Month: ${item["targetMonth"]?.jsonPrimitive?.contentOrNull ?: "-"}", fontWeight = FontWeight.Bold, color = PrussianBlue)
                                                        Text("Student: ${item["enrollment"]?.jsonObject?.get("student")?.jsonObject?.get("email")?.jsonPrimitive?.contentOrNull ?: "-"}", fontSize = 12.sp, color = TextMuted)
                                                    }
                                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                                        DesktopStatusPill(st.uppercase(), if (st == "completed") EmeraldSuccess.copy(0.12f) else AmberWarn.copy(0.15f), if (st == "completed") EmeraldSuccess else AmberWarn)
                                                        if (!slip.isNullOrBlank()) {
                                                            OutlinedButton(onClick = { resolveMediaUrl(slip, apiClient.rootBaseUrl)?.let { openUrlInBrowser(it) } }) { Text("View Slip") }
                                                        }
                                                        if (st == "pending" && id.isNotBlank()) {
                                                            Button(onClick = {
                                                                scope.launch { apiClient.putJson("/payments/$id", """{"status":"completed"}""").onSuccess { loadTab(AdminNav.PAYMENTS) } }
                                                            }) { Text("Approve") }
                                                        }
                                                    }
                                                }
                                            }
                                            AdminNav.TUTES -> {
                                                val st = item["status"]?.jsonPrimitive?.contentOrNull ?: "pending"
                                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                                    Column {
                                                        Text(item["tuteName"]?.jsonPrimitive?.contentOrNull ?: "Monthly Tute", fontWeight = FontWeight.Bold, color = PrussianBlue)
                                                        Text(item["student"]?.jsonObject?.get("email")?.jsonPrimitive?.contentOrNull ?: "-", fontSize = 12.sp, color = TextMuted)
                                                    }
                                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                                        DesktopStatusPill(st.uppercase())
                                                        if (st != "sent" && id.isNotBlank()) {
                                                            Button(onClick = {
                                                                scope.launch { apiClient.putJson("/tute-delivery/$id/mark-sent", "{}").onSuccess { loadTab(AdminNav.TUTES) } }
                                                            }) { Text("Mark Sent") }
                                                        }
                                                    }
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
