package com.slaccounting.admin

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.slaccounting.admin.ui.AdminClassesAndQuizzesScreen
import com.slaccounting.admin.ui.AdminPaymentsAndSupportScreen
import com.slaccounting.admin.ui.AdminStudentsAndEnrollmentsScreen
import com.slaccounting.shared.auth.TokenStore
import com.slaccounting.shared.network.ApiClient
import com.slaccounting.shared.theme.PrussianBlue
import com.slaccounting.shared.theme.SLAccountingTheme
import com.slaccounting.shared.ui.LoginScreen
import com.slaccounting.shared.update.AppUpdateGate
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

private enum class AdminTab(val label: String, val icon: ImageVector) {
    DASHBOARD("Dashboard", Icons.Default.Dashboard),
    STUDENTS("Enrollments", Icons.Default.People),
    CLASSES("Classes", Icons.Default.School),
    QUIZZES("Quizzes", Icons.Default.Quiz),
    PAYMENTS("More", Icons.Default.Payments)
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
                        subtitle = "Sign in with an Admin or Teacher account to manage the LMS",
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

    var summaryText by remember { mutableStateOf("Loading summary...") }
    var showCreateBatch by remember { mutableStateOf(false) }
    var newBatchName by remember { mutableStateOf("") }
    var showCreateAnnouncement by remember { mutableStateOf(false) }
    var annTitle by remember { mutableStateOf("") }
    var annContent by remember { mutableStateOf("") }
    var dashFeedback by remember { mutableStateOf<String?>(null) }

    if (showCreateBatch) {
        AlertDialog(
            onDismissRequest = { showCreateBatch = false },
            title = { Text("Create Batch", fontWeight = FontWeight.Bold) },
            text = { OutlinedTextField(value = newBatchName, onValueChange = { newBatchName = it }, label = { Text("Batch Name") }, singleLine = true) },
            confirmButton = {
                Button(enabled = newBatchName.isNotBlank(), onClick = {
                    val b = newBatchName.trim()
                    showCreateBatch = false
                    scope.launch {
                        apiClient.postJson("/batches", buildJsonObject { put("name", b) }.toString()).onSuccess {
                            newBatchName = ""
                            dashFeedback = "Batch '$b' created!"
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
                            dashFeedback = "Announcement published!"
                        }
                    }
                }) { Text("Publish") }
            },
            dismissButton = { TextButton(onClick = { showCreateAnnouncement = false }) { Text("Cancel") } }
        )
    }

    LaunchedEffect(Unit) {
        apiClient.getJson("/admin/dashboard/summary").onSuccess { raw ->
            val obj = runCatching { apiClient.json.parseToJsonElement(raw).jsonObject }.getOrNull()
            val students = obj?.get("totalStudents")?.jsonPrimitive?.content ?: "-"
            val classes = obj?.get("totalClasses")?.jsonPrimitive?.content ?: "-"
            summaryText = "Students: $students • Classes: $classes"
        }.onFailure {
            summaryText = "Connected to SL Accounting Admin API"
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Admin Portal • ${activeTab.label}", fontWeight = FontWeight.Bold) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = PrussianBlue, titleContentColor = Color.White),
                actions = {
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
            NavigationBar {
                AdminTab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = activeTab == tab,
                        onClick = { activeTab = tab },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = { Text(tab.label) }
                    )
                }
            }
        }
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
            when (activeTab) {
                AdminTab.DASHBOARD -> {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Card(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("Welcome, ${user?.fullName ?: "Admin"}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = PrussianBlue)
                                Text(summaryText, style = MaterialTheme.typography.bodyMedium)
                                Text("Native Android Admin App • v${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodySmall, color = Color.Gray)
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(onClick = { activeTab = AdminTab.STUDENTS }, modifier = Modifier.weight(1f)) { Text("Enrollments") }
                            OutlinedButton(onClick = { activeTab = AdminTab.QUIZZES }, modifier = Modifier.weight(1f)) { Text("Quizzes") }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(onClick = { showCreateBatch = true }, modifier = Modifier.weight(1f)) { Text("New Batch") }
                            OutlinedButton(onClick = { showCreateAnnouncement = true }, modifier = Modifier.weight(1f)) { Text("New Update") }
                        }
                        if (!dashFeedback.isNullOrBlank()) {
                            Text(dashFeedback!!, color = PrussianBlue, style = MaterialTheme.typography.bodySmall)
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
