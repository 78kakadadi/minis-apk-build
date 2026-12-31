package com.dsh.android.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dsh.android.ui.theme.DshSkin
import com.dsh.android.ui.theme.LocalDshPalette
import com.dsh.android.ui.theme.toComposeColor

@Composable
fun SettingsScreen(skin: DshSkin, onBack: () -> Unit, onSkinChange: (DshSkin) -> Unit) {
    val p = LocalDshPalette.current
    val accent = p.primary.toComposeColor()
    val surface = p.surface.toComposeColor()
    val onSurface = p.onSurface.toComposeColor()
    val variant = p.onSurfaceVariant.toComposeColor()
    val bg = Brush.verticalGradient(listOf(Color(0xFFE6ECFF), Color(0xFFE9F0FE), Color(0xFFEDEEF7)))
    Column(modifier = Modifier.fillMaxSize().background(bg).verticalScroll(rememberScrollState())) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(onClick = onBack, shape = RoundedCornerShape(20.dp), color = surface) {
                Text("←", fontSize = 16.sp, color = onSurface, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
            }
            Text("设置", fontSize = 19.sp, fontWeight = FontWeight.SemiBold, color = onSurface, modifier = Modifier.padding(start = 10.dp))
        }
        SectionCard("外观 · 界面风格", onSurface, surface) {
            DshSkin.entries.forEach { item ->
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { onSkinChange(item) }.padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        when (item) {
                            DshSkin.DSHGO -> "DSH Go"
                            DshSkin.MATERIAL3 -> "Material 3"
                            DshSkin.GLASS -> "Liquid Glass"
                        },
                        fontSize = 15.sp,
                        color = onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    if (item == skin) {
                        Text("已使用", fontSize = 12.sp, color = accent)
                    }
                }
            }
        }
        SectionCard("AI", onSurface, surface) {
            Item("模型", "V4 Pro", onSurface, variant)
            Item("权限", "工作区内修改", onSurface, variant)
            Item("Agent 预设", "标准模式", onSurface, variant)
        }
        SectionCard("主机", onSurface, surface) {
            Item("本机引擎", "Alpine · 运行中", onSurface, variant)
            Item("Linux 沙盒（DSH 可调用）", "运行中", onSurface, variant)
            Item("沙盒与移植版", "就绪", onSurface, variant)
            Item("远程主机", "2 台", onSurface, variant)
        }
        SectionCard("通用", onSurface, surface) {
            Item("语言", "简体中文", onSurface, variant)
            Item("通知", "已开启", onSurface, variant)
            Item("诊断", "环境与日志", onSurface, variant)
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun SectionCard(title: String, onSurface: Color, surface: Color, content: @Composable () -> Unit) {
    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(title, fontSize = 12.sp, color = onSurface.copy(alpha = 0.6f), modifier = Modifier.padding(bottom = 6.dp))
        Surface(shape = RoundedCornerShape(16.dp), color = surface, shadowElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)) { content() }
        }
    }
}

@Composable
private fun Item(name: String, value: String, onSurface: Color, variant: Color) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(name, fontSize = 15.sp, color = onSurface, modifier = Modifier.weight(1f))
        Text(value, fontSize = 13.sp, color = variant)
    }
}
