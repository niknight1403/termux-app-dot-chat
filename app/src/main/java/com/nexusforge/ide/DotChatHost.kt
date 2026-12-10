package com.nexusforge.ide

import android.content.Context
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.drawerlayout.widget.DrawerLayout
import com.termux.R
import com.termux.app.TermuxActivity
import kotlin.math.*

private val ink = Color.rgb(8, 22, 28)
private val panel = Color.rgb(16, 38, 47)
private val cyan = Color.rgb(116, 232, 207)
private val cobalt = Color.rgb(140, 184, 255)
private val white = Color.rgb(234, 247, 255)
private val muted = Color.rgb(133, 169, 190)

private class AtlasMap(context: Context) : FrameLayout(context) {
    private val brush = Paint(Paint.ANTI_ALIAS_FLAG)
    private val anchors = listOf(.5f to .5f, .20f to .22f, .80f to .22f, .20f to .79f, .80f to .79f)

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            val (fx, fy) = anchors[i]
            val x = (width * fx - child.measuredWidth / 2f).toInt()
            val y = (height * fy - child.measuredHeight / 2f).toInt()
            child.layout(x, y, x + child.measuredWidth, y + child.measuredHeight)
        }
    }

    override fun dispatchDraw(canvas: Canvas) {
        val x = width * .5f
        val y = height * .5f
        brush.strokeWidth = resources.displayMetrics.density * 1.5f
        brush.color = Color.rgb(39, 120, 122)
        for ((fx, fy) in anchors.drop(1)) canvas.drawLine(x, y, width * fx, height * fy, brush)
        super.dispatchDraw(canvas)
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
        fun surface(active: Boolean = false, accent: Int = cyan) = GradientDrawable().apply {
            setColor(if (active) Color.rgb(26, 57, 64) else panel)
            cornerRadius = dp(8).toFloat()
            setStroke(dp(1), if (active) accent else Color.rgb(42, 64, 74))
        }
        fun label(value: String, size: Float = 14f, color: Int = white, bold: Boolean = false) =
            TextView(activity).apply {
                text = value; textSize = size; setTextColor(color)
                if (bold) typeface = Typeface.DEFAULT_BOLD
            }
        fun action(value: String, click: () -> Unit) = Button(activity).apply {
            text = value; isAllCaps = false; textSize = 14f
            setTextColor(white); background = surface()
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
        nav.setBackgroundColor(panel)
        nav.setPadding(dp(5), dp(6), dp(5), dp(6))
        val tools = Button(activity).apply { text = "Tools" }
        sessions.text = "Sitzungen"
        shell.text = "Shell"
        chat.text = "Chat"
        nav.addView(tools, LinearLayout.LayoutParams(0, dp(54), 1f))
        val projects = Button(activity).apply { text = "GitHub" }
        nav.addView(projects, LinearLayout.LayoutParams(0, dp(54), 1f))
        val live = Button(activity).apply { text = "Studio"; contentDescription = "Live-Entwicklung" }
        nav.addView(live, LinearLayout.LayoutParams(0, dp(54), 1f))
        val buttons = listOf(shell, chat, tools, projects, live)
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
                button.textSize = 13f
                button.setTextColor(if (button == active) cyan else muted)
                button.background = if (button == active) surface(true) else android.graphics.drawable.ColorDrawable(panel)
                button.layoutParams = LinearLayout.LayoutParams(0, dp(54), 1f).apply {
                    marginStart = dp(3); marginEnd = dp(3)
                }
                button.setPadding(0, dp(4), 0, dp(4))
            }
        }
        val header = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(7), dp(10), dp(7))
            setBackgroundColor(ink)
        }
        val titleBlock = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val title = label("DOT Workspace", 18f, white, true)
        val subtitle = label("NEURAL ATLAS", 11f, cyan, true)
        titleBlock.addView(title); titleBlock.addView(subtitle)
        val home = action("Atlas") {}
        home.contentDescription = "Neural Atlas öffnen"
        header.addView(home, LinearLayout.LayoutParams(dp(64), dp(48)))
        header.addView(titleBlock, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(10) })
        nav.removeView(sessions)
        sessions.isAllCaps = false
        sessions.textSize = 12f
        sessions.setTextColor(muted)
        sessions.background = surface()
        header.addView(sessions, LinearLayout.LayoutParams(dp(82), dp(48)))
        header.addView(action("⚙") { activity.findViewById<View>(R.id.settings_button).performClick() }.apply {
            contentDescription = "Einstellungen"
        }, LinearLayout.LayoutParams(dp(46), dp(44)))
        root.addView(header, 0, LinearLayout.LayoutParams(-1, -2))

        val dashboard = column()
        val chatPage = column().apply { isFocusableInTouchMode = true }
        val toolsPage = column()
        val projectsPage = column()
        val livePage = column()
        container.addView(livePage, FrameLayout.LayoutParams(-1, -1))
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
            for (p in listOf(dashboard, chatPage, toolsPage, projectsPage, livePage)) p.visibility = if (p == page) View.VISIBLE else View.GONE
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
                select(when (activePage) { livePage -> live; toolsPage -> tools; projectsPage -> projects; chatPage, dashboard -> chat; else -> shell })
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
        val atlas = AtlasMap(activity)
        fun atlasNode(title: String, center: Boolean = false, click: () -> Unit): Button {
            val node = action(title, click).apply {
                background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                    if (center) intArrayOf(0xff267f79.toInt(), 0xff0a3b46.toInt(), ink)
                    else intArrayOf(0xff214557.toInt(), panel, ink)).apply {
                    cornerRadius = dp(26).toFloat()
                    setStroke(dp(1), if (center) cyan else cobalt)
                }
                elevation = dp(if (center) 9 else 4).toFloat()
                maxLines = 2
                ellipsize = android.text.TextUtils.TruncateAt.END
            }
            atlas.addView(node, FrameLayout.LayoutParams(dp(if (center) 116 else 88), dp(48)))
            return node
        }
        val projectNode = atlasNode("Projekt öffnen", true) { show(projectsPage, projects) }
        atlasNode("DOT Chat") { show(chatPage, chat) }
        atlasNode("Tools") { show(toolsPage, tools) }
        val codeNode = atlasNode("Code") { show(livePage, live) }
        val testNode = atlasNode("Tests") { show(livePage, live) }
        add(homeContent, label("Neural Atlas", 24f, white, true))
        atlas.background = surface()
        add(homeContent, atlas, 252)
        val status = label("Lokale Android-Umgebung", 13f, cyan, true)
        add(homeContent, status)
        add(homeContent, action("Termux-Shell öffnen") { showShell() }, 48)
        home.setOnClickListener {
            status.text = if (bridge.currentSession()?.isRunning == true) "● Terminal-Sitzung aktiv" else "○ Keine aktive Terminal-Sitzung"
            show(dashboard, chat)
        }

        val chatHeading = label("DOT Chat", 24f, white, true)

        add(chatPage, chatHeading)

        val chatStatus = label("Natürlichsprachige Befehle · lokal bereit", 12f, muted)
        add(chatPage, chatStatus)
        val agentSettings = action("Agent-Einstellungen") {}
        add(chatPage, agentSettings, 42)
        val workflowToggle = action("▸ Live-Workflow · Bereit") {}
        workflowToggle.contentDescription = "Live-Workflow auf- oder zuklappen"
        add(chatPage, workflowToggle, 46)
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
        add(chatPage, workflowScroll, 0, 1f)
        val workflowEntries = ArrayDeque<String>()
        var workflowOpen = false
        var liveTail = ""
        var externalWorkflowStatus: String? = null
        val liveScroll = ScrollView(activity)
        val liveContent = column()
        liveScroll.addView(liveContent)
        add(livePage, liveScroll, 0, 1.6f)
        add(liveContent, label("Studio Split", 22f, white, true))
        val liveProject = label("Kein GitHub-Projekt ausgewählt", 15f, cyan)
        val liveStep = label("Bereit", 14f, white)
        val liveOutput = label("Noch kein Auftrag.", 12f, muted).apply {
            typeface = Typeface.MONOSPACE
            setTextIsSelectable(true)
        }
        add(liveContent, liveProject)
        add(liveContent, liveStep)
        live.setOnClickListener { show(livePage, live) }
        val diffDetails = label("Noch kein Git-Diff geladen.", 12f, white).apply {
            typeface = Typeface.MONOSPACE
            setTextIsSelectable(true)
            visibility = View.GONE
        }
        val diffToggle = action("Letzten Git-Diff aufklappen") {
            diffDetails.visibility = if (diffDetails.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }.apply { visibility = View.GONE }
        add(liveContent, diffToggle)
        val codePane = ScrollView(activity).apply { background = surface() }
        codePane.addView(diffDetails)
        add(livePage, label("CODE · GIT-DIFF", 12f, cyan, true))
        add(livePage, codePane, 0, 1f)
        fun openStudio(code: Boolean) {
            show(livePage, live)
            diffDetails.visibility = View.VISIBLE
            codePane.background = surface(code)
            liveOutput.background = surface(!code, cobalt)
            liveScroll.scrollTo(0, 0)
        }
        codeNode.setOnClickListener { openStudio(true) }
        testNode.setOnClickListener { openStudio(false) }
        fun workflowTitle() {
            val state = loop.state.value
            val icon = if (workflowOpen) "▾" else "▸"
            val status = externalWorkflowStatus ?: when (state.phase) {
                LoopPhase.RUNNING -> "Läuft ${state.step}/${state.maxSteps}"
                LoopPhase.COMPLETED -> "${state.maxSteps}/${state.maxSteps} bestätigt"
                LoopPhase.ERROR -> if (state.maxSteps == 0) "Fehler" else "Fehler · ${state.step}/${state.maxSteps}"
                LoopPhase.IDLE -> "Bereit / gestoppt"
            }
            workflowToggle.text = "$icon Live-Workflow · $status"
        }
        fun renderWorkflow() {
            workflowText.text = (workflowEntries.joinToString("\n\n") + if (liveTail.isNotEmpty()) "\n\n" + liveTail else "").ifBlank { "Noch kein Auftrag." }
            liveStep.text = externalWorkflowStatus ?: loop.state.value.lastSummary
            liveOutput.text = workflowText.text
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
                background = surface(user, cobalt)
                setTextIsSelectable(true)
                setPadding(dp(12), dp(10), dp(12), dp(10))
            }
            messages.addView(bubble, LinearLayout.LayoutParams(-2, -2).apply {
                gravity = if (user) Gravity.END else Gravity.START
                topMargin = dp(8)
            })
            scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
        }
        message("DOT ist bereit. Beschreibe deinen Auftrag, z. B. „Repariere curl“, „Installiere alle Werkzeuge und danach prüfe das System“. Der Live-Workflow zeigt die echten Befehle und Ergebnisse.")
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
        // The composer is never part of a scrolling region. Reduce the decorative
        // area when the IME or split-screen leaves little vertical space.
        fun adaptChatHeight() {
            val compact = input.hasFocus() || (chatPage.height > 0 && chatPage.height < dp(480))
            val visibility = if (compact) View.GONE else View.VISIBLE
            for (view in listOf(chatHeading, chatStatus, agentSettings)) {
                if (view.visibility != visibility) view.visibility = visibility
            }
        }
        input.setOnFocusChangeListener { _, _ -> adaptChatHeight() }
        chatPage.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> adaptChatHeight() }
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
            workflowOpen = true
            workflowScroll.visibility = View.VISIBLE
            workflowText.text = "Auftrag wird vorbereitet …"
            chatStatus.text = "● Auftrag in Bearbeitung"
            run.text = "Stopp"
            run.isEnabled = true
        }
        fun onAgentLog(line: String) {
            activity.runOnUiThread {
                if (loop.state.value.lastSummary == "Git-Branch und Diff" && line.startsWith("[OUT]")) {
                    diffDetails.visibility = View.VISIBLE
                    val diff = android.text.SpannableStringBuilder()
                    for (row in line.removePrefix("[OUT]").trim().lines()) {
                        val start = diff.length
                        diff.append(row).append('\n')
                        val tint = when {
                            row.startsWith("+") -> cyan
                            row.startsWith("-") -> Color.rgb(255, 164, 166)
                            row.startsWith("@@") -> cobalt
                            else -> muted
                        }
                        diff.setSpan(android.text.style.ForegroundColorSpan(tint), start, diff.length, 0)
                    }
                    diffDetails.text = diff
                    diffToggle.visibility = View.VISIBLE
                }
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
                    chatStatus.text = state.lastSummary
                } else {
                    if (run.isEnabled) run.text = "Stopp"
                    chatStatus.text = "● Schritt ${state.step}/${state.maxSteps} · " + state.lastSummary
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
        add(toolsPage, label("Werkzeuge", 24f, white, true))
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
        fun renderTools(query: String) {
            toolContent.removeAllViews()
            val filter = query.trim().lowercase(java.util.Locale.ROOT)
            val matching = DotToolCatalog.tools.filter {
                (it.title + " " + it.request + " " + it.id).lowercase(java.util.Locale.ROOT).contains(filter)
            }
            toolCount.text = matching.size.toString() + " von " + DotToolCatalog.tools.size + " Werkzeuggruppen"
            for (tool in matching) {
                add(toolContent, action(tool.title + " · " + tool.steps.size + " Schritte") {
                    (activity.getSystemService(Context.INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager)?.hideSoftInputFromWindow(toolSearch.windowToken, 0)
                    toolSearch.clearFocus()
                    prepare(tool.request)
                }, 52)
            }
            if (filter.isEmpty()) {
                add(toolContent, action("Ubuntu öffnen") { prepare("Starte Ubuntu") }, 52)
                add(toolContent, action("Ubuntu verlassen") { prepare("exit") }, 52)
                add(toolContent, action("Arbeitsordner anzeigen") { prepare("pwd") }, 52)
                add(toolContent, action("GitHub Workspace öffnen") { show(projectsPage, projects) }, 52)
            } else if (matching.isEmpty()) {
                add(toolContent, label("Keine passenden Werkzeuge. Andere Suche eingeben.", 14f, muted))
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
        // Credentials stay in the current screen instance, not in shell history or preferences.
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
        val tokenField = field("GitHub-Token (nur Sitzung)", true)
        val repoField = field("owner/repository oder GitHub-URL")
        add(projectContent, tokenField, 52)
        add(projectContent, repoField, 52)
        val projectStatus = label("Bereit", 13f, cyan, true)
        val report = label("", 13f, white).apply { setTextIsSelectable(true) }
        val resultList = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        var selected: GitHubProject? = null
        var sourceReview: SourceReview? = null
        var proposedPatch: String? = null
        var busy = false
        val executor = java.util.concurrent.Executors.newSingleThreadExecutor()
        fun liveAction(title: String, build: (GitHubProject) -> String) {
            val project = selected
            when {
                busy || loop.state.value.phase == LoopPhase.RUNNING -> liveStep.setText("Ein Auftrag läuft bereits.")
                project == null -> liveStep.setText("Zuerst ein Repository im Chat oder GitHub Workspace öffnen.")
                else -> {
                    beginWorkflow()
                    loop.startSteps(listOf(DotStep(title, build(project).removePrefix("shell: "))), ::onAgentLog)
                }
            }
        }
        add(liveContent, action("Branch und Änderungen anzeigen") {
            liveAction("Git-Branch und Diff", GitHubWorkspace::liveDiffCommand)
        })
        add(liveContent, action("Projekttests starten") {
            liveAction("Projekttests", GitHubWorkspace::testCommand)
        })
        add(liveContent, action("Nach aktuellem Schritt stoppen") {
            if (loop.state.value.phase == LoopPhase.RUNNING) loop.stop(::onAgentLog)
            else liveStep.setText("Kein Terminalauftrag läuft.")
        })
        val consolePane = ScrollView(activity).apply { background = surface() }
        consolePane.addView(liveOutput)
        add(livePage, label("KONSOLE · TESTAUSGABE", 12f, cobalt, true))
        add(livePage, consolePane, 0, 1f)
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
        val memory = activity.getSharedPreferences("dot_projects_v1", Context.MODE_PRIVATE)
        val recent = column()
        add(homeContent, recent)
        fun rememberedProjects() = memory.getString("recent", "").orEmpty().split('\n')
            .filter { GitHubWorkspace.normalize(it) == it && it.isNotBlank() }
        fun taskKey(name: String) = "task/" + name.lowercase(java.util.Locale.ROOT)
        fun resumeRemembered(name: String) {
            if (busy || loop.state.value.phase == LoopPhase.RUNNING) {
                message("Bitte den laufenden Auftrag zuerst abschließen.")
                show(chatPage, chat)
                return
            }
            prepare("Lade Repository $name")
            run.performClick()
        }
        fun renderRecent() {
            recent.removeAllViews()
            val names = rememberedProjects()
            if (names.isEmpty()) return
            add(recent, label("Zuletzt bearbeitet", 17f, white, true))
            for (name in names) {
                add(recent, action(name) { resumeRemembered(name) }, 48)
                val task = memory.getString(taskKey(name), null)
                if (task != null) add(recent, label(task, 13f, muted))
            }
        }
        renderRecent()
        fun displayProject(p: GitHubProject) {
            val previous = rememberedProjects()
            val ordered = listOf(p.fullName) + previous.filterNot { it.equals(p.fullName, true) }
            val edit = memory.edit().putString("recent", ordered.take(12).joinToString("\n"))
            ordered.drop(12).forEach { edit.remove(taskKey(it)) }
            edit.apply()
            renderRecent()
            chatHeading.text = "DOT Chat · " + p.fullName.substringAfter('/')
            projectNode.text = p.fullName.substringAfter('/')
            diffDetails.text = "Noch kein Git-Diff geladen."
            diffDetails.visibility = View.VISIBLE
            diffToggle.visibility = View.GONE
            selected = p
            liveProject.text = p.fullName + " · Standardbranch " + p.defaultBranch
            sourceReview = null
            proposedPatch = null
            repoField.setText(p.fullName)
            report.text = p.fullName + "\n" + (if (p.privateRepo) "Privat" else "Öffentlich") + " · " + p.defaultBranch + "\n" + p.language + "\n" + p.description
        }
        add(projectContent, action("Meine GitHub-Projekte laden") {
            val token = tokenField.text.toString().trim()
            request({ GitHubWorkspace.list(token) }) { list ->
                resultList.removeAllViews()
                projectStatus.text = "${list.size} Projekte geladen (max. 500)"
                for (p in list) add(resultList, action(p.fullName) { displayProject(p) }, 48)
            }
        }, 52)
        add(projectContent, action("Repository öffnen") {
            val name = repoField.text.toString()
            val token = tokenField.text.toString().trim()
            selected = null
            sourceReview = null
            proposedPatch = null
            report.text = ""
            request({ GitHubWorkspace.load(name, token) }) { displayProject(it) }
        }, 52)
        add(projectContent, action("Projekt analysieren & Vorschläge") {
            val p = selected
            val token = tokenField.text.toString().trim()
            if (p == null) projectStatus.text = "Bitte zuerst ein Repository öffnen."
            else request({ GitHubWorkspace.analyze(p, token) }) { report.text = SecretRedactor.redact(it) }
        }, 52)
        add(projectContent, label("CODE REVIEW · KI OPTIONAL", 12f, cyan, true))
        add(projectContent, label("Bis zu 8 ausgewählte Dateien, maximal 28.000 Zeichen. Vorschau prüfen; automatische Redaktion erkennt nicht alle Geheimnisse.", 12f, muted))
        add(projectContent, action("Quelltext-Stichprobe laden") {
            val p = selected
            val token = tokenField.text.toString().trim()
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
        val modelField = field("Modellname (frei konfigurierbar)")
        val modelKeyField = field("Modell-API-Key (nur Sitzung)", true)
        add(projectContent, gatewayField, 52)
        add(projectContent, modelField, 52)
        add(projectContent, modelKeyField, 52)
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
                .setMessage("Nur auf einem sauberen DOT-Arbeitsbranch mit exakt dem analysierten Commit. Kein Commit, Push oder Test automatisch.\n\n" + patch)
                .setNegativeButton("Abbrechen", null)
                .setPositiveButton("Auftrag vorbereiten") { _, _ -> preparePatch(true) }.show()
        }, 52)
        add(projectContent, projectStatus)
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
        projectAction("Lokalen Git-Status prüfen") { GitHubWorkspace.statusCommand(it.fullName) }
        projectAction("Nach Updates suchen (git fetch)") { GitHubWorkspace.fetchCommand(it.fullName) }
        projectAction("Lokales Update (nur Fast-forward)") { GitHubWorkspace.updateCommand(it.fullName) }
        add(projectContent, label("DEVELOPMENT CENTER", 12f, cyan, true))
        add(projectContent, label("Änderungen in der Shell bearbeiten und gezielt mit git add <Datei> vormerken. Prüfe Diff und Tests, bevor du commitest. Jeder Button bereitet einen Auftrag im DOT Chat vor; nichts wird automatisch veröffentlicht.", 12f, muted))
        add(projectContent, action("GitHub CLI installieren") {
            prepare("Installiere GitHub CLI")
        }, 52)
        add(projectContent, action("GitHub CLI anmelden (Shell)") {
            android.app.AlertDialog.Builder(activity)
                .setTitle("GitHub CLI")
                .setMessage("In der Shell gh auth login ausführen. Für HTTPS-Push anschließend gh auth setup-git verwenden. Zugangsdaten nicht in den DOT Chat eingeben.")
                .setPositiveButton("Shell öffnen") { _, _ -> showShell() }
                .setNegativeButton("Abbrechen", null).show()
        }, 52)
        projectAction("DOT-Arbeitsbranch erstellen") { GitHubWorkspace.branchCommand(it) }
        projectAction("Diff & Whitespace prüfen") { GitHubWorkspace.diffCommand(it.fullName) }
        projectAction("Vollständigen Diff anzeigen") { GitHubWorkspace.fullDiffCommand(it.fullName) }
        projectAction("Vorgemerkte Änderungen committen") { GitHubWorkspace.commitCommand(it.fullName) }
        projectAction("Arbeitsbranch pushen & Entwurfs-PR") { GitHubWorkspace.draftPullRequestCommand(it) }
        add(projectContent, action("GitHub-Token & Projektliste leeren") {
            if (busy) { projectStatus.text = "Bitte laufende Anfrage beenden lassen."; return@action }
            tokenField.text.clear()
            modelKeyField.text.clear()
            sourceReview = null
            proposedPatch = null
            selected = null
            report.text = ""
            resultList.removeAllViews()
            projectStatus.text = "Sitzungsdaten geleert"
        }, 52)
        add(projectContent, label("DEINE REPOSITORIES", 12f, muted, true))
        add(projectContent, resultList)
        // Optional model planning shares the session-only gateway settings.
        var plannerEndpoint: String? = null
        var plannerModel: String? = null
        val maintenancePrefs = TermuxMaintenance.preferences(activity)
        fun checkMaintenance() {
            TermuxMaintenance.check(activity.applicationContext) { result ->
                maintenancePrefs.edit().putString("result", result).apply()
                activity.runOnUiThread { if (container.isAttachedToWindow && !activity.isDestroyed) message(result) }
            }
        }
        checkMaintenance()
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
            val maintenance = CheckBox(activity).apply {
                text = "Beim Öffnen wöchentlich Termux-Pakete aktualisieren und Paketcache bereinigen"
                setTextColor(white)
                isChecked = maintenancePrefs.getBoolean("enabled", false)
            }
            add(settingsContent, maintenance)
            maintenancePrefs.getString("result", null)?.let { add(settingsContent, label(it, 13f, muted)) }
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
                        maintenancePrefs.edit().putBoolean("enabled", maintenance.isChecked).apply()
                        checkMaintenance()
                        gatewayField.setText(gateway.text)
                        modelField.setText(model.text)
                        modelKeyField.setText(key.text)
                        plannerEndpoint = endpoint
                        plannerModel = if (endpoint != null) model.text.toString().trim() else null
                        message(if (endpoint != null) "KI-Planer für dieses Gateway aktiviert." else "KI-Planer deaktiviert. Lokale Werkzeuge bleiben verfügbar.")
                        if (loop.state.value.phase != LoopPhase.RUNNING) chatStatus.text = if (endpoint != null) "Lokale Werkzeuge + optionaler KI-Planer" else "Lokale Agentenwerkzeuge"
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
                            chatStatus.text = "Anfrage abgeschlossen"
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
                            chatStatus.text = "Anfrage fehlgeschlagen"
                            renderWorkflow()
                            message("Fehler: " + error)
                        }
                    }
                }
            }
        }

        fun resolveProject(name: String?, current: GitHubProject?, token: String): GitHubProject {
            if (name == null) return current ?: error("Repository angeben, z. B. Lade Repository owner/name.")
            val full = GitHubWorkspace.normalize(name)
            if (full != null) return GitHubWorkspace.load(full, token)
            if (current != null && current.fullName.substringAfter('/').equals(name, true)) return current
            val remembered = rememberedProjects().filter { it.substringAfter('/').equals(name, true) }
            if (remembered.size == 1) return GitHubWorkspace.load(remembered.single(), token)
            val matches = GitHubWorkspace.list(token).filter { it.fullName.substringAfter('/').equals(name, true) }
            require(matches.size == 1) { if (matches.isEmpty()) "Projekt nicht gefunden. owner/name eingeben." else "Mehrere Projekte mit diesem Namen. owner/name eingeben." }
            return matches.first()
        }

        extraIntent = route@ { command ->
            if (DotToolCatalog.resolve(command) != null || DotCommandPlanner.plan(command) != null) return@route false
            if (command.trimEnd('.', '!').equals("Teste die Änderung", true)) {
                show(livePage, live)
                liveAction("Projekttests", GitHubWorkspace::testCommand)
                return@route true
            }
            val resume = Regex("""(?:weiter mit|arbeite weiter an|setze die arbeit fort an)\s+(.+)""", RegexOption.IGNORE_CASE)
                .matchEntire(command.trim().trimEnd('.', '!'))
            if (resume != null) {
                val query = resume.groupValues[1].trim()
                val matches = rememberedProjects().filter { it.equals(query, true) || it.substringAfter('/').equals(query, true) }
                if (matches.size == 1) resumeRemembered(matches.first())
                else message(if (matches.isEmpty()) "Kein gespeichertes Projekt gefunden. Lade Repository owner/name." else "Mehrere Treffer. Gib owner/name an.")
                return@route true
            }
            val intent = DotProjectIntent.parse(command)
            if (intent != null) {
                val token = tokenField.text.toString().trim()
                val current = selected
                if (intent.operation == ProjectOperation.LIST) {
                    chatRequest("GitHub-Projektliste laden", { GitHubWorkspace.list(token) }) { list ->
                        resultList.removeAllViews()
                        for (p in list) add(resultList, action(p.fullName) { displayProject(p) }, 48)
                        val result = list.take(35).joinToString("\n") { it.fullName }
                        message("${list.size} Projekte geladen:\n" + result + if (list.size > 35) "\nWeitere Projekte im GitHub Workspace." else "")
                    }
                } else {
                    chatRequest("GitHub-Projekt laden", {
                        val p = resolveProject(intent.name, current, token)
                        val analysis = if (intent.operation in setOf(ProjectOperation.ANALYZE, ProjectOperation.ADVISE)) GitHubWorkspace.analyze(p, token) else null
                        p to analysis
                    }) { (p, analysis) ->
                        displayProject(p)
                        when (intent.operation) {
                            ProjectOperation.WORKSPACE -> {
                                message("Projekt zur Weiterentwicklung ausgewählt: " + p.fullName)
                                externalWorkflowStatus = null
                                val git = DotStep("Git bereitstellen", "command -v git >/dev/null || { command -v pkg >/dev/null && pkg install -y git; }")
                                loop.startSteps(listOf(git, DotStep("Lokale Projektkopie öffnen", GitHubWorkspace.ensureCheckout(p))), ::onAgentLog)
                            }
                            ProjectOperation.ADVISE -> {
                                message(analysis.orEmpty())
                                externalWorkflowStatus = null
                                loop.startSteps(listOf(DotStep("Lokale Projektkopie öffnen", GitHubWorkspace.ensureCheckout(p))), ::onAgentLog)
                            }
                            ProjectOperation.DEVELOP -> {
                                val savedTask = SecretRedactor.redact(intent.task.orEmpty()).take(1000)
                                memory.edit().putString(taskKey(p.fullName), savedTask).apply()
                                renderRecent()
                                val gateway = gatewayField.text.toString().trim()
                                val model = modelField.text.toString().trim()
                                val key = modelKeyField.text.toString().trim()
                                val endpoint = runCatching { CodeReviewClient.endpoint(gateway) }.getOrNull()
                                if (endpoint == null || model.isBlank()) {
                                    message("Für Codeänderungen im GitHub Workspace ein HTTPS-Modell-Gateway und Modell eintragen.")
                                } else {
                                    android.app.AlertDialog.Builder(activity)
                                        .setTitle("Entwicklungsauftrag für " + p.fullName)
                                        .setMessage("Quelltext-Stichprobe und Auftrag an $endpoint ($model) senden und den geprüften Patch lokal auf einem neuen DOT-Branch anwenden? Anbietergebühren sind möglich.")
                                        .setNegativeButton("Abbrechen", null)
                                        .setPositiveButton("Auftrag starten") { _, _ ->
                                            chatRequest("Codeänderung vorbereiten", {
                                                val review = GitHubWorkspace.sourceReview(p, token)
                                                val patch = CodeReviewClient.proposePatch(review, intent.task.orEmpty(), gateway, model, key)
                                                listOf(
                                                    DotStep("Projekt öffnen", GitHubWorkspace.ensureCheckout(p)),
                                                    DotStep("Arbeitsbranch erstellen", GitHubWorkspace.branchCommand(p).removePrefix("shell: ")),
                                                    DotStep("Patch prüfen und anwenden", GitHubWorkspace.patchCommand(p, review, patch, true).removePrefix("shell: ")),
                                                    DotStep("Git-Branch und Diff", GitHubWorkspace.liveDiffCommand(p))
                                                )
                                            }) { steps ->
                                                externalWorkflowStatus = null
                                                loop.startSteps(steps, ::onAgentLog)
                                            }
                                        }.show()
                                }
                            }
                            ProjectOperation.OPEN -> {
                                memory.getString(taskKey(p.fullName), null)?.let { draft ->
                                    input.setText(draft)
                                    input.setSelection(input.length())
                                    message("Letzter Entwicklungsauftrag als Entwurf geladen.")
                                }
                                message("Repository geladen: " + p.fullName + "\nBranch: " + p.defaultBranch + "\nSprache: " + p.language + "\nAuftrag: Analysiere Projekt")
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
            override fun onViewDetachedFromWindow(view: View) { loop.close(); tokenField.text.clear(); modelKeyField.text.clear(); executor.shutdownNow() }
        })
        // Keep the real terminal visible during first-run bootstrap.
        home.performClick()
    }
}
