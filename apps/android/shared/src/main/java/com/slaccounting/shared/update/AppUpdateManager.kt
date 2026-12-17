package com.slaccounting.shared.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.slaccounting.shared.models.AppVersionManifest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.CacheControl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

object AppUpdateManager {
    private val json = Json { ignoreUnknownKeys = true }
    private val client = OkHttpClient()

    suspend fun fetchLatestManifest(
        rootBaseUrl: String,
        appKey: String,
        currentVersionCode: Int
    ): AppVersionManifest? = withContext(Dispatchers.IO) {
        val url = "${rootBaseUrl.trimEnd('/')}/api/app-version.json?app=$appKey&versionCode=$currentVersionCode"
        val req = Request.Builder()
            .url(url)
            .cacheControl(CacheControl.FORCE_NETWORK)
            .get()
            .build()
        runCatching {
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@use null
                json.decodeFromString<AppVersionManifest>(res.body?.string().orEmpty())
            }
        }.getOrNull()
    }

    suspend fun downloadApk(
        context: Context,
        appKey: String,
        versionCode: Int,
        apkUrl: String,
        expectedSha256: String?,
        onProgress: (Float) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            val targetFile = File(updatesDir, "sla-$appKey-v$versionCode.apk")
            val req = Request.Builder()
                .url(apkUrl)
                .cacheControl(CacheControl.FORCE_NETWORK)
                .get()
                .build()

            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) throw IllegalStateException("Download failed: HTTP ${res.code}")
                val body = res.body ?: throw IllegalStateException("Empty download body")
                val totalBytes = body.contentLength()
                val digest = MessageDigest.getInstance("SHA-256")

                body.byteStream().use { input ->
                    FileOutputStream(targetFile).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        var bytesRead: Long = 0
                        while (true) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            digest.update(buffer, 0, read)
                            bytesRead += read
                            if (totalBytes > 0) {
                                withContext(Dispatchers.Main) {
                                    onProgress((bytesRead.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f))
                                }
                            }
                        }
                    }
                }

                if (!expectedSha256.isNullOrBlank()) {
                    val actualHash = digest.digest().joinToString("") { "%02x".format(it) }
                    if (!actualHash.equals(expectedSha256, ignoreCase = true)) {
                        targetFile.delete()
                        throw SecurityException("APK checksum verification failed.")
                    }
                }
            }
            targetFile
        }
    }

    fun canRequestPackageInstalls(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun launchInstallPrompt(context: Context, apkFile: File) {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    fun openUnknownSourcesSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }
}

@Composable
fun AppUpdateGate(
    appKey: String,
    currentVersionCode: Int,
    rootBaseUrl: String
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    var manifest by remember { mutableStateOf<AppVersionManifest?>(null) }
    var dismissedVersion by remember { mutableStateOf<Int?>(null) }
    var isDownloading by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf(0f) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var pendingInstallFile by remember { mutableStateOf<File?>(null) }

    fun checkNow() {
        scope.launch {
            val latest = AppUpdateManager.fetchLatestManifest(rootBaseUrl, appKey, currentVersionCode)
            if (latest != null && latest.latestVersionCode > currentVersionCode) {
                manifest = latest
            }
        }
    }

    DisposableEffect(lifecycleOwner) {
        checkNow()
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val pending = pendingInstallFile
                if (pending != null && pending.exists() && AppUpdateManager.canRequestPackageInstalls(context)) {
                    pendingInstallFile = null
                    AppUpdateManager.launchInstallPrompt(context, pending)
                } else {
                    checkNow()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val activeManifest = manifest
    if (activeManifest != null &&
        activeManifest.latestVersionCode > currentVersionCode &&
        (activeManifest.forceUpdate || dismissedVersion != activeManifest.latestVersionCode)
    ) {
        AlertDialog(
            onDismissRequest = {
                if (!activeManifest.forceUpdate && !isDownloading) {
                    dismissedVersion = activeManifest.latestVersionCode
                }
            },
            properties = DialogProperties(
                dismissOnBackPress = !activeManifest.forceUpdate && !isDownloading,
                dismissOnClickOutside = !activeManifest.forceUpdate && !isDownloading
            ),
            title = {
                Text(
                    text = if (activeManifest.forceUpdate) "Required App Update (v${activeManifest.latestVersionName})"
                    else "Update Available (v${activeManifest.latestVersionName})",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (activeManifest.releaseNotes.isNotBlank()) {
                        Text(activeManifest.releaseNotes)
                    } else {
                        Text("A newer version is available from SL Accounting VPS.")
                    }
                    if (isDownloading) {
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text("Downloading... ${(progress * 100).toInt()}%", style = MaterialTheme.typography.bodySmall)
                    }
                    if (!errorMsg.isNullOrBlank()) {
                        Text(errorMsg!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !isDownloading && activeManifest.apkUrl.isNotBlank(),
                    onClick = {
                        isDownloading = true
                        errorMsg = null
                        progress = 0f
                        scope.launch {
                            val result = AppUpdateManager.downloadApk(
                                context = context,
                                appKey = appKey,
                                versionCode = activeManifest.latestVersionCode,
                                apkUrl = activeManifest.apkUrl,
                                expectedSha256 = activeManifest.sha256,
                                onProgress = { progress = it }
                            )
                            isDownloading = false
                            result.onSuccess { file ->
                                if (AppUpdateManager.canRequestPackageInstalls(context)) {
                                    AppUpdateManager.launchInstallPrompt(context, file)
                                } else {
                                    pendingInstallFile = file
                                    AppUpdateManager.openUnknownSourcesSettings(context)
                                }
                            }.onFailure { err ->
                                errorMsg = err.message ?: "Failed to download update."
                            }
                        }
                    }
                ) {
                    Text(if (isDownloading) "Downloading..." else "Update Now")
                }
            },
            dismissButton = {
                if (!activeManifest.forceUpdate && !isDownloading) {
                    TextButton(onClick = { dismissedVersion = activeManifest.latestVersionCode }) {
                        Text("Later")
                    }
                }
            }
        )
    }
}

