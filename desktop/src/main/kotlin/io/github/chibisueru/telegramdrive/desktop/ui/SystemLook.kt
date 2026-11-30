package io.github.chibisueru.telegramdrive.desktop.ui

import io.github.chibisueru.telegramdrive.desktop.AppDirs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * The desktop's dark-mode preference and accent color; null where the system doesn't say.
 * [palette]: a complete Material You color scheme the desktop shell generated (e.g. iNiR's,
 * from the wallpaper), keyed like "primary" or "on_surface_variant"; [paletteDark] says whether
 * it was made for dark mode.
 */
data class SystemLook(
    val dark: Boolean? = null,
    val accent: Int? = null,
    val palette: Map<String, Int>? = null,
    val paletteDark: Boolean? = null,
)

/**
 * Reads the system's appearance settings and keeps them current, so "System" theme and the
 * accent color follow the desktop live.
 *
 * - Linux: a Material You palette written by the desktop shell (iNiR / illogical-impulse,
 *   from the wallpaper), else an accent override in GTK 4's gtk.css (matugen, pywal and other
 *   theming tools write one), else the freedesktop settings portal (GNOME, KDE, …), falling back
 *   to gsettings.
 * - macOS: the appearance settings (light/dark and the accent color).
 * - Windows: the registry (light/dark app mode and the accent color).
 */
object SystemLookWatcher {
    private val _look = MutableStateFlow(SystemLook())
    val look: StateFlow<SystemLook> = _look

    fun start(scope: CoroutineScope) {
        scope.launch {
            while (true) {
                refresh()
                delay(5_000)
            }
        }
    }

    suspend fun refresh() {
        val now = withContext(Dispatchers.IO) { runCatching { if (AppDirs.isWindows) readWindows() else if (AppDirs.isMac) readMac() else readLinux() }.getOrDefault(SystemLook()) }
        if (now != _look.value) _look.value = now
    }

    // ---- Linux ----

    private fun portal(key: String): String? = run(
        "gdbus", "call", "--session", "--dest", "org.freedesktop.portal.Desktop",
        "--object-path", "/org/freedesktop/portal/desktop",
        "--method", "org.freedesktop.portal.Settings.ReadOne", "org.freedesktop.appearance", key,
    )

    private fun readLinux(): SystemLook {
        // color-scheme: 0 = no preference, 1 = prefer dark, 2 = prefer light.
        val scheme = portal("color-scheme")?.let { Regex("""uint32 (\d)""").find(it)?.groupValues?.get(1)?.toIntOrNull() }
        var dark: Boolean? = when (scheme) {
            1 -> true
            2 -> false
            else -> null
        }
        if (dark == null) {
            val gnome = run("gsettings", "get", "org.gnome.desktop.interface", "color-scheme")
            dark = when {
                gnome == null -> null
                "dark" in gnome -> true
                "light" in gnome -> false
                else -> run("gsettings", "get", "org.gnome.desktop.interface", "gtk-theme")?.lowercase()?.contains("dark")
            }
        }
        // accent-color: (r, g, b) as 0..1 doubles; values outside 0..1 mean "not set".
        val accent = portal("accent-color")?.let { out ->
            val parts = Regex("""-?\d+(?:\.\d+)?(?:[eE]-?\d+)?""").findAll(out.substringAfter("(<(")).map { it.value.toDouble() }.take(3).toList()
            if (parts.size == 3 && parts.all { it in 0.0..1.0 }) rgb(parts[0], parts[1], parts[2]) else null
        }
        val (palette, paletteDark) = shellPalette() ?: (null to null)
        if (dark == null) dark = paletteDark
        val chosen = palette?.get("primary") ?: gtkAccent() ?: accent
            ?: run("gsettings", "get", "org.gnome.desktop.interface", "accent-color")?.trim('\'', ' ', '\n')?.let(gnomeAccents::get)
        return SystemLook(dark, chosen, palette, paletteDark)
    }

    private val home get() = File(System.getProperty("user.home"))
    /** In a Flatpak the XDG variables point into the app's own folder; the desktop's files are in the real ones. */
    private val flatpak = System.getenv("FLATPAK_ID") != null
    private fun xdg(name: String, fallback: String) =
        System.getenv(name)?.takeIf { it.isNotBlank() && !flatpak }?.let(::File) ?: File(home, fallback)
    private fun configDir() = xdg("XDG_CONFIG_HOME", ".config")
    private fun stateDir() = xdg("XDG_STATE_HOME", ".local/state")

    /** Reads a file only when it changed since the last look (the watcher polls every few seconds). */
    private val cache = HashMap<String, Pair<Long, Any?>>()
    @Suppress("UNCHECKED_CAST")
    private fun <T> cached(f: File, parse: (String) -> T?): T? {
        val stamp = f.lastModified().takeIf { it > 0 && f.isFile } ?: return null
        cache[f.path]?.let { (at, value) -> if (at == stamp) return value as T? }
        val value = runCatching { parse(f.readText()) }.getOrNull()
        cache[f.path] = stamp to value
        return value
    }

