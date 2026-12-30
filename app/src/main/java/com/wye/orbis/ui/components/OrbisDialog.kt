package com.wye.orbis.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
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
