package com.backrooms.cardjourney

import java.awt.AlphaComposite
import java.awt.BorderLayout
import java.awt.Color
import java.awt.Component
import java.awt.Dimension
import java.awt.FlowLayout
import java.awt.Font
import java.awt.GridBagConstraints
import java.awt.GridBagLayout
import java.awt.GridLayout
import java.awt.Insets
import java.awt.Point
import java.awt.Toolkit
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Properties
import javax.swing.BorderFactory
import javax.swing.Box
import javax.swing.BoxLayout
import javax.swing.JButton
import javax.swing.JFrame
import javax.swing.JLabel
import javax.swing.JOptionPane
import javax.swing.JPanel
import javax.swing.JScrollPane
import javax.swing.JSlider
import javax.swing.JTextField
import javax.swing.SwingConstants
import javax.swing.Timer
import javax.swing.border.EmptyBorder

internal const val APP_VERSION = "1.0.0"
private const val ADMIN_TAP_COUNT = 7

private data class AdminMonster(val name: String, val hp: Int, val atk: Int, val skill: String)

private val C_BG = Color(0x0D, 0x0D, 0x0D)
private val C_PANEL = Color(0x1B, 0x1B, 0x1B)
private val C_PANEL2 = Color(0x26, 0x26, 0x26)
private val C_ACCENT = Color(0xE8, 0xC5, 0x47)
private val C_TEXT = Color(0xED, 0xED, 0xED)
private val C_DIM = Color(0x8F, 0x8F, 0x8F)
private val C_RED = Color(0xE0, 0x52, 0x52)
private val C_PURPLE = Color(0xB0, 0x6B, 0xE0)
private val C_BLUE = Color(0x5A, 0xA8, 0xE0)
private val C_GREEN = Color(0x66, 0xBB, 0x6A)

/**
 * 桌面版主窗口。全部界面用 Swing 手写，游戏规则完全复用 GameEngine（纯 Kotlin，无平台依赖）。
 */
class MainWindow : JFrame("后室卡牌之旅 v$APP_VERSION") {

    internal val engine = GameEngine()
    private val music = MusicPlayer()
    private val stage = StagePanel()
    private val screens = JPanel(BorderLayout())

    private var screen = "menu"
    private var musicVol = 70
    private var soundVol = 80
    internal var dimLevel = 0
    private var currentTheme = -1
    /** 动画总开关：按钮弹动、怪物晃动、受伤吼叫都受它控制 */
    internal var animationOn = true
    /** 界面语言：zh / en */
    internal var language = "zh"
    /** 渲染分辨率百分比 */
    internal var resolutionScale = 100
    /** 电脑屏幕模式：windowed / fullscreen / borderless */
    internal var screenMode = "windowed"
    /** 性能倾向：省电 / 均衡 / 画质 */
    internal var powerMode = "均衡"

    private var adminGate = false
    internal var adminActive = false
    private var versionTaps = 0
    private var overDialogShown = false
    private var gameView: GameView? = null

    private val saveFile = File(System.getProperty("user.home"), ".backrooms_cardjourney/save.properties")
    private val adminConfigFile = File(System.getProperty("user.home"), ".backrooms_cardjourney/admin.properties")
    private val settings = Properties()

    init {
        setAppIcon()
    }

    private val flicker = Timer(500) {
        if (screen == "game") stage.repaint()
    }

    private val hoveredButtons = mutableSetOf<JButton>()
    private val hoverPulse = Timer(85) {
        if (!animationOn) return@Timer
        for (b in hoveredButtons) {
            val base = (b.getClientProperty("baseFont") as? Font) ?: b.font
            val size = base.size + if ((System.currentTimeMillis() / 85) % 2 == 0L) 1 else 0
            b.font = base.deriveFont(base.style, size.toFloat())
            b.repaint()
        }
    }
    private val gamepad = GamepadManager(::handleGamepad)
    private var tutorialTabs: javax.swing.JTabbedPane? = null
    internal val gamepadName: String get() = gamepad.deviceName

    private fun clickBounce(b: JButton) {
        if (!animationOn) return
        val original = b.font
        b.font = original.deriveFont(original.style, original.size + 2f)
        javax.swing.Timer(90) { b.font = original }.apply { isRepeats = false; start() }
    }

    private fun hoverButton(b: JButton) {
        if (animationOn) {
            b.putClientProperty("baseFont", b.font)
            hoveredButtons.add(b)
        }
    }

    private fun unhoverButton(b: JButton) {
        hoveredButtons.remove(b)
        (b.getClientProperty("baseFont") as? Font)?.let { b.font = it }
    }

    init {
        defaultCloseOperation = EXIT_ON_CLOSE
        loadSettings()
        stage.add(screens, BorderLayout.CENTER)
        screens.isOpaque = false
        contentPane = stage
        preferredSize = Dimension(1120, 780)
        minimumSize = Dimension(900, 620)
        pack()
        setLocationRelativeTo(null)
        flicker.start()
        hoverPulse.start()
        gamepad.isDaemon = true
        gamepad.start()

        // ESC 直接回主菜单，和 Android 版的返回键行为对齐
        val esc = javax.swing.KeyStroke.getKeyStroke("ESCAPE")
        rootPane.registerKeyboardAction(
            {
                when (screen) {
                    "game" -> gameView?.openMenuOverlay()
                    "settings" -> if (engine.currentChar != null) showGame() else showMainMenu()
                    else -> showMainMenu()
                }
            }, esc, javax.swing.JComponent.WHEN_IN_FOCUSED_WINDOW
        )

        showMainMenu()
    }

    override fun dispose() {
        music.stop()
        flicker.stop()
        hoverPulse.stop()
        gamepad.shutdown()
        super.dispose()
    }

    // ---------- 背景面板 ----------

    private class StagePanel : JPanel(BorderLayout()) {
        val renderer = CorridorRenderer()
        var showScene = false
        var dim = 0

        init {
            isOpaque = true
        }

        override fun paintComponent(g: java.awt.Graphics) {
            val g2 = g.create() as java.awt.Graphics2D
            if (!showScene) {
                g2.color = C_BG
                g2.fillRect(0, 0, width, height)
            } else {
                renderer.draw(g2, width.toDouble(), height.toDouble())
                if (dim > 0) {
                    g2.composite = AlphaComposite.getInstance(AlphaComposite.SRC_OVER, dim / 100f)
                    g2.color = Color.BLACK
                    g2.fillRect(0, 0, width, height)
                    g2.composite = AlphaComposite.SrcOver
                }
            }
            g2.dispose()
        }
    }

    // ---------- 通用控件 ----------

    private fun label(text: String, size: Int, color: Color = C_TEXT, bold: Boolean = false): JLabel {
        val l = JLabel(text)
        l.foreground = color
        l.font = Font("Microsoft YaHei", if (bold) Font.BOLD else Font.PLAIN, size)
        return l
    }

    private fun button(text: String, bg: Color = C_ACCENT, fg: Color = Color.BLACK, onClick: () -> Unit): JButton {
        val b = JButton(text)
        b.isOpaque = true
        b.background = bg
        b.foreground = fg
        b.font = Font("Microsoft YaHei", Font.BOLD, 13)
        b.isFocusPainted = false
        b.margin = Insets(6, 10, 6, 10)
        b.addActionListener {
            clickBounce(b)
            if (soundVol > 0) SoundFx.click()
            onClick()
        }
        b.addMouseListener(object : java.awt.event.MouseAdapter() {
            override fun mouseEntered(e: java.awt.event.MouseEvent) {
                hoverButton(b)
                if (soundVol > 0) SoundFx.hover()
                b.border = BorderFactory.createLineBorder(C_ACCENT, 2)
            }
            override fun mouseExited(e: java.awt.event.MouseEvent) {
                unhoverButton(b)
                b.border = BorderFactory.createEmptyBorder(2, 2, 2, 2)
            }
        })
        b.border = BorderFactory.createEmptyBorder(2, 2, 2, 2)
        return b
    }

    private fun chip(text: String, color: Color): JLabel {
        val l = label(text, 12, Color.WHITE, true)
        l.isOpaque = true
        l.background = color
        l.horizontalAlignment = SwingConstants.CENTER
        l.border = EmptyBorder(5, 6, 5, 6)
        return l
    }

    private fun panel(color: Color, opaque: Boolean = true): JPanel {
        val p = JPanel()
        p.isOpaque = opaque
        if (opaque) p.background = color
        return p
    }

    /** Swing 的面板背景不支持半透明，这里自己画一层带 alpha 的底色，让走廊背景透出来 */
    private class GlassPanel(private val fill: Color) : JPanel() {
        init {
            isOpaque = false
        }

