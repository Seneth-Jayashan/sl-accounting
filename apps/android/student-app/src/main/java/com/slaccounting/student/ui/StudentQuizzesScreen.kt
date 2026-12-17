package com.slaccounting.student.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.slaccounting.shared.network.ApiClient
import com.slaccounting.shared.theme.CeruleanBlue
import com.slaccounting.shared.theme.EmeraldSuccess
import com.slaccounting.shared.theme.PrussianBlue
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*

@Composable
fun StudentQuizzesScreen(apiClient: ApiClient) {
    val scope = rememberCoroutineScope()

    var publicQuizzes by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var attempts by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var activeSubmissionId by remember { mutableStateOf<String?>(null) }
    var activeQuiz by remember { mutableStateOf<JsonObject?>(null) }
    var resultSummary by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }

    fun loadQuizzes() {
        scope.launch {
            loading = true
            apiClient.getJson("/quizzes/public").onSuccess { raw ->
                val arr = runCatching { apiClient.json.parseToJsonElement(raw).jsonObject["data"]?.jsonArray }.getOrNull() ?: JsonArray(emptyList())
                publicQuizzes = arr.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
            }
            apiClient.getJson("/submissions/my-attempts").onSuccess { raw ->
                val arr = runCatching { apiClient.json.parseToJsonElement(raw).jsonObject["data"]?.jsonArray }.getOrNull() ?: JsonArray(emptyList())
                attempts = arr.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
            }
            loading = false
        }
    }

    LaunchedEffect(Unit) { loadQuizzes() }

    if (activeQuiz != null && activeSubmissionId != null) {
        NativeQuizTaker(
            quiz = activeQuiz!!,
            submissionId = activeSubmissionId!!,
            apiClient = apiClient,
            onFinished = { scoreSummary ->
                activeQuiz = null
                activeSubmissionId = null
                resultSummary = scoreSummary
                loadQuizzes()
            },
            onCancel = {
                activeQuiz = null
                activeSubmissionId = null
            }
        )
        return
    }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Public Exams & Quiz History", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = PrussianBlue)

        if (!resultSummary.isNullOrBlank()) {
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFFECFDF5)), shape = RoundedCornerShape(12.dp)) {
                Text(resultSummary!!, modifier = Modifier.padding(14.dp), color = EmeraldSuccess, fontWeight = FontWeight.Bold)
            }
        }

        if (loading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item { Text("Available Public Exams", fontWeight = FontWeight.Bold, color = CeruleanBlue) }
                items(publicQuizzes) { quiz ->
                    val qid = quiz["_id"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    val title = quiz["title"]?.jsonPrimitive?.contentOrNull ?: "Public Exam"
                    val duration = quiz["duration"]?.jsonPrimitive?.intOrNull ?: 30
                    Card(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(title, fontWeight = FontWeight.Bold)
                                Text("$duration mins • Open to all students", style = MaterialTheme.typography.bodySmall)
                            }
                            Button(onClick = {
                                scope.launch {
                                    apiClient.postJson("/submissions/start", """{"quizId":"$qid"}""").onSuccess { raw ->
                                        val obj = runCatching { apiClient.json.parseToJsonElement(raw).jsonObject }.getOrNull()
                                        val subId = obj?.get("submissionId")?.jsonPrimitive?.contentOrNull
                                        if (!subId.isNullOrBlank()) {
                                            activeSubmissionId = subId
                                            activeQuiz = quiz
                                        }
                                    }
                                }
                            }) { Text("Start") }
                        }
                    }
                }

                if (attempts.isNotEmpty()) {
                    item {
                        Spacer(Modifier.height(6.dp))
                        Text("Recent Attempts", fontWeight = FontWeight.Bold, color = PrussianBlue)
                    }
                    items(attempts) { att ->
                        val title = att["quiz"]?.jsonObject?.get("title")?.jsonPrimitive?.contentOrNull ?: "Quiz"
                        val pct = att["percentageScore"]?.jsonPrimitive?.contentOrNull ?: "0"
                        Card(shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                            Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(title, fontWeight = FontWeight.SemiBold)
                                Text("$pct%", fontWeight = FontWeight.Bold, color = CeruleanBlue)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NativeQuizTaker(
    quiz: JsonObject,
    submissionId: String,
    apiClient: ApiClient,
    onFinished: (String) -> Unit,
    onCancel: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val questions = quiz["questions"]?.jsonArray ?: JsonArray(emptyList())
    val durationMins = quiz["duration"]?.jsonPrimitive?.intOrNull ?: 30
    var secondsLeft by remember { mutableStateOf(durationMins * 60) }
    val selectedAnswers = remember { mutableStateMapOf<String, Int>() }
    var submitting by remember { mutableStateOf(false) }

    fun submit(isTimeOut: Boolean) {
        if (submitting) return
        submitting = true
        scope.launch {
            val answersArray = questions.mapNotNull { qEl ->
                val qObj = qEl.jsonObject
                val qid = qObj["_id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val chosen = selectedAnswers[qid]
                val sel = if (chosen != null) "[$chosen]" else "[]"
                """{"questionId":"$qid","selectedOptions":$sel}"""
            }.joinToString(",")
            apiClient.postJson(
                "/submissions/$submissionId/submit",
                """{"answers":[$answersArray],"isTimeOut":$isTimeOut}"""
            ).onSuccess { raw ->
                val pct = runCatching { apiClient.json.parseToJsonElement(raw).jsonObject["data"]?.jsonObject?.get("percentageScore")?.jsonPrimitive?.contentOrNull }.getOrNull() ?: "Submitted"
                onFinished("Exam completed! Score: $pct%")
            }.onFailure {
                onFinished("Submitted exam.")
            }
        }
    }

    LaunchedEffect(Unit) {
        while (secondsLeft > 0) {
            delay(1000)
            secondsLeft -= 1
        }
        submit(true)
    }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(quiz["title"]?.jsonPrimitive?.contentOrNull ?: "Exam", fontWeight = FontWeight.Bold, color = PrussianBlue)
            val mins = secondsLeft / 60
            val secs = secondsLeft % 60
            Text("%02d:%02d".format(mins, secs), fontWeight = FontWeight.ExtraBold, color = Color.Red)
        }

        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(questions.toList().mapIndexed { idx, el -> idx to el.jsonObject }) { (qIdx, qObj) ->
                val qid = qObj["_id"]?.jsonPrimitive?.contentOrNull ?: qIdx.toString()
                val qText = qObj["questionText"]?.jsonPrimitive?.contentOrNull ?: ""
                val options = qObj["options"]?.jsonArray ?: JsonArray(emptyList())

                Card(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("${qIdx + 1}. $qText", fontWeight = FontWeight.Bold)
                        options.forEachIndexed { optIdx, optEl ->
                            val optText = optEl.jsonObject["optionText"]?.jsonPrimitive?.contentOrNull ?: ""
                            val selected = selectedAnswers[qid] == optIdx
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .selectable(selected = selected, onClick = { selectedAnswers[qid] = optIdx })
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(selected = selected, onClick = { selectedAnswers[qid] = optIdx })
                                Text("${optIdx + 1}. $optText")
                            }
                        }
                    }
                }
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = onCancel) { Text("Exit") }
            Button(enabled = !submitting, onClick = { submit(false) }) {
                Text(if (submitting) "Submitting..." else "Submit Exam")
            }
        }
    }
}

