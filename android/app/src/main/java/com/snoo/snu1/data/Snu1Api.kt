package com.snoo.snu1.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

class Snu1Api(private val baseUrlProvider: () -> String) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(310, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val octetMediaType = "application/octet-stream".toMediaType()

    private fun baseUrl(): String = Prefs.normalizeUrl(baseUrlProvider())

    fun absoluteUrl(path: String?): String? {
        if (path.isNullOrBlank()) return null
        return if (path.startsWith("http://") || path.startsWith("https://")) {
            path
        } else {
            "${baseUrl()}/${path.trimStart('/')}"
        }
    }

    private fun extractError(body: String, code: Int): String {
        return try {
            val parsed = json.decodeFromString<ApiErrorDetail>(body)
            parsed.detail?.takeIf { it.isNotBlank() } ?: "Server-Fehler ($code)"
        } catch (_: Exception) {
            body.take(180).ifBlank { "Server-Fehler ($code)" }
        }
    }

    private suspend inline fun <reified T> execute(request: Request): T = withContext(Dispatchers.IO) {
        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IOException(extractError(body, response.code))
            }
            json.decodeFromString<T>(body)
        }
    }

    suspend fun getStatus(): PrinterStatus {
        val req = Request.Builder()
            .url("${baseUrl()}/api/status")
            .get()
            .build()
        return execute(req)
    }

    suspend fun importUrl(url: String): ImportUrlResponse {
        val payload = json.encodeToString(ImportUrlRequest(url)).toRequestBody(jsonMediaType)
        val req = Request.Builder()
            .url("${baseUrl()}/api/import-url")
            .post(payload)
            .build()
        return execute(req)
    }

    suspend fun uploadZip(filename: String, bytes: ByteArray): ImportUrlResponse {
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("file", filename, bytes.toRequestBody(octetMediaType))
            .build()
        val req = Request.Builder()
            .url("${baseUrl()}/api/upload-zip")
            .post(body)
            .build()
        return execute(req)
    }

    suspend fun sliceUploadedFile(
        filename: String,
        bytes: ByteArray,
        toolhead: Int,
        quality: String,
        supports: String,
        infill: Int,
        copies: Int,
        autoOrient: Boolean,
    ): SliceJobResponse {
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("file", filename, bytes.toRequestBody(octetMediaType))
            .addFormDataPart("toolhead", toolhead.toString())
            .addFormDataPart("quality", quality)
            .addFormDataPart("supports", supports)
            .addFormDataPart("infill", infill.toString())
            .addFormDataPart("copies", copies.toString())
            .addFormDataPart("auto_orient", autoOrient.toString())
            .build()

        val req = Request.Builder()
            .url("${baseUrl()}/api/slice")
            .post(body)
            .build()
        return execute(req)
    }

    suspend fun sliceImportedFile(request: SliceFromImportRequest): SliceJobResponse {
        val payload = json.encodeToString(request).toRequestBody(jsonMediaType)
        val req = Request.Builder()
            .url("${baseUrl()}/api/slice-import")
            .post(payload)
            .build()
        return execute(req)
    }

    suspend fun sendJob(jobId: String, start: Boolean): SendJobResponse {
        val payload = json.encodeToString(SendJobRequest(start)).toRequestBody(jsonMediaType)
        val req = Request.Builder()
            .url("${baseUrl()}/api/jobs/$jobId/send")
            .post(payload)
            .build()
        return execute(req)
    }

    suspend fun controlPrinter(action: String): ControlResponse {
        val req = Request.Builder()
            .url("${baseUrl()}/api/printer/$action")
            .post(ByteArray(0).toRequestBody(null))
            .build()
        return execute(req)
    }
}
