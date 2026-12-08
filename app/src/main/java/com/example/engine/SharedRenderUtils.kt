package com.example.engine

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.ForegroundColorSpan
import androidx.core.content.res.ResourcesCompat
import com.example.R
import com.example.domain.model.CaptionAnimationStyle
import com.example.domain.model.CaptionColorTheme
import com.example.domain.model.CaptionFontOption
import com.example.domain.model.CaptionPosition
import com.example.domain.model.CropRect
import java.io.File
import java.io.FileInputStream
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tanh

data class SharedCaptionPhrase(
    val text: String,
    val startFraction: Float,
    val endFraction: Float
)

object SharedRenderUtils {
    const val TARGET_SAMPLE_RATE = 44100

    fun safeClamp(value: Float, minVal: Float, maxVal: Float): Float {
        return if (minVal <= maxVal) {
            value.coerceIn(minVal, maxVal)
        } else {
            (minVal + maxVal) / 2f
        }
    }

    fun cleanPunctuationSpacing(text: String): String {
        return text
            .replace(Regex("""([,;!?])([^\s\d"'])"""), "$1 $2")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    private fun wordTimingWeight(word: String): Float {
        val base = word.replace(Regex("""[^\p{L}\p{N}]"""), "").length.coerceAtLeast(2).toFloat()
        val pauseBonus = when {
            word.endsWith("...") || word.endsWith("!") || word.endsWith("?") || word.endsWith(".") -> 4.5f
            word.endsWith(",") || word.endsWith(";") || word.endsWith(":") -> 2.4f
            else -> 0.8f
        }
        return base + pauseBonus
    }

    fun buildNarrationPhrases(spokenText: String): List<SharedCaptionPhrase> {
        val clean = cleanPunctuationSpacing(spokenText)
        val words = clean.split(Regex("""\s+""")).filter { it.isNotBlank() }
        if (words.isEmpty()) return emptyList()

        val chunks = mutableListOf<String>()
        var idx = 0
        while (idx < words.size) {
            val remaining = words.size - idx
            val takeCount = when {
                remaining <= 4 -> remaining
                remaining == 5 -> 3
                else -> 4
            }
            chunks.add(words.subList(idx, idx + takeCount).joinToString(" "))
            idx += takeCount
        }

        val chunkWeights = chunks.map { chunk ->
            chunk.split(Regex("""\s+""")).sumOf { wordTimingWeight(it).toDouble() }.toFloat().coerceAtLeast(1f)
        }
        val totalWeight = chunkWeights.sum().coerceAtLeast(1f)
        var cursor = 0f
        return chunks.mapIndexed { i, chunk ->
            val frac = chunkWeights[i] / totalWeight
            val end = if (i == chunks.lastIndex) 1f else (cursor + frac).coerceIn(cursor, 1f)
            SharedCaptionPhrase(
                text = chunk,
                startFraction = cursor,
                endFraction = end
            ).also { cursor = end }
        }
    }

    fun loadCaptionTypeface(context: Context, font: CaptionFontOption): Typeface {
        val resId = when (font) {
            CaptionFontOption.LILITA_ONE -> R.font.lilita_one
            CaptionFontOption.LUCKIEST_GUY -> R.font.luckiest_guy
        }
        return ResourcesCompat.getFont(context, resId) ?: Typeface.DEFAULT_BOLD
    }

    private data class CachedCaptionLayouts(
        val fillLayout: StaticLayout,
        val strokeLayout: StaticLayout,
        val maxLineWidth: Float
    )

    private val captionLayoutCache = android.util.LruCache<String, CachedCaptionLayouts>(48)

    fun drawAnimatedCaption(
        canvas: Canvas,
        width: Int,
        height: Int,
        captionText: String,
        localProgress: Float,
        captionStyle: CaptionAnimationStyle,
        captionColorTheme: CaptionColorTheme,
        captionPosition: CaptionPosition,
        captionSizeScale: Float,
        typeface: Typeface
    ) {
        if (captionText.isBlank()) return

        val fadeIn = (localProgress / 0.12f).coerceIn(0f, 1f)
        val fadeOut = ((1f - localProgress) / 0.10f).coerceIn(0f, 1f)
        val opacity = min(fadeIn, fadeOut).coerceIn(0.78f, 1f)

        val isPortrait = width < height
        val rawBase = if (isPortrait) width * 0.066f else min(width, height) * 0.080f
        val sizeScale = captionSizeScale.coerceIn(0.75f, 1.45f)
        val baseSize = rawBase * sizeScale

        val cleanedText = cleanPunctuationSpacing(captionText)
        val displayWords = if (captionStyle == CaptionAnimationStyle.KARAOKE_POP) {
            cleanedText.uppercase()
        } else {
            cleanedText
        }

        val wordRanges = Regex("""\S+""").findAll(displayWords).map { it.range }.toList()
        val activeWordIndex = if (wordRanges.isNotEmpty()) {
            val weights = wordRanges.map { r ->
                wordTimingWeight(displayWords.substring(r.first, r.last + 1))
            }
            val totalWeight = weights.sum().coerceAtLeast(1f)
            val targetWeight = localProgress.coerceIn(0f, 0.999f) * totalWeight
            var acc = 0f
            var found = 0
            for ((idx, w) in weights.withIndex()) {
                acc += w
                if (targetWeight < acc) {
                    found = idx
                    break
                }
            }
            found.coerceIn(0, wordRanges.lastIndex)
        } else {
            0
        }

        val rainbowPalette = intArrayOf(
            Color.rgb(255, 224, 66),   // Gold
            Color.rgb(44, 234, 163),   // Mint
            Color.rgb(56, 189, 248),   // Sky Cyan
            Color.rgb(255, 118, 87)    // Coral
        )
        val activeHighlightColor = if (captionColorTheme == CaptionColorTheme.RAINBOW_MIX) {
            rainbowPalette[activeWordIndex % rainbowPalette.size]
        } else {
            captionColorTheme.highlightArgb
        }

        val maxTextWidth = (width * 0.84f).roundToInt().coerceAtLeast(160)
        val cacheKey = "${displayWords}|$activeWordIndex|${captionColorTheme.name}|${baseSize.roundToInt()}|$maxTextWidth|${typeface.hashCode()}"
        val cached = captionLayoutCache.get(cacheKey) ?: run {
            val styledText = SpannableStringBuilder(displayWords).apply {
                val activeRange = wordRanges.getOrNull(activeWordIndex)
                if (activeRange != null) {
                    setSpan(
                        ForegroundColorSpan(activeHighlightColor),
                        activeRange.first,
                        activeRange.last + 1,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                }
                for (idx in 0 until activeWordIndex) {
                    val r = wordRanges[idx]
                    val spokenTint = if (captionColorTheme == CaptionColorTheme.RAINBOW_MIX) {
                        rainbowPalette[idx % rainbowPalette.size]
                    } else {
                        Color.rgb(235, 245, 255)
                    }
                    setSpan(
                        ForegroundColorSpan(spokenTint),
                        r.first,
                        r.last + 1,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                }
            }

            val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                this.typeface = typeface
                textSize = baseSize
                color = Color.WHITE
                textAlign = Paint.Align.LEFT
            }

            val builtFill = StaticLayout.Builder
                .obtain(styledText, 0, styledText.length, textPaint, maxTextWidth)
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setLineSpacing(0f, 1.10f)
                .build()

            val strokePaint = TextPaint(textPaint).apply {
                style = Paint.Style.STROKE
                strokeWidth = max(3.0f, baseSize * 0.14f)
                color = Color.BLACK
            }
            val builtStroke = StaticLayout.Builder
                .obtain(displayWords, 0, displayWords.length, strokePaint, maxTextWidth)
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setLineSpacing(0f, 1.10f)
                .build()

            var maxLW = 0f
            for (line in 0 until builtFill.lineCount) {
                maxLW = max(maxLW, builtFill.getLineWidth(line))
            }
            CachedCaptionLayouts(builtFill, builtStroke, maxLW).also {
                captionLayoutCache.put(cacheKey, it)
            }
        }

        val layout = cached.fillLayout
        val strokeLayout = cached.strokeLayout
        val maxLineWidth = cached.maxLineWidth
        layout.paint.alpha = (opacity * 255).roundToInt()
        strokeLayout.paint.alpha = (opacity * 250).roundToInt()

        val boxPadX = baseSize * 0.50f
        val boxPadY = baseSize * 0.30f
        val boxW = (maxLineWidth + boxPadX * 2f).coerceAtMost(width - 16f)
        val boxH = (layout.height + boxPadY * 2f).coerceAtMost(height - 24f)

        val slideOffsetY = if (captionStyle == CaptionAnimationStyle.SLIDE_UP_FADE) {
            (1f - fadeIn) * (baseSize * 0.70f)
        } else {
            0f
        }

        val centerX = safeClamp(
            captionPosition.xFraction * width,
            boxW / 2f + 8f,
            width - boxW / 2f - 8f
        )
        val centerY = safeClamp(
            captionPosition.yFraction * height + slideOffsetY,
            boxH / 2f + 16f,
            height - boxH / 2f - 16f
        )

        val bgRect = RectF(
            (centerX - boxW / 2f).coerceAtLeast(6f),
            (centerY - boxH / 2f).coerceAtLeast(6f),
            (centerX + boxW / 2f).coerceAtMost(width - 6f),
            (centerY + boxH / 2f).coerceAtMost(height - 6f)
        )

        val bgAlpha = when (captionStyle) {
            CaptionAnimationStyle.BLACK_FADE_PILL -> (opacity * 224).roundToInt()
            CaptionAnimationStyle.KARAOKE_POP -> (opacity * 234).roundToInt()
            CaptionAnimationStyle.CINEMA_OUTLINE -> (opacity * 175).roundToInt()
            CaptionAnimationStyle.SLIDE_UP_FADE -> (opacity * 218).roundToInt()
        }
        val cornerRadius = baseSize * 0.36f
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                bgRect.left, bgRect.top, bgRect.left, bgRect.bottom,
                intArrayOf(
                    Color.argb((bgAlpha * 0.86f).roundToInt(), 8, 10, 14),
                    Color.argb(bgAlpha, 2, 3, 6),
                    Color.argb((bgAlpha * 0.86f).roundToInt(), 8, 10, 14)
                ),
                null,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRoundRect(bgRect, cornerRadius, cornerRadius, bgPaint)

        canvas.save()
        canvas.translate(centerX - maxTextWidth / 2f, bgRect.top + boxPadY)

        val activeRange = wordRanges.getOrNull(activeWordIndex)
        if (activeRange != null) {
            val lineIdx = layout.getLineForOffset(activeRange.first)
            val hStart = layout.getPrimaryHorizontal(activeRange.first)
            val hEnd = layout.getPrimaryHorizontal((activeRange.last + 1).coerceAtMost(displayWords.length))
            val pillLeft = min(hStart, hEnd) - baseSize * 0.14f
            val pillRight = max(hStart, hEnd) + baseSize * 0.14f
            if (pillRight - pillLeft > 4f) {
                val wordPillRect = RectF(
                    pillLeft,
                    layout.getLineTop(lineIdx).toFloat() + baseSize * 0.04f,
                    pillRight,
                    layout.getLineBottom(lineIdx).toFloat() - baseSize * 0.04f
                )
                val wordPillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = activeHighlightColor
                    alpha = (opacity * 62).roundToInt()
                }
                canvas.drawRoundRect(wordPillRect, baseSize * 0.22f, baseSize * 0.22f, wordPillPaint)
            }
        }

        strokeLayout.draw(canvas)
        layout.draw(canvas)
        canvas.restore()
    }

    fun drawBitmapCenterCrop(
        canvas: Canvas,
        bitmap: Bitmap,
        dest: RectF,
        scaleMultiplier: Float = 1f,
        panFractionX: Float = 0f,
        panFractionY: Float = 0f,
        alpha: Int = 255,
        paint: Paint
    ) {
        if (bitmap.isRecycled || dest.width() <= 0f || dest.height() <= 0f) return
        val bw = bitmap.width.toFloat()
        val bh = bitmap.height.toFloat()
        val baseScale = max(dest.width() / bw, dest.height() / bh) * scaleMultiplier
        val scaledW = bw * baseScale
        val scaledH = bh * baseScale
        val maxShiftX = max(0f, (scaledW - dest.width()) / 2f)
        val maxShiftY = max(0f, (scaledH - dest.height()) / 2f)
        val shiftX = (dest.width() * panFractionX).coerceIn(-maxShiftX, maxShiftX)
        val shiftY = (dest.height() * panFractionY).coerceIn(-maxShiftY, maxShiftY)

        val dx = dest.centerX() - scaledW / 2f + shiftX
        val dy = dest.centerY() - scaledH / 2f + shiftY

        val matrix = Matrix().apply {
            postScale(baseScale, baseScale)
            postTranslate(dx, dy)
        }
        paint.alpha = alpha.coerceIn(0, 255)
        canvas.save()
        canvas.clipRect(dest)
        canvas.drawBitmap(bitmap, matrix, paint)
        canvas.restore()
        paint.alpha = 255
    }

    fun drawBlurredFrame(
        canvas: Canvas,
        source: Bitmap,
        dest: RectF,
        paint: Paint
    ) {
        if (source.isRecycled || dest.width() <= 0f || dest.height() <= 0f) return
        // Downscaling to ~36x36 then drawing upscaled bilinearly creates a crisp Gaussian-like blur in <0.2ms
        val tiny = Bitmap.createScaledBitmap(source, 36, 36, true)
        drawBitmapCenterCrop(canvas, tiny, dest, scaleMultiplier = 1.15f, paint = paint)
        tiny.recycle()
        val scrim = Paint().apply { color = Color.argb(105, 8, 12, 20) }
        canvas.drawRect(dest, scrim)
    }

    fun cropBitmapRegion(source: Bitmap, cropRect: CropRect, recycleSource: Boolean = false): Bitmap {
        val maxX = (source.width - 10).coerceAtLeast(0)
        val maxY = (source.height - 10).coerceAtLeast(0)
        val x = (cropRect.left * source.width).roundToInt().coerceIn(0, maxX)
        val y = (cropRect.top * source.height).roundToInt().coerceIn(0, maxY)
        val maxW = (source.width - x).coerceAtLeast(10)
        val maxH = (source.height - y).coerceAtLeast(10)
        val w = (cropRect.widthFraction * source.width).roundToInt().coerceIn(10, maxW)
        val h = (cropRect.heightFraction * source.height).roundToInt().coerceIn(10, maxH)
        return if (x == 0 && y == 0 && w == source.width && h == source.height) {
            source
        } else {
            val cropped = Bitmap.createBitmap(source, x, y, w, h)
            if (recycleSource && cropped !== source) source.recycle()
            cropped
        }
    }

    fun downloadThumbnailBitmap(url: String?): Bitmap? {
        if (url.isNullOrBlank()) return null
        return runCatching {
            URL(url).openStream().use { BitmapFactory.decodeStream(it) }
        }.getOrNull()
    }

    fun decodeWavToMono44k(wavFile: File): ShortArray {
        val bytes = wavFile.readBytes()
        if (bytes.size <= 44) return ShortArray(TARGET_SAMPLE_RATE * 2)
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)

        var sampleRate = 24000
        var channels = 1
        var bitsPerSample = 16
        var dataStart = 44
        var dataLen = bytes.size - 44

        if (bytes.size >= 12 && bytes[0] == 'R'.code.toByte() && bytes[1] == 'I'.code.toByte()) {
            var pos = 12
            while (pos + 8 <= bytes.size) {
                val chunkId = String(bytes, pos, 4, Charsets.US_ASCII)
                val chunkSize = bb.getInt(pos + 4).coerceAtLeast(0)
                if (chunkId == "fmt " && pos + 8 + 16 <= bytes.size) {
                    channels = bb.getShort(pos + 10).toInt().coerceAtLeast(1)
                    sampleRate = bb.getInt(pos + 12).coerceAtLeast(8000)
                    bitsPerSample = bb.getShort(pos + 22).toInt().coerceAtLeast(16)
                } else if (chunkId == "data") {
                    dataStart = pos + 8
                    dataLen = min(chunkSize, bytes.size - dataStart)
                    break
                }
                pos += 8 + chunkSize + (chunkSize and 1)
            }
        }

        val totalFrames = dataLen / (channels * (bitsPerSample / 8))
        if (totalFrames <= 0) return ShortArray(TARGET_SAMPLE_RATE)

        val monoSource = ShortArray(totalFrames)
        var byteOffset = dataStart
        for (i in 0 until totalFrames) {
            var sum = 0
            for (c in 0 until channels) {
                if (byteOffset + 1 < bytes.size) {
                    sum += bb.getShort(byteOffset).toInt()
                }
                byteOffset += 2
            }
            monoSource[i] = (sum / channels).toShort()
        }

        val resampled = if (sampleRate == TARGET_SAMPLE_RATE) {
            monoSource
        } else {
            resampleMonoPcm(monoSource, sampleRate, TARGET_SAMPLE_RATE)
        }
        return trimLeadingTrailingSilence(resampled)
    }

