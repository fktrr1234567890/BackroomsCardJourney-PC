package com.backrooms.cardjourney

import net.java.games.input.Controller
import net.java.games.input.ControllerEnvironment
import net.java.games.input.Event
import javax.swing.SwingUtilities
import java.io.File
import java.nio.file.Files
import kotlin.math.abs

/** 真实手柄自动检测与热插拔；只依赖 Java 8 / JInput，不拦截系统鼠标键盘。 */
class GamepadManager(private val callback: (GamepadAction) -> Unit) : Thread("gamepad-poll") {
    enum class GamepadAction { CONFIRM, BACK, PLAY_CARD, END_TURN, TARGET_NEXT, TARGET_PREV, MENU, TUTORIAL, PAGE_NEXT, PAGE_PREV, FOCUS_NEXT, FOCUS_PREV }
    @Volatile private var running = true
    @Volatile private var controller: Controller? = null
    @Volatile var deviceName: String = ""
        private set

    override fun run() {
        while (running) {
            val pad = findController()
            controller = pad
            deviceName = pad?.name ?: ""
            if (pad == null) { sleep(1500); continue }
            val event = Event()
            while (running && pad.poll()) {
                var hasEvent = pad.eventQueue.getNextEvent(event)
                while (hasEvent) {
                    val component = event.component
                    val value = event.value
                    if (!component.isAnalog && value > 0.55f) dispatch(mapButton(component.identifier.name))
                    hasEvent = pad.eventQueue.getNextEvent(event)
                }
                var lastX = 0f
            var lastY = 0f
            val x = axis(pad, "x")
                val y = axis(pad, "y")
                if (abs(x) > 0.65f && abs(lastX) <= 0.65f) dispatch(if (x > 0) GamepadAction.FOCUS_NEXT else GamepadAction.FOCUS_PREV)
                if (abs(y) > 0.65f && abs(lastY) <= 0.65f) dispatch(if (y > 0) GamepadAction.FOCUS_NEXT else GamepadAction.FOCUS_PREV)
                lastX = x; lastY = y
                sleep(24)
            }
            controller = null
            deviceName = ""
            sleep(1000)
        }
    }

    private fun dispatch(action: GamepadAction?) {
        if (action != null) SwingUtilities.invokeLater { callback(action) }
    }

    private fun mapButton(id: String): GamepadAction? = when (id) {
        "0" -> GamepadAction.CONFIRM
        "1" -> GamepadAction.BACK
        "2" -> GamepadAction.PLAY_CARD
        "3" -> GamepadAction.END_TURN
        "4" -> GamepadAction.TARGET_PREV
        "5" -> GamepadAction.TARGET_NEXT
        "6" -> GamepadAction.PAGE_PREV
        "7" -> GamepadAction.PAGE_NEXT
        "9" -> GamepadAction.MENU
        "8" -> GamepadAction.TUTORIAL
        else -> null
    }

    private fun axis(pad: Controller, axisName: String): Float {
        for (c in pad.components) {
            if (!c.isAnalog) continue
            val id = c.identifier.name.lowercase()
            if (id == axisName || id == "${axisName} axis") return c.pollData
        }
        return 0f
    }

    private fun findController(): Controller? {
        prepareNativePath()
        return try {
            val env = ControllerEnvironment.getDefaultEnvironment()
            env.controllers.firstOrNull { it.type != Controller.Type.KEYBOARD && it.type != Controller.Type.MOUSE }
        } catch (e: Throwable) { null }
    }

    companion object {
        @Volatile private var prepared = false

        /** Java 8/11 的类加载器会缓存原生搜索路径；直接改属性不够，需要同步刷新缓存。 */
        private fun refreshNativePath(dir: String) {
            try {
                val unsafeField = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe")
                unsafeField.isAccessible = true
                val unsafe = unsafeField.get(null)
                val baseMethod = unsafe.javaClass.getMethod("staticFieldBase", java.lang.reflect.Field::class.java)
                val offsetMethod = unsafe.javaClass.getMethod("staticFieldOffset", java.lang.reflect.Field::class.java)
                val getMethod = unsafe.javaClass.getMethod("getObject", Any::class.java, Long::class.javaPrimitiveType)
                val putMethod = unsafe.javaClass.getMethod("putObject", Any::class.java, Long::class.javaPrimitiveType, Any::class.java)
                for (fieldName in listOf("usr_paths", "sys_paths")) {
                    val field = ClassLoader::class.java.getDeclaredField(fieldName)
                    val base = baseMethod.invoke(unsafe, field)
                    val offset = offsetMethod.invoke(unsafe, field) as Long
                    val old = getMethod.invoke(unsafe, base, offset) as? Array<String> ?: continue
                    if (dir !in old) putMethod.invoke(unsafe, base, offset, (listOf(dir) + old).toTypedArray())
                }
            } catch (e: Throwable) {
                // 新版 JDK 无该缓存字段；Windows 7/JRE8 和启动脚本均可正常加载
            }
        }

        /** 必须在 Swing/JInput 首次加载原生库前调用：把手柄库解到临时目录并加入加载路径。 */
        @JvmStatic fun prepareNativePath() {
            if (prepared) return
            synchronized(this) {
                if (prepared) return
                val os = System.getProperty("os.name", "").lowercase()
                val names = when {
                    os.contains("win") -> listOf("jinput-dx8_64.dll", "jinput-raw_64.dll")
                    os.contains("mac") -> listOf("libjinput-osx.jnilib")
                    else -> listOf("libjinput-linux64.so")
                }
                try {
                    val dir = Files.createTempDirectory("bcj-jinput").toFile()
                    dir.deleteOnExit()
                    for (name in names) {
                        val stream = GamepadManager::class.java.getResourceAsStream("/$name") ?: continue
                        val target = File(dir, name)
                        stream.use { input -> target.outputStream().use { input.copyTo(it) } }
                        target.deleteOnExit()
                    }
                    val old = System.getProperty("java.library.path", "")
                    System.setProperty("java.library.path", dir.absolutePath + File.pathSeparator + old)
                    refreshNativePath(dir.absolutePath)
                } catch (e: Throwable) {
                    // 没有手柄或解包失败时仍可正常用鼠标键盘游玩
                }
                prepared = true
            }
        }
    }

    fun shutdown() { running = false }
}
