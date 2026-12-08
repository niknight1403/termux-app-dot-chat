package com.nexusforge.ide

import android.graphics.Color
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewTreeLifecycleOwner
import androidx.lifecycle.ViewTreeViewModelStoreOwner
import androidx.savedstate.ViewTreeSavedStateRegistryOwner
import com.termux.app.TermuxActivity

object DotChatHost {

    @JvmStatic
    fun attach(activity: TermuxActivity, container: FrameLayout?) {
        if (container == null) return

<<<<<<< HEAD
=======
        // Stellt sicher, dass ComposeView auch in Activities ohne ComponentActivity-Base sicher lebt
>>>>>>> origin/feat/dot-chat-agent
        ViewTreeLifecycleOwner.get(activity.window.decorView)?.let {
            ViewTreeLifecycleOwner.set(container, it)
        }
        ViewTreeViewModelStoreOwner.get(activity.window.decorView)?.let {
            ViewTreeViewModelStoreOwner.set(container, it)
        }
        ViewTreeSavedStateRegistryOwner.get(activity.window.decorView)?.let {
            ViewTreeSavedStateRegistryOwner.set(container, it)
        }

        val sessionBridge = TermuxSessionBridge(activity)
        val tokenVault = TokenVault(activity.applicationContext)
<<<<<<< HEAD
        val agentLoop = AutonomousAgentLoop(
            sessionBridge = sessionBridge,
            redactor = SecretRedactor,
            maxSteps = 3
        )
=======
>>>>>>> origin/feat/dot-chat-agent

        val composeView = ComposeView(activity).apply {
            id = android.view.View.generateViewId()
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(Color.TRANSPARENT)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                DotChatSplitPanel(
<<<<<<< HEAD
                    agentLoop = agentLoop,
                    tokenVault = tokenVault,
                    redactor = SecretRedactor
=======
                    sessionBridge = sessionBridge,
                    tokenVault = tokenVault
>>>>>>> origin/feat/dot-chat-agent
                )
            }
        }

        container.removeAllViews()
        container.addView(composeView)
    }
}

@Composable
private fun DotChatSplitPanel(
<<<<<<< HEAD
    agentLoop: AutonomousAgentLoop,
    tokenVault: TokenVault,
    redactor: SecretRedactor
) {
    val modelName by tokenVault.modelName.collectAsState()
    val loopState by agentLoop.state.collectAsState()
    var inputText by remember { mutableStateOf("") }
    val logs = remember {
        mutableStateListOf(
            redactor.redact("Dot Chat bereit • AutonomousAgentLoop + SecretRedactor aktiv")
        )
    }
=======
    sessionBridge: TermuxSessionBridge,
    tokenVault: TokenVault
) {
    val modelName by tokenVault.modelName.collectAsState()
    var inputText by remember { mutableStateOf("") }
    val logs = remember { mutableStateListOf("Dot Chat bereit • Session-Bridge aktiv") }
>>>>>>> origin/feat/dot-chat-agent

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .background(androidx.compose.ui.graphics.Color(0xFF0A0C10)),
        color = androidx.compose.ui.graphics.Color(0xFF0A0C10)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
<<<<<<< HEAD
                    text = "DOT CHAT • ${loopState.phase.name} (${loopState.step}/${loopState.maxSteps})",
=======
                    text = "DOT CHAT • TERMUX AGENT",
>>>>>>> origin/feat/dot-chat-agent
                    color = androidx.compose.ui.graphics.Color(0xFF00E5FF),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
                Text(
                    text = modelName,
                    color = androidx.compose.ui.graphics.Color(0xFFFF4DA6),
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(
                        androidx.compose.ui.graphics.Color(0xFF12161F),
                        RoundedCornerShape(8.dp)
                    )
                    .padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(logs) { line ->
                    Text(
                        text = line,
                        color = androidx.compose.ui.graphics.Color(0xFFE6EDF3),
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    placeholder = {
                        Text(
<<<<<<< HEAD
                            text = "Ziel oder Befehl an AgentLoop...",
=======
                            text = "Befehl oder Aufgabe...",
>>>>>>> origin/feat/dot-chat-agent
                            fontSize = 12.sp,
                            color = androidx.compose.ui.graphics.Color(0xFF8B949E)
                        )
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = androidx.compose.ui.graphics.Color.White,
                        unfocusedTextColor = androidx.compose.ui.graphics.Color.White,
                        focusedBorderColor = androidx.compose.ui.graphics.Color(0xFF00E5FF),
                        unfocusedBorderColor = androidx.compose.ui.graphics.Color(0xFF2B313C)
                    ),
                    textStyle = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = FontFamily.Monospace
                    )
                )

                Spacer(modifier = Modifier.width(6.dp))

                Button(
                    onClick = {
<<<<<<< HEAD
                        val raw = inputText.trim()
                        if (raw.isNotEmpty()) {
                            if (loopState.phase == LoopPhase.RUNNING) {
                                agentLoop.stop { line -> logs.add(redactor.redact(line)) }
                            } else {
                                agentLoop.start(raw) { line -> logs.add(redactor.redact(line)) }
                                inputText = ""
                            }
                        } else if (loopState.phase == LoopPhase.RUNNING) {
                            agentLoop.stop { line -> logs.add(redactor.redact(line)) }
=======
                        val cmd = inputText.trim()
                        if (cmd.isNotEmpty()) {
                            val sent = sessionBridge.sendCommand(cmd)
                            logs.add(
                                if (sent) "→ $cmd"
                                else "! Keine aktive TerminalSession gefunden"
                            )
                            inputText = ""
>>>>>>> origin/feat/dot-chat-agent
                        }
                    },
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(
<<<<<<< HEAD
                        containerColor = if (loopState.phase == LoopPhase.RUNNING) {
                            androidx.compose.ui.graphics.Color(0xFFFF4DA6)
                        } else {
                            androidx.compose.ui.graphics.Color(0xFF00E5FF)
                        },
=======
                        containerColor = androidx.compose.ui.graphics.Color(0xFF00E5FF),
>>>>>>> origin/feat/dot-chat-agent
                        contentColor = androidx.compose.ui.graphics.Color(0xFF080A0F)
                    )
                ) {
                    Text(
<<<<<<< HEAD
                        text = if (loopState.phase == LoopPhase.RUNNING) "STOP" else "RUN",
=======
                        text = "RUN",
>>>>>>> origin/feat/dot-chat-agent
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
        }
    }
}