    fun resampleMonoPcm(monoSource: ShortArray, srcRate: Int, dstRate: Int): ShortArray {
        if (monoSource.isEmpty() || srcRate == dstRate) return monoSource
        val ratio = srcRate.toDouble() / dstRate.toDouble()
        val outLen = (monoSource.size / ratio).roundToInt().coerceAtLeast(1)
        return ShortArray(outLen).also { out ->
            for (i in 0 until outLen) {
                val srcPos = i * ratio
                val idx0 = srcPos.toInt().coerceIn(0, monoSource.lastIndex)
                val idx1 = (idx0 + 1).coerceIn(0, monoSource.lastIndex)
                val frac = (srcPos - idx0).toFloat()
                val v = monoSource[idx0] * (1f - frac) + monoSource[idx1] * frac
                out[i] = v.roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            }
        }
    }

    private fun trimLeadingTrailingSilence(samples: ShortArray): ShortArray {
        if (samples.isEmpty()) return samples
        val threshold = 180
        var firstSpeech = -1
        for (i in samples.indices) {
            if (abs(samples[i].toInt()) >= threshold) {
                firstSpeech = i
                break
            }
        }
        if (firstSpeech == -1) return samples
        var lastSpeech = firstSpeech
        for (i in samples.lastIndex downTo firstSpeech) {
            if (abs(samples[i].toInt()) >= threshold) {
                lastSpeech = i
                break
            }
        }
        val padSamples = (TARGET_SAMPLE_RATE * 0.08).toInt()
        val start = (firstSpeech - padSamples).coerceAtLeast(0)
        val end = (lastSpeech + padSamples).coerceAtMost(samples.lastIndex)
        return if (end - start > TARGET_SAMPLE_RATE / 4) {
            samples.copyOfRange(start, end + 1)
        } else {
            samples
        }
    }

