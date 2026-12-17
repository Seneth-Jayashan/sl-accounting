package com.slaccounting.desktop.student

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import com.slaccounting.desktop.shared.ui.openUrlInBrowser
import com.slaccounting.desktop.shared.update.DesktopUpdateGate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import javax.swing.JFileChooser

private enum class StudentNav(val label: String, val icon: ImageVector) {
    OVERVIEW("Overview", Icons.Default.Home),
    CLASSES("My Classes", Icons.Default.School),
    PACKS("Lesson Packs", Icons.Default.VideoLibrary),
    QUIZZES("Public Exams", Icons.Default.Quiz),
    ESSAYS("Essay Papers", Icons.Default.Description),
    PAYMENTS("Payments", Icons.Default.Payments),
    TICKETS("Support", Icons.Default.SupportAgent),
    KB("Knowledge", Icons.Default.MenuBook),
    PROFILE("Profile", Icons.Default.Person)
}

fun main() = application {
    val tokenStore = remember { DesktopTokenStore("student-desktop") }
    val apiClient = remember { DesktopApiClient(BuildInfo.API_URL, BuildInfo.ROOT_URL, tokenStore) }

    Window(
        onCloseRequest = ::exitApplication,
        title = "SL Accounting — Student Portal (v${BuildInfo.VERSION_NAME})",
        state = rememberWindowState(width = 1260.dp, height = 840.dp)
    ) {
        MaterialTheme {
            var isLoggedIn by remember { mutableStateOf(!tokenStore.accessToken.isNullOrBlank()) }

            DesktopUpdateGate(
                appKey = "student-desktop",
                currentVersionCode = BuildInfo.VERSION_CODE,
                rootBaseUrl = BuildInfo.ROOT_URL
            )

            if (!isLoggedIn) {
                DesktopLoginScreen(
                    appTitle = "SL Accounting Student",
                    subtitle = "Desktop Native App • Classes, Recordings, Lesson Packs & Exams",
                    allowedRoles = setOf("student"),
                    apiClient = apiClient,
                    onLoginSuccess = { isLoggedIn = true }
                )
            } else {
                StudentDesktopShell(apiClient = apiClient, onLoggedOut = { isLoggedIn = false })
            }
        }
    }
}

