package com.example.data.gemini

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Base64
import com.example.data.local.GeminiApiKeyEntity
import com.example.data.ytdlp.StreamPlaybackHelper
import com.example.domain.model.CropRect
import com.example.domain.model.FetchedVideoPart
import com.example.domain.model.GeneratedRecapScript
import com.example.domain.model.NarrationSegment
import com.example.domain.model.RecapLanguage
import com.example.domain.model.RecapPresetMode
import com.example.domain.model.TargetDurationMinutes
import com.example.domain.model.TranscriptCue
import com.example.domain.model.ViralMomentCandidate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class DiscoveredModels(
    val textModel: String,
    val ttsModel: String,
    val textFallbackChain: List<String>,
    val ttsFallbackChain: List<String>,
    val allAvailableModels: List<String>
)

data class SynthesizedAudioResult(
    val wavFile: File,
    val durationMs: Long,
    val usedGeminiTts: Boolean,
    val modelUsed: String
)

data class AutoDetectedClipAreas(
    val hasFacecam: Boolean,
    val facecamRect: CropRect,
    val gameplayRect: CropRect,
    val summary: String
)

class GeminiApiClient(private val context: Context) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    private val json = Json { ignoreUnknownKeys = true }
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    // Sticky cache of verified working models per API key + cooldown map until next UTC reset
    private val stickyTextModelByKey = ConcurrentHashMap<String, String>()
    private val stickyTtsModelByKey = ConcurrentHashMap<String, String>()
    private val cachedModelsByKey = ConcurrentHashMap<String, DiscoveredModels>()
    private val keyCooldownUntilMs = ConcurrentHashMap<String, Long>()

    suspend fun discoverWorkingModels(apiKey: String): Result<DiscoveredModels> =
        withContext(Dispatchers.IO) {
            runCatching {
                val cleanKey = apiKey.trim()
                val request = Request.Builder()
                    .url("$BASE_URL/models?pageSize=200")
                    .addHeader("x-goog-api-key", cleanKey)
                    .get()
                    .build()

                client.newCall(request).execute().use { response ->
                    val bodyStr = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        val msg = extractErrorMessage(bodyStr) ?: "HTTP ${response.code}"
                        throw IllegalStateException("API key check failed: $msg")
                    }

                    val root = json.parseToJsonElement(bodyStr).jsonObject
                    val modelsArray = root["models"]?.jsonArray ?: JsonArray(emptyList())
                    val validGenModels = mutableListOf<String>()

                    for (el in modelsArray) {
                        val obj = el.jsonObject
                        val rawName = obj["name"]?.jsonPrimitive?.contentOrNull ?: continue
                        val shortName = rawName.removePrefix("models/")
                        val methods = obj["supportedGenerationMethods"]?.jsonArray
                            ?.mapNotNull { it.jsonPrimitive.contentOrNull }
                            ?: emptyList()
                        if ("generateContent" in methods) {
                            validGenModels.add(shortName)
                        }
                    }

                    if (validGenModels.isEmpty()) {
                        throw IllegalStateException("No generateContent models enabled for this key.")
                    }

                    val textChain = buildOrderedChain(
                        available = validGenModels,
                        priorityList = TEXT_MODEL_PRIORITY,
                        filterPredicate = { m ->
                            m.contains("gemini", ignoreCase = true) &&
                                !m.contains("tts", ignoreCase = true) &&
                                !m.contains("image", ignoreCase = true) &&
                                !m.contains("embedding", ignoreCase = true) &&
                                !m.contains("aqa", ignoreCase = true)
                        }
                    )

                    val ttsChain = buildOrderedChain(
                        available = validGenModels,
                        priorityList = TTS_MODEL_PRIORITY,
                        filterPredicate = { m ->
                            m.contains("tts", ignoreCase = true)
                        }
                    )

                    val discovered = DiscoveredModels(
                        textModel = textChain.first(),
                        ttsModel = ttsChain.first(),
                        textFallbackChain = textChain,
                        ttsFallbackChain = ttsChain,
                        allAvailableModels = validGenModels
                    )
                    cachedModelsByKey[cleanKey] = discovered
                    discovered
                }
            }
        }

    suspend fun transcribeAudioWithGemini(
        keys: List<GeminiApiKeyEntity>,
        audioFile: File,
        partNumber: Int
    ): Result<String> = withContext(Dispatchers.IO) {
        executeTextWithAutoFallback(keys) { key, modelName ->
            val audioBytes = audioFile.readBytes()
            require(audioBytes.size <= 18 * 1024 * 1024) {
                "Audio file too large for inline transcription."
            }
            val base64Audio = Base64.encodeToString(audioBytes, Base64.NO_WRAP)
            val mimeType = when (audioFile.extension.lowercase()) {
                "mp3" -> "audio/mp3"
                "wav" -> "audio/wav"
                "ogg", "opus" -> "audio/ogg"
                else -> "audio/mp4"
            }

            val payload = buildJsonObject {
                put("contents", buildJsonArray {
                    add(buildJsonObject {
                        put("role", "user")
                        put("parts", buildJsonArray {
                            add(buildJsonObject {
                                put(
                                    "text",
                                    "Transcribe all spoken dialogue and events in Part $partNumber with [MM:SS] timestamps and note who is speaking (Host/Judge, Plaintiff, Defendant, Character). Return timestamped transcript lines only."
                                )
                            })
                            add(buildJsonObject {
                                put("inlineData", buildJsonObject {
                                    put("mimeType", mimeType)
                                    put("data", base64Audio)
                                })
                            })
                        })
                    })
                })
            }
            callGenerateContentText(key.apiKey, modelName, payload)
        }.map { it.first }
    }

    suspend fun generateRecapScript(
        keys: List<GeminiApiKeyEntity>,
        parts: List<FetchedVideoPart>,
        mode: RecapPresetMode,
        language: RecapLanguage,
        targetDuration: TargetDurationMinutes,
        creatorAttributionName: String = ""
    ): Result<GeneratedRecapScript> = withContext(Dispatchers.IO) {
        executeTextWithAutoFallback(keys) { key, modelName ->
            val prompt = buildScriptPrompt(
                parts = parts,
                mode = mode,
                language = language,
                targetDuration = targetDuration,
                creatorAttributionName = creatorAttributionName
            )
            val rawJson = callJsonWithThinkingFallback(key.apiKey, modelName, prompt)
            var script = parseGeneratedScript(rawJson, modelName, parts)

            // Condenser step: if total spoken words significantly exceeds target length, tighten to exact pacing
            val totalWords = script.segments.sumOf { it.narrationText.split(Regex("""\s+""")).size }
            val maxTargetWords = ((targetDuration.seconds * 155) / 60).coerceAtLeast(75)
            val toleranceMargin = ((targetDuration.seconds * 35) / 60).coerceAtLeast(25)
            if (totalWords > maxTargetWords + toleranceMargin) {
                runCatching {
                    val condensedPrompt = buildCondenserPrompt(script, language, targetDuration)
                    val condensedJson = callJsonWithThinkingFallback(key.apiKey, modelName, condensedPrompt)
                    script = parseGeneratedScript(condensedJson, modelName, parts)
                }
            }
            script
        }.map { it.first }
    }

    suspend fun analyzeViralMoments(
        keys: List<GeminiApiKeyEntity>,
        part: FetchedVideoPart,
        isWithFacecam: Boolean
    ): Result<List<ViralMomentCandidate>> = withContext(Dispatchers.IO) {
        val dur = part.durationSeconds.coerceAtLeast(30.0)
        val quota = if (isWithFacecam) {
            max(5, ((dur / 3600.0) * 5.0).roundToInt()).coerceIn(5, 25)
        } else {
            min(5, max(3, ((dur / 180.0).roundToInt()).coerceIn(3, 5)))
        }

        if (keys.isEmpty()) {
            return@withContext Result.failure(IllegalStateException("Please add an AI Studio key first."))
        }

        executeTextWithAutoFallback(keys) { key, modelName ->
            val sampled = sampleTranscriptAcrossTimeline(part, 7_000)
            val prompt = """
                You are a viral Shorts clipping strategist. Analyze this YouTube video (${part.durationSeconds.toInt()} seconds long) and pick the TOP $quota most viral, high-retention moments across the timeline.
                
                Video Title: ${part.title}
                Creator: ${part.uploader}
                Total Duration: ${part.durationSeconds.toInt()} seconds
                Clip Format: ${if (isWithFacecam) "Gaming / Reaction with Facecam (keep original peak reaction/action)" else "Gameplay / Story Clip for AI Voiceover Recap (max 5 clips)"}
                
                STRICT GROUNDING RULES:
                - Find EXACTLY $quota distinct non-overlapping clips spread across beginning, middle, and late sections.
                - Each clip MUST be between 30 seconds and 55 seconds long (strictly <= 58 seconds).
                - Keep startSec >= 8.0 and endSec <= ${(dur - 2.0).coerceAtLeast(15.0).toInt()}.0.
                - Base `title`, `viralReason`, and `transcriptExcerpt` STRICTLY on the spoken lines and topics that ACTUALLY appear in the TIMESTAMPED TRANSCRIPT at that exact timestamp window!
                - NEVER invent fake car chases, gunfights, police stars, or plot events that are NOT explicitly mentioned in the transcript window.
                
                TIMESTAMPED TRANSCRIPT:
                $sampled
                
                Return STRICT JSON (no markdown):
                {
                  "moments": [
                    {
                      "title": "Short Accurate Clip Title",
                      "viralReason": "Why this moment hooks viewers",
                      "hookScore": 94,
                      "startSec": 124.0,
                      "endSec": 176.0,
                      "transcriptExcerpt": "Summary of what is actually spoken/happening in this window"
                    }
                  ]
                }
            """.trimIndent()

            val rawJson = callJsonWithThinkingFallback(key.apiKey, modelName, prompt)
            parseViralMoments(rawJson, part, quota)
        }.map { it.first }
    }

    suspend fun rewriteClipNarration(
        keys: List<GeminiApiKeyEntity>,
        part: FetchedVideoPart,
        clip: ViralMomentCandidate,
        language: RecapLanguage,
        clipKeyframesJpeg: List<Pair<Double, ByteArray>> = emptyList()
    ): Result<GeneratedRecapScript> = withContext(Dispatchers.IO) {
        executeTextWithAutoFallback(keys) { key, modelName ->
            val sliceCues = part.transcriptCues.filter {
                it.endSec >= clip.startSec - 4.0 && it.startSec <= clip.endSec + 4.0
            }
            val contextLines = if (sliceCues.isNotEmpty()) {
                sliceCues.joinToString("\n") { "[${it.startSec.toInt()}s] ${it.text}" }
            } else {
                "No spoken subtitles in this exact clip window. Rely directly on the attached video frames."
            }

            // Target slightly tighter word density (~132 WPM) so 1.2x voiceover fits smoothly within clip duration
            val targetWords = ((clip.durationSec * 132) / 60.0).roundToInt().coerceIn(50, 145)
            val beatCount = (clip.durationSec / 4.5).roundToInt().coerceIn(5, 13)
            val frameTimestampsHint = if (clipKeyframesJpeg.isNotEmpty()) {
                clipKeyframesJpeg.joinToString(", ") { "[${it.first.toInt()}s]" }
            } else {
                "None"
            }

            val prompt = """
                You are narrating a ${clip.durationSec.toInt()}-second vertical YouTube Short / Facebook Reel clip.
                Original video audio will be MUTED, and your ${language.displayName} voiceover will play directly over this exact clip (${clip.startSec.toInt()}s to ${clip.endSec.toInt()}s).
                
                Source Video Title: ${part.title}
                Attached Chronological Video Frames From This Exact Clip: $frameTimestampsHint
                Spoken Dialogue / Subtitles in This Clip Window:
                $contextLines
                
                CRITICAL VISUAL & ACCURACY RULES:
                1. LOOK AT THE ATTACHED VIDEO FRAMES FIRST! Narrate ONLY the characters, locations, dialogue scenes, walking, driving, or combat you ACTUALLY SEE in these frames!
                2. If the frames show characters talking in a cutscene or walking around a house/yard, narrate THAT exact scene — NEVER hallucinate or invent a police chase, shooting, or car stunt that is not visible in the attached frames!
                3. Write ~$targetWords spoken words across $beatCount short chronological segments in easy, high-retention ${language.displayName} (${language.nativeHint}) matching the visual progression from start to end of this clip.
                4. Always put a space after commas and punctuation (e.g. "hai, like", NEVER "hai,like"). Write words naturally in the target script so spoken audio matches on-screen captions 100%.
                5. Provide viral `seoTitle`, `seoDescription`, and 6 `seoTags` grounded in what is actually shown in this clip.
                
                Return STRICT JSON:
                {
                  "title": "Accurate Short Clip Title",
                  "seoTitle": "High-CTR Viral Shorts Title",
                  "seoDescription": "Engaging description for YouTube Shorts & Facebook Reels",
                  "seoTags": ["#Shorts", "#ViralClips", "#Gameplay"],
                  "hook": "Opening hook matching frame 1",
                  "segments": [
                    {
                      "index": 0,
                      "speakerRole": "SCENE",
                      "narrationText": "Spoken sentence matching what is visible right now in ${language.displayName}",
                      "captionText": "Exact spoken words",
                      "sourcePartNumber": 1,
                      "sourceTimestampSec": ${clip.startSec},
                      "maxDisplaySec": 4.5
                    }
                  ]
                }
            """.trimIndent()

            val rawJson = if (clipKeyframesJpeg.isNotEmpty()) {
                callJsonWithInlineImages(key.apiKey, modelName, prompt, clipKeyframesJpeg)
            } else {
                callJsonWithThinkingFallback(key.apiKey, modelName, prompt)
            }
            parseGeneratedScript(rawJson, modelName, listOf(part))
        }.map { it.first }
    }

    /**
     * Translates/adapts timestamped spoken cues into [targetLanguage] while preserving
     * exact original audio timestamps for WITH_FACECAM clips.
     */
    suspend fun translateClipCaptions(
        keys: List<GeminiApiKeyEntity>,
        cues: List<TranscriptCue>,
        clipTitle: String,
        targetLanguage: RecapLanguage
    ): Result<List<TranscriptCue>> = withContext(Dispatchers.IO) {
        if (keys.isEmpty() || cues.isEmpty()) {
            return@withContext Result.success(cues)
        }
        executeTextWithAutoFallback(keys) { key, modelName ->
            val indexedLines = cues.mapIndexed { idx, cue ->
                "$idx|${"%.2f".format(java.util.Locale.US, cue.startSec)}|${"%.2f".format(java.util.Locale.US, cue.endSec)}|${cue.text.replace("\n", " ").trim()}"
            }.joinToString("\n")

            val prompt = """
                Translate/adapt the following spoken video caption lines into natural ${targetLanguage.displayName} (${targetLanguage.nativeHint}) for a vertical Shorts clip titled "$clipTitle".
                
                STRICT RULES:
                - Preserve EVERY `index` 1-to-1 and keep each translated caption concise so it fits cleanly on screen in sync with the original audio.
                - Use proper spacing after commas/punctuation.
                - Return STRICT JSON ONLY:
                {
                  "items": [
                    { "index": 0, "text": "Translated caption in ${targetLanguage.displayName}" }
                  ]
                }
                
                CAPTION LINES (index|startSec|endSec|text):
                $indexedLines
            """.trimIndent()

            val rawJson = callJsonWithThinkingFallback(key.apiKey, modelName, prompt)
            val cleaned = rawJson
                .removePrefix("```json")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()
            val startBrace = cleaned.indexOf('{')
            val endBrace = cleaned.lastIndexOf('}')
            val jsonSlice = if (startBrace >= 0 && endBrace > startBrace) {
                cleaned.substring(startBrace, endBrace + 1)
            } else {
                cleaned
            }
            val obj = json.parseToJsonElement(jsonSlice).jsonObject
            val arr = obj["items"]?.jsonArray ?: JsonArray(emptyList())
            val translatedByIdx = HashMap<Int, String>(arr.size)
            for (el in arr) {
                val item = el.jsonObject
                val idx = item["index"]?.jsonPrimitive?.intOrNull ?: continue
                val txt = item["text"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (txt.isNotEmpty()) {
                    translatedByIdx[idx] = txt
                }
            }
            cues.mapIndexed { idx, orig ->
                orig.copy(text = translatedByIdx[idx] ?: orig.text)
            }
        }.map { it.first }
    }

    /**
     * Samples real video frames from preview720pUrl (with matching client HTTP headers) or thumbnail fallback
     * and uses Gemini Vision (`0..1000` `[ymin, xmin, ymax, xmax]` boxes) to accurately locate any facecam
     * (top-left, top-right, bottom-left, bottom-right, or side) and the main 2:3 (or 3:2) gameplay area.
     */
    suspend fun detectFacecamAndGameplay(
        keys: List<GeminiApiKeyEntity>,
        part: FetchedVideoPart,
        isWithFacecam: Boolean = true,
        sampleTimeSec: Double? = null
    ): Result<AutoDetectedClipAreas> = withContext(Dispatchers.IO) {
        if (keys.isEmpty()) {
            return@withContext Result.failure(IllegalStateException("Add a Gemini API key first for Auto-Detect."))
        }

        val (frames, fromVideoStream) = grabDetectionFrames(part, sampleTimeSec)
        if (frames.isEmpty()) {
            return@withContext Result.failure(IllegalStateException("Could not sample frames from video stream."))
        }

        val targetGameplayRatio = if (isWithFacecam) (9f / 11f) else (3f / 2f)
        val ratioLabel = if (isWithFacecam) "9:11" else "3:2"

        executeTextWithAutoFallback(keys) { key, modelName ->
            val prompt = """
                Analyze these 16:9 video frames carefully using normalized integer bounding boxes `[ymin, xmin, ymax, xmax]` on a `0..1000` scale (where `0` is top/left edge and `1000` is bottom/right edge).
                
                TASK:
                1. `facecam_box_2d`: Inspect ALL 4 corners (top-left, top-right, bottom-left, bottom-right) and any side/center webcam overlay or picture-in-picture box containing a real person / streamer facecam. Give the tight outer box `[ymin, xmin, ymax, xmax]` covering the entire facecam panel (including head & shoulders). Set `"hasFacecam": false` ONLY if there is clearly no streamer facecam overlay in the frames.
                2. `gameplay_box_2d`: Locate the primary gameplay / focal action region (`$ratioLabel` framing) capturing the main character, vehicle, HUD crosshair, or focal event WITHOUT overlapping the facecam box.
                
                Return STRICT JSON ONLY:
                {
                  "hasFacecam": true,
                  "facecamPosition": "top-right",
                  "facecam_box_2d": [40, 700, 310, 975],
                  "gameplay_box_2d": [45, 270, 955, 690],
                  "summary": "Facecam top-right • $ratioLabel gameplay centered"
                }
            """.trimIndent()

            val rawJson = callJsonWithInlineImages(
                apiKey = key.apiKey,
                modelName = modelName,
                prompt = prompt,
                frames = frames,
                temperature = 0.1,
                disableThinking = false
            )
            parseAutoDetectedClipAreas(rawJson, targetGameplayRatio, ratioLabel, fromVideoStream)
        }.map { it.first }
    }

    private fun grabDetectionFrames(
        part: FetchedVideoPart,
        sampleTimeSec: Double? = null
    ): Pair<List<Pair<Double, ByteArray>>, Boolean> {
        val frames = mutableListOf<Pair<Double, ByteArray>>()
        val videoUrl = part.preview720pUrl.trim()
        if (videoUrl.startsWith("http", ignoreCase = true) && !videoUrl.contains(".m3u8", ignoreCase = true)) {
            val retriever = MediaMetadataRetriever()
            try {
                val headers = StreamPlaybackHelper.headersForUrl(videoUrl)
                retriever.setDataSource(videoUrl, headers)
                val durSec = part.durationSeconds.coerceAtLeast(12.0)
                val sampleTimes = buildList {
                    if (sampleTimeSec != null && sampleTimeSec in 1.0..(durSec - 1.0)) {
                        add(sampleTimeSec)
                    }
                    add((durSec * 0.18).coerceIn(2.0, durSec - 1.0))
                    add((durSec * 0.52).coerceIn(5.0, durSec - 1.0))
                }.distinctBy { it.toInt() }.take(3)

                for (ts in sampleTimes) {
                    val bmp = retriever.getFrameAtTime((ts * 1_000_000.0).toLong(), MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    if (bmp != null) {
                        frames.add(ts to compressScaledJpeg(bmp))
                        bmp.recycle()
                    }
                }
            } catch (_: Throwable) {
            } finally {
                runCatching { retriever.release() }
            }
        }

        if (frames.isNotEmpty()) {
            return frames to true
        }

        if (part.thumbnailUrl.startsWith("http", ignoreCase = true)) {
            runCatching {
                val req = Request.Builder().url(part.thumbnailUrl).get().build()
                client.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val bytes = resp.body?.bytes()
                        if (bytes != null && bytes.isNotEmpty()) {
                            val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                            if (decoded != null) {
                                frames.add(0.0 to compressScaledJpeg(decoded))
                                decoded.recycle()
                            }
                        }
                    }
                }
            }
        }
        return frames to false
    }

    private fun compressScaledJpeg(bmp: Bitmap): ByteArray {
        val maxSide = 768
        val scale = if (bmp.width > maxSide || bmp.height > maxSide) {
            min(maxSide.toFloat() / bmp.width, maxSide.toFloat() / bmp.height)
        } else 1f
        val target = if (scale < 0.99f) {
            Bitmap.createScaledBitmap(
                bmp,
                (bmp.width * scale).roundToInt().coerceAtLeast(64),
                (bmp.height * scale).roundToInt().coerceAtLeast(64),
                true
            )
        } else bmp

        val out = ByteArrayOutputStream()
        target.compress(Bitmap.CompressFormat.JPEG, 82, out)
        if (target !== bmp) target.recycle()
        return out.toByteArray()
    }

    private fun parseBox2dOrObject(
        root: JsonObject,
        arrayKey: String,
        objKey: String
    ): CropRect? {
        val arr = root[arrayKey]?.jsonArray
        if (arr != null && arr.size >= 4) {
            val raw0 = arr[0].jsonPrimitive.doubleOrNull ?: return null
            val raw1 = arr[1].jsonPrimitive.doubleOrNull ?: return null
            val raw2 = arr[2].jsonPrimitive.doubleOrNull ?: return null
            val raw3 = arr[3].jsonPrimitive.doubleOrNull ?: return null
            val scale = if (maxOf(raw0, raw1, raw2, raw3) > 1.5) 1000f else 1f
            // box_2d is [ymin, xmin, ymax, xmax]
            val t = (raw0.toFloat() / scale).coerceIn(0f, 0.90f)
            val l = (raw1.toFloat() / scale).coerceIn(0f, 0.90f)
            val b = (raw2.toFloat() / scale).coerceIn(t + 0.08f, 1f)
            val r = (raw3.toFloat() / scale).coerceIn(l + 0.08f, 1f)
            return CropRect(left = l, top = t, right = r, bottom = b)
        }
        val boxObj = root[objKey]?.jsonObject ?: return null
        val l = (boxObj["left"]?.jsonPrimitive?.doubleOrNull ?: return null).toFloat().coerceIn(0f, 0.90f)
        val t = (boxObj["top"]?.jsonPrimitive?.doubleOrNull ?: return null).toFloat().coerceIn(0f, 0.90f)
        val r = (boxObj["right"]?.jsonPrimitive?.doubleOrNull ?: return null).toFloat().coerceIn(l + 0.08f, 1f)
        val b = (boxObj["bottom"]?.jsonPrimitive?.doubleOrNull ?: return null).toFloat().coerceIn(t + 0.08f, 1f)
        return CropRect(left = l, top = t, right = r, bottom = b)
    }

    private fun parseAutoDetectedClipAreas(
        rawText: String,
        targetGameplayRatio: Float,
        ratioLabel: String,
        fromVideoStream: Boolean
    ): AutoDetectedClipAreas {
        val cleaned = rawText
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val sIdx = cleaned.indexOf('{')
        val eIdx = cleaned.lastIndexOf('}')
        val slice = if (sIdx >= 0 && eIdx > sIdx) cleaned.substring(sIdx, eIdx + 1) else cleaned
        val obj = json.parseToJsonElement(slice).jsonObject

        val hasFacecam = obj["hasFacecam"]?.jsonPrimitive?.booleanOrNull ?: true
        val parsedFc = parseBox2dOrObject(obj, "facecam_box_2d", "facecamBox")
        val rawFacecam = if (parsedFc != null) {
            val l = (parsedFc.left - 0.008f).coerceIn(0f, 0.90f)
            val t = (parsedFc.top - 0.008f).coerceIn(0f, 0.90f)
            val r = (parsedFc.right + 0.008f).coerceIn(l + 0.08f, 1f)
            val b = (parsedFc.bottom + 0.008f).coerceIn(t + 0.08f, 1f)
            CropRect(left = l, top = t, right = r, bottom = b)
        } else {
            CropRect(left = 0.70f, top = 0.04f, right = 0.97f, bottom = 0.307f)
        }

        val defaultGpFallback = if (targetGameplayRatio < 1f) {
            CropRect(0.27f, 0.045f, 0.69f, 0.955f)
        } else {
            CropRect(0.08f, 0.07f, 0.8056f, 0.93f)
        }
        val parsedGp = parseBox2dOrObject(obj, "gameplay_box_2d", "gameplayBox")
            ?: defaultGpFallback
        val rawGameplay = fitAspectOn16x9Stage(parsedGp, targetRatio = targetGameplayRatio)

        val fcPosLabel = obj["facecamPosition"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val sourceNote = if (fromVideoStream) "video frames" else "thumbnail"
        val baseSummary = obj["summary"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifBlank {
            if (hasFacecam) {
                val where = if (fcPosLabel.isNotBlank()) fcPosLabel else "detected"
                "Facecam ($where) & $ratioLabel gameplay"
            } else {
                "No facecam spotted • $ratioLabel gameplay centered"
            }
        }
        val summary = "$baseSummary ($sourceNote)"

        return AutoDetectedClipAreas(
            hasFacecam = hasFacecam,
            facecamRect = rawFacecam,
            gameplayRect = rawGameplay,
            summary = summary
        )
    }

    /**
     * Adjusts a CropRect so its pixel aspect ratio on a 16:9 container equals [targetRatio]
     * (e.g. 2/3 = 0.6667 for 2:3 vertical gameplay, 1.5 for 3:2 wide),
     * preserving the detected focal center while clamping within 0..1.
     */
    private fun fitAspectOn16x9Stage(raw: CropRect, targetRatio: Float): CropRect {
        val normRatio = targetRatio / (16f / 9f) // 2:3 -> 0.375f, 3:2 -> 0.84375f
        val cx = ((raw.left + raw.right) * 0.5f).coerceIn(0.10f, 0.90f)
        val cy = ((raw.top + raw.bottom) * 0.5f).coerceIn(0.10f, 0.90f)
        val minH = if (targetRatio < 1f) 0.56f else 0.34f
        var h = raw.heightFraction.coerceIn(minH, 0.94f)
        var w = h * normRatio
        if (w > 0.92f) {
            w = 0.92f
            h = (w / normRatio).coerceIn(0.24f, 0.94f)
        }
        val left = (cx - w * 0.5f).coerceIn(0f, (1f - w).coerceAtLeast(0f))
        val top = (cy - h * 0.5f).coerceIn(0f, (1f - h).coerceAtLeast(0f))
        return CropRect(
            left = left,
            top = top,
            right = (left + w).coerceAtMost(1f),
            bottom = (top + h).coerceAtMost(1f)
        )
    }

    suspend fun synthesizeVoiceSegment(
        keys: List<GeminiApiKeyEntity>,
        text: String,
        voiceName: String,
        outputWavFile: File,
        language: RecapLanguage
    ): Result<SynthesizedAudioResult> = withContext(Dispatchers.IO) {
        val geminiAttempt = executeTtsWithAutoFallback(keys) { key, ttsModel ->
            val payload = buildJsonObject {
                put("contents", buildJsonArray {
                    add(buildJsonObject {
                        put("role", "user")
                        put("parts", buildJsonArray {
                            add(buildJsonObject { put("text", text) })
                        })
                    })
                })
                put("generationConfig", buildJsonObject {
                    put("responseModalities", buildJsonArray { add(JsonPrimitive("AUDIO")) })
                    put("speechConfig", buildJsonObject {
                        put("voiceConfig", buildJsonObject {
                            put("prebuiltVoiceConfig", buildJsonObject {
                                put("voiceName", voiceName)
                            })
                        })
                    })
                })
            }

            val req = Request.Builder()
                .url("$BASE_URL/models/$ttsModel:generateContent")
                .addHeader("x-goog-api-key", key.apiKey.trim())
                .post(payload.toString().toRequestBody(jsonMediaType))
                .build()

            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw HttpStatusException(resp.code, extractErrorMessage(body) ?: "TTS HTTP ${resp.code}")
                }
                val root = json.parseToJsonElement(body).jsonObject
                val partObj = root["candidates"]?.jsonArray
                    ?.firstOrNull()?.jsonObject
                    ?.get("content")?.jsonObject
                    ?.get("parts")?.jsonArray
                    ?.firstOrNull { it.jsonObject.containsKey("inlineData") }
                    ?.jsonObject
                    ?: throw IllegalStateException("No audio inlineData returned from Gemini TTS")

                val inlineData = partObj["inlineData"]!!.jsonObject
                val mimeType = inlineData["mimeType"]?.jsonPrimitive?.contentOrNull ?: "audio/L16;rate=24000"
                val base64Data = inlineData["data"]?.jsonPrimitive?.contentOrNull
                    ?: throw IllegalStateException("Empty TTS audio payload")
                val sampleRate = parseSampleRate(mimeType)
                val rawBytes = Base64.decode(base64Data, Base64.DEFAULT)

                if (mimeType.contains("wav", ignoreCase = true) ||
                    (rawBytes.size >= 4 && rawBytes[0] == 'R'.code.toByte() && rawBytes[1] == 'I'.code.toByte())
                ) {
                    outputWavFile.writeBytes(rawBytes)
                } else {
                    writePcmAsWav(rawBytes, outputWavFile, sampleRate = sampleRate)
                }
                val durationMs = estimateWavDurationMs(outputWavFile)
                SynthesizedAudioResult(outputWavFile, durationMs, usedGeminiTts = true, modelUsed = ttsModel)
            }
        }

        if (geminiAttempt.isSuccess) {
            return@withContext Result.success(geminiAttempt.getOrThrow().first)
        }

        runCatching {
            synthesizeWithAndroidTtsFallback(text, outputWavFile, language)
        }
    }

    private suspend fun <T> executeTextWithAutoFallback(
        keys: List<GeminiApiKeyEntity>,
        block: suspend (GeminiApiKeyEntity, String) -> T
    ): Result<Pair<T, String>> {
        if (keys.isEmpty()) {
            return Result.failure(IllegalStateException("No Gemini API key found. Add a free Gemini key first."))
        }
        val activeKeys = orderedAvailableKeys(keys)
        var lastError: Throwable? = null

        for (key in activeKeys) {
            val cleanKey = key.apiKey.trim()
            val discovered = cachedModelsByKey[cleanKey]
                ?: discoverWorkingModels(cleanKey).getOrNull()

            val sticky = stickyTextModelByKey[cleanKey]
            val candidateChain = buildList {
                if (!sticky.isNullOrBlank()) add(sticky)
                if (discovered != null) {
                    addAll(discovered.textFallbackChain)
                } else {
                    addAll(TEXT_MODEL_PRIORITY)
                }
            }.distinct()

            var allModelsRateLimited = true
            for (modelName in candidateChain) {
                try {
                    val value = block(key, modelName)
                    stickyTextModelByKey[cleanKey] = modelName
                    return Result.success(value to modelName)
                } catch (e: HttpStatusException) {
                    lastError = e
                    if (e.code != 429) allModelsRateLimited = false
                    if (e.code in setOf(404, 429, 503, 500, 400)) {
                        stickyTextModelByKey.remove(cleanKey)
                        continue
                    } else {
                        break
                    }
                } catch (e: Throwable) {
                    lastError = e
                    allModelsRateLimited = false
                    stickyTextModelByKey.remove(cleanKey)
                    continue
                }
            }
            if (allModelsRateLimited) {
                keyCooldownUntilMs[cleanKey] = nextUtcMidnightMs()
            }
        }
        return Result.failure(lastError ?: IllegalStateException("All Gemini models and keys failed."))
    }

    private suspend fun <T> executeTtsWithAutoFallback(
        keys: List<GeminiApiKeyEntity>,
        block: suspend (GeminiApiKeyEntity, String) -> T
    ): Result<Pair<T, String>> {
        if (keys.isEmpty()) {
            return Result.failure(IllegalStateException("No Gemini API key found."))
        }
        val activeKeys = orderedAvailableKeys(keys)
        var lastError: Throwable? = null

        for (key in activeKeys) {
            val cleanKey = key.apiKey.trim()
            val discovered = cachedModelsByKey[cleanKey]
                ?: discoverWorkingModels(cleanKey).getOrNull()

            val sticky = stickyTtsModelByKey[cleanKey]
            val candidateChain = buildList {
                if (!sticky.isNullOrBlank()) add(sticky)
                if (discovered != null) {
                    addAll(discovered.ttsFallbackChain)
                } else {
                    addAll(TTS_MODEL_PRIORITY)
                }
            }.distinct()

            for (ttsModel in candidateChain) {
                try {
                    val value = block(key, ttsModel)
                    stickyTtsModelByKey[cleanKey] = ttsModel
                    return Result.success(value to ttsModel)
                } catch (e: HttpStatusException) {
                    lastError = e
                    if (e.code in setOf(404, 429, 503, 500, 400)) {
                        stickyTtsModelByKey.remove(cleanKey)
                        continue
                    } else {
                        break
                    }
                } catch (e: Throwable) {
                    lastError = e
                    stickyTtsModelByKey.remove(cleanKey)
                    continue
                }
            }
        }
        return Result.failure(lastError ?: IllegalStateException("All Gemini TTS models failed."))
    }

    private fun orderedAvailableKeys(keys: List<GeminiApiKeyEntity>): List<GeminiApiKeyEntity> {
        val now = System.currentTimeMillis()
        val ready = keys.filter { (keyCooldownUntilMs[it.apiKey.trim()] ?: 0L) <= now }
            .sortedByDescending { it.isActive }
        return ready.ifEmpty { keys.sortedByDescending { it.isActive } }
    }

    private fun buildOrderedChain(
        available: List<String>,
        priorityList: List<String>,
        filterPredicate: (String) -> Boolean
    ): List<String> {
        val filtered = available.filter(filterPredicate)
        val ordered = mutableListOf<String>()
        for (preferred in priorityList) {
            val matches = filtered.filter {
                it.equals(preferred, ignoreCase = true) || it.startsWith("$preferred-", ignoreCase = true)
            }
            ordered.addAll(matches)
        }
        // Append any newly released Gemini models discovered dynamically from /v1beta/models
        for (item in filtered) {
            if (item !in ordered) ordered.add(item)
        }
        return if (ordered.isNotEmpty()) ordered.distinct() else priorityList
    }

    private fun callJsonWithInlineImages(
        apiKey: String,
        modelName: String,
        prompt: String,
        frames: List<Pair<Double, ByteArray>>,
        temperature: Double = 0.55,
        disableThinking: Boolean = true
    ): String {
        val partsArray = buildJsonArray {
            add(buildJsonObject { put("text", prompt) })
            for ((tsSec, jpegBytes) in frames) {
                add(buildJsonObject { put("text", "Frame at ${tsSec.toInt()}s:") })
                add(buildJsonObject {
                    put("inlineData", buildJsonObject {
                        put("mimeType", "image/jpeg")
                        put("data", Base64.encodeToString(jpegBytes, Base64.NO_WRAP))
                    })
                })
            }
        }
        val payloadWithThinking = buildJsonObject {
            put("contents", buildJsonArray {
                add(buildJsonObject {
                    put("role", "user")
                    put("parts", partsArray)
                })
            })
            put("generationConfig", buildJsonObject {
                put("temperature", temperature)
                put("responseMimeType", "application/json")
                if (disableThinking) {
                    if (modelName.contains("gemini-3", ignoreCase = true)) {
                        put("thinkingConfig", buildJsonObject { put("thinkingLevel", "minimal") })
                    } else if (modelName.contains("2.5-flash", ignoreCase = true)) {
                        put("thinkingConfig", buildJsonObject { put("thinkingBudget", 0) })
                    }
                }
            })
        }

        return try {
            callGenerateContentText(apiKey, modelName, payloadWithThinking)
        } catch (e: HttpStatusException) {
            if (e.code == 400) {
                val simplePayload = buildJsonObject {
                    put("contents", buildJsonArray {
                        add(buildJsonObject {
                            put("role", "user")
                            put("parts", partsArray)
                        })
                    })
                    put("generationConfig", buildJsonObject {
                        put("temperature", temperature)
                        put("responseMimeType", "application/json")
                    })
                }
                callGenerateContentText(apiKey, modelName, simplePayload)
            } else {
                throw e
            }
        }
    }

    private fun callJsonWithThinkingFallback(
        apiKey: String,
        modelName: String,
        prompt: String
    ): String {
        val payloadWithThinking = buildJsonObject {
            put("contents", buildJsonArray {
                add(buildJsonObject {
                    put("role", "user")
                    put("parts", buildJsonArray {
                        add(buildJsonObject { put("text", prompt) })
                    })
                })
            })
            put("generationConfig", buildJsonObject {
                put("temperature", 0.7)
                put("responseMimeType", "application/json")
                if (modelName.contains("gemini-3", ignoreCase = true)) {
                    put("thinkingConfig", buildJsonObject { put("thinkingLevel", "minimal") })
                } else if (modelName.contains("2.5-flash", ignoreCase = true)) {
                    put("thinkingConfig", buildJsonObject { put("thinkingBudget", 0) })
                }
            })
        }

        return try {
            callGenerateContentText(apiKey, modelName, payloadWithThinking)
        } catch (e: HttpStatusException) {
            if (e.code == 400) {
                val simplePayload = buildJsonObject {
                    put("contents", buildJsonArray {
                        add(buildJsonObject {
                            put("role", "user")
                            put("parts", buildJsonArray {
                                add(buildJsonObject { put("text", prompt) })
                            })
                        })
                    })
                    put("generationConfig", buildJsonObject {
                        put("temperature", 0.7)
                        put("responseMimeType", "application/json")
                    })
                }
                callGenerateContentText(apiKey, modelName, simplePayload)
            } else {
                throw e
            }
        }
    }

    private fun callGenerateContentText(
        apiKey: String,
        modelName: String,
        payload: JsonObject
    ): String {
        val req = Request.Builder()
            .url("$BASE_URL/models/$modelName:generateContent")
            .addHeader("x-goog-api-key", apiKey.trim())
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()

        client.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw HttpStatusException(resp.code, extractErrorMessage(body) ?: "HTTP ${resp.code}")
            }
            val root = json.parseToJsonElement(body).jsonObject
            val parts = root["candidates"]?.jsonArray
                ?.firstOrNull()?.jsonObject
                ?.get("content")?.jsonObject
                ?.get("parts")?.jsonArray
                ?: throw IllegalStateException("Empty Gemini response")
            return parts.mapNotNull { it.jsonObject["text"]?.jsonPrimitive?.contentOrNull }
                .joinToString("\n")
                .trim()
        }
    }

    private fun buildScriptPrompt(
        parts: List<FetchedVideoPart>,
        mode: RecapPresetMode,
        language: RecapLanguage,
        targetDuration: TargetDurationMinutes,
        creatorAttributionName: String = ""
    ): String {
        val targetWords = ((targetDuration.seconds * 138) / 60).coerceAtLeast(65)
        val beatCount = (targetDuration.seconds / 4.2).toInt().coerceIn(7, 96)

        val partsContext = parts.joinToString("\n\n") { part ->
            val clippedTranscript = sampleTranscriptBalanced(part.transcriptSummaryText, 14_000)
                .ifBlank { "No subtitle text available. Video title: ${part.title}, Channel: ${part.uploader}, total duration: ${part.durationSeconds.toInt()}s." }
            """
            === PART ${part.partNumber} ===
            Title: ${part.title}
            Creator/Channel: ${part.uploader}
            Duration Seconds: ${part.durationSeconds.toInt()}
            Transcript:
            $clippedTranscript
            """.trimIndent()
        }

        val cleanCreator = creatorAttributionName.trim()
        val attributionNote = if (cleanCreator.isNotBlank()) {
            """
            - CREATOR ATTRIBUTION ENABLED ("$cleanCreator"): Naturally refer to $cleanCreator as the explainer/creator throughout (for example in ${language.displayName}: "In this video, $cleanCreator revealed that..." / "Is video mein $cleanCreator ne bataya ke..."). Keep the storytelling crisp and engaging.
            """.trimIndent()
        } else {
            "- Present the analysis directly as an engaging host without forcing a creator name."
        }

        val modeInstructions = when (mode) {
            RecapPresetMode.JUDGE_JUDY_RECREATE -> """
                MODE: RECREATE JUDGE JUDY CASE RECAP
                - Start with an irresistible 4-second HOOK (curiosity gap, shocking claim, or dramatic conflict).
                - Immediately after the hook, clearly introduce WHO IS THE PLAINTIFF and WHO IS THE DEFENDANT (by name/role and what they are fighting over).
                - Transition into "Here is the case..." (or natural equivalent in ${language.displayName}) and narrate the entire case chronologically with high retention.
                - Pure spoken narration ONLY (zero timestamps, headings, brackets, or stage directions).
                - Ultra-simple, clear, engaging wording that even a 12-15 year old kid understands immediately and stays glued to.
                - CRITICAL VISUAL SYNC: Whenever the Plaintiff speaks/reacts, set speakerRole="PLAINTIFF" and sourceTimestampSec to the timestamp in the transcript where the Plaintiff appears! Whenever the Defendant speaks/reacts, set speakerRole="DEFENDANT" and sourceTimestampSec to the Defendant's timestamp! For Judge/Host moments use "HOST".
            """.trimIndent()

            RecapPresetMode.DRAMA_TO_EXPLAIN -> """
                MODE: DRAMA EPISODE EXPLAINER (THIRD-PERSON NARRATION FROM ACTED DIALOGUES)
                - Full drama episodes contain raw character acting and dialogues WITHOUT a narrator. Your job is to transform those scenes & dialogues into a crystal-clear third-person episode explanation!
                - Open with a dramatic 4-second HOOK teasing the biggest episode twist.
                - Narrate step-by-step in easy, conversational ${language.displayName} so any viewer immediately understands the plot: describe who goes to whom, what they confront each other about, and how each character reacts.
                - Style example (adapt naturally to ${language.displayName}): "In this episode you will see Ahmad go to Noreen's house and ask why she didn't meet him yesterday, to which Noreen replies that guests arrived at home..." / "Is episode mein aap dekhenge ke Ahmad, Noreen ke ghar jata hai aur usse kehta hai tum kal mujhe milne kyun nahi aayi, jis par Noreen kehti hai..."
                - NEVER output script dialogue lines like "Ahmad: Why didn't you come?". ALWAYS convert dialogues into smooth spoken third-person narration!
                - Match sourceTimestampSec to each exact scene/character interaction across the whole episode (beginning, middle twist, climax).
            """.trimIndent()

            RecapPresetMode.STORY_HORROR_RECREATE -> """
                MODE: HORROR & ANIMATED STORY RECREATE (SCARY PUMPKIN / CHARACTER STORYTELLING)
                - Many animated horror/mystery stories switch to direct character dialogues with no narrator. Convert ALL character dialogues and scary events into gripping, continuous third-person narration!
                - Start with a spine-chilling 4-second hook, introduce the protagonist by name, and narrate every creepy encounter vividly in easy ${language.displayName}.
                - Style example (adapt to ${language.displayName}): "Ramesh goes to the village where he sees a mysterious girl standing by the road and asks her..." / "Ramesh gaon jata hai jahan usko ek ajeeb larki nazar aati hai..."
                - Build suspense beat-by-beat, never output raw play-script tags, and align sourceTimestampSec chronologically with each story scene.
            """.trimIndent()

            RecapPresetMode.MOVIE_RECAP -> """
                MODE: MOVIE / STORY RECAP
                - Start with an explosive 4-second hook about the central twist/conflict.
                - Pure spoken narration in ultra-simple, easy wording (12-15yo comprehension level).
                - Convert all character dialogues into smooth third-person narration and match each beat's sourceTimestampSec to the exact moment in the source video(s).
            """.trimIndent()

            RecapPresetMode.DOCUMENTARY_ANALYSIS -> """
                MODE: EXPLAINER / DOCUMENTARY & CREATOR BREAKDOWN
                - Start with a sharp hook question, lay out the key facts, evidence & turning points clearly.
                $attributionNote
                - Simple, accessible, crystal-clear spoken wording that hooks viewers from start to finish.
            """.trimIndent()

            RecapPresetMode.VIRAL_EXPLAINER -> """
                MODE: VIRAL EXPLAINER
                - High-retention storytelling with fast hooks, zero fluff, and simple everyday words.
            """.trimIndent()
        }

        return """
            You are an elite viral video recap scriptwriter and YouTube/Facebook SEO strategist.
            Rewrite and analyze ALL provided YouTube video part(s) into ONE cohesive, continuous recap script plus high-CTR SEO metadata.

            $modeInstructions

            TARGET LANGUAGE: ${language.displayName} (${language.nativeHint})
            TARGET LENGTH: ~${targetDuration.displayDurationText} (~$targetWords total spoken words across ~$beatCount visual beats).
            SCREENSHOT PACING RULES:
            - Never start screenshots at 0s (intro logos) and NEVER use timestamps from the last 12% outro/promo card! Stay between 8% and 88% of each source video's duration.
            - Each visual beat lasts 3.5 to 5.0 seconds max (`maxDisplaySec` <= 5.0).
            - Spread `sourceTimestampSec` forward sequentially through distinct moments (never repeat the same timestamp twice!).
            - Keep `captionText` as the exact 3-6 key spoken words from `narrationText` (never an unrelated summary title).

            SEO METADATA RULES:
            - `seoTitle`: High-CTR viral YouTube/Facebook title (max 72 chars, curiosity gap, strong keywords, in ${language.displayName} or English search-friendly blend).
            - `seoDescription`: Engaging 2-paragraph SEO-optimized description summarizing the twist/case without spoiling the verdict, plus a subscribe/follow call-to-action.
            - `seoTags`: 6 to 10 high-search hashtags starting with # (e.g., #JudgeJudy #CourtroomDrama #ViralRecap).

            SOURCE VIDEO DATA:
            $partsContext

            Return STRICT JSON matching this exact schema (no markdown fences):
            {
              "title": "Short display title",
              "seoTitle": "High-CTR SEO Viral Title Here",
              "seoDescription": "SEO optimized multi-line description for YouTube & Facebook Reels/Videos...",
              "seoTags": ["#ViralRecap", "#CourtDrama", "#TrueStory"],
              "hook": "The opening hook line",
              "plaintiffName": "Name or description of Plaintiff (if applicable, else empty)",
              "defendantName": "Name or description of Defendant (if applicable, else empty)",
              "segments": [
                {
                  "index": 0,
                  "speakerRole": "HOST | PLAINTIFF | DEFENDANT | SCENE",
                  "narrationText": "Pure spoken sentence in ${language.displayName}",
                  "captionText": "Exact spoken words",
                  "sourcePartNumber": 1,
                  "sourceTimestampSec": 12.5,
                  "maxDisplaySec": 4.5
                }
              ]
            }
        """.trimIndent()
    }

    private fun buildCondenserPrompt(
        script: GeneratedRecapScript,
        language: RecapLanguage,
        targetDuration: TargetDurationMinutes
    ): String {
        val targetWords = ((targetDuration.seconds * 138) / 60).coerceAtLeast(65)
        val currentText = script.segments.joinToString("\n") {
            "[${it.speakerRole}|Part${it.sourcePartNumber}@${it.sourceTimestampSec}s] ${it.narrationText}"
        }
        return """
            Condense this narration script cleanly into ~$targetWords spoken words (${targetDuration.displayDurationText}) in ${language.displayName}.
            Keep the opening hook, Plaintiff/Defendant clarity, simple 12-15yo wording, seoTitle, seoDescription, seoTags, and distinct non-outro sourceTimestampSec per beat (<= 5s each).
            Return STRICT JSON with the exact same schema (title, seoTitle, seoDescription, seoTags, hook, plaintiffName, defendantName, segments[]).

            SCRIPT TO CONDENSE:
            $currentText
        """.trimIndent()
    }

    private fun sampleTranscriptBalanced(raw: String, maxChars: Int): String {
        val trimmed = raw.trim()
        if (trimmed.length <= maxChars) return trimmed
        val third = maxChars / 3
        val start = trimmed.take(third)
        val midCenter = trimmed.length / 2
        val midStart = (midCenter - third / 2).coerceAtLeast(third)
        val middle = trimmed.substring(midStart, (midStart + third).coerceAtMost(trimmed.length))
        val end = trimmed.takeLast(maxChars - start.length - middle.length)
        return "$start\n...[middle scene]...\n$middle\n...[ending scene]...\n$end"
    }

    private fun sampleTranscriptAcrossTimeline(part: FetchedVideoPart, maxChars: Int): String {
        val raw = part.transcriptSummaryText.trim()
        if (raw.isBlank()) {
            return "Video title: ${part.title}. Uploader: ${part.uploader}. Duration: ${part.durationSeconds.toInt()}s. No subtitles provided; propose evenly spaced segments with neutral descriptive labels matching the title (do not invent unseen action)."
        }
        if (raw.length <= maxChars) return raw
        val windows = 8
        val sliceSize = (maxChars / windows).coerceAtLeast(380)
        val step = raw.length / windows
        return buildString {
            for (w in 0 until windows) {
                val startIdx = (w * step).coerceIn(0, (raw.length - sliceSize).coerceAtLeast(0))
                val endIdx = (startIdx + sliceSize).coerceAtMost(raw.length)
                appendLine("=== SECTION ${w + 1}/$windows ===")
                appendLine(raw.substring(startIdx, endIdx))
            }
        }
    }

    private fun parseViralMoments(
        rawText: String,
        part: FetchedVideoPart,
        quota: Int
    ): List<ViralMomentCandidate> {
        val cleaned = rawText
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val startBrace = cleaned.indexOf('{')
        val endBrace = cleaned.lastIndexOf('}')
        val jsonSlice = if (startBrace >= 0 && endBrace > startBrace) {
            cleaned.substring(startBrace, endBrace + 1)
        } else {
            cleaned
        }
        val obj = json.parseToJsonElement(jsonSlice).jsonObject
        val arr = obj["moments"]?.jsonArray ?: JsonArray(emptyList())
        val dur = part.durationSeconds.coerceAtLeast(35.0)
        val parsed = arr.mapIndexedNotNull { idx, el ->
            val m = el.jsonObject
            val title = m["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                .ifBlank { "Viral Clip #${idx + 1}" }
            val rawStart = m["startSec"]?.jsonPrimitive?.doubleOrNull ?: (idx * (dur / max(1, quota)))
            val rawEnd = m["endSec"]?.jsonPrimitive?.doubleOrNull ?: (rawStart + 48.0)
            val safeStart = rawStart.coerceIn(2.0, (dur - 22.0).coerceAtLeast(4.0))
            val clipLen = (rawEnd - safeStart).coerceIn(25.0, 58.0)
            val safeEnd = (safeStart + clipLen).coerceAtMost(dur - 1.0)
            if (safeEnd - safeStart < 15.0) return@mapIndexedNotNull null
            ViralMomentCandidate(
                id = "vm_${part.videoId}_${idx}_${safeStart.toInt()}",
                title = title,
                viralReason = m["viralReason"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                hookScore = (m["hookScore"]?.jsonPrimitive?.intOrNull ?: 90).coerceIn(65, 99),
                startSec = safeStart,
                endSec = safeEnd,
                transcriptExcerpt = m["transcriptExcerpt"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                isSelected = idx < 3
            )
        }.toMutableList()

        // Ensure quota is met cleanly across timeline if model returned fewer items
        var fillIdx = parsed.size
        while (parsed.size < quota) {
            val slotFrac = (fillIdx + 0.5) / quota.toDouble()
            val s = (slotFrac * (dur - 52.0)).coerceIn(4.0, (dur - 35.0).coerceAtLeast(5.0))
            val e = (s + 48.0).coerceAtMost(dur - 1.0)
            val excerpt = part.transcriptCues
                .filter { it.startSec in s..e }
                .take(8)
                .joinToString(" ") { it.text }
            parsed.add(
                ViralMomentCandidate(
                    id = "vm_${part.videoId}_fill_${fillIdx}",
                    title = "${part.title.take(28)} • Moment #${fillIdx + 1}",
                    viralReason = "High-energy timeline highlight",
                    hookScore = 86,
                    startSec = s,
                    endSec = e,
                    transcriptExcerpt = excerpt,
                    isSelected = parsed.size < 3
                )
            )
            fillIdx++
        }
        return parsed.sortedBy { it.startSec }
    }

    private fun parseGeneratedScript(
        rawText: String,
        modelUsed: String,
        parts: List<FetchedVideoPart>
    ): GeneratedRecapScript {
        val cleaned = rawText
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val startBrace = cleaned.indexOf('{')
        val endBrace = cleaned.lastIndexOf('}')
        val jsonSlice = if (startBrace >= 0 && endBrace > startBrace) {
            cleaned.substring(startBrace, endBrace + 1)
        } else {
            cleaned
        }
        val obj = json.parseToJsonElement(jsonSlice).jsonObject
        val title = obj["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            .ifBlank { parts.firstOrNull()?.title ?: "Recap Story" }
        val hook = obj["hook"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val plaintiff = obj["plaintiffName"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val defendant = obj["defendantName"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val seoTitle = obj["seoTitle"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            .ifBlank { title.take(72) }
        val seoTags = obj["seoTags"]?.jsonArray
            ?.mapNotNull { it.jsonPrimitive.contentOrNull?.trim() }
            ?.filter { it.isNotBlank() }
            ?.map { if (it.startsWith("#")) it else "#${it.replace(" ", "")}" }
            ?.takeIf { it.isNotEmpty() }
            ?: listOf("#StoryRecap", "#ViralCase", "#Shorts", "#Explained")
        val seoDescription = obj["seoDescription"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            .ifBlank {
                buildString {
                    if (hook.isNotBlank()) appendLine(hook)
                    appendLine()
                    if (plaintiff.isNotBlank() || defendant.isNotBlank()) {
                        appendLine("Case Breakdown: $plaintiff vs $defendant")
                    }
                    appendLine("Watch till the end for the full twist! Like & Subscribe for more daily recaps.")
                }.trim()
            }
        val rawSegments = obj["segments"]?.jsonArray ?: JsonArray(emptyList())

        val parsedSegments = rawSegments.mapIndexedNotNull { idx, element ->
            val seg = element.jsonObject
            val rawNarration = seg["narrationText"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val narration = rawNarration
                .replace(Regex("""([,;!?])([^\s\d"'])"""), "$1 $2")
                .replace(Regex("""\s+"""), " ")
                .trim()
            if (narration.isBlank()) return@mapIndexedNotNull null
            val partNum = (seg["sourcePartNumber"]?.jsonPrimitive?.intOrNull ?: 1)
                .coerceIn(1, max(1, parts.size))
            val partDuration = parts.firstOrNull { it.partNumber == partNum }?.durationSeconds ?: 60.0
            val minStart = if (partDuration > 18.0) 8.0 else 1.5
            val maxEnd = if (partDuration > 45.0) (partDuration * 0.88).coerceAtLeast(minStart + 2.0) else (partDuration - 1.5).coerceAtLeast(minStart + 1.0)
            val safeMin = minStart.coerceAtMost(maxEnd)
            val defaultSpread = safeMin + ((idx.toDouble() / max(1, rawSegments.size)) * (maxEnd - safeMin)).coerceAtLeast(0.0)
            val ts = (seg["sourceTimestampSec"]?.jsonPrimitive?.doubleOrNull ?: defaultSpread)
                .coerceIn(safeMin, maxEnd)
            val rawCap = seg["captionText"]?.jsonPrimitive?.contentOrNull
                ?.replace(Regex("""([,;!?])([^\s\d"'])"""), "$1 $2")
                ?.replace(Regex("""\s+"""), " ")
                ?.trim()
                ?.takeIf { it.isNotBlank() }
                ?: narration.split(" ").take(5).joinToString(" ")

            NarrationSegment(
                index = idx,
                speakerRole = seg["speakerRole"]?.jsonPrimitive?.contentOrNull ?: "NARRATOR",
                narrationText = narration,
                captionText = rawCap,
                sourcePartNumber = partNum,
                sourceTimestampSec = ts,
                maxDisplaySec = (seg["maxDisplaySec"]?.jsonPrimitive?.doubleOrNull ?: 4.5).coerceIn(2.5, 5.0)
            )
        }

        require(parsedSegments.isNotEmpty()) { "Gemini returned empty script segments." }
        return GeneratedRecapScript(
            title = title,
            hook = hook,
            plaintiffName = plaintiff,
            defendantName = defendant,
            seoTitle = seoTitle,
            seoDescription = seoDescription,
            seoTags = seoTags,
            modelUsed = modelUsed,
            segments = parsedSegments
        )
    }

    private suspend fun synthesizeWithAndroidTtsFallback(
        text: String,
        outputWavFile: File,
        language: RecapLanguage
    ): SynthesizedAudioResult = suspendCancellableCoroutine { cont ->
        var tts: TextToSpeech? = null
        val utteranceId = UUID.randomUUID().toString()
        tts = TextToSpeech(context) { status ->
            if (status != TextToSpeech.SUCCESS) {
                tts?.shutdown()
                if (cont.isActive) {
                    cont.resume(writeSilentFallbackWav(outputWavFile, 3000L))
                }
                return@TextToSpeech
            }
            val locale = when (language) {
                RecapLanguage.URDU -> Locale.forLanguageTag("ur-PK")
                RecapLanguage.HINDI -> Locale.forLanguageTag("hi-IN")
                RecapLanguage.SPANISH -> Locale.forLanguageTag("es-ES")
                RecapLanguage.ARABIC -> Locale.forLanguageTag("ar")
                RecapLanguage.FRENCH -> Locale.FRENCH
                else -> Locale.US
            }
            tts?.language = locale
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) {}
                override fun onDone(id: String?) {
                    tts?.shutdown()
                    if (cont.isActive) {
                        val dur = estimateWavDurationMs(outputWavFile).coerceAtLeast(1500L)
                        cont.resume(SynthesizedAudioResult(outputWavFile, dur, usedGeminiTts = false, modelUsed = "android-tts"))
                    }
                }

                @Deprecated("Deprecated in Java")
                override fun onError(id: String?) {
                    tts?.shutdown()
                    if (cont.isActive) {
                        cont.resume(writeSilentFallbackWav(outputWavFile, 3000L))
                    }
                }
            })
            tts?.synthesizeToFile(text, null, outputWavFile, utteranceId)
        }
        cont.invokeOnCancellation { tts?.shutdown() }
    }

    private fun writeSilentFallbackWav(file: File, durationMs: Long): SynthesizedAudioResult {
        val sampleRate = 24000
        val numSamples = ((sampleRate * durationMs) / 1000L).toInt().coerceAtLeast(24000)
        val pcm = ByteArray(numSamples * 2)
        writePcmAsWav(pcm, file, sampleRate)
        return SynthesizedAudioResult(file, durationMs, usedGeminiTts = false, modelUsed = "silent-fallback")
    }

    private fun parseSampleRate(mimeType: String): Int {
        val match = Regex("""rate=(\d+)""").find(mimeType)
        return match?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 24000
    }

    private fun writePcmAsWav(pcmBytes: ByteArray, outputFile: File, sampleRate: Int = 24000) {
        val channels = 1
        val bitsPerSample = 16
        val byteRate = sampleRate * channels * bitsPerSample / 8
        val blockAlign = channels * bitsPerSample / 8
        val dataSize = pcmBytes.size
        val chunkSize = 36 + dataSize

        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(chunkSize)
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16)
            putShort(1.toShort())
            putShort(channels.toShort())
            putInt(sampleRate)
            putInt(byteRate)
            putShort(blockAlign.toShort())
            putShort(bitsPerSample.toShort())
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(dataSize)
        }.array()

        FileOutputStream(outputFile).use { out ->
            out.write(header)
            out.write(pcmBytes)
        }
    }

    private fun estimateWavDurationMs(wavFile: File): Long {
        if (!wavFile.exists() || wavFile.length() <= 44L) return 3000L
        return runCatching {
            val bytes = wavFile.readBytes()
            val bb = ByteBuffer.wrap(bytes, 24, 12).order(ByteOrder.LITTLE_ENDIAN)
            val sampleRate = bb.int.coerceAtLeast(8000)
            bb.int
            val dataLen = (bytes.size - 44).coerceAtLeast(0)
            val numChannels = ByteBuffer.wrap(bytes, 22, 2).order(ByteOrder.LITTLE_ENDIAN).short.toInt().coerceAtLeast(1)
            val bits = ByteBuffer.wrap(bytes, 34, 2).order(ByteOrder.LITTLE_ENDIAN).short.toInt().coerceAtLeast(16)
            val bytesPerSec = sampleRate * numChannels * (bits / 8)
            ((dataLen.toDouble() / bytesPerSec) * 1000.0).toLong().coerceAtLeast(1200L)
        }.getOrDefault(3000L)
    }

    private fun extractErrorMessage(body: String): String? {
        return runCatching {
            val obj = json.parseToJsonElement(body).jsonObject
            obj["error"]?.jsonObject?.get("message")?.jsonPrimitive?.contentOrNull
        }.getOrNull()
    }

    private fun nextUtcMidnightMs(): Long {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            add(Calendar.DAY_OF_YEAR, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 1)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }

    class HttpStatusException(val code: Int, message: String) : Exception("HTTP $code: $message")

    companion object {
        private const val BASE_URL = "https://generativelanguage.googleapis.com/v1beta"

        val TEXT_MODEL_PRIORITY = listOf(
            "gemini-3.8-flash-lite",
            "gemini-3.8-flash",
            "gemini-3.5-flash-lite",
            "gemini-3.5-flash",
            "gemini-flash-lite-latest",
            "gemini-flash-latest",
            "gemini-3-flash-preview",
            "gemini-2.5-flash-lite",
            "gemini-2.5-flash",
            "gemini-2.5-pro"
        )

        val TTS_MODEL_PRIORITY = listOf(
            "gemini-3.8-flash-tts",
            "gemini-3.8-flash-lite-tts",
            "gemini-3.1-flash-tts-preview",
            "gemini-2.5-flash-preview-tts",
            "gemini-2.5-pro-preview-tts"
        )
    }
}
