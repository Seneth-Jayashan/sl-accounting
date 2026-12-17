package com.slaccounting.shared.network

import com.slaccounting.shared.auth.TokenStore
import com.slaccounting.shared.models.LoginRequest
import com.slaccounting.shared.models.LoginResponse
import com.slaccounting.shared.models.RefreshRequest
import com.slaccounting.shared.models.RefreshResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

class ApiClient(
    val baseApiUrl: String,
    val rootBaseUrl: String,
    val tokenStore: TokenStore
) {
    val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()
    private val refreshLock = Any()

    val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(45, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            val original = chain.request()
            val token = tokenStore.accessToken
            val req = if (!token.isNullOrBlank() && original.header("Authorization") == null) {
                original.newBuilder()
                    .header("Authorization", "Bearer $token")
                    .build()
            } else original

            val response = chain.proceed(req)
            if (response.code == 401 && !original.url.encodedPath.contains("/auth/refresh") && !original.url.encodedPath.contains("/auth/login")) {
                val refreshed = tryRefreshToken()
                if (refreshed) {
                    response.close()
                    val newReq = original.newBuilder()
                        .header("Authorization", "Bearer ${tokenStore.accessToken}")
                        .build()
                    return@addInterceptor chain.proceed(newReq)
                }
            }
            response
        }
        .build()

    private fun tryRefreshToken(): Boolean {
        synchronized(refreshLock) {
            val rt = tokenStore.refreshToken ?: return false
            val body = json.encodeToString(RefreshRequest(rt)).toRequestBody(jsonMedia)
            val req = Request.Builder()
                .url("${baseApiUrl.trimEnd('/')}/auth/refresh")
                .post(body)
                .build()
            return runCatching {
                OkHttpClient().newCall(req).execute().use { res ->
                    if (!res.isSuccessful) {
                        tokenStore.clear()
                        return@use false
                    }
                    val parsed = json.decodeFromString<RefreshResponse>(res.body?.string().orEmpty())
                    if (parsed.success && !parsed.accessToken.isNullOrBlank()) {
                        tokenStore.accessToken = parsed.accessToken
                        if (!parsed.refreshToken.isNullOrBlank()) {
                            tokenStore.refreshToken = parsed.refreshToken
                        }
                        true
                    } else {
                        tokenStore.clear()
                        false
                    }
                }
            }.getOrDefault(false)
        }
    }

    suspend fun login(email: String, password: String): Result<LoginResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val body = json.encodeToString(LoginRequest(email.trim(), password)).toRequestBody(jsonMedia)
            val req = Request.Builder()
                .url("${baseApiUrl.trimEnd('/')}/auth/login")
                .post(body)
                .build()
            httpClient.newCall(req).execute().use { res ->
                val raw = res.body?.string().orEmpty()
                val parsed = runCatching { json.decodeFromString<LoginResponse>(raw) }
                    .getOrElse { LoginResponse(success = false, message = "HTTP ${res.code}") }
                if (!res.isSuccessful || !parsed.success || parsed.accessToken.isNullOrBlank()) {
                    throw IllegalStateException(parsed.message ?: "Login failed (${res.code})")
                }
                tokenStore.accessToken = parsed.accessToken
                tokenStore.refreshToken = parsed.refreshToken
                tokenStore.currentUser = parsed.user
                parsed
            }
        }
    }

    suspend fun logout() = withContext(Dispatchers.IO) {
        runCatching {
            val rt = tokenStore.refreshToken
            val body = (if (rt != null) """{"refreshToken":"$rt"}""" else "{}").toRequestBody(jsonMedia)
            val req = Request.Builder()
                .url("${baseApiUrl.trimEnd('/')}/auth/logout")
                .post(body)
                .build()
            httpClient.newCall(req).execute().close()
        }
        tokenStore.clear()
    }

    suspend fun getJson(path: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("${baseApiUrl.trimEnd('/')}/${path.trimStart('/')}")
                .get()
                .build()
            httpClient.newCall(req).execute().use { res ->
                val raw = res.body?.string().orEmpty()
                if (!res.isSuccessful) throw IllegalStateException("Request failed (${res.code}): $raw")
                raw
            }
        }
    }

    suspend fun postJson(path: String, jsonBody: String = "{}"): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("${baseApiUrl.trimEnd('/')}/${path.trimStart('/')}")
                .post(jsonBody.toRequestBody(jsonMedia))
                .build()
            httpClient.newCall(req).execute().use { res ->
                val raw = res.body?.string().orEmpty()
                if (!res.isSuccessful) throw IllegalStateException("Request failed (${res.code}): $raw")
                raw
            }
        }
    }

    suspend fun putJson(path: String, jsonBody: String = "{}"): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("${baseApiUrl.trimEnd('/')}/${path.trimStart('/')}")
                .put(jsonBody.toRequestBody(jsonMedia))
                .build()
            httpClient.newCall(req).execute().use { res ->
                val raw = res.body?.string().orEmpty()
                if (!res.isSuccessful) throw IllegalStateException("Request failed (${res.code}): $raw")
                raw
            }
        }
    }

    suspend fun patchJson(path: String, jsonBody: String = "{}"): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("${baseApiUrl.trimEnd('/')}/${path.trimStart('/')}")
                .patch(jsonBody.toRequestBody(jsonMedia))
                .build()
            httpClient.newCall(req).execute().use { res ->
                val raw = res.body?.string().orEmpty()
                if (!res.isSuccessful) throw IllegalStateException("Request failed (${res.code}): $raw")
                raw
            }
        }
    }

    suspend fun deleteJson(path: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("${baseApiUrl.trimEnd('/')}/${path.trimStart('/')}")
                .delete()
                .build()
            httpClient.newCall(req).execute().use { res ->
                val raw = res.body?.string().orEmpty()
                if (!res.isSuccessful) throw IllegalStateException("Request failed (${res.code}): $raw")
                raw
            }
        }
    }

    suspend fun uploadMultipart(
        path: String,
        fieldName: String,
        fileName: String,
        bytes: ByteArray,
        mimeType: String,
        extraFields: Map<String, String> = emptyMap()
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val builder = MultipartBody.Builder().setType(MultipartBody.FORM)
            extraFields.forEach { (k, v) -> builder.addFormDataPart(k, v) }
            builder.addFormDataPart(fieldName, fileName, bytes.toRequestBody(mimeType.toMediaType()))
            val req = Request.Builder()
                .url("${baseApiUrl.trimEnd('/')}/${path.trimStart('/')}")
                .post(builder.build())
                .build()
            httpClient.newCall(req).execute().use { res ->
                val raw = res.body?.string().orEmpty()
                if (!res.isSuccessful) throw IllegalStateException("Upload failed (${res.code}): $raw")
                raw
            }
        }
    }
}

