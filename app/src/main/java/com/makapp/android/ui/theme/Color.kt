package com.makapp.android.ui.theme

import androidx.compose.ui.graphics.Color
import com.makapp.android.core.model.PlatformType

val BgDeepest = Color(0xFF0F0F10)
val BgPage = Color(0xFF141415)
val SurfaceCard = Color(0xFF19191B)
val SurfaceRaised = Color(0xFF232325)
val HairlineBorder = Color(0x14EDEDED)

val TextPrimary = Color(0xFFEDEDED)
val TextSecondary = Color(0xFFA1A1A6)
val TextMuted = Color(0xFF85858B)

val AccentAmber = Color(0xFFE5943C)
val SemanticPositive = Color(0xFF4CC38A)
val SemanticNegative = Color(0xFFE5484D)

val PlatformYouTube = Color(0xFFE5484D)
val PlatformInstagram = Color(0xFFD97757)
val PlatformTikTok = Color(0xFF4CC38A)

fun PlatformType.accentColor(): Color = when (this) {
    PlatformType.YOUTUBE -> PlatformYouTube
    PlatformType.INSTAGRAM -> PlatformInstagram
    PlatformType.TIKTOK -> PlatformTikTok
}
