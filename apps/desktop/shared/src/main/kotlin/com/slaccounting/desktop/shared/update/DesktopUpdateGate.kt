package com.slaccounting.desktop.shared.update

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.slaccounting.desktop.shared.models.AppVersionManifest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.CacheControl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.awt.Desktop
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

object DesktopUpdateManager {
    private val json = Json { ignoreUnknownKeys = true }
    private val client = OkHttpClient()

    fun currentPlatform(): String {
        val os = System.getProperty("os.name").lowercase()
        return when {
            os.contains("win") -> "windows"
            os.contains("mac") -> "macos"
            else -> "linux"
        }
    }

    suspend fun fetchLatestManifest(
        rootBaseUrl: String,
        appKey: String,
        currentVersionCode: Int
    ): AppVersionManifest? = withContext(Dispatchers.IO) {
        val platform = currentPlatform()
        val url = "${rootBaseUrl.trimEnd('/')}/api/app-version.json?app=$appKey&platform=$platform&versionCode=$currentVersionCode"
        val req = Request.Builder().url(url).cacheControl(CacheControl.FORCE_NETWORK).get().build()
        runCatching {
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@use null
                json.decodeFromString<AppVersionManifest>(res.body?.string().orEmpty())
            }
        }.getOrNull()
    }

    suspend fun downloadInstaller(
        appKey: String,
        versionCode: Int,
        downloadUrl: String,
        expectedSha256: String?,
        onProgress: (Float) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val platform = currentPlatform()
            val ext = when (platform) {
                "windows" -> "msi"
                "macos" -> "dmg"
                else -> "deb"
            }
            val dir = File(System.getProperty("java.io.tmpdir"), "sl-accounting-updates").apply { mkdirs() }
            val file = File(dir, "$appKey-$platform-v$versionCode.$ext")
            val req = Request.Builder().url(downloadUrl).cacheControl(CacheControl.FORCE_NETWORK).get().build()

            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) throw IllegalStateException("Download failed: HTTP ${res.code}")
                val body = res.body ?: throw IllegalStateException("Empty download body")
                val total = body.contentLength()
                val digest = MessageDigest.getInstance("SHA-256")
                body.byteStream().use { input ->
                    FileOutputStream(file).use { out ->
                        val buf = ByteArray(16 * 1024)
                        var readTotal = 0L
                        while (true) {
                            val r = input.read(buf)
                            if (r == -1) break
                            out.write(buf, 0, r)
                            digest.update(buf, 0, r)
                            readTotal += r
                            if (total > 0) {
                                withContext(Dispatchers.Main) {
                                    onProgress((readTotal.toFloat() / total.toFloat()).coerceIn(0f, 1f))
                                }
                            }
                        }
                    }
                }
                if (!expectedSha256.isNullOrBlank()) {
                    val actual = digest.digest().joinToString("") { "%02x".format(it) }
                    if (!actual.equals(expectedSha256, ignoreCase = true)) {
                        file.delete()
                        throw SecurityException("Installer checksum verification failed.")
                    }
                }
            }
            file
        }
    }

    fun launchInstaller(file: File) {
        val os = currentPlatform()
        when (os) {
            "windows" -> ProcessBuilder("msiexec", "/i", file.absolutePath).start()
            "macos" -> ProcessBuilder("open", file.absolutePath).start()
            else -> {
                if (Desktop.isDesktopSupported()) {
                    Desktop.getDesktop().open(file)
                } else {
                    ProcessBuilder("xdg-open", file.absolutePath).start()
                }
            }
        }
    }
}

@Composable
fun DesktopUpdateGate(
    appKey: String,
    currentVersionCode: Int,
    rootBaseUrl: String
) {
    val scope = rememberCoroutineScope()
    var manifest by remember { mutableStateOf<AppVersionManifest?>(null) }
    var dismissedVersion by remember { mutableStateOf<Int?>(null) }
    var isDownloading by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf(0f) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        val latest = DesktopUpdateManager.fetchLatestManifest(rootBaseUrl, appKey, currentVersionCode)
        if (latest != null && latest.latestVersionCode > currentVersionCode) {
            manifest = latest
        }
    }

    val active = manifest
    if (active != null &&
        active.latestVersionCode > currentVersionCode &&
        (active.forceUpdate || dismissedVersion != active.latestVersionCode)
    ) {
        AlertDialog(
            onDismissRequest = {
                if (!active.forceUpdate && !isDownloading) dismissedVersion = active.latestVersionCode
            },
            properties = DialogProperties(
                dismissOnBackPress = !active.forceUpdate && !isDownloading,
                dismissOnClickOutside = !active.forceUpdate && !isDownloading
            ),
            title = {
                Text(
                    if (active.forceUpdate) "Required Update (v${active.latestVersionName})"
                    else "Update Available (v${active.latestVersionName})",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(active.releaseNotes.ifBlank { "A newer desktop release is available on SL Accounting VPS." })
                    if (isDownloading) {
                        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                        Text("Downloading installer... ${(progress * 100).toInt()}%", style = MaterialTheme.typography.bodySmall)
                    }
                    if (!errorMsg.isNullOrBlank()) {
                        Text(errorMsg!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !isDownloading && active.downloadUrl.isNotBlank(),
                    onClick = {
                        isDownloading = true
                        errorMsg = null
                        progress = 0f
                        scope.launch {
                            val res = DesktopUpdateManager.downloadInstaller(
                                appKey = appKey,
                                versionCode = active.latestVersionCode,
                                downloadUrl = active.downloadUrl,
                                expectedSha256 = active.sha256,
                                onProgress = { progress = it }
                            )
                            isDownloading = false
                            res.onSuccess { file -> DesktopUpdateManager.launchInstaller(file) }
                                .onFailure { err -> errorMsg = err.message ?: "Update download failed." }
                        }
                    }
                ) {
                    Text(if (isDownloading) "Downloading..." else "Download & Install")
                }
            },
            dismissButton = {
                if (!active.forceUpdate && !isDownloading) {
                    TextButton(onClick = { dismissedVersion = active.latestVersionCode }) {
                        Text("Later")
                    }
                }
            }
        )
    }
}

