package com.aistudio.rakanstudio.ui.theme

import androidx.compose.ui.graphics.Color

// Core Obsidian Grid + Amber/Cyan Cinematic Workstation Palette
val ObsidianBg = Color(0xFF0A0C10)
val ObsidianNight = Color(0xFF07090C)
val SurfaceDark = Color(0xFF11141B)
val SurfaceNight2 = Color(0xFF141820)
val SurfaceElevated = Color(0xFF171B24)
val SurfaceNight3 = Color(0xFF1D222D)
val SurfaceHud = Color(0xCC0D1017)
val SurfaceHudSolid = Color(0xE80F1219)
val SurfaceDrawer = Color(0xF511141B)
val SurfaceCardModeTop = Color(0xFF141822)
val SurfaceCardModeBottom = Color(0xFF0E1117)

val GridHairline = Color(0x09FFFFFF)
val BorderWarm = Color(0x18FFFFFF)
val BorderWarmStrong = Color(0x28FFFFFF)
val BorderBrass = Color(0x33FFB000)
val BorderCyan = Color(0x4006B6D4)

val AmberPrimary = Color(0xFFFFB000)
val AmberDim = Color(0xFF3A2A08)
val AmberBorder = Color(0x88FFB000)
val AmberOnPrimary = Color(0xFF140E02)
val BrassGold = Color(0xFFF5B83D)
val BrassDeep = Color(0xFF8A642C)
val CinematicGold = Color(0xFFFFC233)

val CyanPrimary = Color(0xFF06B6D4)
val CyanBright = Color(0xFF22D3EE)
val CyanSurface = Color(0xFF0B252E)

val PaperText = Color(0xFFF3F4F6)
val PaperCream = Color(0xFFF3F4F6)
val PaperSoft = Color(0xFFCBD5E1)
val MistMuted = Color(0xFF94A3B8)
val MistWarm = Color(0xFF64748B)
val InkDark = Color(0xFF0E1117)

val AccentEmerald = Color(0xFF10B981)
val AccentEmeraldBg = Color(0xFF0A241B)
val AccentCoral = Color(0xFFF43F5E)
val AccentCoralBg = Color(0xFF2B1018)
val AccentPurple = Color(0xFFA855F7)
val AccentPurpleBg = Color(0xFF211230)
val AccentTeal = Color(0xFF22D3EE)
val AccentBlue = Color(0xFF3B82F6)
val AccentOlive = Color(0xFF84CC16)
val AccentBlood = Color(0xFFEF4444)
val AccentMoss = Color(0xFF10B981)
val AccentSea = Color(0xFF0E7490)

val AxisX = Color(0xFFEF4444)
val AxisY = Color(0xFF22C55E)
val AxisZ = Color(0xFF3B82F6)

fun parseHexColor(hex: String, fallback: Color = AmberPrimary): Color {
    return try {
        val clean = hex.trim().removePrefix("#")
        val value = clean.toLong(16)
        when (clean.length) {
            6 -> Color(0xFF000000L or value)
            8 -> Color(value)
            else -> fallback
        }
    } catch (_: Exception) {
        fallback
    }
}

fun intColorToCompose(rgb: Int): Color = Color(0xFF000000L or (rgb.toLong() and 0xFFFFFFL))
