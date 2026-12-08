package com.example.data.facebook

import com.example.data.local.FacebookPageEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink
import okio.source
import java.io.File
import java.util.concurrent.TimeUnit

class FacebookPageApiClient {

    private val json = Json { ignoreUnknownKeys = true }

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(300, TimeUnit.SECONDS)
        .build()

    suspend fun verifyPageCredentials(
        pageId: String,
        accessToken: String
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanPageId = pageId.trim()
            val cleanToken = accessToken.trim()
            require(cleanPageId.isNotBlank() && cleanPageId.all { it.isDigit() || it == '_' || it == '-' }) {
                "Please enter a valid numeric Facebook Page ID."
            }
            require(cleanToken.length >= 20) {
                "Please paste a valid Facebook Page Access Token."
            }

            val req = Request.Builder()
                .url("$GRAPH_BASE/$cleanPageId?fields=id,name")
                .addHeader("Authorization", "Bearer $cleanToken")
                .get()
                .build()

            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IllegalStateException(extractGraphError(body) ?: "Facebook verification failed (HTTP ${resp.code})")
                }
                val obj = json.parseToJsonElement(body).jsonObject
                val verifiedName = obj["name"]?.jsonPrimitive?.contentOrNull?.trim()
                if (verifiedName.isNullOrBlank()) {
                    throw IllegalStateException("Could not read Facebook Page name. Ensure this is a Page Access Token.")
                }
                verifiedName
            }
        }
    }

    suspend fun publishVideoToPage(
        page: FacebookPageEntity,
        mp4File: File,
        title: String,
        description: String,
        isReels916: Boolean,
        onProgress: (Int) -> Unit = {}
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            require(mp4File.exists() && mp4File.length() > 10_000L) {
                "Rendered video file is missing or incomplete."
            }
            val cleanPageId = page.pageId.trim()
            val cleanToken = page.accessToken.trim()
            val safeTitle = title.trim().ifBlank { "New Recap Video" }.take(255)
            val safeDesc = buildString {
                if (safeTitle.isNotBlank()) appendLine(safeTitle)
                if (description.isNotBlank()) {
                    appendLine()
                    append(description.trim())
                }
            }.trim().take(4500)

            onProgress(10)
            if (isReels916) {
                val reelsAttempt = runCatching {
                    publishAsFacebookReel(
                        pageId = cleanPageId,
                        accessToken = cleanToken,
                        mp4File = mp4File,
                        description = safeDesc,
                        onProgress = onProgress
                    )
                }
                if (reelsAttempt.isSuccess) {
                    return@runCatching reelsAttempt.getOrThrow()
                }
            }

            // Standard Page Video Upload (reliable for both 16:9 and 9:16 fallback)
            publishStandardPageVideo(
                pageId = cleanPageId,
                accessToken = cleanToken,
                mp4File = mp4File,
                title = safeTitle,
                description = safeDesc,
                onProgress = onProgress
            )
        }
    }

    private fun publishAsFacebookReel(
        pageId: String,
        accessToken: String,
        mp4File: File,
        description: String,
        onProgress: (Int) -> Unit
    ): String {
        // Step 1: Initialize Reels upload session
        val startBody = FormBody.Builder()
            .add("upload_phase", "start")
            .add("access_token", accessToken)
            .build()
        val startReq = Request.Builder()
            .url("$GRAPH_BASE/$pageId/video_reels")
            .post(startBody)
            .build()

        val (videoId, uploadUrl) = client.newCall(startReq).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException(extractGraphError(body) ?: "Reels start failed (${resp.code})")
            }
            val obj = json.parseToJsonElement(body).jsonObject
            val id = obj["video_id"]?.jsonPrimitive?.contentOrNull
                ?: throw IllegalStateException("Missing video_id from Facebook Reels init.")
            val url = obj["upload_url"]?.jsonPrimitive?.contentOrNull
                ?: "https://rupload.facebook.com/video-upload/v21.0/$id"
            id to url
        }
        onProgress(30)

        // Step 2: Binary upload via rupload
        val fileLength = mp4File.length()
        val fileBody = ProgressFileRequestBody(
            file = mp4File,
            contentType = "application/octet-stream"
        ) { pct ->
            onProgress(30 + (pct * 0.55f).toInt())
        }
        val uploadReq = Request.Builder()
            .url(uploadUrl)
            .addHeader("Authorization", "OAuth $accessToken")
            .addHeader("offset", "0")
            .addHeader("file_size", fileLength.toString())
            .post(fileBody)
            .build()

        client.newCall(uploadReq).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException(extractGraphError(body) ?: "Reels upload failed (${resp.code})")
            }
            val obj = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
            if (obj != null && obj["success"]?.jsonPrimitive?.booleanOrNull == false) {
                throw IllegalStateException("Facebook rejected Reels binary upload.")
            }
        }
        onProgress(88)

        // Step 3: Publish Reel
        val finishBody = FormBody.Builder()
            .add("upload_phase", "finish")
            .add("video_id", videoId)
            .add("video_state", "PUBLISHED")
            .add("description", description)
            .add("access_token", accessToken)
            .build()
        val finishReq = Request.Builder()
            .url("$GRAPH_BASE/$pageId/video_reels")
            .post(finishBody)
            .build()

        client.newCall(finishReq).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException(extractGraphError(body) ?: "Reels finish failed (${resp.code})")
            }
        }
        onProgress(100)
        return videoId
    }

    private fun publishStandardPageVideo(
        pageId: String,
        accessToken: String,
        mp4File: File,
        title: String,
        description: String,
        onProgress: (Int) -> Unit
    ): String {
        val fileBody = ProgressFileRequestBody(
            file = mp4File,
            contentType = "video/mp4"
        ) { pct ->
            onProgress(15 + (pct * 0.82f).toInt())
        }

        val multipart = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("access_token", accessToken)
            .addFormDataPart("title", title)
            .addFormDataPart("description", description)
            .addFormDataPart("published", "true")
            .addFormDataPart("source", mp4File.name, fileBody)
            .build()

        val req = Request.Builder()
            .url("$GRAPH_VIDEO_BASE/$pageId/videos")
            .post(multipart)
            .build()

        return client.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException(extractGraphError(body) ?: "Facebook upload failed (HTTP ${resp.code})")
            }
            val obj = json.parseToJsonElement(body).jsonObject
            val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: "published"
            onProgress(100)
            id
        }
    }

    private fun extractGraphError(body: String): String? {
        return runCatching {
            val errObj = json.parseToJsonElement(body).jsonObject["error"]?.jsonObject ?: return null
            val msg = errObj["message"]?.jsonPrimitive?.contentOrNull
            val userMsg = errObj["error_user_msg"]?.jsonPrimitive?.contentOrNull
            userMsg ?: msg
        }.getOrNull()
    }

    private class ProgressFileRequestBody(
        private val file: File,
        private val contentType: String,
        private val onProgress: (Int) -> Unit
    ) : RequestBody() {
        override fun contentType() = contentType.toMediaType()
        override fun contentLength() = file.length()
        override fun writeTo(sink: BufferedSink) {
            val total = file.length().coerceAtLeast(1L)
            var uploaded = 0L
            var lastReported = -1
            file.source().use { source ->
                val buffer = okio.Buffer()
                while (true) {
                    val read = source.read(buffer, 16 * 1024L)
                    if (read == -1L) break
                    sink.write(buffer, read)
                    uploaded += read
                    val pct = ((uploaded * 100L) / total).toInt().coerceIn(0, 100)
                    if (pct != lastReported) {
                        lastReported = pct
                        onProgress(pct)
                    }
                }
            }
        }
    }

    companion object {
        private const val GRAPH_BASE = "https://graph.facebook.com/v21.0"
        private const val GRAPH_VIDEO_BASE = "https://graph-video.facebook.com/v21.0"
    }
}
