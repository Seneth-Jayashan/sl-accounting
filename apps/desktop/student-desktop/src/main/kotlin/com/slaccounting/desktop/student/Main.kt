package com.slaccounting.desktop.student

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
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.MenuBook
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import java.time.YearMonth
import javax.swing.JFileChooser

private enum class StudentNav(val label: String, val icon: ImageVector) {
    OVERVIEW("Overview", Icons.Default.Home),
    CLASSES("My Classes", Icons.Default.School),
    PACKS("Lesson Packs", Icons.Default.VideoLibrary),
    QUIZZES("Quizzes & Exams", Icons.Default.Quiz),
    ESSAYS("Essay Papers", Icons.Default.Description),
    PAYMENTS("Payments", Icons.Default.Payments),
    TUTES("Tute Delivery", Icons.Default.LocalShipping),
    TICKETS("Support", Icons.Default.SupportAgent),
    KB("Knowledge Base", Icons.AutoMirrored.Filled.MenuBook),
    PROFILE("Profile", Icons.Default.Person)
}

fun main() = application {
    val tokenStore = remember { DesktopTokenStore("student-desktop") }
    val apiClient = remember { DesktopApiClient(BuildInfo.API_URL, BuildInfo.ROOT_URL, tokenStore) }

    Window(
        onCloseRequest = ::exitApplication,
        title = "SL Accounting — Student Portal (v${BuildInfo.VERSION_NAME})",
        icon = rememberAppWindowIcon(),
        state = rememberWindowState(width = 1340.dp, height = 860.dp)
    ) {
        DesktopTheme {
            var isLoggedIn by remember { mutableStateOf(!tokenStore.accessToken.isNullOrBlank()) }

            DesktopUpdateGate(
                appKey = "student-desktop",
                currentVersionCode = BuildInfo.VERSION_CODE,
                rootBaseUrl = BuildInfo.ROOT_URL
            )

            if (!isLoggedIn) {
                DesktopLoginScreen(
                    appTitle = "SL Accounting Student",
                    subtitle = "Native Desktop Portal • Classes, Recordings, Lesson Packs, Public Exams & Voice Chat",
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

    var searchQuery by remember { mutableStateOf("") }
    var filterChip by remember { mutableStateOf("All") }
    var feedback by remember { mutableStateOf<Pair<String, Boolean>?>(null) }

    var selectedClass by remember { mutableStateOf<JsonObject?>(null) }
    var selectedPack by remember { mutableStateOf<JsonObject?>(null) }
    var activeQuiz by remember { mutableStateOf<Pair<String, JsonObject>?>(null) }

    var itemsList by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var enrollmentsCache by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }

    // Overview KPIs
    var kpiClasses by remember { mutableStateOf("-") }
    var kpiPacks by remember { mutableStateOf("-") }
    var kpiQuizzes by remember { mutableStateOf("-") }
    var kpiEssays by remember { mutableStateOf("-") }

    fun loadTab(nav: StudentNav) {
        scope.launch {
            loading = true
            itemsList = emptyList()
            when (nav) {
                StudentNav.OVERVIEW -> {
                    apiClient.getJson("/enrollments/my-enrollments").onSuccess { raw ->
                        val arr = runCatching { apiClient.json.parseToJsonElement(raw).jsonArray }.getOrElse { JsonArray(emptyList()) }
                        enrollmentsCache = arr.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
                        kpiClasses = enrollmentsCache.size.toString()
                    }
                    apiClient.getJson("/lesson-packs").onSuccess { raw ->
                        val arr = runCatching { apiClient.json.parseToJsonElement(raw).jsonObject["data"]?.jsonArray }.getOrNull() ?: JsonArray(emptyList())
                        kpiPacks = arr.size.toString()
                    }
                    apiClient.getJson("/quizzes/public").onSuccess { raw ->
                        val arr = runCatching { apiClient.json.parseToJsonElement(raw).jsonObject["data"]?.jsonArray }.getOrNull() ?: JsonArray(emptyList())
                        kpiQuizzes = arr.size.toString()
                    }
                    apiClient.getJson("/paper-submissions/student").onSuccess { raw ->
                        val arr = runCatching {
                            val el = apiClient.json.parseToJsonElement(raw)
                            if (el is JsonArray) el else el.jsonObject["data"]?.jsonArray ?: JsonArray(emptyList())
                        }.getOrElse { JsonArray(emptyList()) }
                        kpiEssays = arr.size.toString()
                    }
                }
                StudentNav.CLASSES -> {
                    apiClient.getJson("/enrollments/my-enrollments").onSuccess { raw ->
                        val arr = runCatching { apiClient.json.parseToJsonElement(raw).jsonArray }.getOrElse { JsonArray(emptyList()) }
                        itemsList = arr.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
                        enrollmentsCache = itemsList
                    }.onFailure { feedback = (it.message ?: "Failed to load classes") to true }
                }
                StudentNav.PACKS -> {
                    apiClient.getJson("/lesson-packs").onSuccess { raw ->
                        val arr = runCatching { apiClient.json.parseToJsonElement(raw).jsonObject["data"]?.jsonArray }.getOrNull() ?: JsonArray(emptyList())
                        itemsList = arr.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
                    }.onFailure { feedback = (it.message ?: "Failed to load lesson packs") to true }
                }
                StudentNav.QUIZZES -> {
                    val combined = linkedMapOf<String, JsonObject>()
                    apiClient.getJson("/quizzes/public").onSuccess { raw ->
                        val arr = runCatching { apiClient.json.parseToJsonElement(raw).jsonObject["data"]?.jsonArray }.getOrNull() ?: JsonArray(emptyList())
                        arr.forEach { el ->
                            val o = runCatching { el.jsonObject }.getOrNull() ?: return@forEach
                            val id = o["_id"]?.jsonPrimitive?.contentOrNull ?: return@forEach
                            combined[id] = o
                        }
                    }
                    apiClient.getJson("/enrollments/my-enrollments").onSuccess { raw ->
                        val enrs = runCatching { apiClient.json.parseToJsonElement(raw).jsonArray }.getOrElse { JsonArray(emptyList()) }
                        enrs.forEach { enrEl ->
                            val cid = runCatching { enrEl.jsonObject["class"]?.jsonObject?.get("_id")?.jsonPrimitive?.contentOrNull }.getOrNull()
                            if (!cid.isNullOrBlank()) {
                                apiClient.getJson("/quizzes/class/$cid").onSuccess { qRaw ->
                                    val qArr = runCatching { apiClient.json.parseToJsonElement(qRaw).jsonObject["data"]?.jsonArray }.getOrNull() ?: JsonArray(emptyList())
                                    qArr.forEach { el ->
                                        val o = runCatching { el.jsonObject }.getOrNull() ?: return@forEach
                                        val id = o["_id"]?.jsonPrimitive?.contentOrNull ?: return@forEach
                                        combined[id] = o
                                    }
                                }
                            }
                        }
                    }
                    itemsList = combined.values.toList()
                }
                StudentNav.ESSAYS -> {
                    apiClient.getJson("/paper-submissions/student").onSuccess { raw ->
                        val arr = runCatching {
                            val el = apiClient.json.parseToJsonElement(raw)
                            if (el is JsonArray) el else el.jsonObject["data"]?.jsonArray ?: JsonArray(emptyList())
                        }.getOrElse { JsonArray(emptyList()) }
                        itemsList = arr.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
                    }
                }
                StudentNav.PAYMENTS -> {
                    apiClient.getJson("/payments/my-payments").onSuccess { raw ->
                        val arr = runCatching {
                            val el = apiClient.json.parseToJsonElement(raw)
                            if (el is JsonArray) el else el.jsonObject["payments"]?.jsonArray ?: JsonArray(emptyList())
                        }.getOrElse { JsonArray(emptyList()) }
                        itemsList = arr.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
                    }
                    if (enrollmentsCache.isEmpty()) {
                        apiClient.getJson("/enrollments/my-enrollments").onSuccess { raw ->
                            val arr = runCatching { apiClient.json.parseToJsonElement(raw).jsonArray }.getOrElse { JsonArray(emptyList()) }
                            enrollmentsCache = arr.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
                        }
                    }
                }
                StudentNav.TUTES -> {
                    apiClient.getJson("/tute-delivery/my-deliveries").onSuccess { raw ->
                        val arr = runCatching {
                            val el = apiClient.json.parseToJsonElement(raw)
                            if (el is JsonArray) el else el.jsonObject["deliveries"]?.jsonArray ?: JsonArray(emptyList())
                        }.getOrElse { JsonArray(emptyList()) }
                        itemsList = arr.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
                    }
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
                StudentNav.KB -> {
                    apiClient.getJson("/knowledge").onSuccess { raw ->
                        val arr = runCatching {
                            val el = apiClient.json.parseToJsonElement(raw)
                            if (el is JsonArray) el else el.jsonObject["knowledge"]?.jsonArray ?: el.jsonObject["data"]?.jsonArray ?: JsonArray(emptyList())
                        }.getOrElse { JsonArray(emptyList()) }
                        itemsList = arr.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
                    }
                }
                StudentNav.PROFILE -> Unit
            }
            loading = false
        }
    }

    LaunchedEffect(active) {
        searchQuery = ""
        filterChip = "All"
        selectedClass = null
        selectedPack = null
        activeQuiz = null
        feedback = null
        loadTab(active)
    }

    Row(modifier = Modifier.fillMaxSize().background(SurfaceBg)) {
        // Modern Left Sidebar
        Surface(
            color = PrussianBlue,
            modifier = Modifier.width(248.dp).fillMaxHeight()
        ) {
            Column(
                modifier = Modifier.fillMaxSize().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp)
                ) {
                    Box(
                        modifier = Modifier.size(38.dp).clip(RoundedCornerShape(10.dp)).background(JasmineGold),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.School, contentDescription = null, tint = PrussianBlue, modifier = Modifier.size(22.dp))
                    }
                    Column {
                        Text("SL Accounting", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                        Text("STUDENT PORTAL", color = JasmineGold, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }

                HorizontalDivider(color = Color.White.copy(alpha = 0.12f), modifier = Modifier.padding(vertical = 6.dp))

                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    StudentNav.entries.forEach { nav ->
                        val isSelected = active == nav
                        Surface(
                            onClick = { active = nav },
                            color = if (isSelected) CeruleanBlue else Color.Transparent,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    nav.icon,
                                    contentDescription = nav.label,
                                    tint = if (isSelected) JasmineGold else Color.White.copy(alpha = 0.72f),
                                    modifier = Modifier.size(19.dp)
                                )
                                Text(
                                    nav.label,
                                    color = if (isSelected) Color.White else Color.White.copy(alpha = 0.8f),
                                    fontSize = 13.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                )
                            }
                        }
                    }
                }

                Surface(
                    color = Color.White.copy(alpha = 0.08f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(user?.fullName ?: "Student", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("v${BuildInfo.VERSION_NAME}", color = Color.White.copy(alpha = 0.6f), fontSize = 11.sp)
                        TextButton(
                            onClick = {
                                scope.launch {
                                    apiClient.logout()
                                    onLoggedOut()
                                }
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
            if (activeQuiz != null) {
                DesktopQuizTaker(
                    submissionId = activeQuiz!!.first,
                    quiz = activeQuiz!!.second,
                    apiClient = apiClient,
                    onExit = {
                        activeQuiz = null
                        loadTab(StudentNav.QUIZZES)
                    }
                )
                return@Row
            }

            if (selectedClass != null) {
                DesktopClassDetailScreen(
                    classObj = selectedClass!!,
                    apiClient = apiClient,
                    onBack = { selectedClass = null }
                )
                return@Row
            }

            if (selectedPack != null) {
                DesktopLessonPackDetailScreen(
                    pack = selectedPack!!,
                    apiClient = apiClient,
                    onBack = { selectedPack = null }
                )
                return@Row
            }

            Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                DesktopHeroBanner(
                    badge = "KALUM WADUGE • ${active.label.uppercase()}",
                    title = when (active) {
                        StudentNav.OVERVIEW -> "Welcome back, ${user?.fullName ?: "Student"}"
                        StudentNav.CLASSES -> "My Enrolled Classes"
                        StudentNav.PACKS -> "Revision Lesson Packs"
                        StudentNav.QUIZZES -> "Public Exams & Class Quizzes"
                        StudentNav.ESSAYS -> "Essay Paper Submissions"
                        StudentNav.PAYMENTS -> "Payments & Bank Slips"
                        StudentNav.TUTES -> "Tute Delivery Status"
                        StudentNav.TICKETS -> "Help & Support Desk"
                        StudentNav.KB -> "Knowledge Base & Reviews"
                        StudentNav.PROFILE -> "My Student Profile"
                    },
                    subtitle = "Desktop Native App v${BuildInfo.VERSION_NAME} • Always synchronized with the SL Accounting platform.",
                    trailing = {
                        OutlinedButton(
                            onClick = { loadTab(active) },
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.4f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Refresh")
                        }
                    }
                )

                feedback?.let { (msg, isErr) ->
                    DesktopFeedbackBanner(message = msg, isError = isErr, onDismiss = { feedback = null })
                }

                if (active != StudentNav.OVERVIEW && active != StudentNav.PROFILE) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        DesktopSearchBar(
                            query = searchQuery,
                            onQueryChange = { searchQuery = it },
                            placeholder = "Search ${active.label.lowercase()}...",
                            modifier = Modifier.weight(1f)
                        )
                        val filterOptions = when (active) {
                            StudentNav.CLASSES -> listOf("All", "Paid", "Unpaid")
                            StudentNav.PACKS -> listOf("All", "Unlocked", "Locked")
                            StudentNav.QUIZZES -> listOf("All", "Public Exams", "Class Quizzes")
                            StudentNav.PAYMENTS -> listOf("All", "Completed", "Pending")
                            else -> emptyList()
                        }
                        if (filterOptions.isNotEmpty()) {
                            DesktopFilterRow(options = filterOptions, selected = filterChip, onSelect = { filterChip = it })
                        }
                    }
                }

                when (active) {
                    StudentNav.OVERVIEW -> {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            DesktopStatCard("Enrolled Classes", kpiClasses, "Active subjects", Icons.Default.School, CeruleanBlue, Modifier.weight(1f))
                            DesktopStatCard("Lesson Packs", kpiPacks, "Revision bundles", Icons.Default.VideoLibrary, PrussianBlue, Modifier.weight(1f))
                            DesktopStatCard("Open Quizzes", kpiQuizzes, "Available exams", Icons.Default.Quiz, EmeraldSuccess, Modifier.weight(1f))
                            DesktopStatCard("Essay Submissions", kpiEssays, "Papers submitted", Icons.Default.Description, AmberWarn, Modifier.weight(1f))
                        }

                        DesktopModernCard(modifier = Modifier.fillMaxWidth()) {
                            Text("Quick Launch", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = PrussianBlue)
                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(onClick = { active = StudentNav.CLASSES }, shape = RoundedCornerShape(12.dp)) { Text("Open My Classes") }
                                OutlinedButton(onClick = { active = StudentNav.PACKS }, shape = RoundedCornerShape(12.dp)) { Text("Browse Lesson Packs") }
                                OutlinedButton(onClick = { active = StudentNav.QUIZZES }, shape = RoundedCornerShape(12.dp)) { Text("Take Public Exam") }
                                OutlinedButton(onClick = { active = StudentNav.PAYMENTS }, shape = RoundedCornerShape(12.dp)) { Text("Upload Bank Slip") }
                            }
                        }
                    }
                    StudentNav.PROFILE -> {
                        DesktopModernCard(modifier = Modifier.widthIn(max = 560.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                Box(
                                    modifier = Modifier.size(64.dp).clip(CircleShape).background(PrussianBlue),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(user?.fullName?.firstOrNull()?.uppercase() ?: "S", color = JasmineGold, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
                                }
                                Column {
                                    Text(user?.fullName ?: "Student", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = PrussianBlue)
                                    Text(user?.email ?: "-", color = TextMuted)
                                    Text("Mobile: ${user?.phoneNumber?.ifBlank { "-" } ?: "-"}", color = TextMuted, fontSize = 12.sp)
                                }
                            }
                            HorizontalDivider(Modifier.padding(vertical = 14.dp), color = CardBorder)
                            Text("Desktop Application Version: ${BuildInfo.VERSION_NAME} (Build ${BuildInfo.VERSION_CODE})", fontSize = 12.sp, color = TextMuted)
                        }
                    }
                    StudentNav.CLASSES -> {
                        val filtered = itemsList.filter { enr ->
                            val matchesSearch = searchQuery.isBlank() || enr.toString().contains(searchQuery.trim(), ignoreCase = true)
                            val st = enr["paymentStatus"]?.jsonPrimitive?.contentOrNull ?: "unpaid"
                            val matchesChip = when (filterChip) {
                                "Paid" -> st == "paid"
                                "Unpaid" -> st != "paid"
                                else -> true
                            }
                            matchesSearch && matchesChip
                        }
                        if (loading) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                        } else if (filtered.isEmpty()) {
                            DesktopEmptyState(Icons.Default.School, "No Classes Found", "Enroll in a class or adjust your filter.")
                        } else {
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                items(filtered.chunked(2)) { row ->
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                        row.forEach { enr ->
                                            val cls = enr["class"]?.jsonObject ?: JsonObject(emptyMap())
                                            val title = cls["name"]?.jsonPrimitive?.contentOrNull ?: "Class"
                                            val cover = cls["coverImage"]?.jsonPrimitive?.contentOrNull
                                            val status = enr["paymentStatus"]?.jsonPrimitive?.contentOrNull ?: "unpaid"
                                            val price = cls["price"]?.jsonPrimitive?.contentOrNull ?: "0"

                                            DesktopModernCard(
                                                modifier = Modifier.weight(1f),
                                                onClick = { selectedClass = cls }
                                            ) {
                                                DesktopNetworkImage(
                                                    url = cover,
                                                    rootBaseUrl = apiClient.rootBaseUrl,
                                                    contentDescription = title,
                                                    modifier = Modifier.fillMaxWidth().height(130.dp).clip(RoundedCornerShape(12.dp)),
                                                    fallbackIcon = Icons.Default.School
                                                )
                                                Spacer(Modifier.height(10.dp))
                                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                                    Text(title, fontWeight = FontWeight.Bold, color = PrussianBlue, fontSize = 15.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    DesktopStatusPill(
                                                        text = status.uppercase(),
                                                        bgColor = if (status == "paid") EmeraldSuccess.copy(0.12f) else AmberWarn.copy(0.15f),
                                                        textColor = if (status == "paid") EmeraldSuccess else AmberWarn
                                                    )
                                                }
                                                Spacer(Modifier.height(6.dp))
                                                Text("LKR $price / month • Recordings, Zoom & Community Chat", fontSize = 12.sp, color = TextMuted)
                                            }
                                        }
                                        if (row.size == 1) Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                    StudentNav.PACKS -> {
                        val filtered = itemsList.filter { p ->
                            val matchesSearch = searchQuery.isBlank() || p.toString().contains(searchQuery.trim(), ignoreCase = true)
                            val unlocked = p["isUnlocked"]?.jsonPrimitive?.booleanOrNull == true
                            val matchesChip = when (filterChip) {
                                "Unlocked" -> unlocked
                                "Locked" -> !unlocked
                                else -> true
                            }
                            matchesSearch && matchesChip
                        }
                        if (loading) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                        } else if (filtered.isEmpty()) {
                            DesktopEmptyState(Icons.Default.VideoLibrary, "No Lesson Packs Found", "Try another search or filter.")
                        } else {
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                items(filtered.chunked(2)) { row ->
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                        row.forEach { pack ->
                                            val title = pack["title"]?.jsonPrimitive?.contentOrNull ?: "Lesson Pack"
                                            val unlocked = pack["isUnlocked"]?.jsonPrimitive?.booleanOrNull == true
                                            val cover = pack["coverImage"]?.jsonPrimitive?.contentOrNull
                                            val firstYt = pack["videos"]?.jsonArray?.firstOrNull()?.jsonObject?.get("youtubeId")?.jsonPrimitive?.contentOrNull
                                            val thumbUrl = cover ?: firstYt?.let { "https://img.youtube.com/vi/$it/hqdefault.jpg" }
                                            val videos = pack["videos"]?.jsonArray?.size ?: 0
                                            val files = pack["attachments"]?.jsonArray?.size ?: 0

                                            DesktopModernCard(
                                                modifier = Modifier.weight(1f),
                                                onClick = { selectedPack = pack }
                                            ) {
                                                DesktopNetworkImage(
                                                    url = thumbUrl,
                                                    rootBaseUrl = apiClient.rootBaseUrl,
                                                    contentDescription = title,
                                                    modifier = Modifier.fillMaxWidth().height(130.dp).clip(RoundedCornerShape(12.dp)),
                                                    fallbackIcon = Icons.Default.VideoLibrary
                                                )
                                                Spacer(Modifier.height(10.dp))
                                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                                    Text(title, fontWeight = FontWeight.Bold, color = PrussianBlue, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    DesktopStatusPill(
                                                        text = if (unlocked) "UNLOCKED" else "LOCKED",
                                                        bgColor = if (unlocked) EmeraldSuccess.copy(0.12f) else AmberWarn.copy(0.15f),
                                                        textColor = if (unlocked) EmeraldSuccess else AmberWarn
                                                    )
                                                }
                                                Spacer(Modifier.height(6.dp))
                                                Text("LKR ${pack["price"]?.jsonPrimitive?.contentOrNull ?: "0"} • $videos Videos • $files PDF/Word Files", fontSize = 12.sp, color = TextMuted)
                                            }
                                        }
                                        if (row.size == 1) Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                    StudentNav.QUIZZES -> {
                        val filtered = itemsList.filter { q ->
                            val matchesSearch = searchQuery.isBlank() || q.toString().contains(searchQuery.trim(), ignoreCase = true)
                            val isPublic = q["isPublic"]?.jsonPrimitive?.booleanOrNull == true
                            val matchesChip = when (filterChip) {
                                "Public Exams" -> isPublic
                                "Class Quizzes" -> !isPublic
                                else -> true
                            }
                            matchesSearch && matchesChip
                        }
                        if (loading) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                        } else if (filtered.isEmpty()) {
                            DesktopEmptyState(Icons.Default.Quiz, "No Quizzes Available", "Published quizzes and open public exams will appear here.")
                        } else {
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                items(filtered) { q ->
                                    val qid = q["_id"]?.jsonPrimitive?.contentOrNull.orEmpty()
                                    val title = q["title"]?.jsonPrimitive?.contentOrNull ?: "Quiz"
                                    val isPublic = q["isPublic"]?.jsonPrimitive?.booleanOrNull == true
                                    val dur = q["duration"]?.jsonPrimitive?.intOrNull ?: 30
                                    val qCount = q["questions"]?.jsonArray?.size ?: 0

                                    DesktopModernCard(modifier = Modifier.fillMaxWidth()) {
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    Text(title, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = PrussianBlue)
                                                    if (isPublic) DesktopStatusPill("PUBLIC EXAM", JasmineGold.copy(0.25f), PrussianBlue)
                                                }
                                                Text("$qCount Questions • Duration: $dur mins", fontSize = 12.sp, color = TextMuted)
                                            }
                                            Button(
                                                enabled = qid.isNotBlank(),
                                                shape = RoundedCornerShape(12.dp),
                                                onClick = {
                                                    scope.launch {
                                                        val fullQuizRes = apiClient.getJson("/quizzes/$qid")
                                                        val fullQuiz = fullQuizRes.getOrNull()?.let { raw ->
                                                            runCatching { apiClient.json.parseToJsonElement(raw).jsonObject["data"]?.jsonObject }.getOrNull()
                                                        } ?: q
                                                        apiClient.postJson("/submissions/start", buildJsonObject { put("quizId", qid) }.toString())
                                                            .onSuccess { raw ->
                                                                val subId = runCatching { apiClient.json.parseToJsonElement(raw).jsonObject["submissionId"]?.jsonPrimitive?.contentOrNull }.getOrNull()
                                                                if (!subId.isNullOrBlank()) {
                                                                    activeQuiz = subId to fullQuiz
                                                                } else {
                                                                    feedback = "Could not start quiz session." to true
                                                                }
                                                            }
                                                            .onFailure { feedback = (it.message ?: "Unable to start quiz") to true }
                                                    }
                                                }
                                            ) { Text("Start Exam") }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    StudentNav.PAYMENTS -> {
                        DesktopStudentPaymentsSection(
                            payments = itemsList.filter { searchQuery.isBlank() || it.toString().contains(searchQuery.trim(), true) }
                                .filter { filterChip == "All" || it["status"]?.jsonPrimitive?.contentOrNull.equals(filterChip, true) },
                            enrollments = enrollmentsCache,
                            loading = loading,
                            apiClient = apiClient,
                            onUploaded = { msg -> feedback = msg to false; loadTab(StudentNav.PAYMENTS) },
                            onError = { msg -> feedback = msg to true }
                        )
                    }
                    StudentNav.ESSAYS -> {
                        DesktopStudentEssaysSection(
                            essays = itemsList.filter { searchQuery.isBlank() || it.toString().contains(searchQuery.trim(), true) },
                            loading = loading,
                            apiClient = apiClient,
                            onSubmitted = { msg -> feedback = msg to false; loadTab(StudentNav.ESSAYS) },
                            onError = { msg -> feedback = msg to true }
                        )
                    }
                    StudentNav.TICKETS -> {
                        DesktopStudentTicketsSection(
                            tickets = itemsList.filter { searchQuery.isBlank() || it.toString().contains(searchQuery.trim(), true) },
                            loading = loading,
                            apiClient = apiClient,
                            onReload = { loadTab(StudentNav.TICKETS) }
                        )
                    }
                    StudentNav.TUTES -> {
                        val filtered = itemsList.filter { searchQuery.isBlank() || it.toString().contains(searchQuery.trim(), true) }
                        if (loading) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                        } else if (filtered.isEmpty()) {
                            DesktopEmptyState(Icons.Default.LocalShipping, "No Tute Deliveries", "Physical tute dispatch records appear here.")
                        } else {
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(filtered) { t ->
                                    val st = t["status"]?.jsonPrimitive?.contentOrNull ?: "pending"
                                    DesktopModernCard(Modifier.fillMaxWidth()) {
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                            Column {
                                                Text(t["tuteName"]?.jsonPrimitive?.contentOrNull ?: "Monthly Tute", fontWeight = FontWeight.Bold, color = PrussianBlue)
                                                Text("Month: ${t["targetMonth"]?.jsonPrimitive?.contentOrNull ?: "-"} • Tracking: ${t["courierTrackingId"]?.jsonPrimitive?.contentOrNull ?: "Pending"}", fontSize = 12.sp, color = TextMuted)
                                            }
                                            DesktopStatusPill(st.uppercase(), if (st == "sent") EmeraldSuccess.copy(0.12f) else AmberWarn.copy(0.15f), if (st == "sent") EmeraldSuccess else AmberWarn)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    StudentNav.KB -> {
                        var reviewText by remember { mutableStateOf("") }
                        val filtered = itemsList.filter { searchQuery.isBlank() || it.toString().contains(searchQuery.trim(), true) }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(value = reviewText, onValueChange = { reviewText = it }, label = { Text("Share your feedback (5★ Review)") }, singleLine = true, modifier = Modifier.weight(1f))
                            Button(
                                enabled = reviewText.isNotBlank(),
                                onClick = {
                                    scope.launch {
                                        val body = buildJsonObject { put("rating", 5); put("comment", reviewText.trim()) }.toString()
                                        apiClient.postJson("/reviews", body).onSuccess {
                                            reviewText = ""
                                            feedback = "Thank you for your review!" to false
                                        }
                                    }
                                }
                            ) { Text("Submit Review") }
                        }
                        if (loading) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                        } else if (filtered.isEmpty()) {
                            DesktopEmptyState(Icons.AutoMirrored.Filled.MenuBook, "No Knowledge Articles", "Resources will appear here.")
                        } else {
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(filtered) { k ->
                                    val kid = k["_id"]?.jsonPrimitive?.contentOrNull.orEmpty()
                                    val fUrl = k["fileUrl"]?.jsonPrimitive?.contentOrNull
                                    val dl = if (!fUrl.isNullOrBlank()) resolveMediaUrl(fUrl, apiClient.rootBaseUrl).orEmpty() else "${apiClient.baseApiUrl.trimEnd('/')}/knowledge/$kid/download"
                                    DesktopModernCard(Modifier.fillMaxWidth()) {
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                            Column(Modifier.weight(1f)) {
                                                Text(k["title"]?.jsonPrimitive?.contentOrNull ?: "Resource", fontWeight = FontWeight.Bold, color = PrussianBlue)
                                                Text(k["description"]?.jsonPrimitive?.contentOrNull ?: "", fontSize = 12.sp, color = TextMuted)
                                            }
                                            OutlinedButton(onClick = { openUrlInBrowser(dl) }) { Text("Open") }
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
private fun DesktopClassDetailScreen(
    classObj: JsonObject,
    apiClient: DesktopApiClient,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val classId = classObj["_id"]?.jsonPrimitive?.contentOrNull.orEmpty()
    val className = classObj["name"]?.jsonPrimitive?.contentOrNull ?: "Class"
    val promoVideoUrl = classObj["promoVideoUrl"]?.jsonPrimitive?.contentOrNull.orEmpty()
    var tab by remember { mutableStateOf(0) }
    var recordings by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var sessions by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var announcements by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var progressMap by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var detailFeedback by remember { mutableStateOf<String?>(null) }

    fun loadAll() {
        scope.launch {
            apiClient.getJson("/classes/$classId/recordings").onSuccess { raw ->
                val arr = runCatching { apiClient.json.parseToJsonElement(raw).jsonObject["recordings"]?.jsonArray }.getOrNull() ?: JsonArray(emptyList())
                recordings = arr.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
            }
            apiClient.getJson("/sessions/class/$classId").onSuccess { raw ->
                val arr = runCatching {
                    val el = apiClient.json.parseToJsonElement(raw)
                    if (el is JsonArray) el else el.jsonObject["sessions"]?.jsonArray ?: el.jsonObject["data"]?.jsonArray ?: JsonArray(emptyList())
                }.getOrElse { JsonArray(emptyList()) }
                sessions = arr.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
            }
            apiClient.getJson("/announcements/class/$classId").onSuccess { raw ->
                val arr = runCatching {
                    val el = apiClient.json.parseToJsonElement(raw)
                    if (el is JsonArray) el else el.jsonObject["announcements"]?.jsonArray ?: el.jsonObject["data"]?.jsonArray ?: JsonArray(emptyList())
                }.getOrElse { JsonArray(emptyList()) }
                announcements = arr.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
            }
            apiClient.getJson("/video-progress?type=recording").onSuccess { raw ->
                val arr = runCatching { apiClient.json.parseToJsonElement(raw).jsonObject["data"]?.jsonArray }.getOrNull() ?: JsonArray(emptyList())
                val map = mutableMapOf<String, String>()
                arr.forEach { el ->
                    val o = runCatching { el.jsonObject }.getOrNull() ?: return@forEach
                    val vid = o["videoId"]?.jsonPrimitive?.contentOrNull ?: return@forEach
                    map[vid] = o["status"]?.jsonPrimitive?.contentOrNull ?: "unwatched"
                }
                progressMap = map
            }
        }
    }

    LaunchedEffect(classId) { loadAll() }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = onBack, shape = RoundedCornerShape(12.dp)) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Back")
                }
                Column {
                    Text(className, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = PrussianBlue)
                    Text(classObj["description"]?.jsonPrimitive?.contentOrNull ?: "Class Portal", fontSize = 12.sp, color = TextMuted)
                }
            }
            if (promoVideoUrl.isNotBlank()) {
                Button(onClick = { openUrlInBrowser(promoVideoUrl) }, shape = RoundedCornerShape(12.dp)) {
                    Icon(Icons.Default.PlayCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("About This Class (YouTube)")
                }
            }
        }

        if (!detailFeedback.isNullOrBlank()) {
            DesktopFeedbackBanner(detailFeedback!!, isError = false, onDismiss = { detailFeedback = null })
        }

        TabRow(selectedTabIndex = tab) {
            Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Recordings & Zoom") })
            Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Class Chat (Voice & Files)") })
            Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text("Announcements") })
        }

        when (tab) {
            0 -> {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (sessions.isNotEmpty()) {
                        item { Text("Live Zoom Sessions", fontWeight = FontWeight.Bold, color = PrussianBlue) }
                        items(sessions) { s ->
                            val sid = s["_id"]?.jsonPrimitive?.contentOrNull.orEmpty()
                            val joinUrl = s["zoomJoinUrl"]?.jsonPrimitive?.contentOrNull ?: s["joinUrl"]?.jsonPrimitive?.contentOrNull.orEmpty()
                            DesktopModernCard(Modifier.fillMaxWidth()) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Column {
                                        Text("Session ${s["index"]?.jsonPrimitive?.contentOrNull ?: ""}", fontWeight = FontWeight.Bold, color = PrussianBlue)
                                        Text(s["startAt"]?.jsonPrimitive?.contentOrNull?.take(16) ?: "Scheduled", fontSize = 12.sp, color = TextMuted)
                                    }
                                    if (joinUrl.isNotBlank()) {
                                        Button(onClick = {
                                            scope.launch {
                                                apiClient.postJson("/attendance/start", buildJsonObject { put("sessionId", sid); put("classId", classId) }.toString())
                                            }
                                            openUrlInBrowser(joinUrl)
                                            detailFeedback = "Zoom opened & attendance logged."
                                        }) { Text("Join Zoom") }
                                    }
                                }
                            }
                        }
                    }
                    item { Text("Class Recordings", fontWeight = FontWeight.Bold, color = PrussianBlue) }
                    if (recordings.isEmpty()) {
                        item { DesktopEmptyState(Icons.Default.VideoLibrary, "No Recordings Yet", "Class recordings will show here when uploaded.") }
                    } else {
                        items(recordings) { rec ->
                            val rid = rec["_id"]?.jsonPrimitive?.contentOrNull.orEmpty()
                            val rName = rec["name"]?.jsonPrimitive?.contentOrNull ?: "Recording"
                            val url = rec["url"]?.jsonPrimitive?.contentOrNull.orEmpty()
                            val ytId = extractYoutubeId(url)
                            val watchState = progressMap[rid] ?: "unwatched"
                            val (statusLabel, statusBg, statusFg) = when (watchState) {
                                "watched" -> Triple("✓✓ Watched", CeruleanBlue.copy(0.14f), CeruleanBlue)
                                "started" -> Triple("✓ Started", EmeraldSuccess.copy(0.12f), EmeraldSuccess)
                                else -> Triple("○ Unwatched", AliceBlue, TextMuted)
                            }
                            DesktopModernCard(Modifier.fillMaxWidth()) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                    if (ytId != null) {
                                        DesktopNetworkImage(
                                            url = "https://img.youtube.com/vi/$ytId/hqdefault.jpg",
                                            rootBaseUrl = apiClient.rootBaseUrl,
                                            contentDescription = rName,
                                            modifier = Modifier.width(140.dp).height(82.dp).clip(RoundedCornerShape(10.dp)),
                                            fallbackIcon = Icons.Default.PlayCircle
                                        )
                                    }
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(rName, fontWeight = FontWeight.Bold, color = PrussianBlue)
                                        DesktopStatusPill(statusLabel, statusBg, statusFg)
                                    }
                                    Button(onClick = {
                                        scope.launch {
                                            apiClient.postJson("/video-progress", buildJsonObject {
                                                put("videoId", rid); put("type", "recording"); put("status", "watched"); put("classId", classId)
                                            }.toString()).onSuccess { loadAll() }
                                        }
                                        if (url.isNotBlank()) openUrlInBrowser(url)
                                    }) { Text("Watch") }
                                }
                            }
                        }
                    }
                }
            }
            1 -> DesktopClassChatPanel(classId = classId, apiClient = apiClient)
            2 -> {
                if (announcements.isEmpty()) {
                    DesktopEmptyState(Icons.Default.Notifications, "No Announcements", "No updates for this class yet.")
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(announcements) { ann ->
                            DesktopModernCard(Modifier.fillMaxWidth()) {
                                Text(ann["title"]?.jsonPrimitive?.contentOrNull ?: "Update", fontWeight = FontWeight.Bold, color = PrussianBlue)
                                Text(ann["message"]?.jsonPrimitive?.contentOrNull ?: ann["content"]?.jsonPrimitive?.contentOrNull ?: "", fontSize = 13.sp, color = TextMuted)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DesktopLessonPackDetailScreen(
    pack: JsonObject,
    apiClient: DesktopApiClient,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val pid = pack["_id"]?.jsonPrimitive?.contentOrNull.orEmpty()
    val title = pack["title"]?.jsonPrimitive?.contentOrNull ?: "Lesson Pack"
    val unlocked = pack["isUnlocked"]?.jsonPrimitive?.booleanOrNull == true
    val videos = pack["videos"]?.jsonArray ?: JsonArray(emptyList())
    val attachments = pack["attachments"]?.jsonArray ?: JsonArray(emptyList())

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = onBack, shape = RoundedCornerShape(12.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Back")
            }
            Text(title, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = PrussianBlue, modifier = Modifier.weight(1f))
            DesktopStatusPill(if (unlocked) "UNLOCKED" else "LOCKED", if (unlocked) EmeraldSuccess.copy(0.12f) else AmberWarn.copy(0.15f), if (unlocked) EmeraldSuccess else AmberWarn)
        }

        if (!unlocked) {
            DesktopFeedbackBanner("This Lesson Pack is locked. Purchase or upload a payment slip to unlock videos & downloadable PDF/Word documents.", isError = true)
        }

        LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { Text("Video Lessons (${videos.size})", fontWeight = FontWeight.Bold, color = PrussianBlue) }
            items(videos) { vEl ->
                val v = vEl.jsonObject
                val vTitle = v["title"]?.jsonPrimitive?.contentOrNull ?: "Video Lesson"
                val ytId = v["youtubeId"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val ytUrl = v["youtubeUrl"]?.jsonPrimitive?.contentOrNull ?: if (ytId.isNotBlank()) "https://www.youtube.com/watch?v=$ytId" else ""
                DesktopModernCard(Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (ytId.isNotBlank()) {
                            DesktopNetworkImage(
                                url = "https://img.youtube.com/vi/$ytId/hqdefault.jpg",
                                rootBaseUrl = apiClient.rootBaseUrl,
                                contentDescription = vTitle,
                                modifier = Modifier.width(130.dp).height(76.dp).clip(RoundedCornerShape(10.dp)),
                                fallbackIcon = Icons.Default.PlayCircle
                            )
                        }
                        Text(vTitle, fontWeight = FontWeight.SemiBold, color = PrussianBlue, modifier = Modifier.weight(1f))
                        if (unlocked && ytUrl.isNotBlank()) {
                            Button(onClick = {
                                scope.launch {
                                    apiClient.postJson("/video-progress", buildJsonObject {
                                        put("videoId", v["_id"]?.jsonPrimitive?.contentOrNull ?: ytId)
                                        put("type", "lesson_pack")
                                        put("status", "watched")
                                        put("lessonPackId", pid)
                                    }.toString())
                                }
                                openUrlInBrowser(ytUrl)
                            }) { Text("Play") }
                        }
                    }
                }
            }
            item { Text("Downloadable Materials (${attachments.size})", fontWeight = FontWeight.Bold, color = PrussianBlue) }
            if (!unlocked) {
                item { Text("Unlock this lesson pack to download attached PDF and Word documents.", fontSize = 13.sp, color = TextMuted) }
            } else {
                items(attachments) { aEl ->
                    val att = aEl.jsonObject
                    val url = att["url"]?.jsonPrimitive?.contentOrNull ?: att["fileUrl"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    val full = resolveMediaUrl(url, apiClient.rootBaseUrl).orEmpty()
                    DesktopModernCard(Modifier.fillMaxWidth()) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(att["name"]?.jsonPrimitive?.contentOrNull ?: att["originalName"]?.jsonPrimitive?.contentOrNull ?: "Study Document", fontWeight = FontWeight.SemiBold, color = PrussianBlue)
                            if (full.isNotBlank()) OutlinedButton(onClick = { openUrlInBrowser(full) }) { Text("Download") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DesktopQuizTaker(
    submissionId: String,
    quiz: JsonObject,
    apiClient: DesktopApiClient,
    onExit: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val questions = quiz["questions"]?.jsonArray ?: JsonArray(emptyList())
    val title = quiz["title"]?.jsonPrimitive?.contentOrNull ?: "Exam"
    val durationMins = quiz["duration"]?.jsonPrimitive?.intOrNull ?: 30
    var secondsLeft by remember { mutableStateOf(durationMins * 60) }
    var qIndex by remember { mutableStateOf(0) }
    val selected = remember { mutableStateMapOf<String, String>() }
    var resultText by remember { mutableStateOf<String?>(null) }
    var showConfirmSubmit by remember { mutableStateOf(false) }

    fun submitQuiz() {
        scope.launch {
            val answersJson = buildJsonArray {
                questions.forEach { qEl ->
                    val qObj = qEl.jsonObject
                    val qId = qObj["_id"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    val optId = selected[qId]
                    if (qId.isNotBlank() && !optId.isNullOrBlank()) {
                        add(buildJsonObject {
                            put("questionId", qId)
                            put("selectedOptions", JsonArray(listOf(JsonPrimitive(optId))))
                        })
                    }
                }
            }
            val body = buildJsonObject { put("answers", answersJson) }.toString()
            apiClient.postJson("/submissions/$submissionId/submit", body)
                .onSuccess { raw ->
                    val data = runCatching { apiClient.json.parseToJsonElement(raw).jsonObject["data"]?.jsonObject }.getOrNull()
                    val pct = data?.get("percentage")?.jsonPrimitive?.contentOrNull ?: "Submitted"
                    resultText = "Quiz Submitted! Score: $pct%"
                }
                .onFailure { resultText = it.message ?: "Submit failed" }
        }
    }

    LaunchedEffect(submissionId) {
        while (secondsLeft > 0 && resultText == null) {
            delay(1000)
            secondsLeft -= 1
        }
        if (secondsLeft <= 0 && resultText == null) submitQuiz()
    }

    if (showConfirmSubmit) {
        AlertDialog(
            onDismissRequest = { showConfirmSubmit = false },
            title = { Text("Submit Exam?", fontWeight = FontWeight.Bold, color = PrussianBlue) },
            text = { Text("You answered ${selected.size} of ${questions.size} questions. Submit now?") },
            confirmButton = {
                Button(onClick = { showConfirmSubmit = false; submitQuiz() }) { Text("Submit") }
            },
            dismissButton = { TextButton(onClick = { showConfirmSubmit = false }) { Text("Review") } }
        )
    }

    if (resultText != null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            DesktopModernCard(Modifier.width(420.dp)) {
                Text("Exam Complete", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = PrussianBlue)
                Spacer(Modifier.height(8.dp))
                Text(resultText!!, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = EmeraldSuccess)
                Spacer(Modifier.height(14.dp))
                Button(onClick = onExit, modifier = Modifier.fillMaxWidth()) { Text("Back to Quizzes") }
            }
        }
        return
    }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column {
                Text(title, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = PrussianBlue)
                Text("Question ${qIndex + 1} of ${questions.size}", fontSize = 13.sp, color = TextMuted)
            }
            val mm = (secondsLeft / 60).toString().padStart(2, '0')
            val ss = (secondsLeft % 60).toString().padStart(2, '0')
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                DesktopStatusPill("⏱ $mm:$ss", AmberWarn.copy(0.15f), PrussianBlue)
                OutlinedButton(onClick = onExit) { Text("Exit") }
            }
        }

        // Numbered Navigator Pills
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            questions.forEachIndexed { idx, qEl ->
                val qid = qEl.jsonObject["_id"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val answered = selected.containsKey(qid)
                FilterChip(
                    selected = qIndex == idx,
                    onClick = { qIndex = idx },
                    label = { Text("${idx + 1}${if (answered) " ✓" else ""}") }
                )
            }
        }

        if (questions.isNotEmpty()) {
            val q = questions[qIndex].jsonObject
            val qid = q["_id"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val qText = q["questionText"]?.jsonPrimitive?.contentOrNull ?: "Question"
            val options = q["options"]?.jsonArray ?: JsonArray(emptyList())

            DesktopModernCard(Modifier.weight(1f).fillMaxWidth()) {
                Text(qText, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = PrussianBlue)
                Spacer(Modifier.height(14.dp))
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(options.size) { oi ->
                        val opt = options[oi].jsonObject
                        val oid = opt["_id"]?.jsonPrimitive?.contentOrNull ?: oi.toString()
                        val oText = opt["optionText"]?.jsonPrimitive?.contentOrNull ?: opt["text"]?.jsonPrimitive?.contentOrNull ?: ""
                        val isChosen = selected[qid] == oid
                        Surface(
                            onClick = { selected[qid] = oid },
                            shape = RoundedCornerShape(14.dp),
                            color = if (isChosen) PrussianBlue.copy(alpha = 0.08f) else SurfaceBg,
                            border = BorderStroke(if (isChosen) 2.dp else 1.dp, if (isChosen) PrussianBlue else CardBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Box(
                                    modifier = Modifier.size(28.dp).clip(CircleShape).background(if (isChosen) PrussianBlue else Color.White),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("${oi + 1}", color = if (isChosen) Color.White else PrussianBlue, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                }
                                Text(oText, color = PrussianBlue, fontSize = 14.sp, fontWeight = if (isChosen) FontWeight.Bold else FontWeight.Normal)
                            }
                        }
                    }
                }
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                OutlinedButton(enabled = qIndex > 0, onClick = { qIndex -= 1 }) { Text("Previous") }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (qIndex < questions.lastIndex) {
                        Button(onClick = { qIndex += 1 }) { Text("Next Question") }
                    } else {
                        Button(onClick = { showConfirmSubmit = true }) { Text("Submit Exam") }
                    }
                }
            }
        } else {
            DesktopEmptyState(Icons.Default.Quiz, "No Questions", "This quiz has no questions loaded yet.")
        }
    }
}

@Composable
private fun DesktopStudentPaymentsSection(
    payments: List<JsonObject>,
    enrollments: List<JsonObject>,
    loading: Boolean,
    apiClient: DesktopApiClient,
    onUploaded: (String) -> Unit,
    onError: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    val months = remember {
        val now = YearMonth.now()
        (0..4).map { now.minusMonths(it.toLong()).toString() } + listOf(now.plusMonths(1).toString(), "Lifetime Access")
    }
    var showSlip by remember { mutableStateOf(false) }
    var enrId by remember(enrollments) { mutableStateOf(enrollments.firstOrNull()?.get("_id")?.jsonPrimitive?.contentOrNull.orEmpty()) }
    var amount by remember { mutableStateOf("2500") }
    var month by remember { mutableStateOf(months.first()) }
    var file by remember { mutableStateOf<java.io.File?>(null) }

    if (showSlip) {
        AlertDialog(
            onDismissRequest = { showSlip = false },
            title = { Text("Upload Bank Payment Slip", fontWeight = FontWeight.Bold, color = PrussianBlue) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (enrollments.isNotEmpty()) {
                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            enrollments.forEach { e ->
                                val id = e["_id"]?.jsonPrimitive?.contentOrNull.orEmpty()
                                val name = e["class"]?.jsonObject?.get("name")?.jsonPrimitive?.contentOrNull ?: e["lessonPack"]?.jsonObject?.get("title")?.jsonPrimitive?.contentOrNull ?: "Enrollment"
                                FilterChip(selected = enrId == id, onClick = { enrId = id }, label = { Text(name) })
                            }
                        }
                    }
                    OutlinedTextField(value = amount, onValueChange = { amount = it }, label = { Text("Amount (LKR)") }, singleLine = true)
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        months.forEach { m -> FilterChip(selected = month == m, onClick = { month = m }, label = { Text(m) }) }
                    }
                    OutlinedButton(onClick = {
                        scope.launch {
                            val chosen = withContext(Dispatchers.IO) {
                                val fc = JFileChooser()
                                if (fc.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) fc.selectedFile else null
                            }
                            if (chosen != null) file = chosen
                        }
                    }) { Text(file?.name ?: "Choose Bank Slip File") }
                }
            },
            confirmButton = {
                Button(enabled = file != null && enrId.isNotBlank(), onClick = {
                    val f = file!!
                    showSlip = false
                    scope.launch {
                        val bytes = withContext(Dispatchers.IO) { f.readBytes() }
                        val mime = if (f.name.endsWith(".pdf", true)) "application/pdf" else "image/jpeg"
                        apiClient.uploadMultipart(
                            "/payments/upload-slip",
                            "slip",
                            f.name,
                            bytes,
                            mime,
                            mapOf("enrollmentId" to enrId, "amount" to amount, "targetMonth" to month)
                        ).onSuccess { onUploaded("Bank payment slip uploaded for admin review!") }
                            .onFailure { onError(it.message ?: "Upload failed") }
                    }
                }) { Text("Submit Slip") }
            },
            dismissButton = { TextButton(onClick = { showSlip = false }) { Text("Cancel") } }
        )
    }

    Button(onClick = { showSlip = true }, shape = RoundedCornerShape(12.dp)) {
        Icon(Icons.Default.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text("Upload Bank Payment Slip")
    }

    if (loading) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
    } else if (payments.isEmpty()) {
        DesktopEmptyState(Icons.Default.Payments, "No Payments Found", "Your payments and bank slips will appear here.")
    } else {
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(payments) { p ->
                val st = p["status"]?.jsonPrimitive?.contentOrNull ?: "pending"
                DesktopModernCard(Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column {
                            Text("LKR ${p["amount"]?.jsonPrimitive?.contentOrNull ?: "0"} • Month: ${p["targetMonth"]?.jsonPrimitive?.contentOrNull ?: "-"}", fontWeight = FontWeight.Bold, color = PrussianBlue)
                            Text("Method: ${p["gateway"]?.jsonPrimitive?.contentOrNull ?: p["method"]?.jsonPrimitive?.contentOrNull ?: "Slip"}", fontSize = 12.sp, color = TextMuted)
                        }
                        DesktopStatusPill(st.uppercase(), if (st == "completed") EmeraldSuccess.copy(0.12f) else AmberWarn.copy(0.15f), if (st == "completed") EmeraldSuccess else AmberWarn)
                    }
                }
            }
        }
    }
}

@Composable
private fun DesktopStudentEssaysSection(
    essays: List<JsonObject>,
    loading: Boolean,
    apiClient: DesktopApiClient,
    onSubmitted: (String) -> Unit,
    onError: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var showNew by remember { mutableStateOf(false) }
    var paperName by remember { mutableStateOf("") }
    var year by remember { mutableStateOf("2026") }
    var details by remember { mutableStateOf("") }
    var file by remember { mutableStateOf<java.io.File?>(null) }

    if (showNew) {
        AlertDialog(
            onDismissRequest = { showNew = false },
            title = { Text("Submit Essay Paper", fontWeight = FontWeight.Bold, color = PrussianBlue) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = paperName, onValueChange = { paperName = it }, label = { Text("Paper Name") }, singleLine = true)
                    OutlinedTextField(value = year, onValueChange = { year = it }, label = { Text("Exam Year") }, singleLine = true)
                    OutlinedTextField(value = details, onValueChange = { details = it }, label = { Text("Notes (Optional)") }, singleLine = true)
                    OutlinedButton(onClick = {
                        scope.launch {
                            val chosen = withContext(Dispatchers.IO) {
                                val fc = JFileChooser()
                                if (fc.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) fc.selectedFile else null
                            }
                            if (chosen != null) file = chosen
                        }
                    }) { Text(file?.name ?: "Choose Paper PDF / Image") }
                }
            },
            confirmButton = {
                Button(enabled = file != null && paperName.isNotBlank(), onClick = {
                    val f = file!!
                    showNew = false
                    scope.launch {
                        val bytes = withContext(Dispatchers.IO) { f.readBytes() }
                        val mime = if (f.name.endsWith(".pdf", true)) "application/pdf" else "image/jpeg"
                        apiClient.uploadMultipart(
                            "/paper-submissions", "file", f.name, bytes, mime,
                            mapOf("paperName" to paperName.trim(), "year" to year.trim(), "examDetails" to details.trim())
                        ).onSuccess {
                            paperName = ""
                            onSubmitted("Essay paper submitted!")
                        }.onFailure { onError(it.message ?: "Failed") }
                    }
                }) { Text("Submit") }
            },
            dismissButton = { TextButton(onClick = { showNew = false }) { Text("Cancel") } }
        )
    }

    Button(onClick = { showNew = true }, shape = RoundedCornerShape(12.dp)) { Text("Submit New Essay Paper") }

    if (loading) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
    } else if (essays.isEmpty()) {
        DesktopEmptyState(Icons.Default.Description, "No Essay Submissions", "Submit essay papers for marking and review here.")
    } else {
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(essays) { e ->
                val marks = e["marks"]?.jsonPrimitive?.contentOrNull
                DesktopModernCard(Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column {
                            Text(e["paperName"]?.jsonPrimitive?.contentOrNull ?: "Essay", fontWeight = FontWeight.Bold, color = PrussianBlue)
                            Text(e["feedback"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: "Year: ${e["year"]?.jsonPrimitive?.contentOrNull ?: "-"}", fontSize = 12.sp, color = TextMuted)
                        }
                        DesktopStatusPill(if (marks != null) "MARKS: $marks" else "PENDING", if (marks != null) EmeraldSuccess.copy(0.12f) else AmberWarn.copy(0.15f), if (marks != null) EmeraldSuccess else AmberWarn)
                    }
                }
            }
        }
    }
}

@Composable
private fun DesktopStudentTicketsSection(
    tickets: List<JsonObject>,
    loading: Boolean,
    apiClient: DesktopApiClient,
    onReload: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val userId = apiClient.tokenStore.currentUser?.id.orEmpty()
    var openTicket by remember { mutableStateOf<JsonObject?>(null) }
    var chats by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var reply by remember { mutableStateOf("") }
    var showNew by remember { mutableStateOf(false) }
    var subj by remember { mutableStateOf("") }
    var desc by remember { mutableStateOf("") }

    if (showNew) {
        AlertDialog(
            onDismissRequest = { showNew = false },
            title = { Text("New Support Ticket", fontWeight = FontWeight.Bold, color = PrussianBlue) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = subj, onValueChange = { subj = it }, label = { Text("Subject") }, singleLine = true)
                    OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Message") }, minLines = 3)
                }
            },
            confirmButton = {
                Button(enabled = subj.isNotBlank() && desc.isNotBlank(), onClick = {
                    showNew = false
                    scope.launch {
                        val body = buildJsonObject {
                            put("title", subj.trim()); put("subject", subj.trim()); put("description", desc.trim()); put("category", "general")
                        }.toString()
                        apiClient.postJson("/tickets", body).onSuccess {
                            subj = ""; desc = ""
                            onReload()
                        }
                    }
                }) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showNew = false }) { Text("Cancel") } }
        )
    }

    Button(onClick = { showNew = true }, shape = RoundedCornerShape(12.dp)) { Text("Open New Support Ticket") }

    if (loading) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
    } else if (tickets.isEmpty()) {
        DesktopEmptyState(Icons.Default.SupportAgent, "No Tickets", "Need help? Open a support ticket above.")
    } else {
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(tickets) { t ->
                    DesktopModernCard(Modifier.fillMaxWidth(), onClick = {
                        openTicket = t
                        val tid = t["_id"]?.jsonPrimitive?.contentOrNull.orEmpty()
                        scope.launch {
                            apiClient.getJson("/chats/$tid").onSuccess { raw ->
                                val arr = runCatching {
                                    val el = apiClient.json.parseToJsonElement(raw)
                                    if (el is JsonArray) el else el.jsonObject["chats"]?.jsonArray ?: JsonArray(emptyList())
                                }.getOrElse { JsonArray(emptyList()) }
                                chats = arr.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
                            }
                        }
                    }) {
                        Text(t["subject"]?.jsonPrimitive?.contentOrNull ?: t["title"]?.jsonPrimitive?.contentOrNull ?: "Ticket", fontWeight = FontWeight.Bold, color = PrussianBlue)
                        Text(t["status"]?.jsonPrimitive?.contentOrNull?.uppercase() ?: "OPEN", fontSize = 11.sp, color = CeruleanBlue)
                    }
                }
            }
            DesktopModernCard(Modifier.weight(1.3f).fillMaxHeight()) {
                if (openTicket == null) {
                    DesktopEmptyState(Icons.Default.Chat, "Select a Ticket", "Click any support ticket on the left to view replies.")
                } else {
                    val tid = openTicket!!["_id"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    Text(openTicket!!["subject"]?.jsonPrimitive?.contentOrNull ?: "Conversation", fontWeight = FontWeight.Bold, color = PrussianBlue)
                    Spacer(Modifier.height(8.dp))
                    LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(chats) { c ->
                            val role = c["senderRole"]?.jsonPrimitive?.contentOrNull ?: "user"
                            DesktopModernCard(Modifier.fillMaxWidth()) {
                                Text(role.uppercase(), fontSize = 10.sp, fontWeight = FontWeight.Bold, color = CeruleanBlue)
                                Text(c["message"]?.jsonPrimitive?.contentOrNull ?: "")
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = reply, onValueChange = { reply = it }, placeholder = { Text("Reply...") }, modifier = Modifier.weight(1f), singleLine = true)
                        Button(onClick = {
                            val m = reply.trim()
                            if (m.isNotBlank()) {
                                scope.launch {
                                    val body = buildJsonObject {
                                        put("ticket", tid); put("sender", userId); put("senderRole", "student"); put("message", m)
                                    }.toString()
                                    apiClient.postJson("/chats", body).onSuccess {
                                        reply = ""
                                        apiClient.getJson("/chats/$tid").onSuccess { raw ->
                                            val arr = runCatching {
                                                val el = apiClient.json.parseToJsonElement(raw)
                                                if (el is JsonArray) el else el.jsonObject["chats"]?.jsonArray ?: JsonArray(emptyList())
                                            }.getOrElse { JsonArray(emptyList()) }
                                            chats = arr.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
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
