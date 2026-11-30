package io.github.chibisueru.telegramdrive.desktop.background

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.freedesktop.dbus.DBusPath
import org.freedesktop.dbus.Struct
import org.freedesktop.dbus.Tuple
import org.freedesktop.dbus.annotations.DBusInterfaceName
import org.freedesktop.dbus.annotations.Position
import org.freedesktop.dbus.connections.impl.DBusConnection
import org.freedesktop.dbus.connections.impl.DBusConnectionBuilder
import org.freedesktop.dbus.interfaces.DBus
import org.freedesktop.dbus.interfaces.DBusInterface
import org.freedesktop.dbus.interfaces.Properties
import org.freedesktop.dbus.messages.DBusSignal
import org.freedesktop.dbus.types.UInt32
import org.freedesktop.dbus.types.Variant
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.nio.ByteBuffer
import kotlin.concurrent.thread

private const val WATCHER = "org.kde.StatusNotifierWatcher"
private const val ITEM_PATH = "/StatusNotifierItem"
private const val MENU_PATH = "/MenuBar"

/**
 * Tray icon on Linux desktops, over D-Bus (StatusNotifierItem): what KDE, Quickshell shells,
 * Waybar and GNOME's AppIndicator extension show. Java's own tray icons use the old X11 tray,
 * which Wayland desktops mostly don't have.
 */
class LinuxTray(private val icon: BufferedImage?, private val onOpen: () -> Unit, private val onQuit: () -> Unit) {
    /** Whether the desktop shows the icon; null until that's known. */
    val shown: StateFlow<Boolean?> get() = _shown
    private val _shown = MutableStateFlow<Boolean?>(null)
    @Volatile private var bus: DBusConnection? = null
    @Volatile private var status = ""
    @Volatile private var revision = 1

    fun start() {
        thread(isDaemon = true, name = "tray") {
            try {
                val b = DBusConnectionBuilder.forSessionBus().withShared(false).build()
                bus = b
                b.exportObject(ITEM_PATH, Item())
                b.exportObject(MENU_PATH, Menu())
                // The shell may start after the app, or be restarted.
                b.addSigHandler(DBus.NameOwnerChanged::class.java) { s ->
                    if (s.name == WATCHER) {
                        if (s.newOwner.isNullOrEmpty()) _shown.value = false
                        else thread(isDaemon = true) { register(b) } // not from the bus thread: it waits for a reply
                    }
                }
                register(b)
            } catch (e: Throwable) {
                System.err.println("No tray icon: $e")
                _shown.value = false
            }
        }
    }

    private fun register(b: DBusConnection) {
        _shown.value = runCatching {
            b.getRemoteObject(WATCHER, "/StatusNotifierWatcher", Watcher::class.java).RegisterStatusNotifierItem(b.uniqueName)
        }.isSuccess
    }

    /** The line shown in the icon's tooltip and menu, e.g. "2 transfers in progress". */
    fun setStatus(text: String) {
        if (text == status) return
        status = text
        revision++
        val b = bus ?: return
        runCatching {
            b.sendMessage(StatusNotifierItem.NewToolTip(ITEM_PATH))
            b.sendMessage(DBusMenu.LayoutUpdated(MENU_PATH, UInt32(revision.toLong()), 0))
        }
    }

    fun notify(title: String, text: String) {
        val b = bus ?: return
        thread(isDaemon = true) {
            runCatching {
                b.getRemoteObject("org.freedesktop.Notifications", "/org/freedesktop/Notifications", Notifications::class.java)
                    .Notify("Telegram Drive", UInt32(0), "telegram-drive", title, text, emptyList(), emptyMap(), -1)
            }
        }
    }

    private val pixmaps: List<Pixmap> by lazy { icon?.let { img -> listOf(24, 32, 48, 64).map { pixmap(img, it) } }.orEmpty() }

