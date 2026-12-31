package com.dsh.android.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.dsh.android.core.StartupSnapshot
import com.dsh.android.ui.screen.ChatScreen
import com.dsh.android.ui.screen.SessionsScreen
import com.dsh.android.ui.screen.SettingsScreen
import com.dsh.android.ui.theme.DshSkin
import com.dsh.android.ui.theme.DshTheme
import com.dsh.android.ui.theme.GeneratedTokens

@Suppress("UnusedParameter")
@Composable
fun DshApp(startup: StartupSnapshot = StartupSnapshot()) {
    var skinId by rememberSaveable { mutableStateOf(GeneratedTokens.DEFAULT_SKIN) }
    var route by rememberSaveable { mutableStateOf("chat") }
    var stack by rememberSaveable { mutableStateOf(listOf<String>()) }
    val skin = remember(skinId) { DshSkin.fromId(skinId) }

    fun navigate(target: String) {
        if (target == route) return
        stack = stack + route
        route = target
    }

    fun back() {
        if (stack.isNotEmpty()) {
            route = stack.last()
            stack = stack.dropLast(1)
        } else if (route != "chat") {
            route = "chat"
        }
    }

    BackHandler(enabled = stack.isNotEmpty() || route != "chat") { back() }

    DshTheme(skin = skin) {
        when (route) {
            "sessions" -> SessionsScreen(
                onOpenChat = {
                    route = "chat"
                    stack = emptyList()
                },
                onSettings = { navigate("settings") }
            )
            "settings" -> SettingsScreen(
                skin = skin,
                onBack = { back() },
                onSkinChange = { skinId = it.id }
            )
            else -> ChatScreen(
                onMenu = { navigate("sessions") },
                onOpenSettings = { navigate("settings") }
            )
        }
    }
}
