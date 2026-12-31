package com.dsh.android.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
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
import com.dsh.android.ui.theme.LocalDshPalette
import com.dsh.android.ui.theme.toComposeColor

private data class SessionRow(val title: String, val group: String, val status: String, val isCurrent: Boolean)

@Composable
fun SessionsScreen(onOpenChat: () -> Unit, onSettings: () -> Unit) {
    val p = LocalDshPalette.current
    val accent = p.primary.toComposeColor()
    val surface = p.surface.toComposeColor()
    val onSurface = p.onSurface.toComposeColor()
    val variant = p.onSurfaceVariant.toComposeColor()
    val bg = Brush.verticalGradient(listOf(Color(0xFFE6ECFF), Color(0xFFE9F0FE), Color(0xFFEDEEF7)))
    val rows = listOf(
        SessionRow("10 月花销表", "今天", "", true),
        SessionRow("周末去杭州的两天行程", "今天", "", false),
        SessionRow("帮我比两个房贷方案", "今天", "运行中", false),
        SessionRow("修复登录按钮重复提交", "昨天", "", false),
        SessionRow("给周报加一页图表", "昨天", "未读", false),
        SessionRow("把 README 翻译成英文", "本周", "", false)
    )
    Column(modifier = Modifier.fillMaxSize().background(bg)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("DSH", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = onSurface)
            Spacer(Modifier.weight(1f))
            Surface(
                onClick = onOpenChat,
                shape = RoundedCornerShape(18.dp),
                color = accent
            ) {
                Text(
                    "新对话",
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                )
            }
        }
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = surface,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp)
        ) {
            Text("搜索对话", color = variant, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp))
        }
        Row(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("全部", "运行中", "待确认", "未读").forEachIndexed { index, label ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (index == 0) onSurface else surface
                ) {
                    Text(
                        label,
                        fontSize = 12.sp,
                        color = if (index == 0) surface else variant,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                    )
                }
            }
        }
        LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth()) {
            var lastGroup = ""
            rows.forEach { row ->
                if (row.group != lastGroup) {
                    lastGroup = row.group
                    item {
                        Text(row.group, fontSize = 12.sp, color = variant, modifier = Modifier.padding(start = 18.dp, top = 12.dp, bottom = 4.dp))
                    }
                }
                item {
                    Surface(
                        onClick = onOpenChat,
                        shape = RoundedCornerShape(12.dp),
                        color = if (row.isCurrent) accent.copy(alpha = 0.10f) else Color.Transparent,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 2.dp)
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)) {
                            Text(row.title, fontSize = 15.sp, color = onSurface, fontWeight = if (row.isCurrent) FontWeight.SemiBold else FontWeight.Normal)
                            if (row.status.isNotEmpty()) {
                                Text(row.status, fontSize = 11.sp, color = variant)
                            }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(12.dp)) }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("本机", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = onSurface)
                Text("● 运行中", fontSize = 12.sp, color = variant)
            }
            Text("全部功能", fontSize = 12.sp, color = variant, modifier = Modifier.clickable(onClick = onOpenChat).padding(8.dp))
            Spacer(Modifier.padding(4.dp))
            Text("设置", fontSize = 13.sp, color = accent, modifier = Modifier.clickable(onClick = onSettings).padding(8.dp))
        }
    }
}
