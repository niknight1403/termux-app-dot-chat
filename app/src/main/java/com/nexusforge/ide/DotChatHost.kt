package com.nexusforge.ide

import android.graphics.drawable.GradientDrawable
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.drawerlayout.widget.DrawerLayout
import com.termux.R
import com.termux.app.TermuxActivity

object DotChatHost {
    @JvmStatic
    fun attach(activity: TermuxActivity, container: FrameLayout) {
        val drawer = activity.findViewById<DrawerLayout>(R.id.drawer_layout)
        val sessions = activity.findViewById<Button>(R.id.orbit_sessions)
        val shell = activity.findViewById<Button>(R.id.orbit_shell)
        val chat = activity.findViewById<Button>(R.id.orbit_chat)
        val loop = AutonomousAgentLoop(TermuxSessionBridge(activity))
        fun tint(id: Int) = androidx.core.content.ContextCompat.getColor(activity, id)
        fun dp(n: Int) = (n * activity.resources.displayMetrics.density + 0.5f).toInt()
        fun select(active: Button) {
            for (button in listOf(sessions, shell, chat)) {
                button.isSelected = button == active
                button.setTextColor(tint(if (button == active) R.color.orbit_cyan else R.color.orbit_text))
            }
        }
        fun showShell() {
            container.visibility = View.GONE
            drawer.closeDrawers()
            activity.findViewById<View>(R.id.terminal_view).requestFocus()
            select(shell)
        }
        shell.setOnClickListener { showShell() }
        sessions.setOnClickListener {
            container.visibility = View.GONE
            drawer.openDrawer(Gravity.START)
        }
        drawer.addDrawerListener(object : DrawerLayout.SimpleDrawerListener() {
            override fun onDrawerOpened(drawerView: View) { select(sessions) }
            override fun onDrawerClosed(drawerView: View) {
                select(if (container.visibility == View.VISIBLE) chat else shell)
            }
        })
        chat.setOnClickListener {
            drawer.closeDrawers()
            container.visibility = View.VISIBLE
            select(chat)
        }
        select(shell)

        val column = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(8))
            isClickable = true
        }
        container.addView(column)
        val title = TextView(activity).apply {
            text = "DOT Chat"
            textSize = 24f
            setTextColor(tint(R.color.orbit_text))
        }
        column.addView(title)
        val scroll = ScrollView(activity)
        column.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        val messages = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(messages)
        fun message(value: String, user: Boolean = false) {
            val bubble = TextView(activity).apply {
                background = GradientDrawable().apply {
                    cornerRadius = dp(14).toFloat()
                    setColor(tint(if (user) R.color.orbit_message else R.color.orbit_panel))
                }
                text = SecretRedactor.redact(value)
                setTextIsSelectable(true)
                setPadding(dp(12), dp(8), dp(12), dp(8))
                setTextColor(tint(if (user) R.color.orbit_violet else R.color.orbit_cyan))
                typeface = Typeface.MONOSPACE
            }
            messages.addView(bubble, LinearLayout.LayoutParams(-2, -2).apply {
                gravity = if (user) Gravity.END else Gravity.START
                topMargin = dp(8)
            })
            scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
        }
        message("Lokale Befehlsübersetzung · z. B. Installiere alle Werkzeuge, Installiere Ubuntu, Zeige Dateien. Für freie Shell-Befehle: shell: <Befehl>. Kein KI-Modell verbunden.")
        val input = EditText(activity).apply {
            hint = "Auftrag oder Shell-Befehl"
            setSingleLine()
            setTextColor(tint(R.color.orbit_text))
            setHintTextColor(tint(R.color.orbit_violet))
        }
        column.addView(input)
        val run = Button(activity).apply { text = "Ausführen" }
        column.addView(run)
        run.setOnClickListener {
            if (loop.state.value.phase == LoopPhase.RUNNING) {
                loop.stop { message(it) }
                run.text = "Ausführen"
            } else {
                val command = input.text.toString().trim()
                if (command.isNotEmpty()) {
                    message(command, true)
                    input.text.clear()
                    run.text = "Überwachung stoppen"
                    loop.start(command) { line ->
                        activity.runOnUiThread {
                            message(line)
                            if (loop.state.value.phase != LoopPhase.RUNNING) run.text = "Ausführen"
                        }
                    }
                }
            }
        }
        container.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(view: View) {}
            override fun onViewDetachedFromWindow(view: View) { loop.stop {} }
        })
    }
}
