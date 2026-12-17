package com.slaccounting.desktop.shared.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.slaccounting.desktop.shared.network.DesktopApiClient
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*

@Composable
fun DesktopLoginScreen(
    appTitle: String,
    subtitle: String,
    allowedRoles: Set<String>,
    apiClient: DesktopApiClient,
    allowRegisterAndForgot: Boolean = "student" in allowedRoles,
    onLoginSuccess: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var infoMessage by remember { mutableStateOf<String?>(null) }

    var showRegisterDialog by remember { mutableStateOf(false) }
    var showForgotDialog by remember { mutableStateOf(false) }

    if (showRegisterDialog) {
        var firstName by remember { mutableStateOf("") }
        var lastName by remember { mutableStateOf("") }
        var regEmail by remember { mutableStateOf("") }
        var phone by remember { mutableStateOf("") }
        var regPass by remember { mutableStateOf("") }
        var batches by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
        var selectedBatchId by remember { mutableStateOf("") }

        LaunchedEffect(Unit) {
            apiClient.getJson("/batches/public").onSuccess { raw ->
                val arr = runCatching {
                    val el = apiClient.json.parseToJsonElement(raw)
                    if (el is JsonArray) el else el.jsonObject["batches"]?.jsonArray ?: el.jsonObject["data"]?.jsonArray ?: JsonArray(emptyList())
                }.getOrElse { JsonArray(emptyList()) }
                val parsed = arr.mapNotNull {
                    val obj = runCatching { it.jsonObject }.getOrNull() ?: return@mapNotNull null
                    val id = obj["_id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                    val name = obj["name"]?.jsonPrimitive?.contentOrNull ?: "Batch"
                    id to name
                }
                batches = parsed
                if (selectedBatchId.isBlank() && parsed.isNotEmpty()) selectedBatchId = parsed.first().first
            }
        }

        AlertDialog(
            onDismissRequest = { showRegisterDialog = false },
            title = { Text("Create Student Account", fontWeight = FontWeight.Bold, color = PrussianBlue) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = firstName, onValueChange = { firstName = it }, label = { Text("First Name") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = lastName, onValueChange = { lastName = it }, label = { Text("Last Name") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    OutlinedTextField(value = regEmail, onValueChange = { regEmail = it }, label = { Text("Email Address") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Mobile (07XXXXXXXX)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = regPass, onValueChange = { regPass = it }, label = { Text("Password") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
                    if (batches.isNotEmpty()) {
                        Text("Select Exam Batch", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = TextMuted)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            batches.take(4).forEach { (id, name) ->
                                FilterChip(selected = selectedBatchId == id, onClick = { selectedBatchId = id }, label = { Text(name) })
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = firstName.isNotBlank() && lastName.isNotBlank() && regEmail.isNotBlank() && phone.isNotBlank() && regPass.isNotBlank() && selectedBatchId.isNotBlank(),
                    onClick = {
                        showRegisterDialog = false
                        scope.launch {
                            val body = buildJsonObject {
                                put("firstName", firstName.trim())
                                put("lastName", lastName.trim())
                                put("email", regEmail.trim())
                                put("phoneNumber", phone.trim())
                                put("password", regPass)
                                put("batch", selectedBatchId)
                            }.toString()
                            apiClient.postJson("/auth/register", body).onSuccess {
                                infoMessage = "Account created! Check your email and sign in."
                                errorMessage = null
                            }.onFailure { err -> errorMessage = err.message ?: "Registration failed" }
                        }
                    }
                ) { Text("Register") }
            },
            dismissButton = { TextButton(onClick = { showRegisterDialog = false }) { Text("Cancel") } }
        )
    }

    if (showForgotDialog) {
        var resetEmail by remember { mutableStateOf(email) }
        AlertDialog(
            onDismissRequest = { showForgotDialog = false },
            title = { Text("Reset Password", fontWeight = FontWeight.Bold, color = PrussianBlue) },
            text = { OutlinedTextField(value = resetEmail, onValueChange = { resetEmail = it }, label = { Text("Registered Email") }, singleLine = true, modifier = Modifier.fillMaxWidth()) },
            confirmButton = {
                Button(
                    enabled = resetEmail.isNotBlank(),
                    onClick = {
                        showForgotDialog = false
                        scope.launch {
                            val body = buildJsonObject { put("email", resetEmail.trim()) }.toString()
                            apiClient.postJson("/auth/forget-password", body).onSuccess {
                                infoMessage = "Reset link sent to ${resetEmail.trim()}."
                            }.onFailure { err -> errorMessage = err.message }
                        }
                    }
                ) { Text("Send Reset Link") }
            },
            dismissButton = { TextButton(onClick = { showForgotDialog = false }) { Text("Cancel") } }
        )
    }

    Row(modifier = Modifier.fillMaxSize()) {
        // Left Brand Panel
        Box(
            modifier = Modifier
                .weight(1.05f)
                .fillMaxHeight()
                .background(Brush.linearGradient(listOf(PrussianBlue, PrussianLight, CeruleanBlue)))
                .padding(48.dp)
        ) {
            Column(
                modifier = Modifier.align(Alignment.CenterStart).widthIn(max = 460.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                Surface(
                    color = JasmineGold.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, JasmineGold.copy(alpha = 0.4f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Default.School, contentDescription = null, tint = JasmineGold, modifier = Modifier.size(16.dp))
                        Text("KALUM WADUGE • SL ACCOUNTING", color = JasmineGold, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }

                Text(
                    appTitle,
                    color = Color.White,
                    fontSize = 34.sp,
                    fontWeight = FontWeight.ExtraBold,
                    lineHeight = 40.sp
                )
                Text(
                    subtitle,
                    color = Color.White.copy(alpha = 0.85f),
                    fontSize = 15.sp,
                    lineHeight = 22.sp
                )

                Spacer(Modifier.height(10.dp))

                val highlights = if ("student" in allowedRoles) {
                    listOf(
                        "Live Zoom classes, session recordings & watch-progress tracking",
                        "Interactive Lesson Packs with PDF / Word attachments",
                        "Public Exams & timed quizzes with instant review",
                        "Real-time community voice & file chat per class"
                    )
                } else {
                    listOf(
                        "Student enrollment, bank slip & monthly manual access control",
                        "Class promo videos, multi-batch Lesson Packs & PDF uploads",
                        "Word-to-Quiz (.docx) exam importer & Public Exam publishing",
                        "Essay grading, Support Ticket chat & Tute dispatch tracking"
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    highlights.forEach { h ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Box(
                                modifier = Modifier.size(22.dp).clip(CircleShape).background(EmeraldSuccess.copy(alpha = 0.22f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.CheckCircle, contentDescription = null, tint = JasmineGold, modifier = Modifier.size(14.dp))
                            }
                            Text(h, color = Color.White.copy(alpha = 0.92f), fontSize = 13.sp)
                        }
                    }
                }
            }
        }

        // Right Auth Form Panel
        Box(
            modifier = Modifier
                .weight(0.95f)
                .fillMaxHeight()
                .background(SurfaceBg)
                .padding(40.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                modifier = Modifier.widthIn(max = 430.dp).fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                color = Color.White,
                border = BorderStroke(1.dp, CardBorder),
                shadowElevation = 6.dp
            ) {
                Column(modifier = Modifier.padding(32.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text("Welcome Back", fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, color = PrussianBlue)
                    Text("Sign in with your SL Accounting credentials to continue.", fontSize = 13.sp, color = TextMuted)

                    OutlinedTextField(
                        value = email,
                        onValueChange = { email = it },
                        label = { Text("Email Address") },
                        leadingIcon = { Icon(Icons.Default.Person, contentDescription = null) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Password") },
                        leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null) },
                        trailingIcon = {
                            IconButton(onClick = { showPassword = !showPassword }) {
                                Icon(if (showPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility, contentDescription = null)
                            }
                        },
                        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (!infoMessage.isNullOrBlank()) {
                        DesktopFeedbackBanner(message = infoMessage!!, isError = false, onDismiss = { infoMessage = null })
                    }

                    if (!errorMessage.isNullOrBlank()) {
                        DesktopFeedbackBanner(message = errorMessage!!, isError = true, onDismiss = { errorMessage = null })
                    }

                    Button(
                        onClick = {
                            isLoading = true
                            errorMessage = null
                            scope.launch {
                                val res = apiClient.login(email, password)
                                isLoading = false
                                res.onSuccess { auth ->
                                    val role = auth.user?.role?.lowercase().orEmpty()
                                    if (role !in allowedRoles) {
                                        apiClient.logout()
                                        errorMessage = "Access denied: Account role ($role) is not allowed here."
                                    } else {
                                        onLoginSuccess()
                                    }
                                }.onFailure { err ->
                                    errorMessage = err.message ?: "Authentication failed"
                                }
                            }
                        },
                        enabled = !isLoading && email.isNotBlank() && password.isNotBlank(),
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = PrussianBlue)
                    ) {
                        if (isLoading) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
                        } else {
                            Text("Sign In", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        }
                    }

                    if (allowRegisterAndForgot) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            TextButton(onClick = { showForgotDialog = true }) { Text("Forgot Password?") }
                            TextButton(onClick = { showRegisterDialog = true }) { Text("Register Student") }
                        }
                    }
                }
            }
        }
    }
}
