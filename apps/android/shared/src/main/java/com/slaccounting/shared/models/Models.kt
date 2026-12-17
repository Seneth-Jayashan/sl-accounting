package com.slaccounting.shared.models

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class UserDto(
    @SerialName("_id") val id: String = "",
    val firstName: String = "",
    val lastName: String = "",
    val email: String = "",
    val role: String = "student",
    val mobile: String? = null,
    val profileImage: String? = null
) {
    val fullName: String get() = "$firstName $lastName".trim().ifEmpty { email }
}

@Serializable
data class LoginRequest(
    val email: String,
    val password: String
)

@Serializable
data class LoginResponse(
    val success: Boolean = false,
    val message: String? = null,
    val accessToken: String? = null,
    val refreshToken: String? = null,
    val user: UserDto? = null
)

@Serializable
data class RefreshRequest(
    val refreshToken: String
)

@Serializable
data class RefreshResponse(
    val success: Boolean = false,
    val accessToken: String? = null,
    val refreshToken: String? = null
)

@Serializable
data class AppVersionManifest(
    val app: String = "",
    val platform: String = "android",
    val latestVersionCode: Int = 0,
    val latestVersionName: String = "1.0.0",
    val forceUpdate: Boolean = false,
    val releaseNotes: String = "",
    val apkUrl: String = "",
    val downloadUrl: String = "",
    val sha256: String? = null
)

