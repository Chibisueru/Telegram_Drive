package io.github.chibisueru.telegramdrive.ui.theme

import io.github.chibisueru.telegramdrive.shared.ui.ExpressiveTheme
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

// Fallback palette (used when Material You dynamic color is switched off), seed #1F5FBF.
@Composable
fun TgDriveTheme(themeMode: Int, dynamicColor: Boolean, content: @Composable () -> Unit) {
    val dark = when (themeMode) {
        1 -> false
        2 -> true
        else -> isSystemInDarkTheme()
    }
    val context = LocalContext.current
    val scheme = when {
        dynamicColor && dark -> dynamicDarkColorScheme(context)
        dynamicColor -> dynamicLightColorScheme(context)
        dark -> io.github.chibisueru.telegramdrive.shared.ui.HexDarkColors
        else -> io.github.chibisueru.telegramdrive.shared.ui.HexLightColors
    }
    // The app's own dark look has the hex backdrop behind the pages.
    androidx.compose.runtime.CompositionLocalProvider(io.github.chibisueru.telegramdrive.shared.ui.LocalHexBackdrop provides (!dynamicColor && dark)) {
        ExpressiveTheme(scheme, content)
    }
}
