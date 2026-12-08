package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// Warm Studio Alabaster & Slate Design System
val StudioAlabaster = Color(0xFFF3EFE6)        // Main app canvas background
val StudioIvoryCard = Color(0xFFFAF7F0)        // Elevated cards & top/bottom surfaces
val StudioSandContainer = Color(0xFFEAE3D5)    // Secondary containers (surfaceVariant / surfaceContainer)
val StudioSubtleSurface = Color(0xFFF6F2E9)    // surfaceContainerLow (nested boxes, unselected cards)
val StudioStoneBorder = Color(0xFFD6CEC0)      // Soft card/chip border (outline)

// Typography Ink Colors
val StudioInk = Color(0xFF1A1E29)              // Deep charcoal slate headings & primary text
val StudioMutedInk = Color(0xFF5A6070)         // Subtitles & helper captions
val StudioSubtleInk = Color(0xFF6F7687)        // Tertiary helper labels

// Brand Accents
val StudioCoral = Color(0xFFE85D2A)            // Primary CTAs, active tabs, selected pills
val StudioCoralContainer = Color(0xFFFCE0D5)
val StudioCoralDark = Color(0xFFB33B10)

val StudioTeal = Color(0xFF0F766E)             // Secondary status badges, toggles, live metrics
val StudioTealContainer = Color(0xFFD2EFEA)

val StudioIndigo = Color(0xFF3F37C9)           // Tertiary export actions, caption designer highlights
val StudioIndigoContainer = Color(0xFFE2E0FA)

// Semantic Colors
val StudioAmber = Color(0xFFD97706)
val StudioAmberContainer = Color(0xFFFEF3C7)
val StudioSuccess = Color(0xFF15803D)
val StudioSuccessContainer = Color(0xFFDCFCE7)
val StudioError = Color(0xFFBA1A1A)
val StudioErrorContainer = Color(0xFFFFDAD6)

// Floating Dark Banner & Logo Badge Slate Gradient
val StudioDarkBannerStart = Color(0xFF1B2432)
val StudioDarkBannerEnd = Color(0xFF283548)

// Backwards-compatible token aliases mapped cleanly to Warm Studio Alabaster & Slate
val SlateCanvas = StudioAlabaster
val SlateSurface = StudioIvoryCard
val SlateSurfaceElevated = StudioSandContainer
val SlateSurfaceBright = Color(0xFFE1D8C7)
val SlateBorder = StudioStoneBorder

val WarmIvory = StudioInk
val MutedSlateText = StudioMutedInk
val SubtleSlateText = StudioSubtleInk

val CoralPrimary = StudioCoral
val CoralContainer = StudioCoralContainer
val OnCoralContainer = StudioCoralDark

val TealSecondary = StudioTeal
val TealContainer = StudioTealContainer
val OnTealContainer = Color(0xFF0A4A42)

val AmberGold = StudioAmber
val AmberContainer = StudioAmberContainer
val OnAmberContainer = Color(0xFF78350F)

val IndigoAccent = StudioIndigo
val IndigoContainer = StudioIndigoContainer

val ErrorRose = StudioError
val ErrorContainer = StudioErrorContainer
val SuccessMint = StudioSuccess
