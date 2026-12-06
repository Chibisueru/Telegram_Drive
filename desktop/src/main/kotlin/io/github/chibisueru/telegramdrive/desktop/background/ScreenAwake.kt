package io.github.chibisueru.telegramdrive.desktop.background

import com.sun.jna.Library
import com.sun.jna.Native
import io.github.chibisueru.telegramdrive.desktop.AppDirs
import org.freedesktop.dbus.annotations.DBusInterfaceName
import org.freedesktop.dbus.connections.impl.DBusConnection
import org.freedesktop.dbus.connections.impl.DBusConnectionBuilder
import org.freedesktop.dbus.interfaces.DBusInterface
import org.freedesktop.dbus.types.UInt32
import java.util.concurrent.Executors

/**
 * Keeps the screen from dimming, locking or turning off while a video plays.
 *
 * Linux: org.freedesktop.ScreenSaver Inhibit (niri, KDE, GNOME and most others). The desktop drops
 * an inhibit when its D-Bus connection closes, so the connection stays open for the app's lifetime.
 * Windows: SetThreadExecutionState, which belongs to the calling thread, so every call runs on one thread.
 * macOS: a `caffeinate` process tied to this app's process.
 *
 * Holds are counted; the screen may sleep again once every [hold] has been closed.
 * Failures only mean the screen can sleep as before.
 */
object ScreenAwake {
    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "screen-awake").apply { isDaemon = true } }
    private var holds = 0
    private var active: Inhibitor? = null

    /** Keeps the screen on until the returned handle is closed. */
    fun hold(reason: String): AutoCloseable {
        worker.execute {
            if (holds++ == 0) active = runCatching { inhibitor().also { it.start(reason) } }
                .onFailure { System.err.println("Can't keep the screen on: $it") }.getOrNull()
        }
        var closed = false
        return AutoCloseable {
            worker.execute {
                if (closed) return@execute
                closed = true
                if (--holds == 0) { active?.let { runCatching { it.stop() } }; active = null }
            }
        }
    }

    private interface Inhibitor { fun start(reason: String); fun stop() }

    private val linux by lazy { LinuxInhibitor() }
    private fun inhibitor(): Inhibitor = when {
        AppDirs.isWindows -> WindowsInhibitor
        AppDirs.isMac -> MacInhibitor()
        else -> linux
    }

    @DBusInterfaceName("org.freedesktop.ScreenSaver")
    interface ScreenSaver : DBusInterface {
        fun Inhibit(applicationName: String, reason: String): UInt32
        fun UnInhibit(cookie: UInt32)
    }

    private class LinuxInhibitor : Inhibitor {
        private var bus: DBusConnection? = null
        private var cookie: UInt32? = null
        private fun service(): ScreenSaver {
            val b = bus ?: DBusConnectionBuilder.forSessionBus().withShared(false).build().also { bus = it }
            return b.getRemoteObject("org.freedesktop.ScreenSaver", "/org/freedesktop/ScreenSaver", ScreenSaver::class.java)
        }
        override fun start(reason: String) { cookie = service().Inhibit("Telegram Drive", reason) }
        override fun stop() { cookie?.let { service().UnInhibit(it) }; cookie = null }
    }

    private object WindowsInhibitor : Inhibitor {
        @Suppress("FunctionName")
        private interface Kernel32 : Library { fun SetThreadExecutionState(flags: Int): Int }
        private const val ES_CONTINUOUS = 0x80000000.toInt()
        private const val ES_SYSTEM_REQUIRED = 0x00000001
        private const val ES_DISPLAY_REQUIRED = 0x00000002
        private val kernel32 by lazy { Native.load("kernel32", Kernel32::class.java) }
        override fun start(reason: String) {
            kernel32.SetThreadExecutionState(ES_CONTINUOUS or ES_SYSTEM_REQUIRED or ES_DISPLAY_REQUIRED)
        }
        override fun stop() { kernel32.SetThreadExecutionState(ES_CONTINUOUS) }
    }

    private class MacInhibitor : Inhibitor {
        private var process: Process? = null
        override fun start(reason: String) {
            // -w: caffeinate quits by itself if the app dies without stopping it.
            process = ProcessBuilder("caffeinate", "-d", "-i", "-w", ProcessHandle.current().pid().toString()).start()
        }
        override fun stop() { process?.destroy(); process = null }
    }
}
