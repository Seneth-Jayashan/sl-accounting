package com.slaccounting.student

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.slaccounting.shared.auth.TokenStore
import com.slaccounting.shared.network.ApiClient
import com.slaccounting.shared.theme.*
import com.slaccounting.shared.ui.*
import com.slaccounting.shared.update.AppUpdateGate
import com.slaccounting.student.ui.*
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

private enum class StudentTab(val label: String, val icon: ImageVector) {
    OVERVIEW("Home", Icons.Default.Home),
    CLASSES("Classes", Icons.Default.School),
    PACKS("Packs", Icons.Default.VideoLibrary),
    QUIZZES("Quizzes", Icons.Default.Quiz),
    MORE("Portal", Icons.Default.GridView)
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

    var nextSessionText by remember { mutableStateOf("All caught up — check your upcoming sessions.") }
    var classCount by remember { mutableStateOf(0) }
    var packCount by remember { mutableStateOf(0) }
    var quizCount by remember { mutableStateOf(0) }

    LaunchedEffect(Unit) {
        apiClient.getJson("/users/student/dashboard").onSuccess { raw ->
            val obj = runCatching { apiClient.json.parseToJsonElement(raw).jsonObject }.getOrNull()
            val ns = obj?.get("nextSession")?.jsonObject
            if (ns != null) {
                nextSessionText = "Next Live Session: ${ns["title"]?.jsonPrimitive?.content ?: "Class Session"}"
            }
        }
        apiClient.getJson("/enrollments/my-enrollments").onSuccess { raw ->
            val arr = runCatching { apiClient.json.parseToJsonElement(raw).jsonArray }.getOrElse { JsonArray(emptyList()) }
            classCount = arr.size
        }
        apiClient.getJson("/lesson-packs").onSuccess { raw ->
            val arr = runCatching { apiClient.json.parseToJsonElement(raw).jsonObject["data"]?.jsonArray }.getOrNull() ?: JsonArray(emptyList())
            packCount = arr.size
        }
        apiClient.getJson("/quizzes/public").onSuccess { raw ->
            val arr = runCatching { apiClient.json.parseToJsonElement(raw).jsonObject["data"]?.jsonArray }.getOrNull() ?: JsonArray(emptyList())
            quizCount = arr.size
        }
    }

    Scaffold(
        containerColor = SurfaceBg,
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(
                            modifier = Modifier.size(34.dp).clip(CircleShape).background(Color.White.copy(0.15f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                user?.fullName?.firstOrNull()?.uppercase() ?: "S",
                                color = JasmineGold,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                        Column {
                            Text("SL Accounting", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
                            Text(activeTab.label, fontSize = 11.sp, color = Color.White.copy(0.75f))
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = PrussianBlue),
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
            NavigationBar(containerColor = Color.White, tonalElevation = 4.dp) {
                StudentTab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = activeTab == tab,
                        onClick = { activeTab = tab },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = { Text(tab.label, fontSize = 11.sp) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = PrussianBlue,
                            selectedTextColor = PrussianBlue,
                            indicatorColor = AliceBlue,
                            unselectedIconColor = TextMuted,
                            unselectedTextColor = TextMuted
                        )
                    )
                }
            }
        }
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp, vertical = 12.dp)) {
            when (activeTab) {
                StudentTab.OVERVIEW -> {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        item {
                            ModernHeroBanner(
                                badge = "Student Portal • v${BuildConfig.VERSION_NAME}",
                                title = "Hi, ${user?.firstName?.ifBlank { user.fullName } ?: "Student"}",
                                subtitle = nextSessionText
                            )
                        }
                        item {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                StatTileCard(
                                    label = "My Classes",
                                    value = "$classCount",
                                    icon = Icons.Default.School,
                                    accent = CeruleanBlue,
                                    onClick = { activeTab = StudentTab.CLASSES },
                                    modifier = Modifier.weight(1f)
                                )
                                StatTileCard(
                                    label = "Lesson Packs",
                                    value = "$packCount",
                                    icon = Icons.Default.VideoLibrary,
                                    accent = EmeraldSuccess,
                                    onClick = { activeTab = StudentTab.PACKS },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                        item {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                StatTileCard(
                                    label = "Public Exams",
                                    value = "$quizCount",
                                    icon = Icons.Default.Quiz,
                                    accent = AmberWarn,
                                    onClick = { activeTab = StudentTab.QUIZZES },
                                    modifier = Modifier.weight(1f)
                                )
                                StatTileCard(
                                    label = "Payments & Tutes",
                                    value = "Open",
                                    icon = Icons.Default.Payments,
                                    accent = PrussianBlue,
                                    onClick = { activeTab = StudentTab.MORE },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                        item {
                            ModernCard {
                                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text("Quick Actions", style = MaterialTheme.typography.titleMedium, color = PrussianBlue)
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Button(
                                            onClick = { activeTab = StudentTab.CLASSES },
                                            modifier = Modifier.weight(1f),
                                            shape = RoundedCornerShape(12.dp)
                                        ) { Text("Class Recordings") }
                                        OutlinedButton(
                                            onClick = { activeTab = StudentTab.QUIZZES },
                                            modifier = Modifier.weight(1f),
                                            shape = RoundedCornerShape(12.dp)
                                        ) { Text("Take Exam") }
                                    }
                                }
                            }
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

@Composable
private fun StatTileCard(
    label: String,
    value: String,
    icon: ImageVector,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    ModernCard(onClick = onClick, modifier = modifier) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                modifier = Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
            }
            Text(value, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = PrussianBlue)
            Text(label, style = MaterialTheme.typography.bodySmall, color = TextMuted)
        }
    }
}