    private fun pixmap(img: BufferedImage, size: Int): Pixmap {
        val out = BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB)
        out.createGraphics().apply {
            setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
            setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
            // Averaged down first: a single big step would leave jagged edges.
            drawImage(img.getScaledInstance(size, size, java.awt.Image.SCALE_AREA_AVERAGING), 0, 0, null)
            dispose()
        }
        val bytes = ByteBuffer.allocate(size * size * 4) // ARGB, big-endian
        bytes.asIntBuffer().put(out.getRGB(0, 0, size, size, null, 0, size))
        return Pixmap(size, size, bytes.array())
    }

    /** Read-only D-Bus properties. */
    private abstract class ReadOnly : Properties {
        abstract fun values(): Map<String, Variant<*>>
        @Suppress("UNCHECKED_CAST")
        override fun <A : Any?> Get(iface: String, name: String): A =
            (values()[name] ?: throw org.freedesktop.dbus.errors.UnknownProperty("No property $name")) as A
        override fun <A : Any?> Set(iface: String, name: String, value: A) =
            throw org.freedesktop.dbus.errors.PropertyReadOnly("$name is read-only")
        override fun GetAll(iface: String): Map<String, Variant<*>> = values()
    }

    private inner class Item : ReadOnly(), StatusNotifierItem {
        override fun getObjectPath() = ITEM_PATH
        override fun Activate(x: Int, y: Int) = onOpen()
        override fun SecondaryActivate(x: Int, y: Int) = onOpen()
        override fun ContextMenu(x: Int, y: Int) {}
        override fun Scroll(delta: Int, orientation: String) {}
        override fun values(): Map<String, Variant<*>> = mapOf(
            "Category" to Variant("ApplicationStatus"),
            "Id" to Variant("telegram-drive"),
            "Title" to Variant("Telegram Drive"),
            "Status" to Variant("Active"),
            "WindowId" to Variant(0),
            "IconName" to Variant(""),
            "IconPixmap" to Variant(pixmaps, "a(iiay)"),
            "OverlayIconName" to Variant(""),
            "AttentionIconName" to Variant(""),
            "ToolTip" to Variant(ToolTip("", emptyList(), "Telegram Drive", status), "(sa(iiay)ss)"),
            "ItemIsMenu" to Variant(false),
            "Menu" to Variant(DBusPath(MENU_PATH)),
        )
    }

    private inner class Menu : ReadOnly(), DBusMenu {
        override fun getObjectPath() = MENU_PATH
        override fun values(): Map<String, Variant<*>> = mapOf(
            "Version" to Variant(UInt32(3)),
            "TextDirection" to Variant("ltr"),
            "Status" to Variant("normal"),
            "IconThemePath" to Variant(emptyList<String>(), "as"),
        )

        private fun props(id: Int): Map<String, Variant<*>> = when (id) {
            ROOT -> mapOf("children-display" to Variant("submenu"))
            OPEN -> mapOf("label" to Variant("Open Telegram Drive"))
            STATUS -> mapOf("label" to Variant(status.ifEmpty { "No transfers in progress" }), "enabled" to Variant(false))
            SEPARATOR -> mapOf("type" to Variant("separator"))
            QUIT -> mapOf("label" to Variant("Quit"))
            else -> emptyMap()
        }

        private fun node(id: Int, depth: Int): MenuNode = MenuNode(
            id, props(id),
            if (id == ROOT && depth != 0) ENTRIES.map { Variant(node(it, 0), "(ia{sv}av)") } else emptyList(),
        )

        override fun GetLayout(parentId: Int, recursionDepth: Int, propertyNames: List<String>) =
            Layout(UInt32(revision.toLong()), node(parentId, recursionDepth))
        override fun GetGroupProperties(ids: List<Int>, propertyNames: List<String>) =
            ids.ifEmpty { listOf(ROOT) + ENTRIES }.map { MenuProps(it, props(it)) }
        override fun GetProperty(id: Int, name: String): Variant<*> = props(id)[name] ?: Variant("")
        override fun Event(id: Int, eventId: String, data: Variant<*>, timestamp: UInt32) {
            if (eventId == "clicked") when (id) { OPEN -> onOpen(); QUIT -> onQuit() }
        }
        override fun EventGroup(events: List<MenuEvent>): List<Int> {
            events.forEach { Event(it.id, it.eventId, it.data, it.timestamp) }
            return emptyList()
        }
        override fun AboutToShow(id: Int) = false
    }

    private companion object {
        const val ROOT = 0
        const val OPEN = 1
        const val STATUS = 2
        const val SEPARATOR = 3
        const val QUIT = 4
        val ENTRIES = listOf(OPEN, STATUS, SEPARATOR, QUIT)
    }
}

