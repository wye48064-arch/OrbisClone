package com.wye.orbis.ui.audio

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.wye.orbis.OrbisApplication
import com.wye.orbis.data.audio.MusicTrack
import com.wye.orbis.ui.components.OrbisGlassPage
import com.wye.orbis.ui.components.OrbisLargeTitleBar
import com.wye.orbis.ui.components.orbisHairlineGrid
import com.wye.orbis.ui.components.liquid.OrbisBarScrollLink
import com.wye.orbis.ui.theme.PureBlack
import io.github.neoruaa.glasmio.ui.GlasmioMenu
import io.github.neoruaa.glasmio.ui.GlasmioMenuItem

enum class AudioPage(val label: String, val symbolName: String) {
    Recommended("推荐", "music.note"),
    Explore("探索", "magnifyingglass"),
    Library("音乐库", "waveform"),
    ;

    fun next(): AudioPage = entries[(ordinal + 1) % entries.size]
}

/**
 * 音库一级 Tab：内部三页（推荐 / 探索 / 音乐库）独立整页切换，
 * 不存在分段控件或抽屉；右上角切换钮可点开菜单选择，长按循环切换，旁边齿轮进入全局设置独立页。
 */
@Composable
fun AudioScreen(
    barLink: OrbisBarScrollLink,
    onOpenSettings: () -> Unit,
    onOpenSources: () -> Unit,
    onOpenCollection: (kind: String, id: String) -> Unit,
    onOpenList: (kind: String) -> Unit,
    onOpenPlayer: () -> Unit,
) {
    val context = LocalContext.current
    val app = context.applicationContext as OrbisApplication
    val vm: AudioViewModel = viewModel()
    val playback = remember { app.container.musicPlayback }
    var page by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(AudioPage.Recommended) }

    val playAndOpen: (List<MusicTrack>, Int) -> Unit = { tracks, index ->
        if (tracks.isNotEmpty()) {
            playback.playQueue(tracks, index.coerceIn(0, tracks.lastIndex))
            onOpenPlayer()
        }
    }

    // Android 13+ 媒体通知权限：进入音库时请求一次，拒绝也不影响前台播放
    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            runCatching { notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
        }
    }

    OrbisGlassPage {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(PureBlack)
                .orbisHairlineGrid(),
        ) {
            OrbisLargeTitleBar(
                title = page.label,
                eyebrow = "02 / AUDIO · ${page.name.uppercase()}",
                showRule = true,
            ) {
                AudioPageSwitchButton(
                    current = page,
                    onSelect = { page = it },
                    onLongPress = { page = page.next() },
                )
                AudioGlassIconButton(
                    systemName = "gearshape",
                    contentDescription = "设置",
                    onClick = onOpenSettings,
                    modifier = Modifier.padding(start = 4.dp),
                )
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (page) {
                    AudioPage.Recommended -> RecommendedPage(
                        barLink = barLink,
                        vm = vm,
                        onOpenSources = onOpenSources,
                        onOpenCollection = onOpenCollection,
                        onPlay = playAndOpen,
                    )
                    AudioPage.Explore -> ExplorePage(
                        barLink = barLink,
                        vm = vm,
                        onPlay = playAndOpen,
                    )
                    AudioPage.Library -> LibraryPage(
                        barLink = barLink,
                        vm = vm,
                        onOpenSources = onOpenSources,
                        onOpenCollection = onOpenCollection,
                        onOpenList = onOpenList,
                        onPlay = playAndOpen,
                    )
                }
            }
        }
    }
}

@Composable
private fun AudioPageSwitchButton(
    current: AudioPage,
    onSelect: (AudioPage) -> Unit,
    onLongPress: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    GlasmioMenu(
        expanded = expanded,
        onExpandedChange = { expanded = it },
        itemCount = AudioPage.entries.size,
        anchor = { open ->
            AudioGlassIconButton(
                systemName = "arrow.up.arrow.down",
                contentDescription = "切换页面（长按循环）",
                onClick = open,
                onLongClick = onLongPress,
            )
        },
    ) { backdrop, close ->
        AudioPage.entries.forEach { entry ->
            GlasmioMenuItem(
                entry.label + if (entry == current) " · 当前" else "",
                {
                    close()
                    onSelect(entry)
                },
                systemName = entry.symbolName,
                backdrop = backdrop,
            )
        }
    }
}
