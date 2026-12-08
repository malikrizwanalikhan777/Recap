package com.example.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class AspectFormat(val label: String, val subtitle: String) {
    LANDSCAPE_16_9("16:9 Wide", "YouTube / Landscape"),
    SHORTS_9_16("9:16 Shorts", "Thumbnails + 3:2 Center")
}

@Serializable
enum class CaptionFontOption(val displayName: String, val badge: String) {
    LILITA_ONE("Lilita One", "Bold Punchy"),
    LUCKIEST_GUY("Luckiest Guy", "Comic Impact")
}

@Serializable
enum class CaptionAnimationStyle(val displayName: String, val description: String) {
    BLACK_FADE_PILL("Black Fade Pill", "Soft black fade box + smooth opacity"),
    KARAOKE_POP("Word Pop Highlight", "Active word spotlight + dark fade card"),
    CINEMA_OUTLINE("Cinema Bold Fade", "Crisp black outline on translucent fade"),
    SLIDE_UP_FADE("Slide Up Reveal", "Bottom slide-in with dark fade backdrop")
}

@Serializable
enum class CaptionPresetPosition(val displayName: String, val defaultY: Float) {
    TOP("Top", 0.14f),
    CENTER("Center", 0.50f),
    BOTTOM("Bottom", 0.84f),
    CUSTOM("Custom Drag", 0.84f)
}

@Serializable
data class CaptionPosition(
    val xFraction: Float = 0.50f,
    val yFraction: Float = 0.84f,
    val preset: CaptionPresetPosition = CaptionPresetPosition.BOTTOM
)

@Serializable
data class CropRect(
    val left: Float = 0.08f,
    val top: Float = 0.08f,
    val right: Float = 0.92f,
    val bottom: Float = 0.92f
) {
    val widthFraction: Float get() = (right - left).coerceIn(0.08f, 1f)
    val heightFraction: Float get() = (bottom - top).coerceIn(0.08f, 1f)
}

@Serializable
enum class RenderQuality(val label: String, val shortSide: Int, val longSide: Int, val bitrateMbps: Int) {
    Q_360P("360p Fast", 360, 640, 1_500_000),
    Q_720P("720p HD", 720, 1280, 4_000_000),
    Q_1080P("1080p Full HD", 1080, 1920, 8_000_000)
}

@Serializable
enum class RecapPresetMode(
    val displayName: String,
    val shortBadge: String,
    val description: String
) {
    JUDGE_JUDY_RECREATE(
        displayName = "Recreate Judge Judy",
        shortBadge = "Courtroom Drama",
        description = "Strong hook, clear Plaintiff vs Defendant intro, 'Here is the case...', easy 12-15yo storytelling."
    ),
    DRAMA_TO_EXPLAIN(
        displayName = "Drama to Explain",
        shortBadge = "Episode Narrator",
        description = "Turns full drama episodes & acting dialogues into clear third-person narration in easy words."
    ),
    STORY_HORROR_RECREATE(
        displayName = "Horror & Story Recreate",
        shortBadge = "Storyteller",
        description = "Converts dialogue-heavy horror & animated stories into gripping third-person narrative."
    ),
    MOVIE_RECAP(
        displayName = "Movie / Show Recap",
        shortBadge = "Story Recap",
        description = "Fast-paced chronological storytelling with cliffhanger hook and clear character visual matching."
    ),
    DOCUMENTARY_ANALYSIS(
        displayName = "Explainer / Documentary",
        shortBadge = "Creator Analysis",
        description = "Recreates news & explainer breakdowns (with optional creator attribution like Dhruv Rathee)."
    ),
    VIRAL_EXPLAINER(
        displayName = "Viral Explainer",
        shortBadge = "High Retention",
        description = "Punchy, ultra-simple narration built to keep viewers watching from first second to finale."
    )
}

@Serializable
enum class RecapLanguage(val displayName: String, val nativeHint: String) {
    ENGLISH("English", "Simple & clear English"),
    URDU("Urdu", "اردو میں آسان بیان"),
    ROMAN_URDU("Roman Urdu / Hindi", "Aasan bolchaal style"),
    HINDI("Hindi", "सरल हिंदी में कहानी"),
    SPANISH("Spanish", "Español claro y directo"),
    ARABIC("Arabic", "شرح عربي مبسط"),
    FRENCH("French", "Français simple et captivant")
}

@Serializable
enum class MotionEffectMode(val displayName: String, val description: String) {
    AUTO_MIX("Auto Mix", "Zoom In, Zoom Out & Pan"),
    ZOOM_IN("Zoom In", "Smooth dramatic push-in"),
    ZOOM_OUT("Zoom Out", "Smooth pull-back reveal"),
    PAN_SWEEP("Pan Sweep", "Smooth left & right pan")
}

