package io.github.chibisueru.telegramdrive.desktop.background

import io.github.chibisueru.telegramdrive.desktop.AppDirs
import java.io.File
import java.io.RandomAccessFile
import java.net.StandardProtocolFamily
import java.net.UnixDomainSocketAddress
import java.nio.channels.FileLock
import java.nio.channels.ServerSocketChannel
import java.nio.channels.SocketChannel
import kotlin.concurrent.thread

/**
 * One running app per user. The app keeps running with its window closed, so starting it again
 * has to bring that window back rather than start a second copy on the same Telegram session.
 */
object SingleInstance {
    private val dir: File get() = AppDirs.data
    private val address get() = UnixDomainSocketAddress.of(File(dir, "instance.sock").path)
    /** Held until the process ends; kept here so it is never garbage collected, which would release it. */
    private var lock: FileLock? = null

    /**
     * True if this is the only copy running; [onShow] is then called whenever another is started.
     * False if one was already running, which has been asked to show its window.
     */
    fun acquire(onShow: () -> Unit): Boolean {
        val file = runCatching { RandomAccessFile(File(dir, "instance.lock"), "rw") }.getOrNull() ?: return true
        // (An exception means the file system can't lock: better to start than not to.)
        lock = try { file.channel.tryLock() } catch (_: Exception) { return true }
        if (lock == null) {
            file.close()
            askToShow()
            return false
        }
        listen(onShow)
        return true
    }

    private fun askToShow() {
        // The other copy may still be starting up.
        repeat(20) {
            if (runCatching { SocketChannel.open(StandardProtocolFamily.UNIX).use { s -> s.connect(address) } }.isSuccess) return
            Thread.sleep(100)
        }
        System.err.println("Telegram Drive is already running")
    }

    private fun listen(onShow: () -> Unit) {
        val server = runCatching {
            File(dir, "instance.sock").delete() // left over from a crash; the lock says nobody uses it
            ServerSocketChannel.open(StandardProtocolFamily.UNIX).also { it.bind(address) }
        }.getOrNull() ?: return
        thread(isDaemon = true, name = "single-instance") {
            while (true) {
                runCatching { server.accept().close() }.onFailure { return@thread }
                onShow()
            }
        }
    }
}