    /**
     * Synthesizes a clean, subtle modern lo-fi/tension pad + gentle pulse for Auto BG Music,
     * mixed quietly beneath boosted 1.2x AI narration without fighting speech clarity.
     */
    fun mixVoiceAndBgAudio(
        voicePcm: ShortArray,
        voiceGain: Float = 1.2f,
        includeAutoBg: Boolean
    ): ShortArray {
        val out = ShortArray(voicePcm.size)
        val chordRoots = doubleArrayOf(110.0, 98.0, 87.31, 98.0) // Am - G - F - G ambient progression
        val samplesPerBar = TARGET_SAMPLE_RATE * 2 // 2s per chord
        for (i in voicePcm.indices) {
            val v = (voicePcm[i] / 32768.0) * voiceGain.toDouble()
            val bg = if (includeAutoBg) {
                val t = i.toDouble() / TARGET_SAMPLE_RATE.toDouble()
                val bar = (i / samplesPerBar) % chordRoots.size
                val root = chordRoots[bar]
                val fifth = root * 1.5
                val sub = sin(2.0 * PI * root * t) * 0.55 +
                    sin(2.0 * PI * fifth * t) * 0.30 +
                    sin(2.0 * PI * (root * 2.0) * t) * 0.15
                val beatPhase = (t * 2.0) % 1.0
                val gentlePulse = (1.0 - beatPhase).coerceIn(0.25, 1.0)
                sub * 0.095 * gentlePulse
            } else {
                0.0
            }
            val mixed = tanh((v + bg) * 0.92) * 32000.0
            out[i] = mixed.roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }

    /**
     * Extracts [startMs..endMs] original audio from source video MP4 as 44.1kHz mono PCM.
     */
    fun extractOriginalAudioPcm44k(
        sourceFile: File,
        startMs: Long,
        endMs: Long
    ): ShortArray {
        val targetDurationMs = (endMs - startMs).coerceAtLeast(1000L)
        val expectedSamples = ((targetDurationMs * TARGET_SAMPLE_RATE) / 1000L).toInt().coerceAtLeast(TARGET_SAMPLE_RATE)
        val extractor = MediaExtractor()
        var decoder: MediaCodec? = null
        try {
            extractor.setDataSource(sourceFile.absolutePath)
            var audioTrackIndex = -1
            var audioFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    audioFormat = fmt
                    break
                }
            }
            if (audioTrackIndex == -1 || audioFormat == null) {
                return ShortArray(expectedSamples)
            }

            extractor.selectTrack(audioTrackIndex)
            extractor.seekTo(startMs * 1000L, MediaExtractor.SEEK_TO_CLOSEST_SYNC)

            val mime = audioFormat.getString(MediaFormat.KEY_MIME)!!
            var srcSampleRate = audioFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var srcChannels = audioFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)

