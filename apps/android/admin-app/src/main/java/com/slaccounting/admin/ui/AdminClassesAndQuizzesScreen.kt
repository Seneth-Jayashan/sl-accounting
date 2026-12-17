package com.slaccounting.admin.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.slaccounting.shared.network.ApiClient
import com.slaccounting.shared.theme.CeruleanBlue
import com.slaccounting.shared.theme.EmeraldSuccess
import com.slaccounting.shared.theme.PrussianBlue
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*

@Composable
fun AdminClassesAndQuizzesScreen(apiClient: ApiClient, isQuizzes: Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var itemsList by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var feedback by remember { mutableStateOf<String?>(null) }

    // Promo Video Dialog State
    var promoTargetId by remember { mutableStateOf<String?>(null) }
    var promoUrlInput by remember { mutableStateOf("") }

    fun load() {
        scope.launch {
            loading = true
            if (isQuizzes) {
                apiClient.getJson("/quizzes/all").onSuccess { raw ->
                    val arr = runCatching { apiClient.json.parseToJsonElement(raw).jsonObject["data"]?.jsonArray }.getOrNull() ?: JsonArray(emptyList())
                    itemsList = arr.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
                }
            } else {
                apiClient.getJson("/classes").onSuccess { raw ->
                    val arr = runCatching { apiClient.json.parseToJsonElement(raw).jsonArray }.getOrElse { JsonArray(emptyList()) }
                    itemsList = arr.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
                }
            }
            loading = false
        }
    }

    LaunchedEffect(isQuizzes) { load() }

    val wordPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                if (bytes != null) {
                    apiClient.uploadMultipart(
                        path = "/quizzes/import-word",
                        fieldName = "file",
                        fileName = "quiz-import.docx",
                        bytes = bytes,
                        mimeType = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                    ).onSuccess {
                        feedback = "Word quiz imported as Draft!"
                        load()
                    }.onFailure { err ->
                        feedback = err.message ?: "Import failed"
                    }
                }
            }
        }
    }

    if (promoTargetId != null) {
        AlertDialog(
            onDismissRequest = { promoTargetId = null },
            title = { Text("Update Class Promo Video", fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = promoUrlInput,
                    onValueChange = { promoUrlInput = it },
                    label = { Text("YouTube URL") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    val cid = promoTargetId!!
                    val u = promoUrlInput.trim()
                    promoTargetId = null
                    scope.launch {
                        val body = buildJsonObject { put("promoVideoUrl", u) }.toString()
                        apiClient.putJson("/classes/$cid", body)
                            .onSuccess {
                                feedback = "Promo video saved!"
                                load()
                            }
                            .onFailure { feedback = it.message }
                    }
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { promoTargetId = null }) { Text("Cancel") }
            }
        )
    }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(if (isQuizzes) "Quizzes & Word Import" else "Classes & Promo Videos", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = PrussianBlue)
            if (isQuizzes) {
                Button(onClick = {
                    wordPickerLauncher.launch(arrayOf("application/vnd.openxmlformats-officedocument.wordprocessingml.document"))
                }) {
                    Icon(Icons.Default.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Word")
                }
            }
        }

        if (!feedback.isNullOrBlank()) {
            Text(feedback!!, color = CeruleanBlue, style = MaterialTheme.typography.bodySmall)
        }

        if (loading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(itemsList) { obj ->
                    val id = obj["_id"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    if (isQuizzes) {
                        val title = obj["title"]?.jsonPrimitive?.contentOrNull ?: "Quiz"
                        val published = obj["isPublished"]?.jsonPrimitive?.booleanOrNull == true
                        val isPublic = obj["isPublic"]?.jsonPrimitive?.booleanOrNull == true
                        Card(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                            Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(title, fontWeight = FontWeight.Bold)
                                    Text(
                                        "${if (published) "Published" else "Draft"}${if (isPublic) " • Public Exam" else ""}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (published) EmeraldSuccess else Color.Gray
                                    )
                                }
                                if (id.isNotBlank()) {
                                    OutlinedButton(onClick = {
                                        scope.launch {
                                            apiClient.patchJson("/quizzes/$id/publish", "{}").onSuccess { load() }
                                        }
                                    }) { Text(if (published) "Unpublish" else "Publish") }
                                }
                            }
                        }
                    } else {
                        val name = obj["name"]?.jsonPrimitive?.contentOrNull ?: "Class"
                        val promo = obj["promoVideoUrl"]?.jsonPrimitive?.contentOrNull.orEmpty()
                        Card(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                            Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(name, fontWeight = FontWeight.Bold)
                                    Text(if (promo.isNotBlank()) "Promo Video Set" else "No Promo Video", style = MaterialTheme.typography.bodySmall)
                                }
                                if (id.isNotBlank()) {
                                    OutlinedButton(onClick = {
                                        promoTargetId = id
                                        promoUrlInput = promo
                                    }) { Text("Promo Video") }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