// The D-Bus interfaces; method names are the names on the bus. Public because dbus-java calls them through reflection.

@DBusInterfaceName(WATCHER)
interface Watcher : DBusInterface {
    fun RegisterStatusNotifierItem(service: String)
}

@DBusInterfaceName("org.freedesktop.Notifications")
interface Notifications : DBusInterface {
    fun Notify(
        app: String, replaces: UInt32, icon: String, title: String, text: String,
        actions: @JvmSuppressWildcards List<String>, hints: @JvmSuppressWildcards Map<String, Variant<*>>, timeout: Int,
    ): UInt32
}

@DBusInterfaceName("org.kde.StatusNotifierItem")
interface StatusNotifierItem : DBusInterface {
    fun Activate(x: Int, y: Int)
    fun SecondaryActivate(x: Int, y: Int)
    fun ContextMenu(x: Int, y: Int)
    fun Scroll(delta: Int, orientation: String)
    class NewToolTip(path: String) : DBusSignal(path)
}

@DBusInterfaceName("com.canonical.dbusmenu")
interface DBusMenu : DBusInterface {
    fun GetLayout(parentId: Int, recursionDepth: Int, propertyNames: @JvmSuppressWildcards List<String>): Layout<UInt32, MenuNode>
    fun GetGroupProperties(ids: @JvmSuppressWildcards List<Int>, propertyNames: @JvmSuppressWildcards List<String>): @JvmSuppressWildcards List<MenuProps>
    fun GetProperty(id: Int, name: String): Variant<*>
    fun Event(id: Int, eventId: String, data: Variant<*>, timestamp: UInt32)
    fun EventGroup(events: @JvmSuppressWildcards List<MenuEvent>): @JvmSuppressWildcards List<Int>
    fun AboutToShow(id: Int): Boolean
    class LayoutUpdated(path: String, @JvmField val revision: UInt32, @JvmField val parent: Int) : DBusSignal(path, revision, parent)
}

class Pixmap(
    @field:Position(0) @JvmField val width: Int,
    @field:Position(1) @JvmField val height: Int,
    @field:Position(2) @JvmField val argb: ByteArray,
) : Struct()

class ToolTip(
    @field:Position(0) @JvmField val icon: String,
    @field:Position(1) @JvmField val pixmaps: @JvmSuppressWildcards List<Pixmap>,
    @field:Position(2) @JvmField val title: String,
    @field:Position(3) @JvmField val text: String,
) : Struct()

class MenuNode(
    @field:Position(0) @JvmField val id: Int,
    @field:Position(1) @JvmField val props: @JvmSuppressWildcards Map<String, Variant<*>>,
    @field:Position(2) @JvmField val children: @JvmSuppressWildcards List<Variant<*>>,
) : Struct()

class MenuProps(
    @field:Position(0) @JvmField val id: Int,
    @field:Position(1) @JvmField val props: @JvmSuppressWildcards Map<String, Variant<*>>,
) : Struct()

class MenuEvent(
    @field:Position(0) @JvmField val id: Int,
    @field:Position(1) @JvmField val eventId: String,
    @field:Position(2) @JvmField val data: Variant<*>,
    @field:Position(3) @JvmField val timestamp: UInt32,
) : Struct()

class Layout<A, B>(
    @field:Position(0) @JvmField val revision: A,
    @field:Position(1) @JvmField val layout: B,
) : Tuple()
