package com.slaccounting.student.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Quiz
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.slaccounting.shared.network.ApiClient
import com.slaccounting.shared.theme.*
import com.slaccounting.shared.ui.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*

@Composable
fun StudentQuizzesScreen(apiClient: ApiClient) {
    val scope = rememberCoroutineScope()

    var availableQuizzes by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var attempts by remember { mutableStateOf<List<JsonObject>>(emptyList()) }
    var activeSubmissionId by remember { mutableStateOf<String?>(null) }
    var activeQuiz by remember { mutableStateOf<JsonObject?>(null) }
    var resultSummary by remember { mutableStateOf<String?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var startingQuizId by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var filterTab by remember { mutableStateOf(0) } // 0: Available, 1: History

    fun loadQuizzes() {
        scope.launch {
            loading = true
            errorMsg = null
            val mergedMap = linkedMapOf<String, JsonObject>()

            // 1. Public exams (open to all registered students)
            apiClient.getJson("/quizzes/public").onSuccess { raw ->
                val arr = runCatching { apiClient.json.parseToJsonElement(raw).jsonObject["data"]?.jsonArray }.getOrNull() ?: JsonArray(emptyList())
                arr.forEach { el ->
                    val obj = runCatching { el.jsonObject }.getOrNull() ?: return@forEach
                    val id = obj["_id"]?.jsonPrimitive?.contentOrNull ?: return@forEach
                    mergedMap[id] = buildJsonObject {
                        obj.forEach { (k, v) -> put(k, v) }
                        put("_isPublicFlag", true)
                    }
                }
            }

            // 2. Quizzes from student's enrolled classes
            apiClient.getJson("/enrollments/my-enrollments").onSuccess { raw ->
                val enrArr = runCatching { apiClient.json.parseToJsonElement(raw).jsonArray }.getOrElse { JsonArray(emptyList()) }
                val classIds = enrArr.mapNotNull {
                    runCatching {
                        val cls = it.jsonObject["class"]
                        if (cls is JsonObject) cls["_id"]?.jsonPrimitive?.contentOrNull else cls?.jsonPrimitive?.contentOrNull
                    }.getOrNull()
                }.distinct()

                classIds.forEach { cid ->
                    apiClient.getJson("/quizzes/class/$cid").onSuccess { qRaw ->
                        val qArr = runCatching { apiClient.json.parseToJsonElement(qRaw).jsonObject["data"]?.jsonArray }.getOrNull() ?: JsonArray(emptyList())
                        qArr.forEach { qEl ->
                            val qObj = runCatching { qEl.jsonObject }.getOrNull() ?: return@forEach
                            val qid = qObj["_id"]?.jsonPrimitive?.contentOrNull ?: return@forEach
                            if (!mergedMap.containsKey(qid)) mergedMap[qid] = qObj
                        }
                    }
                }
            }

            availableQuizzes = mergedMap.values.toList()

            // 3. Student quiz history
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
                filterTab = 1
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
        ModernHeroBanner(
            badge = "Assessments & Public Exams",
            title = "Quizzes & Exams",
            subtitle = "${availableQuizzes.size} exams available • ${attempts.size} completed attempts"
        )

        if (!resultSummary.isNullOrBlank()) {
            FeedbackBanner(message = resultSummary!!, isError = false)
        }
        if (!errorMsg.isNullOrBlank()) {
            FeedbackBanner(message = errorMsg!!, isError = true)
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = filterTab == 0,
                onClick = { filterTab = 0 },
                label = { Text("Available (${availableQuizzes.size})") }
            )
            FilterChip(
                selected = filterTab == 1,
                onClick = { filterTab = 1 },
                label = { Text("My Results (${attempts.size})") }
            )
        }

        if (loading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else if (filterTab == 0) {
            if (availableQuizzes.isEmpty()) {
                EmptyStateView(
                    icon = Icons.Default.Quiz,
                    title = "No Exams Available",
                    subtitle = "Published public exams and class quizzes will appear here."
                )
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(availableQuizzes) { quiz ->
                        val qid = quiz["_id"]?.jsonPrimitive?.contentOrNull.orEmpty()
                        val title = quiz["title"]?.jsonPrimitive?.contentOrNull ?: "Exam"
                        val desc = quiz["description"]?.jsonPrimitive?.contentOrNull.orEmpty()
                        val duration = quiz["duration"]?.jsonPrimitive?.intOrNull ?: 30
                        val isPublic = quiz["isPublic"]?.jsonPrimitive?.booleanOrNull == true || quiz["_isPublicFlag"]?.jsonPrimitive?.booleanOrNull == true
                        val quizType = quiz["quizType"]?.jsonPrimitive?.contentOrNull ?: "live"
                        val isStarting = startingQuizId == qid

                        ModernCard {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    StatusPill(
                                        text = if (isPublic) "PUBLIC EXAM" else quizType.uppercase(),
                                        bgColor = if (isPublic) EmeraldSuccess.copy(0.14f) else AliceBlue,
                                        textColor = if (isPublic) Color(0xFF065F46) else CeruleanBlue
                                    )
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Icon(Icons.Default.Timer, contentDescription = null, modifier = Modifier.size(14.dp), tint = TextMuted)
                                        Text("$duration mins", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                                    }
                                }
                                Text(title, style = MaterialTheme.typography.titleMedium, color = PrussianBlue)
                                if (desc.isNotBlank()) {
                                    Text(desc, style = MaterialTheme.typography.bodySmall, color = TextMuted, maxLines = 2)
                                }
                                Button(
                                    enabled = !isStarting && qid.isNotBlank(),
                                    onClick = {
                                        errorMsg = null
                                        startingQuizId = qid
                                        scope.launch {
                                            // Step 1: Fetch full quiz details (with questions)
                                            val fullQuizRes = apiClient.getJson("/quizzes/$qid")
                                            val fullQuiz = fullQuizRes.getOrNull()?.let { raw ->
                                                runCatching {
                                                    val el = apiClient.json.parseToJsonElement(raw).jsonObject
                                                    el["data"]?.jsonObject ?: el
                                                }.getOrNull()
                                            }
                                            if (fullQuiz == null) {
                                                startingQuizId = null
                                                errorMsg = fullQuizRes.exceptionOrNull()?.message ?: "Could not load quiz questions."
                                                return@launch
                                            }
                                            val qList = fullQuiz["questions"]?.jsonArray
                                            if (qList == null || qList.isEmpty()) {
                                                startingQuizId = null
                                                errorMsg = "This quiz has no questions yet."
                                                return@launch
                                            }

                                            // Step 2: Start submission attempt
                                            apiClient.postJson("/submissions/start", """{"quizId":"$qid"}""")
                                                .onSuccess { raw ->
                                                    val obj = runCatching { apiClient.json.parseToJsonElement(raw).jsonObject }.getOrNull()
                                                    val subId = obj?.get("submissionId")?.jsonPrimitive?.contentOrNull
                                                    startingQuizId = null
                                                    if (!subId.isNullOrBlank()) {
                                                        activeSubmissionId = subId
                                                        activeQuiz = fullQuiz
                                                    } else {
                                                        errorMsg = obj?.get("message")?.jsonPrimitive?.contentOrNull ?: "Unable to start exam."
                                                    }
                                                }
                                                .onFailure { err ->
                                                    startingQuizId = null
                                                    val rawMsg = err.message.orEmpty()
                                                    val parsedMsg = runCatching {
                                                        val jsonPart = rawMsg.substringAfter(": ", rawMsg)
                                                        apiClient.json.parseToJsonElement(jsonPart).jsonObject["message"]?.jsonPrimitive?.contentOrNull
                                                    }.getOrNull()
                                                    errorMsg = parsedMsg ?: rawMsg.ifBlank { "Unable to start exam." }
                                                }
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth().height(44.dp),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    if (isStarting) {
                                        CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                                    } else {
                                        Text("Start Exam", fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            if (attempts.isEmpty()) {
                EmptyStateView(
                    icon = Icons.Default.CheckCircle,
                    title = "No Completed Attempts",
                    subtitle = "Your graded quiz scores and history will appear here."
                )
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(attempts) { att ->
                        val title = att["quiz"]?.jsonObject?.get("title")?.jsonPrimitive?.contentOrNull ?: "Quiz"
                        val pct = att["percentageScore"]?.jsonPrimitive?.contentOrNull ?: "0"
                        val passed = att["passed"]?.jsonPrimitive?.booleanOrNull == true
                        ModernCard {
                            Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(title, style = MaterialTheme.typography.titleMedium, color = PrussianBlue)
                                    StatusPill(
                                        text = if (passed) "PASSED" else "COMPLETED",
                                        bgColor = if (passed) EmeraldSuccess.copy(0.14f) else AliceBlue,
                                        textColor = if (passed) Color(0xFF065F46) else CeruleanBlue
                                    )
                                }
                                Text("$pct%", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = if (passed) EmeraldSuccess else PrussianBlue)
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
    var currentIndex by remember { mutableStateOf(0) }
    val singleAnswers = remember { mutableStateMapOf<String, Int>() }
    val multiAnswers = remember { mutableStateMapOf<String, Set<Int>>() }
    val shortAnswers = remember { mutableStateMapOf<String, String>() }
    var submitting by remember { mutableStateOf(false) }
    var showSubmitConfirm by remember { mutableStateOf(false) }

    fun submit(isTimeOut: Boolean) {
        if (submitting) return
        submitting = true
        scope.launch {
            val answersArray = JsonArray(questions.mapNotNull { qEl ->
                val qObj = qEl.jsonObject
                val qid = qObj["_id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val qType = qObj["questionType"]?.jsonPrimitive?.contentOrNull ?: "mcq"
                buildJsonObject {
                    put("questionId", qid)
                    when (qType) {
                        "multi-select" -> put("selectedOptions", JsonArray((multiAnswers[qid] ?: emptySet()).sorted().map { JsonPrimitive(it) }))
                        "short-answer" -> put("shortAnswer", shortAnswers[qid].orEmpty())
                        else -> {
                            val chosen = singleAnswers[qid]
                            put("selectedOptions", if (chosen != null) JsonArray(listOf(JsonPrimitive(chosen))) else JsonArray(emptyList()))
                        }
                    }
                }
            })
            val payload = buildJsonObject {
                put("answers", answersArray)
                put("isTimeOut", isTimeOut)
            }.toString()

            apiClient.postJson("/submissions/$submissionId/submit", payload).onSuccess { raw ->
                val dataObj = runCatching { apiClient.json.parseToJsonElement(raw).jsonObject["data"]?.jsonObject }.getOrNull()
                val pct = dataObj?.get("percentageScore")?.jsonPrimitive?.contentOrNull
                onFinished(if (pct != null) "Exam submitted! Score: $pct%" else "Exam submitted successfully!")
            }.onFailure {
                onFinished("Exam submitted!")
            }
        }
    }

    LaunchedEffect(submissionId) {
        while (secondsLeft > 0) {
            delay(1000)
            secondsLeft -= 1
        }
        submit(true)
    }

    if (showSubmitConfirm) {
        val answeredCount = questions.count { qEl ->
            val qObj = qEl.jsonObject
            val qid = qObj["_id"]?.jsonPrimitive?.contentOrNull.orEmpty()
            singleAnswers.containsKey(qid) || !multiAnswers[qid].isNullOrEmpty() || !shortAnswers[qid].isNullOrBlank()
        }
        AlertDialog(
            onDismissRequest = { showSubmitConfirm = false },
            title = { Text("Submit Exam?", fontWeight = FontWeight.Bold) },
            text = { Text("You have answered $answeredCount of ${questions.size} questions. Submit now?") },
            confirmButton = {
                Button(onClick = {
                    showSubmitConfirm = false
                    submit(false)
                }) { Text("Submit Now") }
            },
            dismissButton = { TextButton(onClick = { showSubmitConfirm = false }) { Text("Continue Exam") } }
        )
    }

    val currentQ = questions.getOrNull(currentIndex)?.jsonObject
    val qid = currentQ?.get("_id")?.jsonPrimitive?.contentOrNull ?: currentIndex.toString()
    val qType = currentQ?.get("questionType")?.jsonPrimitive?.contentOrNull ?: "mcq"
    val qText = currentQ?.get("questionText")?.jsonPrimitive?.contentOrNull ?: ""
    val options = currentQ?.get("options")?.jsonArray ?: JsonArray(emptyList())

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Top Exam Bar
        ModernCard {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        quiz["title"]?.jsonPrimitive?.contentOrNull ?: "Exam",
                        style = MaterialTheme.typography.titleMedium,
                        color = PrussianBlue,
                        modifier = Modifier.weight(1f)
                    )
                    StatusPill(
                        text = "%02d:%02d".format(secondsLeft / 60, secondsLeft % 60),
                        bgColor = if (secondsLeft < 120) RoseError.copy(0.14f) else AliceBlue,
                        textColor = if (secondsLeft < 120) RoseError else PrussianBlue,
                        icon = Icons.Default.Timer
                    )
                }
                LinearProgressIndicator(
                    progress = { (currentIndex + 1).toFloat() / questions.size.coerceAtLeast(1) },
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50))
                )
                Text("Question ${currentIndex + 1} of ${questions.size}", style = MaterialTheme.typography.labelSmall, color = TextMuted)
            }
        }

        // Question Navigator Pills
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            questions.forEachIndexed { idx, el ->
                val id = el.jsonObject["_id"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val answered = singleAnswers.containsKey(id) || !multiAnswers[id].isNullOrEmpty() || !shortAnswers[id].isNullOrBlank()
                Surface(
                    onClick = { currentIndex = idx },
                    shape = CircleShape,
                    color = when {
                        idx == currentIndex -> PrussianBlue
                        answered -> EmeraldSuccess.copy(0.18f)
                        else -> Color.White
                    },
                    border = BorderStroke(1.dp, if (idx == currentIndex) PrussianBlue else CardBorder),
                    modifier = Modifier.size(34.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            "${idx + 1}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (idx == currentIndex) Color.White else PrussianBlue
                        )
                    }
                }
            }
        }

        // Active Question Card
        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                ModernCard {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Text("${currentIndex + 1}. $qText", style = MaterialTheme.typography.titleMedium, color = PrussianBlue)

                        if (qType == "short-answer") {
                            OutlinedTextField(
                                value = shortAnswers[qid].orEmpty(),
                                onValueChange = { shortAnswers[qid] = it },
                                label = { Text("Your Answer") },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp)
                            )
                        } else {
                            options.forEachIndexed { optIdx, optEl ->
                                val optText = optEl.jsonObject["optionText"]?.jsonPrimitive?.contentOrNull ?: ""
                                val isSelected = if (qType == "multi-select") {
                                    multiAnswers[qid]?.contains(optIdx) == true
                                } else {
                                    singleAnswers[qid] == optIdx
                                }
                                Surface(
                                    onClick = {
                                        if (qType == "multi-select") {
                                            val cur = multiAnswers[qid] ?: emptySet()
                                            multiAnswers[qid] = if (isSelected) cur - optIdx else cur + optIdx
                                        } else {
                                            singleAnswers[qid] = optIdx
                                        }
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (isSelected) AliceBlue else SurfaceBg,
                                    border = BorderStroke(1.5.dp, if (isSelected) CeruleanBlue else CardBorder),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier.size(28.dp).clip(CircleShape).background(if (isSelected) PrussianBlue else Color.White),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                "${optIdx + 1}",
                                                fontWeight = FontWeight.Bold,
                                                color = if (isSelected) Color.White else PrussianBlue,
                                                fontSize = 13.sp
                                            )
                                        }
                                        Text(optText, modifier = Modifier.weight(1f), color = PrussianBlue, fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Bottom Controls
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (currentIndex > 0) {
                OutlinedButton(
                    onClick = { currentIndex -= 1 },
                    modifier = Modifier.weight(1f).height(48.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Prev")
                }
            } else {
                TextButton(onClick = onCancel, modifier = Modifier.height(48.dp)) { Text("Exit") }
            }

            if (currentIndex < questions.size - 1) {
                Button(
                    onClick = { currentIndex += 1 },
                    modifier = Modifier.weight(1f).height(48.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("Next")
                    Spacer(Modifier.width(4.dp))
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(16.dp))
                }
            } else {
                Button(
                    enabled = !submitting,
                    onClick = { showSubmitConfirm = true },
                    modifier = Modifier.weight(1f).height(48.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldSuccess)
                ) {
                    Text(if (submitting) "Submitting..." else "Finish & Submit", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
