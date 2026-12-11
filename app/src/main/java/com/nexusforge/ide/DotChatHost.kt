package com.nexusforge.ide

import android.content.Context
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.drawerlayout.widget.DrawerLayout
import com.termux.R
import com.termux.app.TermuxActivity
import kotlin.math.*

private val ink = Color.rgb(2, 7, 13)
private val panel = Color.rgb(6, 24, 39)
private val cyan = Color.rgb(0, 221, 255)
private val violet = Color.rgb(178, 92, 255)
private val white = Color.rgb(234, 247, 255)
private val muted = Color.rgb(133, 169, 190)

private class QuantumCore(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val contentObserver = object : android.database.ContentObserver(android.os.Handler(android.os.Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) { invalidate() }
    }
    private fun isAnimationsEnabled(): Boolean = try {
        if (android.os.Build.VERSION.SDK_INT >= 26) android.animation.ValueAnimator.areAnimatorsEnabled()
        else android.provider.Settings.Global.getFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
    } catch (_: Exception) { true }
    private fun computeColorCycle(t: Float): Int {
        val r = cos(t) * 0.5f + 0.5f
        val g = cos(t + 2f * PI / 3f) * 0.5f + 0.5f
        val b = cos(t + 4f * PI / 3f) * 0.5f + 0.5f
        return Color.rgb(
            (0x07 * r + 0x2a * (1f - r)).toInt(),
            (0x3c * g + 0x98 * (1f - g)).toInt(),
            (0x64 * b + 0xc8 * (1f - b)).toInt()
        )
    }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val x = width / 2f
        val y = height / 2f
        val r = min(width * .24f, height * .32f)
        if (r <= 0f) return
        val moving = isAnimationsEnabled()
        val t = if (moving) (android.os.SystemClock.uptimeMillis() % 12000L) / 12000f * 2f * PI.toFloat() else 0f
        val glow = computeColorCycle(t)
        paint.style = Paint.Style.FILL
        paint.shader = RadialGradient(x, y, r * 2.2f, intArrayOf(glow, Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
        canvas.drawCircle(x, y, r * 2.2f, paint)
        paint.shader = RadialGradient(x-r*.35f, y-r*.45f, r*1.6f, intArrayOf(0xff2a98c8.toInt(), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
        canvas.drawCircle(x, y, r, paint)
        paint.shader = null
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2f
        paint.color = cyan
        canvas.drawCircle(x, y, r, paint)
        paint.style = Paint.Style.FILL
        paint.textAlign = Paint.Align.CENTER
        paint.typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        paint.color = white
        paint.textSize = r*.49f
        canvas.drawText("DOT", x, y+r*.08f, paint)
        paint.textSize = r*.19f
        paint.color = cyan
        canvas.drawText("QUANTUM NEXUS", x, y+r*.4f, paint)
        run {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 2f
            for (i in -2..2) {
                val a = i * r / 3f
                val h = sqrt(max(0f, r*r-a*a))
                paint.color = glow
                canvas.drawOval(x-h, y+a-r*.12f, x+h, y+a+r*.12f, paint)
            }
            for (i in 0..2) {
                canvas.save()
                canvas.rotate(i * 60f - 18f, x, y)
                paint.strokeWidth = 2.5f
                paint.color = if (i == 1) violet else cyan
                canvas.drawOval(x-r*1.85f, y-r*.42f, x+r*1.85f, y+r*.42f, paint)
                paint.style = Paint.Style.FILL
                canvas.drawCircle(x + cos(t+i*2f)*r*1.85f, y+sin(t+i*2f)*r*.42f, 4f, paint)
                paint.style = Paint.Style.STROKE
                canvas.restore()
            }
        }
        if (moving && isShown && windowVisibility == VISIBLE) postInvalidateDelayed(33L)
    }
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        context.contentResolver.registerContentObserver(
            android.provider.Settings.Global.getUriFor(android.provider.Settings.Global.ANIMATOR_DURATION_SCALE), false, contentObserver
        )
        invalidate()
    }
    override fun onDetachedFromWindow() {
        context.contentResolver.unregisterContentObserver(contentObserver)
        super.onDetachedFromWindow()
    }
    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (visibility == VISIBLE) invalidate()
    }
}

object DotChatHost {
    @JvmStatic
    fun attach(activity: TermuxActivity, container: FrameLayout) {
        val drawer = activity.findViewById<DrawerLayout>(R.id.drawer_layout)
        val sessions = activity.findViewById<Button>(R.id.orbit_sessions)
        val shell = activity.findViewById<Button>(R.id.orbit_shell)
        val chat = activity.findViewById<Button>(R.id.orbit_chat)
        val root = activity.findViewById<LinearLayout>(R.id.activity_termux_root_view)
        val nav = shell.parent as LinearLayout
        val bridge = TermuxSessionBridge(activity)
        val loop = AutonomousAgentLoop(bridge)
        fun dp(n: Int) = (n * activity.resources.displayMetrics.density + .5f).toInt()
        fun enforceTouchTargets(view: View) {
            if (view.isClickable || view is Button || view is EditText || view is ImageButton) {
                val target = dp(48)
                view.minimumHeight = max(view.minimumHeight, target)
                view.minimumWidth = max(view.minimumWidth, target)
                view.layoutParams?.let { params ->
                    var changed = false
                    if (params.height >= 0 && params.height < target) { params.height = target; changed = true }
                    if (params.width > 0 && params.width < target) { params.width = target; changed = true }
                    if (changed) view.layoutParams = params
                }
            }
            if (view is ViewGroup) for (index in 0 until view.childCount) enforceTouchTargets(view.getChildAt(index))
        }
        fun surface(active: Boolean = false, accent: Int = cyan) = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            if (active) intArrayOf(0xff123e5a.toInt(), 0xff10152e.toInt()) else intArrayOf(panel, ink)
        ).apply {
            cornerRadius = dp(14).toFloat()
            setStroke(dp(1), if (active) accent else 0xff16435a.toInt())
        }
        fun label(value: String, size: Float = 14f, color: Int = white, bold: Boolean = false) =
            TextView(activity).apply {
                text = value; textSize = size; setTextColor(color)
                if (bold) typeface = Typeface.DEFAULT_BOLD
            }
        fun action(value: String, click: () -> Unit) = Button(activity).apply {
            text = value; isAllCaps = false; textSize = 12f
            setTextColor(cyan); background = surface()
            minHeight = dp(44); minimumHeight = dp(44)
            setPadding(dp(8), dp(6), dp(8), dp(6))
            setOnClickListener { click() }
        }
        fun column() = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(10))
            setBackgroundColor(ink)
            isClickable = true
        }
        fun add(parent: LinearLayout, view: View, height: Int = -2, weight: Float = 0f) {
            parent.addView(view, LinearLayout.LayoutParams(-1, if (height >= 0) dp(height) else height, weight).apply { bottomMargin = dp(7) })
        }

        root.setBackgroundColor(ink)
        activity.window.statusBarColor = ink
        activity.window.navigationBarColor = ink
        nav.setBackgroundColor(ink)
        nav.setPadding(dp(5), dp(6), dp(5), dp(6))
        val tools = Button(activity).apply { text = "◇\nTools" }
        sessions.text = "▤\nSitzungen"
        shell.text = "›_\nShell"
        chat.text = "◉\nDOT Chat"
        nav.addView(tools, LinearLayout.LayoutParams(0, dp(54), 1f))
        val projects = Button(activity).apply { text = "⌘\nGitHub" }
        nav.addView(projects, LinearLayout.LayoutParams(0, dp(54), 1f))
        val buttons = listOf(sessions, shell, chat, tools, projects)
        val sessionDrawer = activity.findViewById<LinearLayout>(R.id.left_drawer)
        sessionDrawer.setBackgroundColor(panel)
        sessionDrawer.setPadding(dp(8), dp(10), dp(8), dp(10))
        sessionDrawer.addView(label("SITZUNGEN", 16f, cyan, true), 0, LinearLayout.LayoutParams(-1, dp(36)))
        activity.findViewById<View>(R.id.new_session_button).background = surface()
        activity.findViewById<View>(R.id.toggle_keyboard_button).background = surface()
        fun select(active: Button) {
            for (button in buttons) {
                button.isSelected = button == active
                button.isAllCaps = false
                button.textSize = 11f
                button.setTextColor(if (button == active) cyan else muted)
                button.background = surface(button == active)
                button.layoutParams = LinearLayout.LayoutParams(0, dp(54), 1f).apply {
                    marginStart = dp(3); marginEnd = dp(3)
                }
                button.setPadding(0, dp(4), 0, dp(4))
            }
        }
        val header = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(5), dp(10), dp(5))
            setBackgroundColor(ink)
        }
        val title = label("Termux DOT Chat", 16f, white, true)
        val home = action("◈") {}
        home.contentDescription = "Quantum Nexus Startseite"
        header.addView(home, LinearLayout.LayoutParams(dp(48), dp(48)))
        header.addView(title, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(8) })
        header.addView(action("⚙") { activity.findViewById<View>(R.id.settings_button).performClick() }.apply {
            contentDescription = "Einstellungen"
        }, LinearLayout.LayoutParams(dp(48), dp(48)))
        root.addView(header, 0, LinearLayout.LayoutParams(-1, -2))

        val dashboard = column()
        val chatPage = column().apply { isFocusableInTouchMode = true }
        val toolsPage = column()
        val projectsPage = column()
        container.addView(dashboard, FrameLayout.LayoutParams(-1, -1))
        container.addView(chatPage, FrameLayout.LayoutParams(-1, -1))
        container.addView(toolsPage, FrameLayout.LayoutParams(-1, -1))
        container.addView(projectsPage, FrameLayout.LayoutParams(-1, -1))
        var activePage: LinearLayout? = null
        val terminalToolbar = activity.findViewById<View>(R.id.terminal_toolbar_view_pager)
        var previousSoftInputMode: Int? = null
        fun overlayMode(enabled: Boolean) {
            if (enabled) {
                if (previousSoftInputMode == null) previousSoftInputMode = activity.window.attributes.softInputMode
                activity.window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
                drawer.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                terminalToolbar.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                activity.findViewById<View>(R.id.terminal_view).clearFocus()
            } else {
                previousSoftInputMode?.let { activity.window.setSoftInputMode(it) }
                previousSoftInputMode = null
                drawer.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
                terminalToolbar.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
            }
        }
        fun show(page: LinearLayout, button: Button) {
            activePage = page
            drawer.closeDrawers()
            for (p in listOf(dashboard, chatPage, toolsPage, projectsPage)) p.visibility = if (p == page) View.VISIBLE else View.GONE
            container.visibility = View.VISIBLE
            overlayMode(true)
            select(button)
        }
        fun showShell() {
            activePage = null
            container.visibility = View.GONE
            overlayMode(false)
            drawer.closeDrawers()
            activity.findViewById<View>(R.id.terminal_view).requestFocus()
            select(shell)
        }
        shell.setOnClickListener { showShell() }
        sessions.setOnClickListener {
            activePage = null
            container.visibility = View.GONE
            overlayMode(false)
            drawer.openDrawer(Gravity.START)
            select(sessions)
        }
        drawer.addDrawerListener(object : DrawerLayout.SimpleDrawerListener() {
            override fun onDrawerOpened(drawerView: View) { select(sessions) }
            override fun onDrawerClosed(drawerView: View) {
                select(when (activePage) { toolsPage -> tools; projectsPage -> projects; chatPage, dashboard -> chat; else -> shell })
            }
        })
        chat.setOnClickListener { show(chatPage, chat) }
        tools.setOnClickListener { show(toolsPage, tools) }
        projects.setOnClickListener { show(projectsPage, projects) }

        val homeScroll = ScrollView(activity)
        val homeContent = column()
        homeContent.setPadding(0, 0, 0, 0)
        homeScroll.addView(homeContent)
        add(dashboard, homeScroll, 0, 1f)
        add(homeContent, QuantumCore(activity), 180)
        val status = label("Lokale Android-Umgebung", 13f, cyan, true)
        add(homeContent, status)
        add(homeContent, label("DEIN WORKSPACE", 12f, muted, true))
        add(homeContent, action("Shell / Termux öffnen") { showShell() }, 54)
        add(homeContent, action("DOT Chat · Auftrag eingeben") { show(chatPage, chat) }, 54)
        add(homeContent, action("Sitzungen verwalten") { sessions.performClick() }, 54)
        add(homeContent, action("Werkzeuge & Linux") { show(toolsPage, tools) }, 54)
        add(homeContent, action("GitHub Projekte") { show(projectsPage, projects) }, 54)
        home.setOnClickListener {
            status.text = if (bridge.currentSession()?.isRunning == true) "● Terminal-Sitzung aktiv" else "○ Keine aktive Terminal-Sitzung"
            show(dashboard, chat)
        }

        val controls = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val workflowToggle = action("▸ Live-Workflow · Bereit") {}
        workflowToggle.contentDescription = "Live-Workflow auf- oder zuklappen"
        workflowToggle.gravity = Gravity.CENTER_VERTICAL or Gravity.START
        workflowToggle.maxLines = 2
        workflowToggle.ellipsize = android.text.TextUtils.TruncateAt.END
        workflowToggle.setPadding(dp(12), dp(3), dp(8), dp(3))
        val agentSettings = action("⚙") {}
        agentSettings.contentDescription = "Agent-Einstellungen"
        agentSettings.textSize = 17f
        controls.addView(workflowToggle, LinearLayout.LayoutParams(0, -2, 1f))
        controls.addView(agentSettings, LinearLayout.LayoutParams(dp(48), dp(48)).apply {
            marginStart = dp(7)
        })
        add(chatPage, controls)
        val workflowScroll = ScrollView(activity).apply {
            visibility = View.GONE
            background = surface()
            isFillViewport = true
        }
        val workflowText = label("Noch kein Auftrag.", 12f, cyan).apply {
            typeface = Typeface.MONOSPACE
            setTextIsSelectable(true)
            setPadding(dp(10), dp(8), dp(10), dp(8))
        }
        workflowScroll.addView(workflowText)
        add(chatPage, workflowScroll, 120)
        chatPage.addOnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom ->
            val available = bottom - top
            if (available > 0 && available != oldBottom - oldTop) {
                val limit = minOf(dp(132), available / 4)
                val params = workflowScroll.layoutParams
                if (params.height != limit) {
                    params.height = limit
                    workflowScroll.layoutParams = params
                }
            }
        }
        val workflowEntries = ArrayDeque<String>()
        var workflowOpen = false
        var liveTail = ""
        var externalWorkflowStatus: String? = null
        fun workflowTitle() {
            val state = loop.state.value
            val icon = if (workflowOpen) "▾" else "▸"
            val status = externalWorkflowStatus ?: when (state.phase) {
                LoopPhase.RUNNING -> "Läuft ${state.step}/${state.maxSteps}"
                LoopPhase.COMPLETED -> "${state.maxSteps}/${state.maxSteps} bestätigt"
                LoopPhase.ERROR -> "Fehler · ${state.step}/${state.maxSteps}"
                LoopPhase.IDLE -> "Bereit / gestoppt"
            }
            workflowToggle.text = "$icon Live-Workflow · $status"
        }
        fun renderWorkflow() {
            workflowText.text = (workflowEntries.joinToString("\n\n") + if (liveTail.isNotEmpty()) "\n\n" + liveTail else "").ifBlank { "Noch kein Auftrag." }
            workflowTitle()
            if (workflowOpen) workflowScroll.post { workflowScroll.fullScroll(View.FOCUS_DOWN) }
        }
        workflowToggle.setOnClickListener {
            workflowOpen = !workflowOpen
            workflowScroll.visibility = if (workflowOpen) View.VISIBLE else View.GONE
            renderWorkflow()
        }
        val scroll = ScrollView(activity)
        val messages = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(messages)
        add(chatPage, scroll, 0, 1f)
        fun message(value: String, user: Boolean = false) {
            val bubble = label(SecretRedactor.redact(value), 14f, if (user) white else cyan).apply {
                background = surface(user, violet)
                setTextIsSelectable(true)
                setPadding(dp(12), dp(10), dp(12), dp(10))
                enforceTouchTargets(this)
            }
            messages.addView(bubble, LinearLayout.LayoutParams(-2, -2).apply {
                gravity = if (user) Gravity.END else Gravity.START
                topMargin = dp(8)
            })
            scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
        }
        message("Wie kann ich dir helfen?")
        val input = EditText(activity).apply {
            hint = "Auftrag eingeben …"
            setSingleLine()
            setTextColor(white); setHintTextColor(muted)
            background = surface()
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        val composer = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val run = action("Senden") {}
        composer.addView(input, LinearLayout.LayoutParams(0, dp(52), 1f))
        composer.addView(run, LinearLayout.LayoutParams(dp(92), dp(52)).apply { marginStart = dp(7) })
        add(chatPage, composer)
        fun prepare(command: String) {
            show(chatPage, chat)
            input.setText(command)
            input.setSelection(input.text.length)
            chatPage.requestFocus()
        }
        fun beginWorkflow() {
            workflowEntries.clear()
            externalWorkflowStatus = null
            liveTail = ""
            workflowText.text = "Auftrag wird vorbereitet …"
            run.text = "Stopp"
            run.isEnabled = true
        }
        fun onAgentLog(line: String) {
            activity.runOnUiThread {
                if (line.startsWith("[LIVE]")) {
                    liveTail = line
                } else {
                    if (line.startsWith("[OUT]") || line.startsWith("[STEP") || line.startsWith("[ERR]") || line.startsWith("[DONE]")) liveTail = ""
                    workflowEntries.addLast(line)
                    while (workflowEntries.size > 100) workflowEntries.removeFirst()
                    while (workflowEntries.sumOf { it.length } > 30000 && workflowEntries.size > 1) workflowEntries.removeFirst()
                }
                externalWorkflowStatus = null
                renderWorkflow()
                val state = loop.state.value
                if (line.startsWith("[DONE]") || line.startsWith("[ERR]") || line.startsWith("[SHELL]") || line.startsWith("[STOP]")) {
                    message(line)
                }
                if (state.phase != LoopPhase.RUNNING) {
                    run.text = "Senden"
                    run.isEnabled = true
                } else {
                    if (run.isEnabled) run.text = "Stopp"
                }
            }
        }
        var extraIntent: ((String) -> Boolean)? = null
        run.setOnClickListener {
            if (loop.state.value.phase == LoopPhase.RUNNING) {
                run.text = "Stoppt …"
                run.isEnabled = false
                loop.stop { onAgentLog(it) }
            } else {
                val command = input.text.toString().trim()
                if (command.isNotEmpty()) {
                    message(command, true)
                    input.text.clear()
                    (activity.getSystemService(Context.INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager)?.hideSoftInputFromWindow(input.windowToken, 0)
                    input.clearFocus()
                    if (extraIntent?.invoke(command) != true) {
                        beginWorkflow()
                        loop.start(command, ::onAgentLog)
                    }
                }
            }
        }
        add(toolsPage, label("Werkzeuge", 18f, white, true))
        val toolSearch = EditText(activity).apply {
            hint = "Werkzeuge suchen"
            setSingleLine()
            setTextColor(white)
            setHintTextColor(muted)
            background = surface()
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }
        add(toolsPage, toolSearch, 48)
        val toolCount = label("", 12f, muted)
        add(toolsPage, toolCount)
        val toolScroll = ScrollView(activity)
        val toolContent = column().apply { setPadding(0, 0, 0, 0) }
        toolScroll.addView(toolContent)
        add(toolsPage, toolScroll, 0, 1f)
        fun openStartupAutopilot() {
            val enabled = DotStartupAutopilot.enabled(activity)
            val firstSetup = DotStartupAutopilot.firstSetup(activity)
            val dialog = android.app.AlertDialog.Builder(activity)
                .setTitle("Start-Autopilot")
                .setMessage(
                    "Status: ${DotStartupAutopilot.summary(activity)}\n\n" +
                    (if (firstSetup) "Einrichtung: Fehlende Werkzeuge werden beim Öffnen einmalig ergänzt. " else
                        "Die laufende Wartung ist optional. ") +
                    "Nur bei ungetaktetem Internet und mindestens 3 GiB freiem Speicher. " +
                    "GitHub-Konten, KI-Modelle, fremde Plugins und Linux-Distributionen werden nicht automatisch eingerichtet."
                )
                .setNegativeButton("Schließen", null)
            if (enabled) {
                dialog.setNeutralButton("Ausschalten") { _, _ ->
                    DotStartupAutopilot.setEnabled(activity, false)
                    openStartupAutopilot()
                }
                dialog.setPositiveButton("Status aktualisieren") { _, _ -> openStartupAutopilot() }
            } else {
                dialog.setPositiveButton("Automatische Wartung erlauben") { _, _ ->
                    DotStartupAutopilot.setEnabled(activity, true)
                    openStartupAutopilot()
                }
            }
            dialog.show()
        }
        fun confirmToolMaintenance() {
            android.app.AlertDialog.Builder(activity)
                .setTitle("Alle Werkzeug-Packs prüfen")
                .setMessage("Fehlende registrierte Termux-Pakete ergänzen und vorhandene aktualisieren? " +
                    "Nur ungetaktetes Internet, mindestens 3 GiB freier Speicher, keine zusätzlichen Distributionen. " +
                    "Der automatische Start bleibt unverändert.")
                .setNegativeButton("Abbrechen", null)
                .setPositiveButton("Einmal starten") { _, _ ->
                    if (DotStartupAutopilot.runOnce(activity)) {
                        openStartupAutopilot()
                    } else {
                        android.widget.Toast.makeText(activity, "Werkzeug-Wartung läuft bereits.", android.widget.Toast.LENGTH_SHORT).show()
                    }
                }.show()
        }
        val expandedToolSections = mutableSetOf<String>()
        fun fillToolRows(parent: LinearLayout, tools: List<DotTool>) {
            for (tool in tools) {
                val steps = if (tool.steps.size == 1) "1 Schritt" else "${tool.steps.size} Schritte"
                add(parent, action("${tool.title} · $steps") {
                    (activity.getSystemService(Context.INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager)?.hideSoftInputFromWindow(toolSearch.windowToken, 0)
                    toolSearch.clearFocus()
                    prepare(tool.request)
                }, 52)
            }
        }
        fun toolSection(key: String, name: String, count: Int, populate: (LinearLayout) -> Unit) {
            val rows = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(8), 0, 0, 0)
            }
            val toggle = action("") {}
            toggle.gravity = Gravity.CENTER_VERTICAL or Gravity.START
            toggle.textSize = 14f
            fun update() {
                val open = key in expandedToolSections
                toggle.text = "${if (open) "▾" else "▸"} $name · $count"
                toggle.contentDescription = "$name, $count, ${if (open) "aufgeklappt" else "zugeklappt"}"
                rows.visibility = if (open) View.VISIBLE else View.GONE
            }
            toggle.setOnClickListener {
                if (!expandedToolSections.add(key)) expandedToolSections.remove(key)
                update()
            }
            populate(rows)
            update()
            add(toolContent, toggle)
            toolContent.addView(rows, LinearLayout.LayoutParams(-1, -2))
        }
        fun renderTools(query: String) {
            toolContent.removeAllViews()
            val filter = query.trim().lowercase(java.util.Locale.ROOT)
            if (filter.isEmpty()) {
                toolCount.text = "${DotToolCatalog.tools.size} Werkzeuge · Gruppe zum Öffnen antippen"
                toolSection("shortcuts", "Schnellzugriff", 5) { rows ->
                    add(rows, action("Alle Werkzeug-Packs prüfen") { confirmToolMaintenance() }, 52)
                    add(rows, action("Start-Autopilot") { openStartupAutopilot() }, 52)
                    add(rows, action("Ubuntu öffnen") { prepare("Starte Ubuntu") }, 52)
                    add(rows, action("Ubuntu verlassen") { prepare("exit") }, 52)
                    add(rows, action("GitHub Workspace öffnen") { show(projectsPage, projects) }, 52)
                }
                val groups = DotToolCatalog.tools.groupBy { DotToolCategory.forTool(it.id) }
                for (category in DotToolCategory.values()) {
                    val tools = groups[category] ?: continue
                    toolSection(category.name, category.title, tools.size) { fillToolRows(it, tools) }
                }
            } else {
                val matching = DotToolCatalog.tools.filter {
                    (it.title + " " + it.request + " " + it.id).lowercase(java.util.Locale.ROOT).contains(filter)
                }
                toolCount.text = if (matching.size == 1) "1 Treffer" else "${matching.size} Treffer"
                fillToolRows(toolContent, matching)
                if (matching.isEmpty()) {
                    add(toolContent, label("Keine passenden Werkzeuge. Andere Suche eingeben.", 14f, muted))
                }
            }
            toolScroll.scrollTo(0, 0)
        }
        toolSearch.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                renderTools(s?.toString().orEmpty())
            }
            override fun afterTextChanged(s: android.text.Editable?) {}
        })
        renderTools("")
        // GitHub credentials can be saved locally; model credentials stay session-only.
        val projectScroll = ScrollView(activity)
        val projectContent = column().apply { setPadding(0, 0, 0, 0) }
        projectScroll.addView(projectContent)
        add(projectsPage, projectScroll, 0, 1f)
        add(projectContent, label("GitHub Workspace", 24f, white, true))
        add(projectContent, label("Öffentliche Projekte direkt laden. Für private Projekte und deine Projektliste: GitHub-Token mit Lesezugriff auf Repository-Inhalte und Metadaten.", 13f, muted))
        fun field(placeholder: String, password: Boolean = false) = EditText(activity).apply {
            hint = placeholder
            setSingleLine()
            inputType = if (password) android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD else android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            setTextColor(white); setHintTextColor(muted); background = surface()
            setPadding(dp(12), dp(10), dp(12), dp(10))
            isSaveEnabled = false
        }
        val tokenField = field("GitHub-Token", true).apply {
            if (android.os.Build.VERSION.SDK_INT >= 26) {
                importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
                imeOptions = imeOptions or android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
            }
        }
        val repoField = field("owner/repository oder GitHub-URL")
        val tokenState = label("Token-Speicher wird geprüft …", 13f, muted)
        add(projectContent, tokenState)
        add(projectContent, tokenField, 52)
        val projectStatus = label("Bereit", 13f, cyan, true)
        val report = label("", 13f, white).apply { setTextIsSelectable(true) }
        val resultList = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        var selected: GitHubProject? = null
        var sourceReview: SourceReview? = null
        var proposedPatch: String? = null
        var busy = false
        val executor = java.util.concurrent.Executors.newSingleThreadExecutor()
        val tokenStore = GitHubTokenStore(activity.applicationContext)
        var savedToken: String? = null
        var tokenStoreReady = false
        val authPrefs = activity.getSharedPreferences("dot-github-auth-mode", Context.MODE_PRIVATE)
        var useGitHubCli = authPrefs.getBoolean("use-cli", false)
        fun selectGitHubCli(value: Boolean) {
            useGitHubCli = value
            authPrefs.edit().putBoolean("use-cli", value).apply()
        }
        fun githubToken() = tokenField.text.toString().trim().ifBlank {
            if (useGitHubCli) GitHubCliRead.MODE else savedToken.orEmpty()
        }
        fun refreshTokenState() {
            tokenState.text = if (useGitHubCli) "GitHub-CLI-Anmeldung wird verwendet. Kein Token in DOT Chat kopiert."
                else if (savedToken != null) "GitHub-Token auf diesem Gerät gespeichert." else "Kein GitHub-Token gespeichert."
            tokenField.hint = if (savedToken != null) "Neuen GitHub-Token eingeben" else "GitHub-Token"
        }
        fun runTokenStorage(task: () -> String?, done: (String?) -> Unit) {
            busy = true
            executor.execute {
                val result = runCatching { task() }
                activity.runOnUiThread {
                    busy = false
                    tokenStoreReady = true
                    if (!activity.isDestroyed) result.fold(done) {
                        tokenState.text = "Token-Speicher nicht verfügbar. Token bei Bedarf entfernen und neu speichern."
                    }
                }
            }
        }
        if (android.os.Build.VERSION.SDK_INT >= 23) {
            runTokenStorage(tokenStore::read) { savedToken = it; refreshTokenState() }
        } else {
            tokenState.text = "GitHub-Token auf dieser Android-Version nur für die Sitzung."
        }
        add(projectContent, action("GitHub-Token speichern") {
            if (busy || !tokenStoreReady) return@action
            val candidate = tokenField.text.toString().trim()
            if (!GitHubTokenStore.valid(candidate)) {
                tokenState.text = "Bitte einen gültigen GitHub-Token ohne Leerzeichen eingeben."
                return@action
            }
            runTokenStorage({ tokenStore.save(candidate); candidate }) {
                savedToken = it
                selectGitHubCli(false)
                // Only clear the same value; don't erase a newer edit during I/O.
                if (tokenField.text.toString().trim() == candidate) tokenField.text.clear()
                selected = null
                sourceReview = null
                proposedPatch = null
                repoField.text.clear()
                projectStatus.text = "Bereit"
                report.text = ""
                resultList.removeAllViews()
                refreshTokenState()
            }
        }.apply { isEnabled = android.os.Build.VERSION.SDK_INT >= 23 }, 52)
        add(projectContent, action("GitHub-Token entfernen") {
            if (busy || !tokenStoreReady) return@action
            runTokenStorage({ tokenStore.clear(); null }) {
                savedToken = null
                selectGitHubCli(false)
                tokenField.text.clear()
                sourceReview = null
                proposedPatch = null
                selected = null
                repoField.text.clear()
                report.text = ""
                resultList.removeAllViews()
                projectStatus.text = "Bereit"
                refreshTokenState()
            }
        }.apply { isEnabled = android.os.Build.VERSION.SDK_INT >= 23 }, 52)
        add(projectContent, repoField, 52)
        fun <T> request(task: () -> T, done: (T) -> Unit) {
            if (busy) return
            busy = true
            projectStatus.text = "GitHub-Anfrage läuft …"
            executor.execute {
                try {
                    val result = task()
                    activity.runOnUiThread {
                        busy = false
                        if (!activity.isDestroyed) {
                            projectStatus.text = "GitHub-Anfrage abgeschlossen"
                            done(result)
                        }
                    }
                } catch (e: Exception) {
                    activity.runOnUiThread {
                        busy = false
                        if (!activity.isDestroyed) projectStatus.text = "Fehler: " + SecretRedactor.redact(e.message ?: "Anfrage fehlgeschlagen")
                    }
                }
            }
        }
        fun displayProject(p: GitHubProject) {
            selected = p
            sourceReview = null
            proposedPatch = null
            repoField.setText(p.fullName)
            report.text = p.fullName + "\n" + (if (p.privateRepo) "Privat" else "Öffentlich") + " · " + p.defaultBranch + "\n" + p.language + "\n" + p.description
        }
        fun startWorkspace(command: String, announcement: String) {
            if (busy || loop.state.value.phase == LoopPhase.RUNNING) {
                projectStatus.text = "Bitte den laufenden Auftrag beenden lassen."
                return
            }
            show(chatPage, chat)
            message(announcement)
            beginWorkflow()
            loop.start(command, ::onAgentLog)
        }
        fun openAndClone(p: GitHubProject) {
            displayProject(p)
            startWorkspace(GitHubWorkspace.cloneCommand(p), "Lokalen Workspace vorbereiten: " + p.fullName)
        }

        add(projectContent, action("Repository öffnen") {
            val name = repoField.text.toString()
            val token = githubToken()
            selected = null
            sourceReview = null
            proposedPatch = null
            report.text = ""
            request({ GitHubWorkspace.load(name, token) }) { openAndClone(it) }
        }, 52)
        add(projectContent, projectStatus)

        val offlineRows = column()
        val projectMemory = activity.getSharedPreferences("dot-local-project-notes-v1", Context.MODE_PRIVATE)
        fun showOfflineProjects(names: List<String>) {
            offlineRows.removeAllViews()
            if (names.isEmpty()) add(offlineRows, label("Noch keine lokalen Projekte vorhanden.", 13f, muted))
            for (name in names) add(offlineRows, action(name) {
                val note = field("Projektnotiz")
                note.setSingleLine(false)
                note.minLines = 3
                note.filters = arrayOf(android.text.InputFilter.LengthFilter(4000))
                note.setText(projectMemory.getString(name, "").orEmpty())
                android.app.AlertDialog.Builder(activity)
                    .setTitle(name)
                    .setMessage("Projekt-Gedächtnis · lokale Notiz. Keine Schlüssel oder Tokens eingeben.")
                    .setView(note)
                    .setPositiveButton("Notiz speichern") { _, _ ->
                        projectMemory.edit().putString(name, note.text.toString()).apply()
                    }
                    .setNeutralButton("Lokal öffnen") { _, _ ->
                        startWorkspace(GitHubWorkspace.openLocalCommand(name), "Offline-Workspace öffnen: " + name)
                    }
                    .setNegativeButton("Schließen", null).show()
            }, 52)
        }
        add(projectContent, action("Offline-Projekte anzeigen") {
            request(GitHubWorkspace::localProjects) { names ->
                showOfflineProjects(names)
                projectStatus.text = names.size.toString() + " lokale Projekte"
                // Bring newly loaded projects into view, including after process restart.
                projectScroll.post {
                    if (projectScroll.isShown) projectScroll.smoothScrollTo(0, offlineRows.top)
                }
            }
        }, 52)
        add(projectContent, offlineRows)
        fun newProject(publish: Boolean) {
            val name = field(if (publish) "owner/repository" else "Projektname")
            val dialog = android.app.AlertDialog.Builder(activity)
                .setTitle(if (publish) "Privates GitHub-Repository anlegen" else "Neues lokales Projekt")
                .setMessage(if (publish) "Erstellt ein leeres privates Repository auf GitHub und klont es lokal. Erfordert gh auth login und Berechtigung. Kein Commit oder Push." else "Legt ein leeres Git-Repository auf diesem Gerät an. Kein Internet und keine Veröffentlichung nötig.")
                .setView(name)
                .setPositiveButton("Anlegen", null)
                .setNegativeButton("Abbrechen", null).create()
            dialog.setOnShowListener {
                dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                    try {
                        val input = name.text.toString().trim()
                        val command = GitHubWorkspace.createWorkspaceCommand(input, publish)
                        if (busy || loop.state.value.phase == LoopPhase.RUNNING) {
                            name.error = "Bitte den laufenden Auftrag beenden lassen."
                        } else {
                            dialog.dismiss()
                            startWorkspace(command, "Neues Projekt anlegen: " + input)
                        }
                    } catch (e: IllegalArgumentException) {
                        name.error = e.message ?: "Ungültiger Projektname."
                    }
                }
            }
            dialog.show()
        }
        add(projectContent, action("Neues lokales Projekt") { newProject(false) }, 52)
        add(projectContent, action("Privates GitHub-Repo anlegen") { newProject(true) }, 52)
        add(projectContent, action("Meine GitHub-Projekte laden") {
            val token = githubToken()
            request({ GitHubWorkspace.list(token) }) { list ->
                resultList.removeAllViews()
                projectStatus.text = "${list.size} Projekte geladen (max. 500)"
                for (p in list) add(resultList, action(p.fullName) { openAndClone(p) }, 48)
            }
        }, 52)
        add(projectContent, action("Projekt analysieren & Vorschläge") {
            val p = selected
            val token = githubToken()
            if (p == null) projectStatus.text = "Bitte zuerst ein Repository öffnen."
            else request({ GitHubWorkspace.analyze(p, token) }) { report.text = SecretRedactor.redact(it) }
        }, 52)
        add(projectContent, action("GitHub-Verlauf anzeigen") {
            val p = selected
            val token = githubToken()
            if (p == null) projectStatus.text = "Bitte zuerst ein Repository öffnen."
            else request({ GitHubWorkspace.history(p, token) }) { report.text = it }
        }, 52)
        add(projectContent, label("CODE REVIEW · KI OPTIONAL", 12f, cyan, true))
        add(projectContent, label("Bis zu 8 ausgewählte Dateien, maximal 28.000 Zeichen. Vorschau prüfen; automatische Redaktion erkennt nicht alle Geheimnisse.", 12f, muted))
        add(projectContent, action("Quelltext-Stichprobe laden") {
            val p = selected
            val token = githubToken()
            if (p == null) projectStatus.text = "Bitte zuerst ein Repository öffnen."
            else {
                sourceReview = null
                proposedPatch = null
                request({ GitHubWorkspace.sourceReview(p, token) }) {
                    if (selected == p) {
                        sourceReview = it
                        report.text = it.preview()
                        projectStatus.text = "Stichprobe geladen; keine Daten an KI gesendet."
                    }
                }
            }
        }, 52)
        val gatewayField = field("HTTPS-Modell-Gateway, z. B. https://…/v1")
        val modelField = field("Modellname: free / local für Route Hunter")
        val modelKeyField = field("Modell-API-Key (nur Sitzung)", true)
        add(projectContent, gatewayField, 52)
        add(projectContent, modelField, 52)
        add(projectContent, modelKeyField, 52)
        add(projectContent, label("Free Route Hunter: HTTPS-Adresse mit /v1, Modell free oder local und separater Router-Key. Der Test sendet keine Projektdateien.", 12f, muted))
        add(projectContent, action("Kostenlose Modellroute testen") {
            val gateway = gatewayField.text.toString().trim()
            val model = modelField.text.toString().trim()
            val key = modelKeyField.text.toString().trim()
            request({ CodeReviewClient.probeHunter(gateway, model, key) }) { alias ->
                projectStatus.text = "Kostenlose Modellantwort bestätigt (" + alias + ")."
            }
        }, 52)
        add(projectContent, action("Stichprobe mit KI analysieren") {
            val review = sourceReview
            val gateway = gatewayField.text.toString().trim()
            val model = modelField.text.toString().trim()
            val key = modelKeyField.text.toString().trim()
            if (review == null || busy) projectStatus.text = "Zuerst eine Quelltext-Stichprobe laden."
            else {
                val endpoint = try { CodeReviewClient.endpoint(gateway) } catch (e: Exception) {
                    projectStatus.text = "Gültiges HTTPS-Gateway erforderlich."
                    return@action
                }
                if (model.isBlank()) { projectStatus.text = "Modellnamen eingeben."; return@action }
                android.app.AlertDialog.Builder(activity)
                    .setTitle("Quelltext an Modell senden?")
                    .setMessage("Projekt: " + review.project + "\nDateien: " + review.files.size +
                        "\nZiel: " + endpoint + "\nModell: " + model +
                        "\n\nDer Server erhält die zuvor angezeigte Stichprobe, möglicherweise private Inhalte. Geheimnisfilter sind nicht vollständig. Kosten und Datenschutz hängen vom gewählten Anbieter ab. GitHub-Token werden nicht mitgesendet.")
                    .setNegativeButton("Abbrechen", null)
                    .setPositiveButton("Einmalig senden") { _, _ ->
                        request({ CodeReviewClient.analyze(review, gateway, model, key) }) {
                            if (sourceReview == review) report.text = "KI-Vorschläge · " + review.commit.take(12) + "\nKeine Änderungen ausgeführt.\n\n" + it
                        }
                    }.show()
            }
        }, 52)
        add(projectContent, label("KI-PATCH · VORSCHLAG", 12f, cyan, true))
        val patchTask = field("Konkrete Verbesserung beschreiben")
        add(projectContent, patchTask, 52)
        add(projectContent, action("KI-Patch entwerfen") {
            val review = sourceReview
            val task = patchTask.text.toString().trim()
            val gateway = gatewayField.text.toString().trim()
            val model = modelField.text.toString().trim()
            val key = modelKeyField.text.toString().trim()
            if (review == null || busy) { projectStatus.text = "Zuerst Quelltext-Stichprobe laden."; return@action }
            if (task.isBlank() || task.length > 1000 || model.isBlank()) { projectStatus.text = "Auftrag und Modell eingeben."; return@action }
            val endpoint = try { CodeReviewClient.endpoint(gateway) } catch (_: Exception) {
                projectStatus.text = "Gültiges HTTPS-Gateway erforderlich."; return@action
            }
            proposedPatch = null
            android.app.AlertDialog.Builder(activity)
                .setTitle("KI-Patch anfordern?")
                .setMessage("Projekt: " + review.project + "\nZiel: " + endpoint + "\nModell: " + model +
                    "\nAuftrag und geeignete vollständige Quelldateien werden an den Server übertragen. Geheimnisfilter sind nicht vollständig. Kosten hängen vom Anbieter ab. Noch keine Codeänderung.")
                .setNegativeButton("Abbrechen", null)
                .setPositiveButton("Einmalig senden") { _, _ ->
                    request({ CodeReviewClient.proposePatch(review, task, gateway, model, key) }) {
                        if (sourceReview == review) {
                            proposedPatch = it
                            report.text = "PATCH-VORSCHLAG · " + review.commit.take(12) + "\nNicht angewendet.\n\n" + it
                        }
                    }
                }.show()
        }, 52)
        add(projectContent, action("Patch erneut anzeigen") {
            val patch = proposedPatch
            if (patch == null) projectStatus.text = "Kein gültiger Patch vorhanden."
            else report.text = patch
        }, 52)
        fun preparePatch(apply: Boolean) {
            val p = selected
            val review = sourceReview
            val patch = proposedPatch
            if (p == null || review == null || patch == null) {
                projectStatus.text = "Zuerst einen gültigen Patch erzeugen."
                return
            }
            try {
                prepare(GitHubWorkspace.patchCommand(p, review, patch, apply))
            } catch (e: Exception) {
                projectStatus.text = "Patch abgelehnt: " + SecretRedactor.redact(e.message.orEmpty())
            }
        }
        add(projectContent, action("Patch lokal prüfen (git apply --check)") { preparePatch(false) }, 52)
        add(projectContent, action("Geprüften Patch lokal anwenden") {
            val patch = proposedPatch
            if (patch == null) { projectStatus.text = "Kein gültiger Patch vorhanden."; return@action }
            android.app.AlertDialog.Builder(activity)
                .setTitle("Patch prüfen und lokal anwenden?")
                .setMessage("Nur mit sauberem Klon auf exakt dem analysierten Commit. Vom Basisbranch wird ein lokaler DOT-Arbeitsbranch angelegt. Der Patch wird vorgemerkt und der Diff angezeigt. Kein Commit, Push oder Test automatisch.\n\n" + patch)
                .setNegativeButton("Abbrechen", null)
                .setPositiveButton("Auftrag vorbereiten") { _, _ -> preparePatch(true) }.show()
        }, 52)
        add(projectContent, report)
        add(projectContent, label("LOKALER WORKSPACE", 12f, muted, true))
        add(projectContent, label("Private Klone benötigen separat gh auth login in der Shell. Tokens werden nicht an die Shell übergeben. Befehle vor dem Senden prüfen.", 12f, muted))
        fun projectAction(name: String, command: (GitHubProject) -> String) {
            add(projectContent, action(name) {
                val p = selected
                if (p == null) projectStatus.text = "Bitte zuerst ein Repository öffnen."
                else prepare(command(p))
            }, 52)
        }
        projectAction("Projekt lokal klonen") { GitHubWorkspace.cloneCommand(it) }
        add(projectContent, action("npm-Abhängigkeiten vorbereiten") {
            val p = selected
            if (p == null) projectStatus.text = "Bitte zuerst ein Repository öffnen."
            else android.app.AlertDialog.Builder(activity)
                .setTitle("Abhängigkeiten herunterladen?")
                .setMessage("Nur npm mit Lockdatei und öffentlicher npm-Registry. Installationsskripte bleiben deaktiviert. Dieser Schritt braucht Internet; andere Stacks werden nicht ungeprüft installiert.")
                .setNegativeButton("Abbrechen", null)
                .setPositiveButton("Vorbereiten") { _, _ ->
                    startWorkspace(GitHubWorkspace.npmOfflinePrepareCommand(p.fullName), "npm-Abhängigkeiten vorbereiten: " + p.fullName)
                }.show()
        }, 52)
        projectAction("Lokalen Git-Status prüfen") { GitHubWorkspace.statusCommand(it.fullName) }
        projectAction("Nach Updates suchen (git fetch)") { GitHubWorkspace.fetchCommand(it.fullName) }
        projectAction("Lokales Update (nur Fast-forward)") { GitHubWorkspace.updateCommand(it.fullName) }
        add(projectContent, label("DEVELOPMENT CENTER", 12f, cyan, true))
        add(projectContent, label("Änderungen in der Shell bearbeiten und gezielt mit git add <Datei> vormerken. Prüfe Diff und Tests, bevor du commitest. Jeder Button bereitet einen Auftrag im DOT Chat vor; nichts wird automatisch veröffentlicht.", 12f, muted))
        add(projectContent, action("GitHub CLI installieren") {
            prepare("Installiere GitHub CLI")
        }, 52)
        add(projectContent, action("Mit GitHub im Browser anmelden") {
            if (busy || loop.state.value.phase == LoopPhase.RUNNING) return@action
            android.app.AlertDialog.Builder(activity)
                .setTitle("GitHub verbinden")
                .setMessage("Die offizielle GitHub CLI öffnet die einmalige Freigabe auf github.com. Nutze eine normale Termux-Sitzung. Nach erfolgreicher Anmeldung hier „GitHub-Anmeldung prüfen und verwenden“ wählen. Zugangsdaten bleiben in der GitHub CLI.")
                .setPositiveButton("Anmeldung starten") { _, _ ->
                    showShell()
                    loop.start("shell: " + GitHubCliRead.LOGIN, ::onAgentLog)
                }
                .setNegativeButton("Abbrechen", null).show()
        }, 52)
        add(projectContent, action("GitHub-Anmeldung prüfen und verwenden") {
            if (busy || loop.state.value.phase == LoopPhase.RUNNING) return@action
            request({
                val login = org.json.JSONObject(GitHubCliRead.get("/user")).optString("login")
                check(login.matches(Regex("[A-Za-z0-9][A-Za-z0-9-]{0,38}"))) { "GitHub-Konto nicht bestätigt." }
                login
            }) { login ->
                selectGitHubCli(true)
                tokenField.text.clear()
                selected = null; sourceReview = null; proposedPatch = null
                repoField.text.clear(); report.text = ""; resultList.removeAllViews()
                refreshTokenState()
                projectStatus.text = "GitHub-Konto bestätigt: $login. Private Repos brauchen die passende Freigabe."
                message("GitHub verbunden: $login. Kein Token wurde in DOT Chat kopiert.")
            }
        }, 52)
        add(projectContent, action("GitHub-CLI-Verknüpfung trennen") {
            if (busy || loop.state.value.phase == LoopPhase.RUNNING) return@action
            selectGitHubCli(false)
            selected = null; sourceReview = null; proposedPatch = null
            repoField.text.clear(); report.text = ""; resultList.removeAllViews()
            refreshTokenState()
            projectStatus.text = "DOT-Chat-Verknüpfung getrennt. GitHub CLI in Termux bleibt separat angemeldet."
        }, 52)
        projectAction("DOT-Arbeitsbranch erstellen") { GitHubWorkspace.branchCommand(it) }
        projectAction("Diff & Whitespace prüfen") { GitHubWorkspace.diffCommand(it.fullName) }
        projectAction("Vollständigen Diff anzeigen") { GitHubWorkspace.fullDiffCommand(it.fullName) }
        add(projectContent, action("Python-Projekttests vorbereiten") {
            val p = selected
            if (p == null) projectStatus.text = "Bitte zuerst ein Repository öffnen."
            else android.app.AlertDialog.Builder(activity)
                .setTitle("Lokalen Testcode ausführen?")
                .setMessage(p.fullName + ": unittest aus tests/ auf dem DOT-Arbeitsbranch. Testcode hat die Rechte der Termux-Sitzung; nur bei vertrauenswürdigem Code fortfahren. Es werden keine Abhängigkeiten installiert.")
                .setNegativeButton("Abbrechen", null)
                .setPositiveButton("Auftrag vorbereiten") { _, _ -> prepare(GitHubWorkspace.pythonTestsCommand(p.fullName)) }.show()
        }, 52)
        projectAction("Vorgemerkte Änderungen committen") { GitHubWorkspace.commitCommand(it.fullName) }
        projectAction("Arbeitsbranch pushen & Entwurfs-PR") { GitHubWorkspace.draftPullRequestCommand(it) }
        add(projectContent, label("DEINE REPOSITORIES", 12f, muted, true))
        add(projectContent, resultList)
        // Optional model planning shares the session-only gateway settings.
        var plannerEndpoint: String? = null
        var plannerModel: String? = null
        agentSettings.setOnClickListener {
            val settingsContent = column()
            val gateway = field("HTTPS-Modell-Gateway")
            val model = field("Modellname")
            val key = field("Modell-API-Key (nur Sitzung)", true)
            gateway.setText(gatewayField.text)
            model.setText(modelField.text)
            key.setText(modelKeyField.text)
            val enable = CheckBox(activity).apply {
                text = "KI-Werkzeugauswahl für unbekannte Aufträge"
                setTextColor(white)
                isChecked = plannerEndpoint != null
            }
            add(settingsContent, label("Lokale Standardaufträge laufen ohne KI. Bei aktivierter KI-Planung werden unbekannte Aufträge an dein Gateway gesendet. Es sind nur registrierte Werkzeuge zulässig; Systemänderungen aus einem KI-Plan erfordern Freigabe. Anbieter können Kosten verursachen.", 13f, muted))
            add(settingsContent, gateway, 52)
            add(settingsContent, model, 52)
            add(settingsContent, key, 52)
            add(settingsContent, enable)
            val settingsScroll = ScrollView(activity).apply { addView(settingsContent) }
            android.app.AlertDialog.Builder(activity)
                .setTitle("DOT Agent konfigurieren")
                .setView(settingsScroll)
                .setNegativeButton("Abbrechen", null)
                .setPositiveButton("Übernehmen") { _, _ ->
                    val endpoint = if (enable.isChecked) try { CodeReviewClient.endpoint(gateway.text.toString()) }
                        catch (_: Exception) { null } else null
                    if (enable.isChecked && (endpoint == null || model.text.toString().isBlank())) {
                        message("KI-Planer nicht aktiviert: gültiges HTTPS-Gateway und Modell erforderlich.")
                    } else {
                        gatewayField.setText(gateway.text)
                        modelField.setText(model.text)
                        modelKeyField.setText(key.text)
                        plannerEndpoint = endpoint
                        plannerModel = if (endpoint != null) model.text.toString().trim() else null
                        message(if (endpoint != null) "KI-Planer für dieses Gateway aktiviert." else "KI-Planer deaktiviert. Lokale Werkzeuge bleiben verfügbar.")
                    }
                    key.text.clear()
                }.show()
        }

        fun <T> chatRequest(title: String, task: () -> T, done: (T) -> Unit) {
            if (busy) { message("Eine Projekt- oder Modellanfrage läuft bereits."); return }
            busy = true
            beginWorkflow()
            run.isEnabled = false
            run.text = "Lädt …"
            externalWorkflowStatus = title
            workflowEntries.addLast("[STEP] " + title)
            renderWorkflow()
            executor.execute {
                try {
                    val result = task()
                    activity.runOnUiThread {
                        busy = false
                        if (!activity.isDestroyed) {
                            run.isEnabled = true
                            run.text = "Senden"
                            externalWorkflowStatus = "Anfrage abgeschlossen"
                            workflowEntries.addLast("[OK] " + title + " abgeschlossen")
                            renderWorkflow()
                            done(result)
                        }
                    }
                } catch (e: Exception) {
                    activity.runOnUiThread {
                        busy = false
                        if (!activity.isDestroyed) {
                            run.isEnabled = true
                            run.text = "Senden"
                            val error = SecretRedactor.redact(e.message ?: "Anfrage fehlgeschlagen")
                            externalWorkflowStatus = "Fehler"
                            workflowEntries.addLast("[ERR] " + error)
                            renderWorkflow()
                            message("Fehler: " + error)
                        }
                    }
                }
            }
        }

        fun explainWorkflow(p: GitHubProject?): String {
            val state = loop.state.value
            val result = workflowEntries.toList().asReversed().firstOrNull {
                it.startsWith("[ERR]") || it.startsWith("[DONE]") || it.startsWith("[STOP]") ||
                    it.startsWith("[OK]") || it.startsWith("[STEP")
            }?.take(240)
            return listOfNotNull(
                "Agent im Überblick",
                p?.let { "Projekt: " + it.fullName } ?: "Noch kein Projekt ausgewählt.",
                externalWorkflowStatus?.let { "Zuletzt: $it" },
                if (state.phase == LoopPhase.RUNNING) "Lokaler Schritt ${state.step}/${state.maxSteps}: ${state.lastSummary}" else null,
                result,
                if (result == null && state.phase != LoopPhase.RUNNING && externalWorkflowStatus == null)
                    "Noch kein Arbeitsschritt protokolliert." else null,
                "Prüfnachweise stehen im Live-Workflow. Eine Empfehlung allein ändert keine Dateien."
            ).joinToString("\n")
        }

        fun confirmLocalDevelopment(p: GitHubProject) {
            fun execute(normalize: Boolean) {
                if (selected != p || busy || loop.state.value.phase == LoopPhase.RUNNING) {
                    message("Projekt oder Auftrag hat sich geändert. Lokalen Schritt erneut starten.")
                    return
                }
                val steps = DotLocalDevelopment.steps(p, normalize)
                show(chatPage, chat)
                beginWorkflow()
                message("Lokaler Entwicklungsdurchlauf: ${p.fullName}\n" +
                    steps.mapIndexed { i, step -> "${i + 1}. ${step.title}" }.joinToString("\n") +
                    "\nKein Projektcode wird ausgeführt. Kein Push oder Merge.")
                loop.startSteps(steps) { line ->
                    onAgentLog(line)
                    if (line.startsWith("[DONE]") || line.startsWith("[ERR]")) {
                        val evidence = workflowEntries.toList().filter { it.startsWith("[OUT]") }.takeLast(3)
                            .joinToString("\n") { it.removePrefix("[OUT] ").take(550) }
                        if (evidence.isNotBlank()) message("Lokales Ergebnis · ${p.fullName}\n$evidence")
                    }
                }
            }
            android.app.AlertDialog.Builder(activity)
                .setTitle("Lokaler Entwicklungsschritt")
                .setMessage(p.fullName + "\n\nBranch, Commit und Änderungen prüfen. Optional: Nur einen fehlenden Abschlusszeilenumbruch in README.md ergänzen. Änderungen ausschließlich auf einem lokalen DOT-Arbeitsbranch. Keine Buildskripte, kein Push oder Merge.")
                .setNegativeButton("Abbrechen", null)
                .setNeutralButton("Nur prüfen") { _, _ -> execute(false) }
                .setPositiveButton("README ggf. korrigieren") { _, _ -> execute(true) }
                .show()
        }

        fun showProjectCockpit(p: GitHubProject, token: String, integrationsOnly: Boolean, auto: Boolean) {
            chatRequest(if (integrationsOnly) "Integrationsmöglichkeiten prüfen" else "Projektstand und nächste Schritte erfassen",
                { GitHubWorkspace.projectCockpit(p, token, integrationsOnly) + "\n\n" + DotLocalDevelopment.localSummary(p) }) { snapshot ->
                if (selected != p) displayProject(p)
                report.text = snapshot
                message(snapshot)
                if (auto) confirmLocalDevelopment(p)
            }
        }

        add(projectContent, action("Aktueller Stand & nächste Schritte") {
            val p = selected
            if (p == null) projectStatus.text = "Bitte zuerst ein Repository öffnen."
            else {
                show(chatPage, chat)
                showProjectCockpit(p, githubToken(), false, false)
            }
        }, 52)
        add(projectContent, action("Integrationsvorschläge") {
            val p = selected
            if (p == null) projectStatus.text = "Bitte zuerst ein Repository öffnen."
            else {
                show(chatPage, chat)
                showProjectCockpit(p, githubToken(), true, false)
            }
        }, 52)
        add(projectContent, action("Lokalen Entwicklungsschritt starten") {
            val p = selected
            if (p == null) projectStatus.text = "Bitte zuerst ein Repository öffnen."
            else confirmLocalDevelopment(p)
        }, 52)

        fun resolveProject(name: String?, current: GitHubProject?, token: String): GitHubProject {
            if (name == null) return current ?: error("Repository angeben, z. B. Lade Repository owner/name.")
            val full = GitHubWorkspace.normalize(name)
            if (full != null) return GitHubWorkspace.load(full, token)
            require(token.isNotBlank()) {
                "Für Projektnamen ohne Besitzer melde dich bei GitHub an oder verwende owner/name (z. B. Lade Repository octocat/Hello-World)."
            }
            val matches = GitHubWorkspace.list(token).filter { it.fullName.substringAfter('/').equals(name, true) }
            require(matches.size == 1) { if (matches.isEmpty()) "Projekt nicht gefunden. owner/name eingeben." else "Mehrere Projekte mit diesem Namen. owner/name eingeben." }
            return matches.first()
        }

        extraIntent = route@ { command ->
            if (DotToolMaintenance.isManualRequest(command)) {
                message("Werkzeug-Wartung: wartet auf Freigabe. Dabei wird kein Repository geöffnet oder geklont.")
                confirmToolMaintenance()
                return@route true
            }
            val intent = DotProjectIntent.parse(command)
            if (intent != null) {
                val token = githubToken()
                val current = selected
                if (intent.operation == ProjectOperation.EXPLAIN) {
                    message(explainWorkflow(current))
                } else if (intent.operation in setOf(ProjectOperation.ADVISE, ProjectOperation.INTEGRATIONS, ProjectOperation.AUTOPLAN)) {
                    val integrations = intent.operation == ProjectOperation.INTEGRATIONS
                    val auto = intent.operation == ProjectOperation.AUTOPLAN
                    if (intent.name == null && current == null) {
                        message("Noch kein Projekt ausgewählt. Schreib zum Beispiel: Lade Repository owner/name. Danach: Was würdest du mir empfehlen?")
                    } else if (intent.name == null) {
                        showProjectCockpit(checkNotNull(current), token, integrations, auto)
                    } else {
                        chatRequest("Projektstand und nächste Schritte erfassen", {
                            val p = resolveProject(intent.name, current, token)
                            p to (GitHubWorkspace.projectCockpit(p, token, integrations) + "\n\n" + DotLocalDevelopment.localSummary(p))
                        }) { (p, snapshot) ->
                            if (selected != p) displayProject(p)
                            report.text = snapshot
                            message(snapshot)
                            if (auto) confirmLocalDevelopment(p)
                        }
                    }
                } else if (intent.operation == ProjectOperation.LOCAL_STATUS) {
                    if (current == null) message("Noch kein GitHub-Projekt gewählt. Öffne zuerst ein Repository im GitHub-Tab, um seinen lokalen Git-Status zu prüfen.")
                    else {
                        externalWorkflowStatus = null
                        loop.start(GitHubWorkspace.statusCommand(current.fullName), ::onAgentLog)
                    }
                } else if (intent.operation == ProjectOperation.AUDIT || intent.operation == ProjectOperation.REPAIR) {
                    if (current == null) {
                        message("Noch kein GitHub-Projekt gewählt. Öffne das betroffene Repository und sende den Auftrag erneut.")
                    } else {
                        chatRequest("Projekt-Diagnose starten", { GitHubWorkspace.diagnose(current, token) }) { diagnosis ->
                            report.text = diagnosis
                            if (intent.operation == ProjectOperation.REPAIR) {
                                patchTask.setText(intent.task.orEmpty())
                                message(diagnosis + "\n\nReparaturauftrag im GitHub Workspace vorbereitet. Keine Dateien geändert. Für einen Patch: Quelltext-Stichprobe prüfen.")
                            } else message(diagnosis)
                        }
                    }
                } else if (intent.operation == ProjectOperation.HISTORY) {
                    if (intent.name == null && current == null) {
                        message("Noch kein GitHub-Projekt gewählt. Öffne ein Repository im GitHub-Tab oder schreibe: Zeige Git Verlauf von owner/repository.")
                    } else {
                        chatRequest("GitHub-Verlauf laden", {
                            val p = if (intent.name == null) checkNotNull(current) else resolveProject(intent.name, current, token)
                            GitHubWorkspace.history(p, token)
                        }) { history ->
                            report.text = history
                            message(history)
                        }
                    }
                } else if (intent.operation == ProjectOperation.LIST) {
                    chatRequest("GitHub-Projektliste laden", { GitHubWorkspace.list(token) }) { list ->
                        resultList.removeAllViews()
                        for (p in list) add(resultList, action(p.fullName) { openAndClone(p) }, 48)
                        val result = list.take(35).joinToString("\n") { it.fullName }
                        message("${list.size} Projekte geladen:\n" + result + if (list.size > 35) "\nWeitere Projekte im GitHub Workspace." else "")
                    }
                } else {
                    chatRequest("GitHub-Projekt laden", {
                        val p = resolveProject(intent.name, current, token)
                        val analysis = if (intent.operation == ProjectOperation.ANALYZE) GitHubWorkspace.analyze(p, token) else null
                        p to analysis
                    }) { (p, analysis) ->
                        displayProject(p)
                        when (intent.operation) {
                            ProjectOperation.OPEN -> message("Repository geladen: " + p.fullName + "\nBranch: " + p.defaultBranch + "\nSprache: " + p.language + "\nAuftrag: Analysiere Projekt")
                            ProjectOperation.DRAFT -> {
                                patchTask.setText(intent.task.orEmpty())
                                projectStatus.text = "Auftrag vorbereitet. Quelltext-Stichprobe vor der KI-Anfrage prüfen."
                                message("Entwicklungsauftrag für " + p.fullName + " im GitHub Workspace vorbereitet. Keine Daten an KI gesendet und nichts geändert.")
                                show(projectsPage, projects)
                            }
                            ProjectOperation.ANALYZE -> {
                                report.text = SecretRedactor.redact(analysis.orEmpty())
                                message(analysis.orEmpty())
                            }
                            ProjectOperation.CLONE, ProjectOperation.STATUS, ProjectOperation.UPDATE -> {
                                val shellCommand = when (intent.operation) {
                                    ProjectOperation.CLONE -> GitHubWorkspace.cloneCommand(p)
                                    ProjectOperation.STATUS -> GitHubWorkspace.statusCommand(p.fullName)
                                    else -> GitHubWorkspace.updateCommand(p.fullName)
                                }
                                externalWorkflowStatus = null
                                loop.start(shellCommand, ::onAgentLog)
                            }
                            else -> Unit
                        }
                    }
                }
                return@route true
            }
            if (DotToolCatalog.resolve(command) != null || DotCommandPlanner.plan(command) != null) return@route false
            val endpoint = plannerEndpoint ?: return@route false
            val gateway = gatewayField.text.toString().trim()
            val model = modelField.text.toString().trim()
            val key = modelKeyField.text.toString().trim()
            val currentEndpoint = try { CodeReviewClient.endpoint(gateway) } catch (_: Exception) { null }
            if (endpoint != currentEndpoint || model != plannerModel) {
                message("Gateway geändert. KI-Planer in Agent-Einstellungen erneut freigeben.")
                return@route true
            }
            chatRequest("KI-Werkzeugplan erstellen", { CodeReviewClient.planTools(command, gateway, model, key) }) { ids ->
                val steps = DotToolCatalog.byIds(ids)
                val toolsForPlan = ids.map { id -> DotToolCatalog.tools.first { it.id == id } }
                val titles = toolsForPlan.joinToString("\n") { it.title }
                workflowEntries.addLast("[PLAN] " + titles)
                renderWorkflow()
                if (toolsForPlan.any { it.writes }) {
                    android.app.AlertDialog.Builder(activity)
                        .setTitle("KI-Plan mit Systemänderungen")
                        .setMessage(titles + "\n\nDiese Werkzeuge können Dateien ändern, Build- oder Testskripte ausführen oder Pakete installieren.")
                        .setNegativeButton("Abbrechen") { _, _ ->
                            externalWorkflowStatus = "Nicht freigegeben"
                            workflowEntries.addLast("[STOP] KI-Plan nicht ausgeführt.")
                            renderWorkflow()
                        }
                        .setPositiveButton("Ausführen") { _, _ ->
                            externalWorkflowStatus = null
                            loop.startSteps(steps, ::onAgentLog)
                        }.show()
                } else {
                    externalWorkflowStatus = null
                    loop.startSteps(steps, ::onAgentLog)
                }
            }
            true
        }

        container.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(view: View) {}
            override fun onViewDetachedFromWindow(view: View) { loop.close(); savedToken = null; tokenField.text.clear(); modelKeyField.text.clear(); executor.shutdownNow() }
        })
        // Keep the real terminal visible during first-run bootstrap.
        select(shell)
        enforceTouchTargets(root)
    }
}
