package com.slaccounting.admin

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.slaccounting.admin.ui.AdminClassesAndQuizzesScreen
import com.slaccounting.admin.ui.AdminPaymentsAndSupportScreen
import com.slaccounting.admin.ui.AdminStudentsAndEnrollmentsScreen
import com.slaccounting.shared.auth.TokenStore
import com.slaccounting.shared.network.ApiClient
import com.slaccounting.shared.theme.*
import com.slaccounting.shared.ui.*
import com.slaccounting.shared.update.AppUpdateGate
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*

private enum class AdminTab(val label: String, val icon: ImageVector) {
    DASHBOARD("Dashboard", Icons.Default.Dashboard),
    STUDENTS("Users", Icons.Default.People),
    CLASSES("Classes", Icons.Default.School),
    QUIZZES("Quizzes", Icons.Default.Quiz),
    PAYMENTS("Operations", Icons.Default.Tune)
}

class AdminMainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val tokenStore = TokenStore(applicationContext)
        val apiClient = ApiClient(
            baseApiUrl = BuildConfig.API_BASE_URL,
            rootBaseUrl = BuildConfig.ROOT_URL,
            tokenStore = tokenStore
        )

        setContent {
            SLAccountingTheme {
                var isLoggedIn by remember { mutableStateOf(!tokenStore.accessToken.isNullOrBlank()) }

                AppUpdateGate(
                    appKey = BuildConfig.APP_KEY,
                    currentVersionCode = BuildConfig.VERSION_CODE,
                    rootBaseUrl = BuildConfig.ROOT_URL
                )

                if (!isLoggedIn) {
                    LoginScreen(
                        appTitle = "SL Accounting Admin",
                        subtitle = "Sign in with Admin or Teacher credentials to manage the platform",
                        allowedRoles = setOf("admin", "teacher"),
                        apiClient = apiClient,
                        onLoginSuccess = { isLoggedIn = true }
                    )
                } else {
                    AdminShell(
                        apiClient = apiClient,
                        onLoggedOut = { isLoggedIn = false }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AdminShell(apiClient: ApiClient, onLoggedOut: () -> Unit) {
    val scope = rememberCoroutineScope()
    var activeTab by remember { mutableStateOf(AdminTab.DASHBOARD) }
    val user = apiClient.tokenStore.currentUser

    var totalStudents by remember { mutableStateOf("-") }
    var activeClasses by remember { mutableStateOf("-") }
    var totalRevenue by remember { mutableStateOf("-") }
    var pendingSlips by remember { mutableStateOf("-") }
    var recentActivity by remember { mutableStateOf<List<JsonObject>>(emptyList()) }

    var showCreateBatch by remember { mutableStateOf(false) }
    var newBatchName by remember { mutableStateOf("") }
    var showCreateAnnouncement by remember { mutableStateOf(false) }
    var annTitle by remember { mutableStateOf("") }
    var annContent by remember { mutableStateOf("") }
    var showCreateUser by remember { mutableStateOf(false) }
    var dashFeedback by remember { mutableStateOf<Pair<String, Boolean>?>(null) }

    fun loadDashboard() {
        scope.launch {
            apiClient.getJson("/admin/dashboard/summary").onSuccess { raw ->
                val obj = runCatching { apiClient.json.parseToJsonElement(raw).jsonObject }.getOrNull()
                val stats = obj?.get("stats")?.jsonObject
                totalStudents = stats?.get("totalStudents")?.jsonPrimitive?.contentOrNull ?: "-"
                activeClasses = stats?.get("activeClasses")?.jsonPrimitive?.contentOrNull ?: "-"
                totalRevenue = stats?.get("totalRevenue")?.jsonPrimitive?.contentOrNull ?: "-"
                recentActivity = obj?.get("recentActivity")?.jsonArray?.mapNotNull { runCatching { it.jsonObject }.getOrNull() } ?: emptyList()
            }
            apiClient.getJson("/payments?status=pending").onSuccess { raw ->
                val arr = runCatching {
                    val el = apiClient.json.parseToJsonElement(raw)
                    if (el is JsonArray) el else el.jsonObject["payments"]?.jsonArray ?: JsonArray(emptyList())
                }.getOrElse { JsonArray(emptyList()) }
                pendingSlips = arr.size.toString()
            }
        }
    }

    LaunchedEffect(Unit) { loadDashboard() }

    if (showCreateBatch) {
        AlertDialog(
            onDismissRequest = { showCreateBatch = false },
            title = { Text("Create Exam Batch", fontWeight = FontWeight.Bold, color = PrussianBlue) },
            text = { OutlinedTextField(value = newBatchName, onValueChange = { newBatchName = it }, label = { Text("Batch Name (e.g. 2027 A/L)") }, singleLine = true, modifier = Modifier.fillMaxWidth()) },
            confirmButton = {
                Button(enabled = newBatchName.isNotBlank(), onClick = {
                    val b = newBatchName.trim()
                    showCreateBatch = false
                    scope.launch {
                        apiClient.postJson("/batches", buildJsonObject { put("name", b) }.toString())
                            .onSuccess {
                                newBatchName = ""
                                dashFeedback = "Batch '$b' created!" to false
                            }
                            .onFailure { dashFeedback = (it.message ?: "Failed") to true }
                    }
                }) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showCreateBatch = false }) { Text("Cancel") } }
        )
    }

    if (showCreateAnnouncement) {
        AlertDialog(
            onDismissRequest = { showCreateAnnouncement = false },
            title = { Text("Publish Announcement", fontWeight = FontWeight.Bold, color = PrussianBlue) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = annTitle, onValueChange = { annTitle = it }, label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = annContent, onValueChange = { annContent = it }, label = { Text("Message") }, minLines = 3, modifier = Modifier.fillMaxWidth())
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
                        apiClient.postJson("/announcements", body)
                            .onSuccess {
                                annTitle = ""
                                annContent = ""
                                dashFeedback = "Announcement published to students!" to false
                            }
                            .onFailure { dashFeedback = (it.message ?: "Failed") to true }
                    }
                }) { Text("Publish") }
            },
            dismissButton = { TextButton(onClick = { showCreateAnnouncement = false }) { Text("Cancel") } }
        )
    }

    if (showCreateUser) {
        var firstName by remember { mutableStateOf("") }
        var lastName by remember { mutableStateOf("") }
        var email by remember { mutableStateOf("") }
        var phone by remember { mutableStateOf("") }
        var password by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateUser = false },
            title = { Text("Add Student Account", fontWeight = FontWeight.Bold, color = PrussianBlue) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = firstName, onValueChange = { firstName = it }, label = { Text("First Name") }, singleLine = true)
                    OutlinedTextField(value = lastName, onValueChange = { lastName = it }, label = { Text("Last Name") }, singleLine = true)
                    OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Email") }, singleLine = true)
                    OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Phone (07XXXXXXXX)") }, singleLine = true)
                    OutlinedTextField(value = password, onValueChange = { password = it }, label = { Text("Password") }, visualTransformation = PasswordVisualTransformation(), singleLine = true)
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
                                put("role", "student")
                            }.toString()
                            apiClient.postJson("/admin/users", body)
                                .onSuccess {
                                    dashFeedback = "Student account created!" to false
                                    loadDashboard()
                                }
                                .onFailure { dashFeedback = (it.message ?: "Failed") to true }
                        }
                    }
                ) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showCreateUser = false }) { Text("Cancel") } }
        )
    }

    Scaffold(
        containerColor = SurfaceBg,
        topBar = {
            TopAppBar(
                title = { Text("Admin • ${activeTab.label}", fontWeight = FontWeight.Bold) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = PrussianBlue, titleContentColor = Color.White),
                actions = {
                    IconButton(onClick = { loadDashboard() }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = Color.White)
                    }
                    IconButton(onClick = {
                        scope.launch {
                            apiClient.logout()
                            onLoggedOut()
                        }
                    }) {
                        Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = "Sign out", tint = Color.White)
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar(containerColor = Color.White) {
                AdminTab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = activeTab == tab,
                        onClick = { activeTab = tab },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = { Text(tab.label, maxLines = 1, fontSize = 11.sp) }
                    )
                }
            }
        }
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            when (activeTab) {
                AdminTab.DASHBOARD -> {
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        item {
                            ModernHeroBanner(
                                badge = "ADMIN COMMAND • v${BuildConfig.VERSION_NAME}",
                                title = "Welcome, ${user?.fullName ?: "Admin"}",
                                subtitle = "Full control over students, enrollments, classes, quizzes, slips & support."
                            )
                        }
                        dashFeedback?.let { (msg, isErr) ->
                            item { FeedbackBanner(message = msg, isError = isErr) }
                        }
                        item {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                AdminKpiTile("Total Students", totalStudents, Icons.Default.People, CeruleanBlue, Modifier.weight(1f)) { activeTab = AdminTab.STUDENTS }
                                AdminKpiTile("Active Classes", activeClasses, Icons.Default.School, EmeraldSuccess, Modifier.weight(1f)) { activeTab = AdminTab.CLASSES }
                            }
                        }
                        item {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                AdminKpiTile("Revenue (LKR)", totalRevenue, Icons.Default.Payments, PrussianBlue, Modifier.weight(1f)) { activeTab = AdminTab.PAYMENTS }
                                AdminKpiTile("Pending Slips", pendingSlips, Icons.Default.PendingActions, AmberWarn, Modifier.weight(1f)) { activeTab = AdminTab.PAYMENTS }
                            }
                        }
                        item {
                            Text("Quick Actions", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = PrussianBlue)
                        }
                        item {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(onClick = { showCreateUser = true }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) { Text("Add Student") }
                                OutlinedButton(onClick = { showCreateBatch = true }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) { Text("New Batch") }
                            }
                        }
                        item {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedButton(onClick = { showCreateAnnouncement = true }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) { Text("Announcement") }
                                OutlinedButton(onClick = { activeTab = AdminTab.QUIZZES }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) { Text("Import Quiz") }
                            }
                        }
                        if (recentActivity.isNotEmpty()) {
                            item {
                                Text("Recent Registrations", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = PrussianBlue)
                            }
                            items(recentActivity) { act ->
                                ModernCard(modifier = Modifier.fillMaxWidth()) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Column {
                                            Text(act["targetName"]?.jsonPrimitive?.contentOrNull ?: "Student", fontWeight = FontWeight.Bold, color = PrussianBlue)
                                            Text(act["action"]?.jsonPrimitive?.contentOrNull ?: "Registered", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                                        }
                                        StatusPill(text = "NEW", bgColor = EmeraldSuccess.copy(alpha = 0.12f), textColor = EmeraldSuccess)
                                    }
                                }
                            }
                        }
                    }
                }
                AdminTab.STUDENTS -> AdminStudentsAndEnrollmentsScreen(apiClient)
                AdminTab.CLASSES -> AdminClassesAndQuizzesScreen(apiClient, isQuizzes = false)
                AdminTab.QUIZZES -> AdminClassesAndQuizzesScreen(apiClient, isQuizzes = true)
                AdminTab.PAYMENTS -> AdminPaymentsAndSupportScreen(apiClient)
            }
        }
    }
}

@Composable
private fun AdminKpiTile(
    title: String,
    value: String,
    icon: ImageVector,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    ModernCard(modifier = modifier, onClick = onClick) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.labelMedium, color = TextMuted)
                Text(value, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = PrussianBlue)
            }
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(22.dp))
        }
    }
}