@Serializable
enum class TransitionEffectMode(val displayName: String, val description: String) {
    AUTO_MIX("Auto Mix", "Dissolve, Slide & Flash Cut"),
    CROSS_DISSOLVE("Crossfade", "Smooth cinematic blend"),
    SLIDE_WIPE("Slide Wipe", "Dynamic push-in transition"),
    ZOOM_FLASH("Zoom Flash", "Punchy viral flash cut")
}

@Serializable
enum class CaptionColorTheme(val displayName: String, val highlightArgb: Int) {
    VIBRANT_GOLD("Gold Pop", 0xFFFFE042.toInt()),
    NEON_MINT("Neon Mint", 0xFF2CEAA3.toInt()),
    CORAL_FIRE("Coral Pop", 0xFFFF6B4A.toInt()),
    RAINBOW_MIX("Multi Mix", 0xFF38BDF8.toInt())
}

@Serializable
enum class TargetDurationMinutes(val seconds: Int, val label: String) {
    THIRTY_SEC(30, "30 Sec"),
    ONE_MIN(60, "1 Min"),
    TWO(120, "2 Min"),
    THREE(180, "3 Min"),
    FIVE(300, "5 Min"),
    SEVEN(420, "7 Min (Max)");

    val displayDurationText: String
        get() = if (seconds < 60) "$seconds seconds" else "${seconds / 60} minute(s)"
}

enum class VoiceGender(val label: String) {
    MALE("Male"),
    FEMALE("Female")
}

data class GeminiVoiceOption(
    val apiName: String,
    val displayName: String,
    val gender: VoiceGender,
    val tone: String,
    val description: String
)

object GeminiVoiceCatalog {
    val allVoices: List<GeminiVoiceOption> = listOf(
        GeminiVoiceOption(
            apiName = "Charon",
            displayName = "Charon",
            gender = VoiceGender.MALE,
            tone = "Informative & Deep",
            description = "Authoritative storyteller ideal for courtroom cases & explainers"
        ),
        GeminiVoiceOption(
            apiName = "Puck",
            displayName = "Puck",
            gender = VoiceGender.MALE,
            tone = "Upbeat & Energetic",
            description = "Lively pacing great for viral hooks & movie recaps"
        ),
        GeminiVoiceOption(
            apiName = "Fenrir",
            displayName = "Fenrir",
            gender = VoiceGender.MALE,
            tone = "Dramatic & Bold",
            description = "High-energy voice that punches dramatic twists"
        ),
        GeminiVoiceOption(
            apiName = "Orus",
            displayName = "Orus",
            gender = VoiceGender.MALE,
            tone = "Firm & Crisp",
            description = "Clear documentary narrator with steady authority"
        ),
        GeminiVoiceOption(
            apiName = "Aoede",
            displayName = "Aoede",
            gender = VoiceGender.FEMALE,
            tone = "Warm & Expressive",
            description = "Natural conversational storyteller with high retention"
        ),
        GeminiVoiceOption(
            apiName = "Kore",
            displayName = "Kore",
            gender = VoiceGender.FEMALE,
            tone = "Firm & Clear",
            description = "Sharp, articulate delivery for legal & mystery breakdowns"
        ),
        GeminiVoiceOption(
            apiName = "Leda",
            displayName = "Leda",
            gender = VoiceGender.FEMALE,
            tone = "Youthful & Engaging",
            description = "Friendly, easy-to-follow tone for younger & broad audiences"
        ),
        GeminiVoiceOption(
            apiName = "Zephyr",
            displayName = "Zephyr",
            gender = VoiceGender.FEMALE,
            tone = "Bright & Smooth",
            description = "Fast, clean narration built for Shorts and recaps"
        )
    )
}

@Serializable
data class VideoPartInput(
    val id: String,
    val partNumber: Int,
    val url: String = ""
)

@Serializable
data class TranscriptCue(
    val startSec: Double,
    val endSec: Double,
    val text: String
)

@Serializable
data class FetchedVideoPart(
    val partNumber: Int,
    val originalUrl: String,
    val videoId: String,
    val title: String,
    val uploader: String,
    val durationSeconds: Double,
    val thumbnailUrl: String,
    val preview720pUrl: String,
    val transcriptCues: List<TranscriptCue> = emptyList(),
    val transcriptSummaryText: String = "",
    val hasSubtitles: Boolean = false
)

@Serializable
data class NarrationSegment(
    val index: Int,
    val speakerRole: String = "NARRATOR", // HOST, PLAINTIFF, DEFENDANT, WITNESS, SCENE
    val narrationText: String,
    val captionText: String,
    val sourcePartNumber: Int = 1,
    val sourceTimestampSec: Double = 8.0,
    val maxDisplaySec: Double = 5.0
)

