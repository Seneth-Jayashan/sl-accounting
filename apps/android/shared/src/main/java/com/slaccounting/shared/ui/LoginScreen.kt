package com.slaccounting.shared.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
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
import com.slaccounting.shared.network.ApiClient
import com.slaccounting.shared.theme.CeruleanBlue
import com.slaccounting.shared.theme.JasmineGold
import com.slaccounting.shared.theme.PrussianBlue
import com.slaccounting.shared.theme.PrussianLight
import com.slaccounting.shared.theme.SurfaceBg
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*

@Composable
fun LoginScreen(
    appTitle: String,
    subtitle: String,
    allowedRoles: Set<String>,
    apiClient: ApiClient,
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
            title = { Text("Create Student Account", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = firstName, onValueChange = { firstName = it }, label = { Text("First Name") }, singleLine = true)
                    OutlinedTextField(value = lastName, onValueChange = { lastName = it }, label = { Text("Last Name") }, singleLine = true)
                    OutlinedTextField(value = regEmail, onValueChange = { regEmail = it }, label = { Text("Gmail Address") }, singleLine = true)
                    OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Mobile (07XXXXXXXX)") }, singleLine = true)
                    OutlinedTextField(value = regPass, onValueChange = { regPass = it }, label = { Text("Password") }, visualTransformation = PasswordVisualTransformation(), singleLine = true)
                    if (batches.isNotEmpty()) {
                        Text("Batch: ${batches.firstOrNull { it.first == selectedBatchId }?.second ?: ""}", style = MaterialTheme.typography.labelSmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            batches.take(3).forEach { (id, name) ->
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
                                infoMessage = "Account created! Please check your email and sign in."
                                errorMessage = null
                            }.onFailure { err ->
                                errorMessage = err.message ?: "Registration failed"
                            }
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
            title = { Text("Reset Password", fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(value = resetEmail, onValueChange = { resetEmail = it }, label = { Text("Registered Email") }, singleLine = true)
            },
            confirmButton = {
                Button(
                    enabled = resetEmail.isNotBlank(),
                    onClick = {
                        showForgotDialog = false
                        scope.launch {
                            val body = buildJsonObject { put("email", resetEmail.trim()) }.toString()
                            apiClient.postJson("/auth/forget-password", body).onSuccess {
                                infoMessage = "Password reset instructions sent to ${resetEmail.trim()}."
                            }.onFailure { err ->
                                errorMessage = err.message
                            }
                        }
                    }
                ) { Text("Send Reset Link") }
            },
            dismissButton = { TextButton(onClick = { showForgotDialog = false }) { Text("Cancel") } }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SurfaceBg)
    ) {
        // Modern Gradient Brand Header
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(PrussianBlue, PrussianLight, CeruleanBlue)))
                .padding(top = 56.dp, bottom = 44.dp, start = 24.dp, end = 24.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier.size(52.dp).clip(CircleShape).background(Color.White.copy(0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.School, contentDescription = null, tint = JasmineGold, modifier = Modifier.size(28.dp))
                }
                Text(appTitle, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
                Text(subtitle, fontSize = 13.sp, color = Color.White.copy(alpha = 0.82f))
            }
        }

        // Overlapping Form Card
        Column(
            modifier = Modifier
                .fillMaxSize()
                .offset(y = (-22).dp)
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            ModernCard {
                Column(
                    modifier = Modifier.padding(22.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text("Welcome Back", style = MaterialTheme.typography.titleLarge, color = PrussianBlue)

                    OutlinedTextField(
                        value = email,
                        onValueChange = { email = it },
                        label = { Text("Email Address") },
                        leadingIcon = { Icon(Icons.Default.Person, contentDescription = null) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Password") },
                        leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null) },
                        trailingIcon = {
                            IconButton(onClick = { showPassword = !showPassword }) {
                                Icon(
                                    if (showPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = null
                                )
                            }
                        },
                        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (!infoMessage.isNullOrBlank()) {
                        FeedbackBanner(message = infoMessage!!, isError = false)
                    }

                    if (!errorMessage.isNullOrBlank()) {
                        FeedbackBanner(message = errorMessage!!, isError = true)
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
                                        errorMessage = "Access denied: This account ($role) cannot use $appTitle."
                                    } else {
                                        onLoginSuccess()
                                    }
                                }.onFailure { err ->
                                    errorMessage = err.message ?: "Authentication failed"
                                }
                            }
                        },
                        enabled = !isLoading && email.isNotBlank() && password.isNotBlank(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        if (isLoading) {
                            CircularProgressIndicator(modifier = Modifier.size(22.dp), color = Color.White, strokeWidth = 2.dp)
                        } else {
                            Text("Sign In", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        }
                    }

                    if (allowRegisterAndForgot) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            TextButton(onClick = { showForgotDialog = true }) { Text("Forgot Password?") }
                            TextButton(onClick = { showRegisterDialog = true }) { Text("Create Account", fontWeight = FontWeight.Bold) }
                        }
                    }
                }
            }
        }
    }
}

