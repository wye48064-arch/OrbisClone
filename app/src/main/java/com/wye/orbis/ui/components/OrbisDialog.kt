package com.wye.orbis.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.material3.Text
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.wye.orbis.ui.theme.*

/** 与菜单统一的深色半透明弹层。独立窗口不对播放器 Surface 做玻璃采样。 */
@Composable
fun OrbisDialog(
    onDismissRequest: () -> Unit,
    title: @Composable () -> Unit,
    text: @Composable () -> Unit,
    confirmButton: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)? = null,
    containerColor: Color = SurfaceElevated,
    titleContentColor: Color = LabelPrimary,
    textContentColor: Color = LabelSecondary,
) {
    Dialog(onDismissRequest = onDismissRequest) {
        var open by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { open = true }
        val scale by animateFloatAsState(if (open) 1f else 0.92f, tween(180), label = "dialog")
        val shape = RoundedCornerShape(22.dp)
        Column(
            Modifier.fillMaxWidth().graphicsLayer { scaleX = scale; scaleY = scale }
                .clip(shape).background(containerColor.copy(alpha = 0.92f))
                .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.10f), Color.Transparent)))
                .border(1.dp, Color.White.copy(alpha = 0.18f), shape).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            CompositionLocalProvider(LocalContentColor provides titleContentColor, content = title)
            Box(Modifier.weight(1f, fill = false)) {
                CompositionLocalProvider(LocalContentColor provides textContentColor, content = text)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically) {
                dismissButton?.invoke()
                confirmButton()
            }
        }
    }
}

/** 片源提示使用菜单同款玻璃，操作分行以免长文字挤在一起。 */
@Composable
fun SourceActionDialog(
    message: String,
    noSources: Boolean,
    dismiss: () -> Unit,
    importSources: () -> Unit,
    viewSources: () -> Unit,
) {
    Dialog(onDismissRequest = dismiss) {
        val shape = RoundedCornerShape(18.dp)
        var open by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { open = true }
        val scale by androidx.compose.animation.core.animateFloatAsState(
            if (open) 1f else 0.92f,
            androidx.compose.animation.core.spring(dampingRatio = 0.86f, stiffness = 420f),
            label = "source-dialog",
        )
        val alpha by androidx.compose.animation.core.animateFloatAsState(if (open) 1f else 0f, tween(160), label = "source-dialog-alpha")
        Column(Modifier.widthIn(max = 326.dp).fillMaxWidth().graphicsLayer { scaleX = scale; scaleY = scale; this.alpha = alpha }.orbisMenuGlass(shape)) {
            Column(Modifier.padding(horizontal = 19.dp, vertical = 18.dp)) {
                Text(if (noSources) "需要添加片源" else "暂时无法播放",
                    color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                Spacer(Modifier.height(7.dp))
                Text(message, color = Color.White.copy(.82f), fontSize = 14.sp, lineHeight = 21.sp)
            }
            val actions = if (noSources) listOf("导入片源" to importSources, "取消" to { })
                else listOf("查看资源来源" to viewSources, "导入片源" to importSources)
            actions.forEachIndexed { i, (label, action) ->
                Box(Modifier.fillMaxWidth().height(.6.dp).background(Color.White.copy(.16f)))
                Box(Modifier.fillMaxWidth().heightIn(min = 50.dp).clickable { dismiss(); action() },
                    contentAlignment = Alignment.Center) {
                    Text(label, color = if (i == 0) Color(0xFF93C8FF) else Color.White,
                        fontSize = 16.sp, fontWeight = if (i == 0) FontWeight.SemiBold else FontWeight.Normal)
                }
            }
        }
    }
}