    /**
     * iNiR and illogical-impulse (Quickshell) keep the scheme they generate from the wallpaper
     * in colors.json, with the mode it was made for in theme-meta.json.
     */
    private fun shellPalette(): Pair<Map<String, Int>, Boolean>? {
        val dir = File(stateDir(), "quickshell/user/generated")
        val colors = cached(File(dir, "colors.json")) { text ->
            Regex(""""([a-z_]+)"\s*:\s*"#([0-9a-fA-F]{6})"""").findAll(text)
                .associate { it.groupValues[1] to (0xFF000000.toInt() or it.groupValues[2].toInt(16)) }
                .takeIf { "primary" in it && "surface" in it && "on_surface" in it }
        } ?: return null
        val mode = cached(File(dir, "theme-meta.json")) { Regex(""""mode"\s*:\s*"(\w+)"""").find(it)?.groupValues?.get(1) }
        val dark = when (mode) {
            "dark" -> true
            "light" -> false
            else -> luminance(colors.getValue("surface")) < 0.5
        }
        return colors to dark
    }

    /** `--accent-bg-color: #rrggbb;` or `@define-color accent_bg_color #rrggbb;` in ~/.config/gtk-4.0/gtk.css. */
    private fun gtkAccent(): Int? = cached(File(configDir(), "gtk-4.0/gtk.css")) { css ->
        Regex("""(?:--accent-(?:bg-)?color\s*:|@define-color\s+accent_(?:bg_)?color)\s*#([0-9a-fA-F]{6})\b""").find(css)
            ?.groupValues?.get(1)?.toInt(16)?.let { 0xFF000000.toInt() or it }
    }

    private fun luminance(argb: Int): Double =
        (0.2126 * ((argb shr 16) and 0xFF) + 0.7152 * ((argb shr 8) and 0xFF) + 0.0722 * (argb and 0xFF)) / 255

    /** GNOME 47+ named accents. */
    private val gnomeAccents = mapOf(
        "blue" to 0xFF3584E4.toInt(), "teal" to 0xFF2190A4.toInt(), "green" to 0xFF3A944A.toInt(),
        "yellow" to 0xFFC88800.toInt(), "orange" to 0xFFED5B00.toInt(), "red" to 0xFFE62D42.toInt(),
        "pink" to 0xFFD56199.toInt(), "purple" to 0xFF9141AC.toInt(), "slate" to 0xFF6F8396.toInt(),
    )

    private fun rgb(r: Double, g: Double, b: Double): Int =
        (0xFF shl 24) or ((r * 255).toInt().coerceIn(0, 255) shl 16) or ((g * 255).toInt().coerceIn(0, 255) shl 8) or (b * 255).toInt().coerceIn(0, 255)

    // ---- Windows ----

    private fun regDword(key: String, value: String): Long? =
        run("reg", "query", key, "/v", value)?.let { Regex("""0x([0-9a-fA-F]+)""").find(it)?.groupValues?.get(1)?.toLongOrNull(16) }

    private fun readWindows(): SystemLook {
        val light = regDword("""HKCU\Software\Microsoft\Windows\CurrentVersion\Themes\Personalize""", "AppsUseLightTheme")
        // AccentColor is stored as 0xAABBGGRR.
        val abgr = regDword("""HKCU\Software\Microsoft\Windows\DWM""", "AccentColor")
            ?: regDword("""HKCU\Software\Microsoft\Windows\CurrentVersion\Explorer\Accent""", "AccentColorMenu")
        val accent = abgr?.let {
            val r = (it and 0xFF).toInt(); val g = ((it shr 8) and 0xFF).toInt(); val b = ((it shr 16) and 0xFF).toInt()
            (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
        return SystemLook(dark = light?.let { it == 0L }, accent = accent)
    }

    private fun readMac() = SystemLook(
        // The key only exists in dark mode.
        dark = run("defaults", "read", "-g", "AppleInterfaceStyle")?.lowercase() == "dark",
        accent = when (run("defaults", "read", "-g", "AppleAccentColor")) {
            "-1" -> 0xFF8C8C8C
            "0" -> 0xFFFF5257
            "1" -> 0xFFF7821B
            "2" -> 0xFFFFC600
            "3" -> 0xFF62BA46
            "5" -> 0xFFA550A7
            "6" -> 0xFFF74F9E
            else -> 0xFF007AFF // blue, or "multicolor"
        }.toInt(),
    )

    /** Runs a small command and returns its output, or null if it fails or takes too long. */
    private fun run(vararg command: String): String? = runCatching {
        val p = ProcessBuilder(*command).redirectErrorStream(true).start()
        if (!p.waitFor(2, TimeUnit.SECONDS)) { p.destroyForcibly(); return null }
        if (p.exitValue() != 0) return null
        p.inputStream.bufferedReader().readText().trim()
    }.getOrNull()
}