            decoder = MediaCodec.createDecoderByType(mime)
            decoder.configure(audioFormat, null, null, 0)
            decoder.start()

            val collected = ArrayList<Short>(expectedSamples)
            val bufferInfo = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            val endUs = endMs * 1000L
            val startUs = startMs * 1000L

            while (!outputDone) {
                if (!inputDone) {
                    val inIdx = decoder.dequeueInputBuffer(5_000)
                    if (inIdx >= 0) {
                        val inBuf = decoder.getInputBuffer(inIdx)!!
                        val sampleSize = extractor.readSampleData(inBuf, 0)
                        val sampleTimeUs = extractor.sampleTime
                        if (sampleSize < 0 || sampleTimeUs > endUs + 500_000L) {
                            decoder.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            decoder.queueInputBuffer(inIdx, 0, sampleSize, sampleTimeUs, 0)
                            extractor.advance()
                        }
                    }
                }

                val outIdx = decoder.dequeueOutputBuffer(bufferInfo, 5_000)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val newFmt = decoder.outputFormat
                        if (newFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            srcSampleRate = newFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        }
                        if (newFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            srcChannels = newFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                        }
                    }
                    outIdx >= 0 -> {
                        val outBuf = decoder.getOutputBuffer(outIdx)
                        if (outBuf != null && bufferInfo.size > 0 && bufferInfo.presentationTimeUs in startUs..endUs) {
                            outBuf.position(bufferInfo.offset)
                            outBuf.limit(bufferInfo.offset + bufferInfo.size)
                            val shortBuf = outBuf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                            val frameCount = shortBuf.remaining() / srcChannels
                            for (f in 0 until frameCount) {
                                var sum = 0
                                for (c in 0 until srcChannels) {
                                    sum += shortBuf.get().toInt()
                                }
                                collected.add((sum / srcChannels).toShort())
                            }
                        }
                        decoder.releaseOutputBuffer(outIdx, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                }
            }

            if (collected.isEmpty()) return ShortArray(expectedSamples)
            val monoRaw = collected.toShortArray()
            val resampled = resampleMonoPcm(monoRaw, srcSampleRate, TARGET_SAMPLE_RATE)
            return if (resampled.size >= expectedSamples) {
                resampled.copyOfRange(0, expectedSamples)
            } else {
                ShortArray(expectedSamples).also { resampled.copyInto(it, 0) }
            }
        } catch (_: Throwable) {
            return ShortArray(expectedSamples)
        } finally {
            runCatching { decoder?.stop() }
            runCatching { decoder?.release() }
            runCatching { extractor.release() }
        }
    }

    fun saveMp4ToMediaStore(context: Context, mp4File: File, title: String): String? {
        return runCatching {
            val safeName = title.replace(Regex("""[^a-zA-Z0-9_\- ]"""), "").take(40).ifBlank { "RecapCut" }
            val displayName = "${safeName}_${System.currentTimeMillis()}.mp4"
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/RecapCut")
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return null
            resolver.openOutputStream(uri)?.use { out ->
                FileInputStream(mp4File).use { input ->
                    input.copyTo(out)
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.Video.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            }
            uri.toString()
        }.getOrNull()
    }
}
