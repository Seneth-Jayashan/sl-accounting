package com.slaccounting.desktop.shared.auth

import com.slaccounting.desktop.shared.models.UserDto
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

@Serializable
private data class AuthSessionData(
    val accessToken: String? = null,
    val refreshToken: String? = null,
    val user: UserDto? = null
)

class DesktopTokenStore(appKey: String) {
    private val json = Json { ignoreUnknownKeys = true }
    private val storeDir = File(System.getProperty("user.home"), ".sl-accounting/$appKey").apply { mkdirs() }
    private val sessionFile = File(storeDir, "session.enc")

    private val aesKey: SecretKeySpec by lazy {
        val seed = "${System.getProperty("user.name")}:${System.getProperty("os.name")}:${storeDir.absolutePath}:sla-desktop-v1"
        val hash = MessageDigest.getInstance("SHA-256").digest(seed.toByteArray(Charsets.UTF_8))
        SecretKeySpec(hash, "AES")
    }

    private fun readSession(): AuthSessionData {
        if (!sessionFile.exists()) return AuthSessionData()
        return runCatching {
            val raw = sessionFile.readBytes()
            if (raw.size < 13) return@runCatching AuthSessionData()
            val iv = raw.copyOfRange(0, 12)
            val cipherText = raw.copyOfRange(12, raw.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, aesKey, GCMParameterSpec(128, iv))
            val plain = cipher.doFinal(cipherText).toString(Charsets.UTF_8)
            json.decodeFromString<AuthSessionData>(plain)
        }.getOrDefault(AuthSessionData())
    }

    private fun writeSession(data: AuthSessionData) {
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, aesKey, GCMParameterSpec(128, iv))
        val plain = json.encodeToString(data).toByteArray(Charsets.UTF_8)
        val encrypted = iv + cipher.doFinal(plain)
        sessionFile.writeBytes(encrypted)
        runCatching {
            Files.setPosixFilePermissions(sessionFile.toPath(), PosixFilePermissions.fromString("rw-------"))
        }
    }

    var accessToken: String?
        get() = readSession().accessToken
        set(value) = writeSession(readSession().copy(accessToken = value))

    var refreshToken: String?
        get() = readSession().refreshToken
        set(value) = writeSession(readSession().copy(refreshToken = value))

    var currentUser: UserDto?
        get() = readSession().user
        set(value) = writeSession(readSession().copy(user = value))

    fun clear() {
        if (sessionFile.exists()) sessionFile.delete()
    }
}