        override fun paintComponent(g: java.awt.Graphics) {
            val g2 = g.create()
            g2.color = fill
            g2.fillRect(0, 0, width, height)
            g2.dispose()
            super.paintComponent(g)
        }
    }

    private fun card(fill: Color, borderColor: Color = Color(0x33, 0x33, 0x33)): JPanel {
        val p = GlassPanel(fill)
        p.border = BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(borderColor, 1),
            EmptyBorder(8, 8, 8, 8)
        )
        return p
    }

    /** 下拉选择：返回选中的下标，取消返回 -1 */
    private fun pick(title: String, message: String, items: Array<String>): Int {
        if (items.isEmpty()) return -1
        val selected = JOptionPane.showInputDialog(
            this, L10n.text(language, message), L10n.text(language, title), JOptionPane.PLAIN_MESSAGE, null,
            items.map { L10n.text(language, it) }.toTypedArray(), L10n.text(language, items[0])
        ) as? String
        return items.indexOfFirst { L10n.text(language, it) == selected }
    }

    private fun spacer(h: Int): Component = Box.createRigidArea(Dimension(1, h))

    private fun setScreen(name: String, panel: javax.swing.JComponent, scene: Boolean) {
        screen = name
        screens.removeAll()
        screens.add(panel, BorderLayout.CENTER)
        stage.showScene = scene
        stage.dim = if (scene) dimLevel else 0
        if (!scene) {
            music.stop()
            currentTheme = -1
        }
        screens.revalidate()
        screens.repaint()
        stage.repaint()
    }

    private fun info(title: String, message: String) {
        JOptionPane.showMessageDialog(this, L10n.text(language, message), L10n.text(language, title), JOptionPane.PLAIN_MESSAGE)
    }

    private fun choose(title: String, message: String, options: Array<String>): Int =
        JOptionPane.showOptionDialog(
            this, L10n.text(language, message), L10n.text(language, title), JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE,
            null, options.map { L10n.text(language, it) }.toTypedArray(), L10n.text(language, options.firstOrNull() ?: "")
        )

    // ---------- 设置与存档 ----------

    private fun loadSettings() {
        val p = java.util.prefs.Preferences.userNodeForPackage(MainWindow::class.java)
        musicVol = p.getInt("musicVol", 70)
        soundVol = p.getInt("soundVol", 80)
        dimLevel = p.getInt("dimLevel", 0)
        animationOn = p.getBoolean("animationOn", true)
        language = p.get("language", "zh")
        resolutionScale = p.getInt("resolutionScale", 100)
        screenMode = p.get("screenMode", "windowed")
        powerMode = p.get("powerMode", "均衡")
        SoundFx.volume = soundVol
        applyScreenMode(screenMode)
    }

    private fun saveSettings() {
        val p = java.util.prefs.Preferences.userNodeForPackage(MainWindow::class.java)
        p.putInt("musicVol", musicVol)
        p.putInt("soundVol", soundVol)
        p.putInt("dimLevel", dimLevel)
        p.putBoolean("animationOn", animationOn)
        p.put("language", language)
        p.putInt("resolutionScale", resolutionScale)
        p.put("screenMode", screenMode)
        p.put("powerMode", powerMode)
    }

    /** 电脑屏幕模式：全屏窗口=最大化且无边框；全屏=独占；窗口=普通 */
    private fun applyScreenMode(mode: String) {
        if (!isDisplayable) return
        when (mode) {
            "fullscreen" -> {
                graphicsConfiguration?.device?.fullScreenWindow = this
            }
            "borderless" -> {
                graphicsConfiguration?.device?.fullScreenWindow = null
                extendedState = JFrame.MAXIMIZED_BOTH
            }
            else -> {
                graphicsConfiguration?.device?.fullScreenWindow = null
                extendedState = JFrame.NORMAL
                setSize(1120, 780)
                setLocationRelativeTo(null)
            }
        }
    }

    internal fun toggleFullscreen() {
        screenMode = if (screenMode == "fullscreen") "windowed" else "fullscreen"
        applyScreenMode(screenMode)
        saveSettings()
    }

    private fun loadSave(): Properties? {
        if (!saveFile.isFile) return null
        return try { Properties().apply { saveFile.inputStream().use { load(it) } } }
        catch (e: Exception) { null }
    }

    private fun writeSaveAtomic(p: Properties) {
        saveFile.parentFile?.mkdirs()
        val tmp = File(saveFile.parentFile, saveFile.name + ".tmp")
        tmp.outputStream().use { p.store(it, "Backrooms Card Journey v$APP_VERSION") }
        if (saveFile.exists()) {
            try { Files.copy(saveFile.toPath(), File(saveFile.parentFile, saveFile.name + ".bak").toPath(), StandardCopyOption.REPLACE_EXISTING) }
            catch (e: Exception) { }
        }
        try { Files.move(tmp.toPath(), saveFile.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE) }
        catch (e: Exception) { Files.move(tmp.toPath(), saveFile.toPath(), StandardCopyOption.REPLACE_EXISTING) }
    }

    private fun saveGame() {
        if (engine.gameOver || engine.pendingNpc != null || engine.activeEvent != null) return
        val p = loadSave() ?: Properties()
        p["version"] = APP_VERSION
        p["data"] = engine.exportSave()
        p["saved_at"] = System.currentTimeMillis().toString()
        try { writeSaveAtomic(p) }
        catch (e: Exception) { info("存档失败", e.message ?: "无法写入存档文件") }
    }

    private fun continueGame() {
        val p = loadSave()
        if (p == null) { info("继续游戏", "还没有存档"); return }
        val blob = p.getProperty("data")
        var ok = if (!blob.isNullOrBlank()) engine.restoreSave(blob) else restoreLegacySave(p)
        if (!ok) {
            val backup = File(saveFile.parentFile, saveFile.name + ".bak")
            if (backup.exists()) {
                val bp = java.util.Properties()
                backup.inputStream().use { bp.load(it) }
                val backupBlob = bp.getProperty("data")
                if (!backupBlob.isNullOrBlank()) {
                    ok = engine.restoreSave(backupBlob)
                }
            }
        }
        if (!ok) { info("继续游戏", "存档损坏或版本不兼容"); return }
        overDialogShown = false
        showGame()
    }

    /** 0.9.x 属性存档迁移：读取旧字段，再映射到 1.0 牌组与三槽装备。 */
    private fun restoreLegacySave(p: Properties): Boolean {
        return try {
            val charId = p.getProperty("charId", "0").toIntOrNull() ?: 0
            engine.currentChar = engine.characters.find { it.id == charId } ?: engine.characters[0]
            engine.levelIndex = p.getProperty("level", "0").toIntOrNull() ?: 0
            engine.coins = p.getProperty("coins", "12").toIntOrNull() ?: 12
            engine.score = p.getProperty("score", "0").toIntOrNull() ?: 0
            engine.infiniteMode = p.getProperty("infinite", "false").toBoolean()
            engine.completed = p.getProperty("completed", "0").toIntOrNull() ?: 0
            engine.maxHp = p.getProperty("maxHp", "100").toIntOrNull() ?: 100
            engine.hp = (p.getProperty("hp", engine.maxHp.toString()).toIntOrNull() ?: engine.maxHp).coerceIn(1, engine.maxHp)
            engine.sanity = (p.getProperty("sanity", "100").toIntOrNull() ?: 100).coerceIn(1, 100)
            engine.turn = p.getProperty("turn", "0").toIntOrNull() ?: 0
            engine.ap = p.getProperty("ap", "3").toIntOrNull() ?: 3
            engine.shield = p.getProperty("shield", "0").toIntOrNull() ?: 0
            engine.progress = p.getProperty("progress", "0").toIntOrNull() ?: 0
            engine.target = p.getProperty("target", "0").toIntOrNull() ?: 0
            engine.prologue = p.getProperty("prologue", "false").toBoolean()
            engine.cleared = false; engine.gameOver = false; engine.finishedAll = false; engine.isSpecial = false
            engine.activeEvent = null; engine.pendingNpc = null; engine.message = "旧存档已迁移"
            engine.monsters.clear()
            p.getProperty("mon", "").orEmpty().split("|").forEach { rec ->
                val f = rec.split(",")
                if (f.size >= 5) engine.monsters.add(Monster(f[0], f[1].toIntOrNull() ?: return@forEach, f[2].toIntOrNull() ?: 1, f[3].toIntOrNull() ?: 1, f[4]))
            }
            engine.hand.clear()
            p.getProperty("hand", "").orEmpty().split("|").forEach { id -> id.toIntOrNull()?.let { CardLibrary.byId(it) }?.let { engine.hand.add(it) } }
            engine.deck.clear(); engine.deck.addAll(CardLibrary.startingDeck()); engine.deck.addAll(engine.hand)
            engine.drawPile.clear(); engine.discardPile.clear(); engine.exhaustPile.clear()
            engine.inventory.clear()
            p.getProperty("inv", "").orEmpty().split("|").forEach { id -> id.toIntOrNull()?.let { ItemLibrary.byId(it) }?.let { engine.inventory.add(it) } }
            engine.equipment.clear()
            p.getProperty("equip", "").orEmpty().split("|").forEach { id -> id.toIntOrNull()?.let { EquipmentLibrary.byId(it) }?.let { if (engine.equipment.none { old -> old.slot == it.slot }) engine.equipment.add(it) } }
            engine.encountersRemaining = engine.stage.encounterQuota
            if (engine.monsters.isEmpty() && engine.encountersRemaining > 0) engine.spawnWave()
            if (engine.hand.isEmpty()) engine.drawCards(GameEngine.DRAW_PER_TURN)
            true
        } catch (e: Exception) { false }
    }

    private fun hasSave(): Boolean = loadSave() != null

    private fun handleGamepad(action: GamepadManager.GamepadAction) {
        if (screen == "game") { gameView?.handleGamepad(action); return }
        when (action) {
            GamepadManager.GamepadAction.CONFIRM -> when (screen) { "menu" -> beginGameFlow(); "char" -> engine.characters.firstOrNull()?.let { engine.newGame(it); showGame() } }
            GamepadManager.GamepadAction.PAGE_NEXT -> tutorialTabs?.let { it.selectedIndex = (it.selectedIndex + 1).coerceAtMost(it.tabCount - 1) }
            GamepadManager.GamepadAction.PAGE_PREV -> tutorialTabs?.let { it.selectedIndex = (it.selectedIndex - 1).coerceAtLeast(0) }
            GamepadManager.GamepadAction.MENU, GamepadManager.GamepadAction.BACK -> if (screen != "menu") showMainMenu()
            GamepadManager.GamepadAction.TUTORIAL -> showTutorial()
            else -> Unit
        }
    }

    // ---------- 音乐 ----------

    private fun syncMusic(force: Boolean = false) {
        if (screen != "game" || musicVol <= 0) {
            music.stop()
            currentTheme = -1
            return
        }
        val s = engine.stage
        if (force || currentTheme != s.theme || !music.isPlaying()) {
            currentTheme = s.theme
            music.start(BgmThemes.forStage(if (engine.infiniteMode) 1000 + engine.score else engine.levelIndex, s.theme), musicVol)
        }
    }

    // ---------- 主菜单 ----------

    /** 窗口与应用图标：走廊 + 发光门 + 手绘卡牌 */
    private fun setAppIcon() {
        try {
            val url = javaClass.classLoader.getResource("icon.png") ?: return
            val img = javax.imageio.ImageIO.read(url)
            setIconImage(img)
        } catch (e: Exception) {
            // 图标缺失不影响运行
        }
    }

    private fun showMainMenu() {
        stage.showScene = true
        stage.renderer.setScene(0, 0)
        val en = language == "en"
        val wrap = panel(C_BG, false)
        wrap.layout = BorderLayout(26, 0)
        wrap.border = EmptyBorder(38, 52, 22, 40)

        // 左侧：标题 + 主菜单按钮
        val root = panel(C_BG, false)
        root.layout = BoxLayout(root, BoxLayout.Y_AXIS)
        val title = label(if (en) "Backrooms Card Journey" else "后室卡牌之旅", if (en) 36 else 46, C_ACCENT, true)
        title.alignmentX = Component.LEFT_ALIGNMENT
        root.add(title)
        val sub = label("BACKROOMS CARD JOURNEY  ·  v$APP_VERSION  ·  前室 + 30 层 + 无限", 12, Color(0xA8, 0xA8, 0xA8))
        sub.alignmentX = Component.LEFT_ALIGNMENT
        root.add(sub)
        root.add(spacer(30))

        fun menuItem(text: String, onClick: () -> Unit) {
            val b = JButton(text)
            b.font = Font("Microsoft YaHei", Font.BOLD, 18)
            b.foreground = C_TEXT
            b.background = Color(0x14, 0x14, 0x14, 220)
            b.isOpaque = true
            b.isFocusPainted = false
            b.border = BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(C_ACCENT, 1, true),
                EmptyBorder(8, 18, 8, 18)
            )
            b.horizontalAlignment = SwingConstants.LEFT
            b.cursor = java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR)
            b.addActionListener { clickBounce(b); if (soundVol > 0) SoundFx.click(); onClick() }
            b.addMouseListener(object : java.awt.event.MouseAdapter() {
                override fun mouseEntered(e: java.awt.event.MouseEvent) {
                    hoverButton(b)
                    if (soundVol > 0) SoundFx.hover()
                    b.background = Color(0x26, 0x22, 0x16)
                }
                override fun mouseExited(e: java.awt.event.MouseEvent) {
                    unhoverButton(b)
                    b.background = Color(0x14, 0x14, 0x14, 220)
                }
            })
            b.alignmentX = Component.LEFT_ALIGNMENT
            b.maximumSize = Dimension(380, 54)
            b.preferredSize = Dimension(380, 54)
            root.add(b)
            root.add(spacer(12))
        }

        menuItem(if (en) "Start · Prologue" else "开始 · 前室教学") { beginGameFlow() }
        menuItem(if (en) "Continue" else "继续") { continueGame() }
        menuItem(if (en) "Minigame · Memory Hall" else "小游戏 · 记忆回廊") { showMinigame() }
        menuItem(if (en) "Options" else "选项") { showSettings() }
        menuItem(if (en) "Tutorial · 6 pages" else "教程 · 6 页") { showTutorial() }
        menuItem(if (en) "Update News" else "更新公告") { showAnnouncement() }
        menuItem(if (en) "Exit" else "退出") { dispose() }

        root.add(Box.createVerticalGlue())
        val ver = label("版本 v$APP_VERSION  ·  正式版", 11, Color(0x88, 0x88, 0x88))
        ver.alignmentX = Component.LEFT_ALIGNMENT
        root.add(ver)
        wrap.add(root, BorderLayout.WEST)

        // 右侧：公告 + 小游戏入口 + 仓库下载二维码
        val side = GlassPanel(Color(0x08, 0x08, 0x08, 210))
        side.layout = BoxLayout(side, BoxLayout.Y_AXIS)
        side.border = EmptyBorder(18, 20, 18, 20)
        side.preferredSize = Dimension(330, 640)
        side.maximumSize = Dimension(330, 2000)

        val annTitle = label("更新公告 · v$APP_VERSION", 16, C_ACCENT, true)
        annTitle.alignmentX = Component.LEFT_ALIGNMENT
        side.add(annTitle)
        side.add(spacer(8))
        val ann = label("""<html><div style='width:280px'>
<b>1.0.0 正式版。</b><br><br>
· 30 层主线、4 个首领与无限模式<br>
· 240 张分层费用卡牌与抽弃牌组<br>
· 统一伤害管线、遭遇配额与撤离点<br>
· 生命 / 理智 / 金币跨层保留<br>
· 三槽装备、首领遗物与回收<br>
· 三选一事件、意图提示与战斗 HUD<br>
· 原子存档、旧档迁移与管理员口令外置<br>
· 双端同步、完整教程与手柄支持<br>
</div></html>""", 12, Color(0xD8, 0xD8, 0xD8))
        ann.alignmentX = Component.LEFT_ALIGNMENT
        side.add(ann)
        side.add(spacer(12))

        val mini = JButton("玩一局 · 记忆回廊")
        mini.font = Font("Microsoft YaHei", Font.BOLD, 14)
        mini.background = Color(0x2A, 0x22, 0x10)
        mini.foreground = C_ACCENT
        mini.isOpaque = true
        mini.isFocusPainted = false
        mini.alignmentX = Component.LEFT_ALIGNMENT
        mini.maximumSize = Dimension(280, 42)
        mini.preferredSize = Dimension(280, 42)
        mini.addActionListener { if (soundVol > 0) SoundFx.click(); showMinigame() }
        side.add(mini)
        side.add(spacer(14))

        val qrTitle = label("扫码下载 · GitHub Releases", 12, C_TEXT, true)
        qrTitle.alignmentX = Component.LEFT_ALIGNMENT
        side.add(qrTitle)
        side.add(spacer(6))
        val qr = try {
            val url = javaClass.classLoader.getResource("qr_repo.png")
            if (url != null) {
                val img = javax.imageio.ImageIO.read(url)
                JLabel(javax.swing.ImageIcon(img.getScaledInstance(150, 150, java.awt.Image.SCALE_SMOOTH)))
            } else label("二维码资源缺失", 11, C_DIM)
        } catch (e: Exception) { label("二维码资源缺失", 11, C_DIM) }
        qr.alignmentX = Component.LEFT_ALIGNMENT
        side.add(qr)
        side.add(spacer(6))
        val qrHint = label("github.com/fktrr1234567890/BackroomsCardJourney-PC/releases", 9, C_DIM)
        qrHint.alignmentX = Component.LEFT_ALIGNMENT
        side.add(qrHint)
        side.add(Box.createVerticalGlue())

        wrap.add(side, BorderLayout.CENTER)
        setScreen("menu", wrap, true)
    }

    /** 更新公告独立窗口，方便从主菜单随时回看 */
    private fun showAnnouncement() {
        val dlg = javax.swing.JDialog(this, "更新公告 v$APP_VERSION", true)
        val area = javax.swing.JTextArea()
        area.isEditable = false
        area.lineWrap = true
        area.wrapStyleWord = true
        area.background = Color(0x12, 0x12, 0x12)
        area.foreground = Color(0xE8, 0xE8, 0xE8)
        area.font = Font("Microsoft YaHei", Font.PLAIN, 14)
        area.border = EmptyBorder(16, 18, 16, 18)
        area.text = """后室卡牌之旅 v$APP_VERSION 更新公告

1.0.0 正式版。

1. 角色选择与主菜单右侧画面重做，去掉多余黑线，加入雾气、暗角与灯光闪烁。
2. 战斗界面新增“本回合预计承伤”、怪物技能标签与目标高亮，怪物受伤会吼叫。
3. 所有按钮点击弹动，主角行走/奔跑摇晃，怪物呼吸摆动，卡牌悬浮。
4. 教程重写为 6 页分页；新增「前室 · 现实」新手关，教程结束后进入 Level 0。
5. 选项新增：功率、分辨率、中英语言、动画开关；电脑端新增全屏窗口/全屏/窗口。
6. 怪物强度重新平衡：前期更硬、后期不再离谱；卡牌数值整体下调，不能随手秒怪。
7. 新增 10 种怪物、8 种事件场景、6 种事件结果；特殊层与无限模式加入异常因子。
8. 关卡顺序后段轻微打乱；无限模式每 4 轮抽一个异常因子。
9. 主菜单新增小游戏「记忆回廊」；新增更新公告入口。
10. 电脑快捷键：1~9 选牌、Q/E 切换目标、空格结束回合、B 背包、M 菜单、F11 全屏。
11. 手柄支持（手机 + 电脑）：A 确认、B 返回、X 出牌、Y 结束回合、L1/R1 切换目标、L2/R2 翻页。
12. 修复手机端点开卡牌后必须点原位置才能出牌的问题。
"""
        val sp = javax.swing.JScrollPane(area)
        sp.border = BorderFactory.createEmptyBorder()
        dlg.contentPane = sp
        dlg.setSize(640, 620)
        dlg.setLocationRelativeTo(this)
        dlg.isVisible = true
    }

    private fun beginGameFlow() {
        if (adminGate) showAdminPassword() else showCharacterSelect()
    }

    /** 对局内「菜单 → 左下角版本号连点 6 次」的入口，直接唤起密码框 */
    internal fun requestAdmin() {
        if (adminActive) return
        showAdminPasswordInGame()
    }

    internal fun requestAdminInline() {
        if (adminActive) return
        showAdminPasswordInGame()
    }

    private fun adminConfigText(): String? = try {
        if (adminConfigFile.isFile) adminConfigFile.readText()
        else javaClass.getResourceAsStream("/admin.properties")?.bufferedReader()?.use { it.readText() }
    } catch (e: Exception) { null }

    private fun adminEnabled(): Boolean = AdminAuth.parse(adminConfigText()) != null

    private fun showAdminPasswordInGame() {
        val field = JTextField()
        field.font = Font("Microsoft YaHei", Font.PLAIN, 14)
        val box = panel(C_BG)
        box.layout = BoxLayout(box, BoxLayout.Y_AXIS)
        box.add(label("输入管理员密码", 13, C_DIM))
        box.add(spacer(6))
        box.add(field)
        val res = JOptionPane.showConfirmDialog(
            this, box, "管理员验证", JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE
        )
        if (res == JOptionPane.OK_OPTION && AdminAuth.verify(field.text.trim(), adminConfigText())) {
            adminActive = true
            info("管理员验证", "管理员已登录")
        } else if (res == JOptionPane.OK_OPTION) {
            info("管理员验证", "密码错误")
        }
        adminGate = false
        refresh()
    }

    private fun showAdminPassword() {
        val field = JTextField()
        field.font = Font("Microsoft YaHei", Font.PLAIN, 14)
        val box = panel(C_BG)
        box.layout = BoxLayout(box, BoxLayout.Y_AXIS)
        box.add(label("输入管理员密码", 13, C_DIM))
        box.add(spacer(6))
        box.add(field)
        val res = JOptionPane.showConfirmDialog(
            this, box, "管理员验证", JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE
        )
        if (res == JOptionPane.OK_OPTION) {
            if (AdminAuth.verify(field.text.trim(), adminConfigText())) {
                adminActive = true
                info("管理员验证", "管理员已登录")
            } else {
                adminActive = false
                info("管理员验证", "密码错误")
            }
        } else {
            adminActive = false
        }
        showCharacterSelect()
    }

    /** 主菜单小游戏：记忆回廊（6 对符号，12 张牌，独立于主游戏） */
    private fun showMinigame() {
        val dlg = javax.swing.JDialog(this, "小游戏 · 记忆回廊", true)
        dlg.layout = BorderLayout(0, 10)
        val head = label("点两张相同的牌配对；全部配对成功即通关。", 13, C_ACCENT, true)
        head.border = EmptyBorder(12, 14, 0, 14)
        dlg.add(head, BorderLayout.NORTH)
        val grid = JPanel(GridLayout(3, 4, 10, 10))
        grid.isOpaque = false
        grid.border = EmptyBorder(8, 14, 14, 14)
        val symbols = listOf("👁", "🕯", "🔑", "🚪", "🩸", "📼")
        val deck = (symbols + symbols).shuffled()
        val opened = mutableListOf<Int>()
        var matched = 0
        var moves = 0
        val buttons = ArrayList<JButton>()
        fun resetHidden(i: Int) {
            buttons[i].text = "?"
            buttons[i].background = Color(0x1B, 0x1B, 0x1B)
        }
        for (i in deck.indices) {
            val b = JButton("?")
            b.font = Font("Microsoft YaHei", Font.BOLD, 30)
            b.background = Color(0x1B, 0x1B, 0x1B)
            b.foreground = C_ACCENT
            b.isOpaque = true
            b.isFocusPainted = false
            b.addActionListener {
                if (soundVol > 0) SoundFx.click()
                if (b.text != "?" || opened.contains(i)) return@addActionListener
                b.text = deck[i]
                opened.add(i)
                if (opened.size == 2) {
                    moves++
                    val a = opened[0]; val c = opened[1]
                    if (deck[a] == deck[c]) {
                        buttons[a].background = Color(0x1E, 0x3A, 0x24)
                        buttons[c].background = Color(0x1E, 0x3A, 0x24)
                        matched += 2
                        opened.clear()
                        if (matched == deck.size) {
                            if (soundVol > 0) SoundFx.heartbeat()
                            info("记忆回廊", "全部配对成功！用了 $moves 步。")
                        }
                    } else {
                        javax.swing.Timer(650) {
                            resetHidden(a); resetHidden(c); opened.clear()
                        }.apply { isRepeats = false; start() }
                    }
                }
            }
            buttons.add(b)
            grid.add(b)
        }
        dlg.add(grid, BorderLayout.CENTER)
        val foot = label("记忆回廊 · 主菜单分支小游戏", 10, C_DIM)
        foot.border = EmptyBorder(0, 14, 10, 14)
        dlg.add(foot, BorderLayout.SOUTH)
        dlg.setSize(520, 430)
        dlg.setLocationRelativeTo(this)
        dlg.isVisible = true
    }

    private fun showCharacterSelect() {
        val root = panel(C_BG, false)
        root.layout = BorderLayout(0, 12)
        root.border = EmptyBorder(22, 30, 20, 30)

        val head = panel(C_BG, false)
        head.layout = BoxLayout(head, BoxLayout.Y_AXIS)
        head.add(label("选择角色", 27, C_ACCENT, true))
        head.add(label("每个角色有不同初始加成；锁定角色按通关进度解锁", 11, C_DIM))
        root.add(head, BorderLayout.NORTH)

        val list = panel(C_BG, false)
        list.layout = GridLayout(0, 3, 12, 12)
        val maxUnlock = loadSave()?.getProperty("max_level", "0")?.toIntOrNull() ?: 0
        val infScore = loadSave()?.getProperty("best_inf_score", "0")?.toIntOrNull() ?: 0

        val accent = listOf(
            Color(0xE8, 0xC5, 0x47), Color(0x66, 0xBB, 0x6A), Color(0xF0, 0xB4, 0x5A),
            Color(0x4F, 0xC3, 0xF7), Color(0xE0, 0x5A, 0x5A), Color(0x9C, 0x7A, 0xE0),
            Color(0x5F, 0xC9, 0xB0), Color(0xE0, 0x8A, 0xC0), Color(0xD0, 0x6A, 0x3A),
            Color(0xB0, 0xC4, 0xE0), Color(0xF5, 0xE0, 0x8A), Color(0x8A, 0xE0, 0xD0)
        )
        for ((ci, c) in engine.characters.withIndex()) {
            val unlocked = when {
                c.unlockAt == -1 -> true
                c.unlockAt == -2 -> infScore >= 3
                else -> maxUnlock >= c.unlockAt
            }
            val box = GlassPanel(Color(0x10, 0x10, 0x10, 215))
            box.layout = BoxLayout(box, BoxLayout.Y_AXIS)
            box.border = BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(if (unlocked) accent[ci % accent.size].darker() else Color(0x33, 0x33, 0x33), 1),
                EmptyBorder(12, 12, 12, 12)
            )
            val nm = label(c.name, 18, if (unlocked) accent[ci % accent.size] else C_DIM, true)
            nm.alignmentX = Component.LEFT_ALIGNMENT
            box.add(nm)
            val bon = when {
                c.maxHpBonus > 0 -> "生命 +${c.maxHpBonus}"
                c.coinBonus > 0 -> "初始金币 +${c.coinBonus}"
                c.startItem -> "自带一件道具"
                else -> "均衡型，无额外加成"
            }
            val b1 = label(bon, 12, C_TEXT)
            b1.alignmentX = Component.LEFT_ALIGNMENT
            box.add(b1)
            val b2 = label(if (unlocked) c.desc else "需通关第 ${c.unlockAt} 关", 10, C_DIM)
            b2.alignmentX = Component.LEFT_ALIGNMENT
            box.add(b2)
            box.add(Box.createVerticalGlue())
            val pick = button(if (unlocked) "选择 ${c.name}" else "未解锁", if (unlocked) Color(0x18, 0x18, 0x18) else Color(0x14, 0x14, 0x14), if (unlocked) C_TEXT else C_DIM) {
                if (unlocked) {
                    engine.newGame(c)
                    saveGame()
                    overDialogShown = false
                    showGame()
                } else {
                    info("角色未解锁", "需要先通关第 ${c.unlockAt} 关")
                }
            }
            pick.alignmentX = Component.LEFT_ALIGNMENT
            pick.maximumSize = Dimension(Int.MAX_VALUE, 38)
            pick.preferredSize = Dimension(240, 38)
            box.add(pick)
            list.add(box)
        }

        root.add(JScrollPane(list).apply {
            isOpaque = false
            viewport.isOpaque = false
            border = BorderFactory.createEmptyBorder()
            horizontalScrollBarPolicy = JScrollPane.HORIZONTAL_SCROLLBAR_NEVER
            verticalScrollBarPolicy = JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED
        }, BorderLayout.CENTER)

        val foot = JPanel(BorderLayout())
        foot.isOpaque = false
        val back = button("返回主菜单", C_PANEL2, C_TEXT) { publishProgress(); showMainMenu() }
        back.preferredSize = Dimension(200, 40)
        foot.add(back, BorderLayout.WEST)
        if (adminActive) {
            val adm = button("管理员面板", Color(0x2A, 0x22, 0x10), C_ACCENT) { showAdminPanel() }
            adm.preferredSize = Dimension(200, 40)
            foot.add(adm, BorderLayout.EAST)
        }
        root.add(foot, BorderLayout.SOUTH)

        setScreen("char", root, false)
    }

    // 进入下一关时刷新角色解锁进度（存档里记 max_level）
    private fun publishProgress() {
        val p = loadSave() ?: Properties()
        if (!engine.infiniteMode) {
            val old = p.getProperty("max_level", "0").toIntOrNull() ?: 0
            p["max_level"] = maxOf(old, engine.levelIndex + 1).toString()
        } else {
            val old = p.getProperty("best_inf_score", "0").toIntOrNull() ?: 0
            p["best_inf_score"] = maxOf(old, engine.score).toString()
        }
        try { writeSaveAtomic(p) }
        catch (e: Exception) { }
    }

    // ---------- 对局界面 ----------

    private fun showGame() {
        val gv = gameView ?: GameView(this, engine).also { gameView = it }
        gv.animationEnabled = animationOn
        gv.setPowerMode(powerMode)
        gv.syncScene(engine.levelIndex)
        if (screen != "game") {
            screens.removeAll()
            val wrap = JPanel(BorderLayout())
            wrap.isOpaque = false
            wrap.add(gv, BorderLayout.CENTER)
            screens.add(wrap, BorderLayout.CENTER)
            stage.showScene = false
            screen = "game"
            screens.revalidate()
        }
        screens.repaint()
        syncMusic()
        if (engine.pendingMerchant) gv.openMerchant()
    }

    // GameView 回调
    internal fun afterAction() {
        refresh()
    }

    internal fun endTurn() {
        when (engine.beginTurnEnd()) {
            1 -> { openEvent(); return }
            2 -> { refresh(); return }
            3 -> { gameView?.openMerchant(); return }
            4 -> return
        }
        // 先播怪物齐射动画，动画结束再结算伤害并进入下一回合
        val gv2 = gameView
        if (gv2 != null) {
            gv2.playCombatAnimation {
                engine.finishTurnEnd()
                refresh()
            }
        } else {
            engine.finishTurnEnd()
            refresh()
        }
    }

    internal fun restartRun() {
        val c = engine.currentChar ?: engine.characters[0]
        engine.newGame(c)
        overDialogShown = false
        showGame()
    }

    internal fun backToMainMenu() {
        saveGame()
        showMainMenu()
    }

    internal fun openTutorial() { showTutorial() }

    /** 教程窗口：三页签，主菜单与对局内共用 */
    private fun showTutorial() {
        val dlg = javax.swing.JDialog(this, L10n.tr(language, "游玩教程", "How to Play"), true)
        dlg.defaultCloseOperation = javax.swing.WindowConstants.DISPOSE_ON_CLOSE
        val tabs = javax.swing.JTabbedPane()
        tutorialTabs = tabs
        for (i in Tutorial.pages.indices) {
            val page = L10n.page(language, i)
            val area = javax.swing.JTextArea()
            area.isEditable = false
            area.lineWrap = true
            area.wrapStyleWord = true
            area.background = Color(0x14, 0x14, 0x14)
            area.foreground = Color(0xE8, 0xE8, 0xE8)
            area.caretColor = Color(0xE8, 0xC5, 0x47)
            area.font = Font("Microsoft YaHei", Font.PLAIN, 14)
            area.text = page.title + "\n\n" + page.lines.joinToString("\n\n")
            area.border = javax.swing.BorderFactory.createEmptyBorder(14, 16, 14, 16)
            val sp = javax.swing.JScrollPane(area)
            sp.border = javax.swing.BorderFactory.createEmptyBorder()
            tabs.addTab(page.tab, sp)
        }
        tabs.background = Color(0x1B, 0x1B, 0x1B)
        dlg.contentPane = tabs
        dlg.setSize(760, 600)
        dlg.setLocationRelativeTo(this)
        dlg.isVisible = true
        tutorialTabs = null
    }

    internal fun openSettings() {
        showSettings()
    }

    internal fun openEvent() {
        showEventDialog()
    }

    private fun buildStageBox(s: Stage): JPanel {
        val box = card(Color(0x1B, 0x1B, 0x1B, 0xE0), C_ACCENT.darker())
        box.layout = BorderLayout(0, 4)

        val head = panel(C_BG, false)
        head.layout = BoxLayout(head, BoxLayout.Y_AXIS)
        head.add(label(s.name, 15, C_ACCENT, true))
        val tag = if (s.isolation) "   · 孤立效应（无 NPC）" else ""
        head.add(label(s.subtitle + tag, 11, C_DIM))
        head.add(label("目标：${s.goal.label}  ${goalText()}", 12, C_TEXT, true))
        head.add(label("» ${engine.message}", 11, C_BLUE))
        if (engine.shield > 0) head.add(label("护盾 ${engine.shield}", 11, C_BLUE, true))
        box.add(head, BorderLayout.NORTH)

        val monList = panel(C_BG, false)
        monList.layout = BoxLayout(monList, BoxLayout.Y_AXIS)
        if (engine.monsters.isEmpty()) {
            monList.add(label("周围暂时安全……", 12, C_DIM))
        } else {
            for ((mi, m) in engine.monsters.withIndex()) {
                val isTarget = mi == engine.target.coerceIn(0, engine.monsters.size - 1)
                val b = button("", if (isTarget) C_PANEL2 else C_PANEL, if (isTarget) C_ACCENT else C_RED) {
                    engine.target = mi
                    showGame()
                }
                b.text = "<html><b>${if (isTarget) "▶ " else ""}${m.name} [${m.skill}]</b><br>" +
                    "<font color=#9E9E9E size=3>HP ${m.hp}/${m.maxHp}　ATK ${m.atk}</font></html>"
                b.horizontalAlignment = SwingConstants.LEFT
                b.alignmentX = Component.LEFT_ALIGNMENT
                b.maximumSize = Dimension(Int.MAX_VALUE, 46)
                b.preferredSize = Dimension(300, 46)
                monList.add(b)
                monList.add(spacer(4))
            }
        }

        val scroll = JScrollPane(monList).apply {
            isOpaque = false
            viewport.isOpaque = false
            border = BorderFactory.createEmptyBorder()
            horizontalScrollBarPolicy = JScrollPane.HORIZONTAL_SCROLLBAR_NEVER
        }
        box.add(scroll, BorderLayout.CENTER)
        return box
    }

    private fun buildHandBox(): JPanel {
        val box = card(Color(0x1B, 0x1B, 0x1B, 0xE0), C_BLUE.darker())
        box.layout = BorderLayout(0, 4)

        val head = panel(C_BG, false)
        head.layout = BoxLayout(head, BoxLayout.Y_AXIS)
        head.add(label("手牌 ${engine.hand.size}/${GameEngine.HAND_MAX}  ·  点击打出", 12, C_DIM, true))
        head.add(
            label(
                "本回合报价 ${engine.offerCards.size} 件  ·  刷牌 ${engine.offerRerollCost()} 金（${engine.offerRerolls}/4）",
                10, C_DIM
            )
        )
        box.add(head, BorderLayout.NORTH)

        val row = JPanel(FlowLayout(FlowLayout.LEFT, 6, 6))
        row.isOpaque = false
        for (i in engine.hand.indices) {
            val c = engine.hand[i]
            val b = button("", C_PANEL2, C_TEXT) {
                engine.playCard(i)
                refresh()
            }
            b.text = "<html><div style='width:100px'><b><font color=#EDEDED>${c.name}</font></b><br>" +
                "<font color=#9E9E9E size=3>${c.category.label}</font><br>" +
                "<font color=${hex(c.rarityColor)} size=3>${c.rarity} · AP ${c.cost}</font><br>" +
                "<font color=#9E9E9E size=3>${c.desc}</font></div></html>"
            b.preferredSize = Dimension(130, 170)
            b.border = BorderFactory.createLineBorder(Color(c.category.color), 2)
            row.add(b)
        }

        val scroll = JScrollPane(row).apply {
            isOpaque = false
            viewport.isOpaque = false
            border = BorderFactory.createEmptyBorder()
            verticalScrollBarPolicy = JScrollPane.VERTICAL_SCROLLBAR_NEVER
        }
        box.add(scroll, BorderLayout.CENTER)
        return box
    }

    private fun hex(c: Int): String = String.format("#%06X", c and 0xFFFFFF)

    private fun goalText(): String {
        val s = engine.stage
        return when (s.goal) {
            GoalType.KILL_ALL -> "怪物 ${engine.monsters.size} · 配额 ${engine.encountersRemaining}"
            GoalType.BOSS -> "首领战 · ${engine.monsters.size} 个敌人"
            GoalType.SURVIVE -> "存活 ${engine.turn}/${s.goalValue}"
            else -> "${engine.progress}/${s.goalValue}"
        }
    }

    private fun refresh() {
        if (engine.gameOver) {
            saveGame()
            showGameOver()
            return
        }
        if (engine.activeEvent != null) {
            showEventDialog()
            return
        }
        if (engine.pendingNpc != null) {
            showNpcDialog()
            return
        }
        if (engine.cleared) {
            saveGame()
            onStageCleared()
            return
        }
        saveGame()
        showGame()
        gameView?.pushMessage(engine.message)
        if (engine.pendingMerchant) gameView?.openMerchant()
    }

    // ---------- 事件 / NPC ----------

    private fun showEventDialog() {
        val evt = engine.activeEvent ?: return
        if (evt.options.isEmpty()) {
            val sb = StringBuilder().append(evt.desc).append("\n\n【结算结果】\n")
            if (evt.hpChange != 0) sb.append("生命 ").append(if (evt.hpChange > 0) "+" else "").append(evt.hpChange).append("\n")
            if (evt.coinChange != 0) sb.append("金币 ").append(if (evt.coinChange > 0) "+" else "").append(evt.coinChange).append("\n")
            if (evt.progChange != 0) sb.append("进度 ").append(if (evt.progChange > 0) "+" else "").append(evt.progChange).append("\n")
            if (evt.sanityChange != 0) sb.append("理智 ").append(if (evt.sanityChange > 0) "+" else "").append(evt.sanityChange).append("\n")
            info(evt.title, sb.toString()); engine.resolveEvent(); javax.swing.SwingUtilities.invokeLater { refresh() }; return
        }
        val labels = evt.options.map { o ->
            val effects = mutableListOf<String>()
            if (o.hp != 0) effects.add("生命 ${if (o.hp > 0) "+" else ""}${o.hp}")
            if (o.coin != 0) effects.add("金币 ${if (o.coin > 0) "+" else ""}${o.coin}")
            if (o.prog != 0) effects.add("进度 +${o.prog}")
            if (o.sanity != 0) effects.add("理智 ${if (o.sanity > 0) "+" else ""}${o.sanity}")
            if (o.shield != 0) effects.add("护盾 +${o.shield}")
            "${o.label}｜${effects.joinToString("，")}｜${o.result}"
        }.toTypedArray()
        val picked = choose(evt.title, evt.desc, labels)
        if (picked < 0) return
        engine.resolveEvent(picked)
        info(evt.title, evt.options[picked].result)
        javax.swing.SwingUtilities.invokeLater { refresh() }
    }

    private fun showNpcDialog() {
        val npc = engine.pendingNpc ?: return
        val message = npc.greeting + "\n\n" +
            if (npc.kind.friendly) "他看起来可以交谈，也愿意卖点东西。" else "他看起来不太友善，最好小心。"
        val options = if (engine.npcTalked) arrayOf("继续前进", "交易", "离开") else arrayOf("交谈", "交易", "离开")
        val picked = choose("${npc.name} · ${npc.kind.label}", message, options)

        when (picked) {
            0 -> {
                if (engine.npcTalked) {
                    engine.resolveNpc()
                    refresh()
                } else {
                    info("交谈", engine.npcTalk())
                    if (engine.pendingNpc != null) showNpcDialog() else refresh()
                }
            }
            1 -> showNpcTradeDialog()
            else -> {
                engine.resolveNpc()
                refresh()
            }
        }
    }

    private fun showNpcTradeDialog() {
        val npc = engine.pendingNpc ?: return
        if (engine.npcStock.isEmpty()) {
            info("交易", "他没有东西可卖了")
            showNpcDialog()
            return
        }
        val labels = Array(engine.npcStock.size) { i ->
            val st = engine.npcStock[i]
            "${st.name}（${st.price}金 · ${st.label}）  ${st.desc}"
        }
        val picked = pick("${npc.name} 的小摊", "你有 ${engine.coins} 金，想买什么？", labels)
        if (picked < 0) {
            showNpcDialog()
            return
        }
        info("交易", engine.npcBuy(picked))
        if (engine.pendingNpc != null) showNpcDialog() else refresh()
    }

    // ---------- 商店 / 买卡 ----------

    private fun rerollWithUi() {
        val cost = engine.offerRerollCost()
        when (engine.rerollOffers()) {
            0 -> info("刷牌", "已刷新报价（-$cost 金）")
            1 -> info("刷牌", "金币不足")
            else -> info("刷牌", "本回合最多刷 4 次")
        }
        refresh()
    }

    private fun buyCardDialog() {
        engine.ensureOffers()
        if (engine.offerCards.isEmpty()) {
            info("买卡", "本回合的报价都买完了，可以刷牌")
            return
        }
        if (engine.deck.size >= 36) {
            info("买卡", "牌组已满（36 张）")
            return
        }
        val labels = Array(engine.offerCards.size) { i ->
            val c = engine.offerCards[i]
            "${c.name}（${c.price}金 · 费用 ${c.cost} · ${c.rarity}）  ${c.desc}"
        }
        val picked = pick("买卡", "你有 ${engine.coins} 金币。同一回合内取消再打开不会换货。", labels)
        if (picked < 0) return
        val msg = when (engine.buyOffer(picked)) {
            0 -> "买入成功"
            1 -> "金币不足"
            2 -> "牌组已满"
            4 -> "牌组已满（36 张）"
            else -> "这件已经卖掉了"
        }
        info("买卡", msg)
        refresh()
    }

    private fun openShop() {
        val picks = ItemLibrary.random(3)
        val labels = Array(picks.size) { i -> "${picks[i].name}（${picks[i].price}金）  ${picks[i].desc}" }
        val picked = pick("流浪商人", "你有 ${engine.coins} 金币", labels)
        if (picked < 0) return
        val item = picks[picked]
        if (engine.coins >= item.price) {
            engine.coins -= item.price
            engine.inventory.add(item)
            info("流浪商人", "买下 ${item.name}")
        } else {
            info("流浪商人", "金币不足")
        }
        refresh()
    }

    internal fun recoverEquipment(index: Int) {
        val item = engine.equipment.getOrNull(index) ?: return
        val refund = (item.price * 0.35).toInt().coerceAtLeast(1)
        if (choose("回收装备", "确定回收「${item.name}」吗？\n可获得 $refund 金币。", arrayOf("回收", "取消")) == 0) {
            engine.sellEquipment(index)
            saveGame()
            refresh()
        }
    }

    internal fun openInventory() {
        if (engine.inventory.isEmpty()) {
            info("道具", "背包为空")
            return
        }
        val labels = Array(engine.inventory.size) { i ->
            "${engine.inventory[i].name}  ${engine.inventory[i].desc}"
        }
        val picked = pick("背包", "选择要使用的道具", labels)
        if (picked < 0) return
        engine.useItem(picked)
        refresh()
    }

    // ---------- 通关流程 ----------

    private fun onStageCleared() {
        engine.cleared = false
        publishProgress()

        val force = engine.completed % 3 == 0
        if (force || Math.random() < 0.12) {
            engine.isSpecial = true
            engine.specialStageName = engine.generateSpecialStageName()
            showSpecialDialog()
        } else {
            showClearedDialog()
        }
    }

    private fun showClearedDialog() {
        val s = engine.stage
        val wasInfinite = engine.infiniteMode
        info("通关！", "通过了「${s.name}」\n获得 ${s.reward} 金币")
        engine.advance()
        // 无限模式不再弹“全部 30 关通关”，直接把轮次往前推
        if (engine.finishedAll && !engine.infiniteMode) {
            showAllClearedDialog()
        } else {
            if (wasInfinite && engine.pendingNpc == null) {
                info("无限回廊", "第 ${engine.score} 轮完成，继续挑战「${engine.stage.name}」")
            }
            refresh()
        }
    }

    private fun showAllClearedDialog() {
        val picked = choose(
            "恭喜！",
            "你通过了全部 30 个关卡！\n要进入无限模式冲刺高分吗？",
            arrayOf("进入无限", "主菜单")
        )
        if (picked == 0) {
            engine.enterInfiniteMode()
            refresh()
        } else {
            showMainMenu()
        }
    }

    private fun showSpecialDialog() {
        val r = Math.random()
        when {
            r < 0.7 -> {
                info(engine.specialStageName, "这里是安全的避风港。\n生命与理智完全恢复，获得道具。")
                engine.hp = engine.maxHp
                engine.sanity = 100
                engine.inventory.add(ItemLibrary.random(1)[0])
            }
            r < 0.8 -> {
                info(engine.specialStageName, "你掉进了陷阱！\n失去 40 点生命。")
                engine.hp -= 40
                engine.checkState()
            }
            else -> {
                val picked = choose(
                    engine.specialStageName,
                    "前方有两条路：\n左路（金币 +20），右路（进度 +50）",
                    arrayOf("左路", "右路")
                )
                if (picked == 0) engine.coins += 20 else engine.progress += 50
            }
        }
        engine.isSpecial = false
        engine.advance()
        if (engine.finishedAll && !engine.infiniteMode) showAllClearedDialog() else refresh()
    }

    private fun showGameOver() {
        if (overDialogShown) return
        overDialogShown = true
        val msg = "到达关卡：${engine.stage.name}\n通关数量：${engine.completed}\n遇到 NPC：${engine.npcMeetings} 次"
        val picked = choose("你倒下了", msg, arrayOf("重新开始", "主菜单"))
        overDialogShown = false
        if (picked == 0) showCharacterSelect() else showMainMenu()
    }

    // ---------- 管理员面板 ----------

    private fun ensureGameRunning() {
        if (engine.currentChar == null) engine.newGame(engine.characters[0])
    }

    internal fun showAdminPanel() {
        val options = arrayOf(
            "创造怪物", "销毁怪物", "跳关", "召唤 NPC",
            "直接通关本关", "回满生命 / 理智", "金币 +100", "退出管理员"
        )
        val picked = choose(
            "管理员面板",
            "测试用，改动只影响当前运行。\n选一项操作：",
            options
        )
        when (picked) {
            0 -> { ensureGameRunning(); adminSpawnMenu() }
            1 -> { ensureGameRunning(); adminKillMenu() }
            2 -> { ensureGameRunning(); adminJumpMenu() }
            3 -> { ensureGameRunning(); adminSummonNpcMenu() }
            4 -> {
                ensureGameRunning()
                engine.adminEndStage()
                if (engine.cleared) {
                    saveGame()
                    onStageCleared()
                } else {
                    refresh()
                }
            }
            5 -> { ensureGameRunning(); engine.adminHeal(); refresh() }
            6 -> { ensureGameRunning(); engine.adminCoins(100); refresh() }
            7 -> {
                adminActive = false
                info("管理员", "管理员已退出")
                if (screen == "game") refresh() else showMainMenu()
            }
            else -> Unit
        }
    }

    private fun adminSpawnMenu() {
        val templates = listOf(
            AdminMonster("窃皮者 · 弱", 30, 6, "无"),
            AdminMonster("猎犬 · 中", 60, 10, "无"),
            AdminMonster("笑魇 · 强", 120, 14, "狂暴"),
            AdminMonster("自爆体", 40, 18, "自爆"),
            AdminMonster("破甲者", 90, 12, "破甲"),
            AdminMonster("噬魂者", 80, 10, "噬魂"),
            AdminMonster("深渊首领", 220, 22, "无")
        )
        val labels = Array(templates.size) { i ->
            val t = templates[i]
            "${t.name}   HP ${t.hp} / ATK ${t.atk} / ${t.skill}"
        }
        val picked = pick("创造怪物", "选择要创造的怪物", labels)
        if (picked < 0) return
        val t = templates[picked]
        engine.adminSpawn(t.name, t.hp, t.atk, t.skill)
        if (screen == "game") refresh() else showGame()
    }

    private fun adminKillMenu() {
        if (engine.monsters.isEmpty()) {
            info("销毁怪物", "场上没有怪物")
            return
        }
        val labels = ArrayList<String>()
        labels.add("全部销毁")
        for (m in engine.monsters) labels.add("${m.name}  HP ${m.hp}/${m.maxHp}  [${m.skill}]")
        val picked = pick("销毁怪物", "选择要销毁的目标", labels.toTypedArray())
        if (picked < 0) return
        if (picked == 0) engine.adminKillAll() else engine.adminKill(picked - 1)
        refresh()
    }

    private fun adminJumpMenu() {
        val labels = ArrayList<String>()
        labels.add("无限模式 · 第 1 轮")
        for (s in StageLibrary.stages) labels.add("${s.name}   ${s.goal.label}")
        val picked = pick("跳关", "选择要跳到的关卡", labels.toTypedArray())
        if (picked < 0) return
        if (picked == 0) engine.adminJumpInfinite(0) else engine.adminJumpTo(picked - 1)
        showGame()
    }

    private fun adminSummonNpcMenu() {
        val kinds = NpcKind.values()
        val labels = Array(kinds.size) { i ->
            kinds[i].label + (if (kinds[i].friendly) "（友善）" else "（敌对）")
        }
        val picked = pick("召唤 NPC", "选择要召唤的 NPC", labels)
        if (picked < 0) return
        engine.adminSummonNpc(kinds[picked])
        showGame()
        showNpcDialog()
    }

    // ---------- 设置 / 关于 ----------

    private fun showSettings() {
        val from = screen
        stage.showScene = true
        stage.renderer.setScene(0, 0)

        val root = panel(C_BG, false)
        root.layout = BoxLayout(root, BoxLayout.Y_AXIS)
        root.border = EmptyBorder(28, 48, 24, 48)

        val title = label("选项", 36, C_ACCENT, true)
        title.alignmentX = Component.LEFT_ALIGNMENT
        root.add(title)
        root.add(spacer(18))

        fun slider(label: String, value0: Int, onChange: (Int) -> Unit): JSlider {
            val cap = JLabel("$label  ${value0}%")
            cap.foreground = C_TEXT
            cap.font = Font("Microsoft YaHei", Font.BOLD, 14)
            cap.alignmentX = Component.LEFT_ALIGNMENT
            root.add(cap)
            root.add(spacer(2))
            val sl = JSlider(0, 100, value0)
            sl.isOpaque = false
            sl.foreground = C_ACCENT
            sl.background = Color(0x22, 0x22, 0x22)
            sl.maximumSize = Dimension(600, 40)
            sl.preferredSize = Dimension(600, 40)
            sl.alignmentX = Component.LEFT_ALIGNMENT
            sl.addChangeListener {
                cap.text = "$label  ${sl.value}%"
                onChange(sl.value)
                saveSettings()
            }
            root.add(sl)
            root.add(spacer(8))
            return sl
        }

        fun combo(label: String, options: Array<String>, selected: String, onChange: (String) -> Unit) {
            val row = JPanel(BorderLayout(12, 0))
            row.isOpaque = false
            row.maximumSize = Dimension(600, 38)
            row.alignmentX = Component.LEFT_ALIGNMENT
            val cap = label(label, 13, C_TEXT, true)
            cap.preferredSize = Dimension(120, 30)
            row.add(cap, BorderLayout.WEST)
            val cb = javax.swing.JComboBox(options)
            cb.selectedItem = selected
            cb.background = Color(0x1B, 0x1B, 0x1B)
            cb.foreground = C_TEXT
            cb.addActionListener { onChange(cb.selectedItem as String); saveSettings() }
            row.add(cb, BorderLayout.CENTER)
            root.add(row)
            root.add(spacer(8))
        }

        slider(L10n.text(language, "音乐"), musicVol) { v ->
            musicVol = v
            SoundFx.volume = soundVol
            if (v == 0) { music.stop(); currentTheme = -1 } else if (screen == "game") syncMusic(true)
        }
        slider(L10n.text(language, "音效"), soundVol) { v -> soundVol = v; SoundFx.volume = v; if (v > 0) SoundFx.click() }
        slider(L10n.text(language, "亮度"), 100 - dimLevel) { v ->
            dimLevel = 100 - v
            stage.dim = if (screen == "game") dimLevel else 0
            stage.repaint()
            gameView?.repaint()
        }
        slider(L10n.text(language, "分辨率"), resolutionScale) { v ->
            resolutionScale = v
            val w = (1120 * v / 100).coerceAtLeast(900)
            val h = (780 * v / 100).coerceAtLeast(620)
            setSize(w, h)
            setLocationRelativeTo(null)
        }

        root.add(spacer(6))
        combo(L10n.text(language, "功率"), arrayOf("省电", "均衡", "画质"), powerMode) { v ->
            powerMode = v
            // 省电：降低动画刷新；画质：提高渲染优先级
            gameView?.setPowerMode(v)
        }
        combo("语言", arrayOf("中文", "English"), if (language == "en") "English" else "中文") { v ->
            language = if (v == "English") "en" else "zh"
            showSettings()
        }
        combo("屏幕", arrayOf("窗口", "全屏窗口", "全屏"), when (screenMode) {
            "fullscreen" -> "全屏"; "borderless" -> "全屏窗口"; else -> "窗口"
        }) { v ->
            screenMode = when (v) { "全屏" -> "fullscreen"; "全屏窗口" -> "borderless"; else -> "windowed" }
            applyScreenMode(screenMode)
        }

        val animBox = JPanel(FlowLayout(FlowLayout.LEFT, 0, 0))
        animBox.isOpaque = false
        animBox.maximumSize = Dimension(600, 36)
        animBox.alignmentX = Component.LEFT_ALIGNMENT
        val cb = javax.swing.JCheckBox("使用动画（按钮弹动 / 怪物晃动 / 受伤吼叫）", animationOn)
        cb.isOpaque = false
        cb.foreground = C_TEXT
        cb.font = Font("Microsoft YaHei", Font.PLAIN, 13)
        cb.addActionListener {
            animationOn = cb.isSelected
            gameView?.animationEnabled = animationOn
            saveSettings()
        }
        animBox.add(cb)
        root.add(animBox)
        root.add(spacer(14))

        val row = JPanel(GridLayout(1, 2, 12, 0))
        row.isOpaque = false
        row.maximumSize = Dimension(600, 46)
        row.alignmentX = Component.LEFT_ALIGNMENT
        row.add(button("帮助与版本", Color(0x18, 0x18, 0x18), C_TEXT) { showAbout() })
        row.add(button("更新公告", Color(0x18, 0x18, 0x18), C_TEXT) { showAnnouncement() })
        root.add(row)
        root.add(spacer(16))

        val back = button(if (from == "game") "返回对局" else "返回主菜单", Color(0x18, 0x18, 0x18), C_TEXT) {
            if (from == "game" && engine.currentChar != null) showGame() else showMainMenu()
        }
        back.alignmentX = Component.LEFT_ALIGNMENT
        back.maximumSize = Dimension(300, 44)
        back.preferredSize = Dimension(300, 44)
        root.add(back)

        setScreen("settings", JScrollPane(root).apply {
            isOpaque = false
            viewport.isOpaque = false
            border = BorderFactory.createEmptyBorder()
            horizontalScrollBarPolicy = JScrollPane.HORIZONTAL_SCROLLBAR_NEVER
        }, true)
    }

    private fun showAbout() {
        val root = panel(C_BG, true)
        root.layout = BoxLayout(root, BoxLayout.Y_AXIS)
        root.border = EmptyBorder(32, 40, 32, 40)

        val ver = label("关于详情 v$APP_VERSION", 30, C_ACCENT, true)
        ver.alignmentX = Component.LEFT_ALIGNMENT
        root.add(ver)
        root.add(spacer(16))

        val text = """
            已更新：
            1. 背景音乐按层级主题分轨（6 套音色 + 每关移调）
            2. 手绘透视走廊背景：墙面拼板、灯组闪烁、地砖、管道、污渍、颗粒与暗角
            3. 卡牌按稀有度加权刷新，强力牌不再满地
            4. 修复“取消买卡可免费刷牌”的漏洞，新增刷牌按钮（花金币、本回合限次）
            5. 新增 NPC：幸存者 / 医生 / 士兵 / 商人 / 邪教徒 / 掠夺者，可交谈、可交易，孤立层级不刷新
            6. 假随机：手牌越多怪越强越勤，手牌少时整关可能不出怪
            7. Windows 桌面版：Swing 界面、键盘 ESC 快速返回、存档写在用户目录
            8. 兼容下探：字节码降到 Java 8（class 52），Windows 7 起可运行，附 Win7 专用 jar 包
            9. 修复无限模式通关后反复弹“进入无限”并退回第一轮的循环
        """.trimIndent()
        val body = label(
            "<html>" + text.replace("\n", "<br>") + "</html>", 13, C_TEXT
        )
        body.alignmentX = Component.LEFT_ALIGNMENT
        root.add(body)
        root.add(spacer(24))

        val back = button("返回主菜单", C_PANEL2, C_TEXT) { showMainMenu() }
        back.alignmentX = Component.LEFT_ALIGNMENT
        back.maximumSize = Dimension(320, 46)
        back.preferredSize = Dimension(320, 46)
        root.add(back)

        setScreen("about", root, false)
    }
}