@Serializable
data class GeneratedRecapScript(
    val title: String,
    val hook: String,
    val plaintiffName: String = "",
    val defendantName: String = "",
    val seoTitle: String = "",
    val seoDescription: String = "",
    val seoTags: List<String> = emptyList(),
    val modelUsed: String = "",
    val segments: List<NarrationSegment> = emptyList()
)

@Serializable
data class RenderJobRequest(
    val projectId: String,
    val parts: List<FetchedVideoPart>,
    val aspectFormat: AspectFormat,
    val cropRect: CropRect,
    val captionFont: CaptionFontOption,
    val captionStyle: CaptionAnimationStyle,
    val captionPosition: CaptionPosition,
    val captionSizeScale: Float = 1.0f,
    val captionColorTheme: CaptionColorTheme = CaptionColorTheme.RAINBOW_MIX,
    val motionEffect: MotionEffectMode = MotionEffectMode.AUTO_MIX,
    val transitionEffect: TransitionEffectMode = TransitionEffectMode.AUTO_MIX,
    val selectedVoice: String,
    val presetMode: RecapPresetMode,
    val creatorAttributionName: String = "",
    val language: RecapLanguage,
    val targetDuration: TargetDurationMinutes,
    val renderQuality: RenderQuality,
    val runInBackground: Boolean,
    val customScript: GeneratedRecapScript? = null
)

sealed interface RenderProgressState {
    data object Idle : RenderProgressState
    data class Running(
        val stepTitle: String,
        val detail: String,
        val progressPercent: Int,
        val stepIndex: Int,
        val totalSteps: Int = 6,
        val generatedScript: GeneratedRecapScript? = null
    ) : RenderProgressState

    data class Completed(
        val projectId: String,
        val title: String,
        val outputFilePath: String,
        val mediaStoreUri: String?,
        val durationSec: Double,
        val seoTitle: String = "",
        val seoDescription: String = "",
        val seoTags: String = "",
        val script: GeneratedRecapScript
    ) : RenderProgressState

    data class Failed(
        val message: String,
        val needsApiKey: Boolean = false
    ) : RenderProgressState

    data object Cancelled : RenderProgressState
}

@Serializable
enum class ClipMode(val displayName: String, val subtitle: String) {
    WITHOUT_FACECAM("Without Facecam", "3:2 Center + AI Voiceover (Orig. Audio Muted)"),
    WITH_FACECAM("With Facecam", "9:5 Facecam + 9:11 Gameplay (Orig. Audio + Captions)")
}

@Serializable
enum class ClipBackgroundMode(val displayName: String) {
    BLUR("Blur Video"),
    SOLID_COLOR("Solid Color"),
    SCREENSHOT_THUMBNAIL("Video Thumbnail")
}

@Serializable
enum class FacecamPlacement(val displayName: String) {
    TOP("Facecam Top"),
    BOTTOM("Facecam Bottom")
}

@Serializable
enum class CampaignPipelineType(val displayName: String) {
    YT_CLIPPING("YT Clipping Shorts"),
    RECAP_STUDIO("Recap Studio")
}

@Serializable
data class ViralMomentCandidate(
    val id: String,
    val title: String,
    val viralReason: String = "",
    val hookScore: Int = 88,
    val startSec: Double,
    val endSec: Double,
    val transcriptExcerpt: String = "",
    val isSelected: Boolean = true
) {
    val durationSec: Double get() = (endSec - startSec).coerceIn(10.0, 60.0)
}

@Serializable
data class ClipBatchRequest(
    val batchId: String,
    val part: FetchedVideoPart,
    val clipMode: ClipMode,
    val clips: List<ViralMomentCandidate>,
    val gameplayCropRect: CropRect,
    val facecamCropRect: CropRect,
    val facecamPlacement: FacecamPlacement = FacecamPlacement.TOP,
    val backgroundMode: ClipBackgroundMode = ClipBackgroundMode.BLUR,
    val backgroundColorArgb: Int = 0xFF10141C.toInt(),
    val captionFont: CaptionFontOption = CaptionFontOption.LILITA_ONE,
    val captionStyle: CaptionAnimationStyle = CaptionAnimationStyle.KARAOKE_POP,
    val captionPosition: CaptionPosition = CaptionPosition(),
    val captionSizeScale: Float = 1.0f,
    val captionColorTheme: CaptionColorTheme = CaptionColorTheme.RAINBOW_MIX,
    val language: RecapLanguage = RecapLanguage.ENGLISH,
    val selectedVoice: String = "Charon",
    val autoBgMusic: Boolean = true,
    val renderQuality: RenderQuality = RenderQuality.Q_720P,
    val runInBackground: Boolean = true
)

