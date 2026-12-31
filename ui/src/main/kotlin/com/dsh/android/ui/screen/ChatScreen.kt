package com.dsh.android.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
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

@Composable
fun ChatScreen(onMenu: () -> Unit, onOpenSettings: () -> Unit) {
    val p = LocalDshPalette.current
    val accent = p.primary.toComposeColor()
    val surface = p.surface.toComposeColor()
    val onSurface = p.onSurface.toComposeColor()
    val variant = p.onSurfaceVariant.toComposeColor()
    val bg = Brush.verticalGradient(
        listOf(Color(0xFFE6ECFF), Color(0xFFE9F0FE), Color(0xFFEDEEF7))
    )
    Box(modifier = Modifier.fillMaxSize().background(bg)) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircleButton(onClick = onMenu) { Text("☰", fontSize = 16.sp, color = onSurface) }
                Spacer(Modifier.width(8.dp))
                Surface(shape = RoundedCornerShape(18.dp), color = surface, shadowElevation = 3.dp) {
                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)) {
                        Text("10 月花销表", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = onSurface)
                        Text("● 本机", fontSize = 10.sp, color = variant)
                    }
                }
                Spacer(Modifier.weight(1f))
                Surface(shape = RoundedCornerShape(18.dp), color = surface, shadowElevation = 3.dp) {
                    Text("V4 Pro · 高", fontSize = 13.sp, color = onSurface, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
                }
                Spacer(Modifier.width(8.dp))
                CircleButton(onClick = onOpenSettings) { Text("+", fontSize = 18.sp, color = onSurface) }
            }
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        Surface(shape = RoundedCornerShape(20.dp, 20.dp, 6.dp, 20.dp), color = accent.copy(alpha = 0.14f)) {
                            Text(
                                "把这个月的花销做成表和图，按类别汇总。",
                                color = onSurface,
                                fontSize = 15.sp,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                            )
                        }
                    }
                }
                item {
                    Text("✓ 已完成 · 3 次工具调用 · 1 条消息", fontSize = 12.sp, color = variant)
                }
                item {
                    Column {
                        Text("做好了。10 月一共花了 ¥6,842：", fontSize = 15.sp, color = onSurface)
                        Text("• 房租 ¥3,200，占 46.8%", fontSize = 15.sp, color = onSurface)
                        Text("• 餐饮 ¥1,486，比 9 月多 12%", fontSize = 15.sp, color = onSurface)
                        Text("• 交通 ¥612，以通勤为主", fontSize = 15.sp, color = onSurface)
                    }
                }
                item {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("⧉   ⋯", fontSize = 12.sp, color = variant)
                        Spacer(Modifier.weight(1f))
                        Text("23 秒 · 4 步 · 3.4 万 tokens ›", fontSize = 12.sp, color = variant)
                    }
                }
                item {
                    Surface(shape = RoundedCornerShape(18.dp), color = surface, shadowElevation = 3.dp, modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text("交付了 2 个文件", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = onSurface)
                            Spacer(Modifier.height(8.dp))
                            FileRow("10月花销表.xlsx", "按类别汇总 · 3 个工作表", onSurface, variant)
                            FileRow("10月花销趋势.png", "每日累计花销", onSurface, variant)
                        }
                    }
                }
                item {
                    Surface(shape = RoundedCornerShape(18.dp), color = surface, shadowElevation = 3.dp, modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(modifier = Modifier.fillMaxWidth()) {
                                Text("改动了 2 个文件", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = onSurface)
                                Spacer(Modifier.weight(1f))
                                Text("+17 -3", fontSize = 12.sp, color = Color(0xFF1F8A54))
                            }
                            Spacer(Modifier.height(6.dp))
                            FileRow("login_controller.dart", "app/lib/auth", onSurface, variant)
                            FileRow("login_controller_test.dart", "app/test/auth", onSurface, variant)
                            Spacer(Modifier.height(6.dp))
                            Text("查看改动 ›", fontSize = 13.sp, color = accent)
                        }
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(shape = RoundedCornerShape(30.dp), color = surface, shadowElevation = 4.dp, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(shape = CircleShape, color = Color(0xFFF0F3FA), modifier = Modifier.size(36.dp)) {
                            Box(contentAlignment = Alignment.Center) { Text("+", fontSize = 18.sp, color = variant) }
                        }
                        Spacer(Modifier.width(10.dp))
                        Text("给 DSH 发消息…", fontSize = 15.sp, color = variant, modifier = Modifier.weight(1f))
                        Surface(shape = CircleShape, color = accent, modifier = Modifier.size(34.dp)) {
                            Box(contentAlignment = Alignment.Center) { Text("↑", fontSize = 16.sp, color = Color.White) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CircleButton(onClick: () -> Unit, content: @Composable () -> Unit) {
    val surface = LocalDshPalette.current.surface.toComposeColor()
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = surface,
        shadowElevation = 3.dp,
        modifier = Modifier.size(38.dp)
    ) {
        Box(contentAlignment = Alignment.Center) { content() }
    }
}

@Composable
private fun FileRow(name: String, desc: String, onSurface: Color, variant: Color) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Surface(shape = RoundedCornerShape(10.dp), color = Color(0xFFF1F4FB), modifier = Modifier.size(34.dp)) {
            Box(contentAlignment = Alignment.Center) { Text("▤", fontSize = 14.sp, color = variant) }
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(name, fontSize = 14.sp, color = onSurface)
            Text(desc, fontSize = 11.sp, color = variant)
        }
        Text("⋯", fontSize = 14.sp, color = variant)
    }
}