@Composable
private fun StudentDesktopShell(apiClient: DesktopApiClient, onLoggedOut: () -> Unit) {
    val scope = rememberCoroutineScope()
    var active by remember { mutableStateOf(StudentNav.OVERVIEW) }
    val user = apiClient.tokenStore.currentUser

    // Selected detail states
    var selectedClass by remember { mutableStateOf<Pair<String, String>?>(null) }
    var selectedPack by remember { mutableStateOf<JsonObject?>(null) }
    var activeQuiz by remember { mutableStateOf<Pair<String, JsonObject>?>(null) }

    var itemsList by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }

    fun loadTab(nav: StudentNav) {
        scope.launch {
            loading = true
            itemsList = emptyList()
            when (nav) {
                StudentNav.CLASSES -> apiClient.getJson("/enrollments/my-enrollments").onSuccess { raw ->
                    val arr = runCatching { apiClient.json.parseToJsonElement(raw).jsonArray }.getOrElse { JsonArray(emptyList()) }
                    itemsList = arr.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
                }
                StudentNav.PACKS -> apiClient.getJson("/lesson-packs").onSuccess { raw ->
                    val arr = runCatching { apiClient.json.parseToJsonElement(raw).jsonObject["data"]?.jsonArray }.getOrNull() ?: JsonArray(emptyList())
                    itemsList = arr.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
                }
                StudentNav.QUIZZES -> {
                    val map = linkedMapOf<String, JsonObject>()
                    apiClient.getJson("/quizzes/public").onSuccess { raw ->
                        val arr = runCatching { apiClient.json.parseToJsonElement(raw).jsonObject["data"]?.jsonArray }.getOrNull() ?: JsonArray(emptyList())
                        arr.forEach { el ->
                            val o = runCatching { el.jsonObject }.getOrNull() ?: return@forEach
                            o["_id"]?.jsonPrimitive?.contentOrNull?.let { map[it] = o }
                        }
                    }
                    apiClient.getJson("/enrollments/my-enrollments").onSuccess { raw ->
                        val enrs = runCatching { apiClient.json.parseToJsonElement(raw).jsonArray }.getOrElse { JsonArray(emptyList()) }
                        enrs.mapNotNull { runCatching { it.jsonObject["class"]?.jsonObject?.get("_id")?.jsonPrimitive?.contentOrNull }.getOrNull() }
                            .distinct().forEach { cid ->
                                apiClient.getJson("/quizzes/class/$cid").onSuccess { qRaw ->
                                    val qArr = runCatching { apiClient.json.parseToJsonElement(qRaw).jsonObject["data"]?.jsonArray }.getOrNull() ?: JsonArray(emptyList())
                                    qArr.forEach { el ->
                                        val o = runCatching { el.jsonObject }.getOrNull() ?: return@forEach
                                        o["_id"]?.jsonPrimitive?.contentOrNull?.let { if (!map.containsKey(it)) map[it] = o }
                                    }
                                }
                            }
                    }
                    itemsList = map.values.toList()
                }
                StudentNav.ESSAYS -> apiClient.getJson("/paper-submissions/student").onSuccess { raw ->
                    val arr = runCatching {
                        val el = apiClient.json.parseToJsonElement(raw)
                        if (el is JsonArray) el else el.jsonObject["data"]?.jsonArray ?: el.jsonObject["submissions"]?.jsonArray ?: JsonArray(emptyList())
                    }.getOrElse { JsonArray(emptyList()) }
                    itemsList = arr.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
                }
                StudentNav.PAYMENTS -> apiClient.getJson("/payments/my-payments").onSuccess { raw ->
                    val arr = runCatching {
                        val el = apiClient.json.parseToJsonElement(raw)
                        if (el is JsonArray) el else el.jsonObject["payments"]?.jsonArray ?: JsonArray(emptyList())
                    }.getOrElse { JsonArray(emptyList()) }
                    itemsList = arr.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
                }
                StudentNav.TICKETS -> {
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
                StudentNav.KB -> apiClient.getJson("/knowledge").onSuccess { raw ->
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

    LaunchedEffect(active) {
        selectedClass = null
        selectedPack = null
        activeQuiz = null
        loadTab(active)
    }

    Row(modifier = Modifier.fillMaxSize()) {
        NavigationRail(
            containerColor = PrussianBlue,
            contentColor = Color.White,
            modifier = Modifier.width(108.dp)
        ) {
            Spacer(Modifier.height(16.dp))
            StudentNav.entries.forEach { nav ->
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
            if (selectedClass != null) {
                StudentDesktopClassDetail(
                    classId = selectedClass!!.first,
                    className = selectedClass!!.second,
                    apiClient = apiClient,
                    onBack = { selectedClass = null }
                )
            } else if (selectedPack != null) {
                val pack = selectedPack!!
                val hasAccess = pack["hasAccess"]?.jsonPrimitive?.booleanOrNull == true || (pack["price"]?.jsonPrimitive?.intOrNull ?: 0) == 0
                val videos = pack["videos"]?.jsonArray ?: JsonArray(emptyList())
                val attachments = pack["attachments"]?.jsonArray ?: JsonArray(emptyList())

                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { selectedPack = null }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                        Text(pack["title"]?.jsonPrimitive?.contentOrNull ?: "Lesson Pack", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = PrussianBlue)
                    }
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(videos.toList()) { vidEl ->
                            val vid = vidEl.jsonObject
                            val ytId = vid["youtubeId"]?.jsonPrimitive?.contentOrNull
                            Card(shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                                Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text(vid["title"]?.jsonPrimitive?.contentOrNull ?: "Video", fontWeight = FontWeight.Medium)
                                    if (hasAccess && !ytId.isNullOrBlank()) {
                                        Button(onClick = { openUrlInBrowser("https://www.youtube.com/watch?v=$ytId") }) { Text("Watch") }
                                    } else {
                                        Text("Locked", color = Color.Gray)
                                    }
                                }
                            }
                        }
                        if (attachments.isNotEmpty()) {
                            item { Text("Study Materials & Attachments", fontWeight = FontWeight.Bold, color = PrussianBlue) }
                            items(attachments.toList()) { attEl ->
                                val att = attEl.jsonObject
                                val fileUrl = att["fileUrl"]?.jsonPrimitive?.contentOrNull.orEmpty()
                                Card(shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                                    Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Text(att["name"]?.jsonPrimitive?.contentOrNull ?: "Document")
                                        if (hasAccess && fileUrl.isNotBlank()) {
                                            TextButton(onClick = { openUrlInBrowser("${apiClient.rootBaseUrl.trimEnd('/')}$fileUrl") }) { Text("Download") }
                                        } else {
                                            Text("Locked", color = Color.Gray)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else if (activeQuiz != null) {
                val (subId, quiz) = activeQuiz!!
                val questions = quiz["questions"]?.jsonArray ?: JsonArray(emptyList())
                val selectedAnswers = remember { mutableStateMapOf<String, Int>() }
                var secondsLeft by remember { mutableStateOf((quiz["duration"]?.jsonPrimitive?.intOrNull ?: 30) * 60) }

                LaunchedEffect(subId) {
                    while (secondsLeft > 0) {
                        delay(1000)
                        secondsLeft -= 1
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(quiz["title"]?.jsonPrimitive?.contentOrNull ?: "Exam", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text("%02d:%02d".format(secondsLeft / 60, secondsLeft % 60), color = Color.Red, fontWeight = FontWeight.ExtraBold)
                    }
                    LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(questions.toList().mapIndexed { idx, el -> idx to el.jsonObject }) { (qIdx, qObj) ->
                            val qid = qObj["_id"]?.jsonPrimitive?.contentOrNull ?: qIdx.toString()
                            val opts = qObj["options"]?.jsonArray ?: JsonArray(emptyList())
                            Card(shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(14.dp)) {
                                    Text("${qIdx + 1}. ${qObj["questionText"]?.jsonPrimitive?.contentOrNull ?: ""}", fontWeight = FontWeight.Bold)
                                    opts.forEachIndexed { optIdx, optEl ->
                                        val isSel = selectedAnswers[qid] == optIdx
                                        Row(
                                            modifier = Modifier.fillMaxWidth().selectable(isSel) { selectedAnswers[qid] = optIdx }.padding(vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            RadioButton(selected = isSel, onClick = { selectedAnswers[qid] = optIdx })
                                            Text("${optIdx + 1}. ${optEl.jsonObject["optionText"]?.jsonPrimitive?.contentOrNull ?: ""}")
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        TextButton(onClick = { activeQuiz = null }) { Text("Cancel") }
                        Button(onClick = {
                            scope.launch {
                                val arr = questions.mapNotNull { qEl ->
                                    val qid = qEl.jsonObject["_id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                                    val c = selectedAnswers[qid]
                                    """{"questionId":"$qid","selectedOptions":${if (c != null) "[$c]" else "[]"}}"""
                                }.joinToString(",")
                                apiClient.postJson("/submissions/$subId/submit", """{"answers":[$arr],"isTimeOut":false}""")
                                activeQuiz = null
                                loadTab(StudentNav.QUIZZES)
                            }
                        }) { Text("Submit Exam") }
                    }
                }
            } else if (loading) {
                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(active.label, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = PrussianBlue)
                    when (active) {
                        StudentNav.OVERVIEW -> {
                            Card(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("Welcome back, ${user?.fullName ?: "Student"}", fontWeight = FontWeight.Bold)
                                    Text("Native Desktop App • v${BuildInfo.VERSION_NAME} • Connected to ${BuildInfo.ROOT_URL}", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                        StudentNav.KB -> {
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(itemsList) { k ->
                                    Card(shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                                        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                            Text(k["title"]?.jsonPrimitive?.contentOrNull ?: "Study Guide", fontWeight = FontWeight.SemiBold)
                                            val kid = k["_id"]?.jsonPrimitive?.contentOrNull.orEmpty()
                                            if (kid.isNotBlank()) {
                                                TextButton(onClick = { openUrlInBrowser("${BuildInfo.API_URL.trimEnd('/')}/knowledge/$kid/download") }) { Text("Open") }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        StudentNav.PROFILE -> {
                            Card(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("Name: ${user?.fullName ?: "-"}")
                                    Text("Email: ${user?.email ?: "-"}")
                                    Text("Role: ${user?.role ?: "student"}")
                                }
                            }
                        }
                        StudentNav.CLASSES -> {
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(itemsList) { enr ->
                                    val cls = enr["class"]?.jsonObject
                                    val cid = cls?.get("_id")?.jsonPrimitive?.contentOrNull.orEmpty()
                                    val name = cls?.get("name")?.jsonPrimitive?.contentOrNull ?: "Enrolled Class"
                                    Card(
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.fillMaxWidth().clickable(enabled = cid.isNotBlank()) { selectedClass = cid to name }
                                    ) {
                                        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text(name, fontWeight = FontWeight.SemiBold)
                                            Text(enr["paymentStatus"]?.jsonPrimitive?.contentOrNull?.uppercase() ?: "PENDING")
                                        }
                                    }
                                }
                            }
                        }
                        StudentNav.PACKS -> {
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(itemsList) { pack ->
                                    val title = pack["title"]?.jsonPrimitive?.contentOrNull ?: "Lesson Pack"
                                    Card(
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.fillMaxWidth().clickable { selectedPack = pack }
                                    ) {
                                        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text(title, fontWeight = FontWeight.SemiBold)
                                            Text("LKR ${pack["price"]?.jsonPrimitive?.contentOrNull ?: "0"}")
                                        }
                                    }
                                }
                            }
                        }
                        StudentNav.QUIZZES -> {
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(itemsList) { q ->
                                    val qid = q["_id"]?.jsonPrimitive?.contentOrNull.orEmpty()
                                    Card(shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                                        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                            Text(q["title"]?.jsonPrimitive?.contentOrNull ?: "Public Exam", fontWeight = FontWeight.SemiBold)
                                            Button(onClick = {
                                                scope.launch {
                                                    val fullQ = apiClient.getJson("/quizzes/$qid").getOrNull()?.let { r ->
                                                        runCatching {
                                                            val el = apiClient.json.parseToJsonElement(r).jsonObject
                                                            el["data"]?.jsonObject ?: el
                                                        }.getOrNull()
                                                    } ?: q
                                                    apiClient.postJson("/submissions/start", """{"quizId":"$qid"}""").onSuccess { raw ->
                                                        val sid = runCatching { apiClient.json.parseToJsonElement(raw).jsonObject["submissionId"]?.jsonPrimitive?.contentOrNull }.getOrNull()
                                                        if (!sid.isNullOrBlank()) activeQuiz = sid to fullQ
                                                    }
                                                }
                                            }) { Text("Start") }
                                        }
                                    }
                                }
                            }
                        }
                        StudentNav.ESSAYS -> {
                            Button(onClick = {
                                scope.launch {
                                    val chosen = withContext(Dispatchers.IO) {
                                        val fc = JFileChooser()
                                        if (fc.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) fc.selectedFile else null
                                    }
                                    if (chosen != null) {
                                        val bytes = withContext(Dispatchers.IO) { chosen.readBytes() }
                                        apiClient.uploadMultipart(
                                            "/paper-submissions",
                                            "file",
                                            chosen.name,
                                            bytes,
                                            "application/pdf",
                                            mapOf("paperName" to chosen.nameWithoutExtension, "year" to "2026")
                                        ).onSuccess { loadTab(StudentNav.ESSAYS) }
                                    }
                                }
                            }) { Text("Submit Essay Paper (PDF/Image)") }
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(itemsList) { es ->
                                    Card(shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                                        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text(es["paperName"]?.jsonPrimitive?.contentOrNull ?: "Essay Paper", fontWeight = FontWeight.SemiBold)
                                            Text(es["marks"]?.jsonPrimitive?.contentOrNull?.let { "Marks: $it" } ?: (es["status"]?.jsonPrimitive?.contentOrNull ?: "Submitted"))
                                        }
                                    }
                                }
                            }
                        }
                        StudentNav.PAYMENTS -> {
                            var showSlipModal by remember { mutableStateOf(false) }
                            var slipEnrollmentId by remember { mutableStateOf("") }
                            var slipAmount by remember { mutableStateOf("2500") }
                            var slipMonth by remember { mutableStateOf("2026-12") }
                            Button(onClick = { showSlipModal = true }) { Text("Upload Bank Payment Slip") }
                            if (showSlipModal) {
                                AlertDialog(
                                    onDismissRequest = { showSlipModal = false },
                                    title = { Text("Upload Bank Slip") },
                                    text = {
                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            OutlinedTextField(value = slipEnrollmentId, onValueChange = { slipEnrollmentId = it }, label = { Text("Enrollment ID") }, singleLine = true)
                                            OutlinedTextField(value = slipAmount, onValueChange = { slipAmount = it }, label = { Text("Amount (LKR)") }, singleLine = true)
                                            OutlinedTextField(value = slipMonth, onValueChange = { slipMonth = it }, label = { Text("Target Month (YYYY-MM)") }, singleLine = true)
                                        }
                                    },
                                    confirmButton = {
                                        Button(
                                            enabled = slipEnrollmentId.isNotBlank(),
                                            onClick = {
                                                showSlipModal = false
                                                scope.launch {
                                                    val chosen = withContext(Dispatchers.IO) {
                                                        val fc = JFileChooser()
                                                        if (fc.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) fc.selectedFile else null
                                                    }
                                                    if (chosen != null) {
                                                        val bytes = withContext(Dispatchers.IO) { chosen.readBytes() }
                                                        apiClient.uploadMultipart(
                                                            "/payments/upload-slip",
                                                            "slip",
                                                            chosen.name,
                                                            bytes,
                                                            "image/jpeg",
                                                            mapOf(
                                                                "enrollmentId" to slipEnrollmentId.trim(),
                                                                "amount" to slipAmount.trim(),
                                                                "targetMonth" to slipMonth.trim()
                                                            )
                                                        ).onSuccess { loadTab(StudentNav.PAYMENTS) }
                                                    }
                                                }
                                            }
                                        ) { Text("Select File & Upload") }
                                    },
                                    dismissButton = { TextButton(onClick = { showSlipModal = false }) { Text("Cancel") } }
                                )
                            }
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(itemsList) { p ->
                                    Card(shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                                        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text("LKR ${p["amount"]?.jsonPrimitive?.contentOrNull ?: "0"}")
                                            Text(p["status"]?.jsonPrimitive?.contentOrNull?.uppercase() ?: "")
                                        }
                                    }
                                }
                            }
                        }
                        StudentNav.TICKETS -> {
                            var newSubject by remember { mutableStateOf("") }
                            var newMsg by remember { mutableStateOf("") }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(value = newSubject, onValueChange = { newSubject = it }, label = { Text("Ticket Subject") }, modifier = Modifier.weight(1f), singleLine = true)
                                OutlinedTextField(value = newMsg, onValueChange = { newMsg = it }, label = { Text("Message") }, modifier = Modifier.weight(1f), singleLine = true)
                                Button(
                                    enabled = newSubject.isNotBlank() && newMsg.isNotBlank(),
                                    onClick = {
                                        scope.launch {
                                            val body = buildJsonObject {
                                                put("title", newSubject.trim())
                                                put("subject", newSubject.trim())
                                                put("description", newMsg.trim())
                                                put("category", "general")
                                            }.toString()
                                            apiClient.postJson("/tickets", body).onSuccess {
                                                newSubject = ""
                                                newMsg = ""
                                                loadTab(StudentNav.TICKETS)
                                            }
                                        }
                                    }
                                ) { Text("Create Ticket") }
                            }
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(itemsList) { t ->
                                    Card(shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                                        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text(t["subject"]?.jsonPrimitive?.contentOrNull ?: "Support Ticket", fontWeight = FontWeight.SemiBold)
                                            Text(t["status"]?.jsonPrimitive?.contentOrNull?.uppercase() ?: "OPEN")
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

@Composable
private fun StudentDesktopClassDetail(
    classId: String,
    className: String,
    apiClient: DesktopApiClient,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var tab by remember { mutableStateOf(0) } // 0: Recordings & Live, 1: Class Chat
    var sessions by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var progressMap by remember { mutableStateOf<Map<String, String>>(emptyMap()) }

    fun load() {
        scope.launch {
            apiClient.getJson("/classes/$classId").onSuccess { raw ->
                val arr = runCatching { apiClient.json.parseToJsonElement(raw).jsonObject["sessions"]?.jsonArray }.getOrNull() ?: JsonArray(emptyList())
                sessions = arr.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
            }
            apiClient.getJson("/video-progress?type=recording").onSuccess { raw ->
                val data = runCatching { apiClient.json.parseToJsonElement(raw).jsonObject["data"]?.jsonObject }.getOrNull()
                val m = mutableMapOf<String, String>()
                data?.forEach { (k, v) -> m[k] = runCatching { v.jsonObject["status"]?.jsonPrimitive?.content }.getOrNull() ?: "" }
                progressMap = m
            }
        }
    }

    LaunchedEffect(classId) { load() }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
            Text(className, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = PrussianBlue)
        }
        TabRow(selectedTabIndex = tab) {
            Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Recordings & Live") })
            Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Class Chat & Voice") })
        }
        Spacer(Modifier.height(12.dp))

        if (tab == 0) {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(sessions) { s ->
                    val sid = s["_id"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    val ytId = s["youtubeVideoId"]?.jsonPrimitive?.contentOrNull
                    val zoomUrl = s["zoomJoinUrl"]?.jsonPrimitive?.contentOrNull
                    val status = progressMap[sid] ?: "unwatched"

                    Card(shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column {
                                Text(s["recordingTitle"]?.jsonPrimitive?.contentOrNull ?: s["title"]?.jsonPrimitive?.contentOrNull ?: "Session", fontWeight = FontWeight.Bold)
                                Text(
                                    when (status) {
                                        "completed" -> "Watched ✓✓"
                                        "started" -> "Started ✓"
                                        else -> "Unwatched ○"
                                    },
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (!zoomUrl.isNullOrBlank()) {
                                    OutlinedButton(onClick = { openUrlInBrowser(zoomUrl) }) { Text("Join Zoom") }
                                }
                                if (!ytId.isNullOrBlank()) {
                                    Button(onClick = {
                                        scope.launch {
                                            apiClient.postJson("/video-progress", """{"sessionId":"$sid","status":"started"}""")
                                            load()
                                        }
                                        openUrlInBrowser("https://www.youtube.com/watch?v=$ytId")
                                    }) { Text("Watch") }
                                    if (status != "completed") {
                                        TextButton(onClick = {
                                            scope.launch {
                                                apiClient.postJson("/video-progress", """{"sessionId":"$sid","status":"completed"}""")
                                                load()
                                            }
                                        }) { Text("Mark Watched") }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            DesktopClassChatPanel(classId = classId, apiClient = apiClient)
        }
    }
}
