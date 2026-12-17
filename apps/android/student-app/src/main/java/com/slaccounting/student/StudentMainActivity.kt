package com.slaccounting.student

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
import com.slaccounting.shared.auth.TokenStore
import com.slaccounting.shared.network.ApiClient
import com.slaccounting.shared.theme.PrussianBlue
import com.slaccounting.shared.theme.SLAccountingTheme
import com.slaccounting.shared.ui.LoginScreen
import com.slaccounting.shared.update.AppUpdateGate
import com.slaccounting.student.ui.*
import kotlinx.coroutines.launch
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

private enum class StudentTab(val label: String, val icon: ImageVector) {
    OVERVIEW("Overview", Icons.Default.Home),
    CLASSES("Classes", Icons.Default.School),
    PACKS("Packs", Icons.Default.VideoLibrary),
    QUIZZES("Quizzes", Icons.Default.Quiz),
    MORE("More", Icons.Default.Menu)
}

class StudentMainActivity : ComponentActivity() {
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
                        appTitle = "SL Accounting Student",
                        subtitle = "Sign in to access your classes, recordings, lesson packs & exams",
                        allowedRoles = setOf("student"),
                        apiClient = apiClient,
                        onLoginSuccess = { isLoggedIn = true }
                    )
                } else {
                    StudentShell(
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
private fun StudentShell(apiClient: ApiClient, onLoggedOut: () -> Unit) {
    val scope = rememberCoroutineScope()
    var activeTab by remember { mutableStateOf(StudentTab.OVERVIEW) }
    val user = apiClient.tokenStore.currentUser

    var nextSessionText by remember { mutableStateOf("Loading dashboard...") }

    LaunchedEffect(Unit) {
        apiClient.getJson("/users/student/dashboard").onSuccess { raw ->
            val obj = runCatching { apiClient.json.parseToJsonElement(raw).jsonObject }.getOrNull()
            val ns = obj?.get("nextSession")?.jsonObject
            nextSessionText = if (ns != null) {
                "Next Session: ${ns["title"]?.jsonPrimitive?.content ?: "Class Session"}"
            } else {
                "All caught up! Check My Classes & Lesson Packs."
            }
        }.onFailure {
            nextSessionText = "Connected to SL Accounting LMS"
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("SL Accounting • ${activeTab.label}", fontWeight = FontWeight.Bold) },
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
                StudentTab.entries.forEach { tab ->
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
                StudentTab.OVERVIEW -> {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Card(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("Welcome, ${user?.fullName ?: "Student"}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = PrussianBlue)
                                Text(nextSessionText, style = MaterialTheme.typography.bodyMedium)
                                Text("Native Android Student App • v${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodySmall, color = Color.Gray)
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(onClick = { activeTab = StudentTab.CLASSES }, modifier = Modifier.weight(1f)) { Text("My Classes") }
                            OutlinedButton(onClick = { activeTab = StudentTab.QUIZZES }, modifier = Modifier.weight(1f)) { Text("Public Exams") }
                        }
                    }
                }
                StudentTab.CLASSES -> StudentClassesScreen(apiClient)
                StudentTab.PACKS -> StudentLessonPacksScreen(apiClient)
                StudentTab.QUIZZES -> StudentQuizzesScreen(apiClient)
                StudentTab.MORE -> StudentMoreScreen(apiClient)
            }
        }
    }
}
