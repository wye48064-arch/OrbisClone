package com.wye.orbis.ui.audio

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import io.github.neoruaa.glasmio.scaffold.GlasmioPageBody
import io.github.neoruaa.glasmio.scaffold.rememberGlasmioHeaderCollapseState
import io.github.neoruaa.glasmio.scaffold.rememberGlasmioHeaderScrollEdgeState
import io.github.neoruaa.glasmio.ui.GlasmioTopBar
import io.github.neoruaa.glasmio.glass.GlasmioToolbarActionStyle
import io.github.neoruaa.glasmio.glass.LocalGlassBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberLayerBackdrop
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wye.orbis.data.audio.*
import com.wye.orbis.ui.theme.*
import io.github.neoruaa.glasmio.ui.GlasmioButton
import io.github.neoruaa.glasmio.icons.SfIcon
import kotlinx.coroutines.launch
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
import com.wye.orbis.ui.components.OrbisIconButton
import com.wye.orbis.ui.components.OrbisLargeTitleBar
import io.github.neoruaa.glasmio.icons.SfSymbol
import com.wye.orbis.ui.components.liquid.OrbisBarScrollLink
import com.wye.orbis.ui.theme.PureBlack
import io.github.neoruaa.glasmio.ui.GlasmioMenu
import io.github.neoruaa.glasmio.ui.GlasmioMenuItem

enum class AudioPage(val label: String, val symbolName: String) {
    Recommended("首页", "house"),
    Explore("发现", "magnifyingglass"),
    Library("媒体库", "square.stack"),
    ;

    fun next(): AudioPage = entries[(ordinal + 1) % entries.size]
}

/**
 * 音库一级 Tab：内部三页（首页 / 发现 / 媒体库）独立整页切换，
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
    val pages = rememberSaveableStateHolder()
    val scope = rememberCoroutineScope()
    val choose = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) scope.launch {
            val songs = importAudio(context, uris)
            app.container.musicLibraryStore.addLocal(songs)
            if (songs.isNotEmpty()) vm.select(LOCAL_MUSIC)
            android.widget.Toast.makeText(context, "已添加 ${songs.size} 首，共选择 ${uris.size} 首", android.widget.Toast.LENGTH_SHORT).show()
        }
    }
    val addLocal = { choose.launch(arrayOf("audio/*")) }
    var page by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(AudioPage.Recommended) }

    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    var requested by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    val playAndOpen: (List<MusicTrack>, Int) -> Unit = { tracks, index ->
        if (tracks.isNotEmpty()) {
            if (!requested && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                requested = true
                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            app.container.musicPlayback.playQueue(tracks, index.coerceIn(0, tracks.lastIndex))
            onOpenPlayer()
        }
    }

    OrbisGlassPage {
        val density = LocalDensity.current
        val statusTop = with(density) { WindowInsets.statusBars.getTop(density).toDp() }
        val headerTopInset = statusTop + 62.dp + 12.dp
        val pageBackdrop = rememberLayerBackdrop()
        var collapseProvider by remember { mutableStateOf<(() -> Float)?>(null) }
        Box(Modifier.fillMaxSize()) {
            pages.SaveableStateProvider(page.name) {
                val list = rememberLazyListState()
                val collapse = rememberGlasmioHeaderCollapseState(list)
                val edge = rememberGlasmioHeaderScrollEdgeState(list)
                SideEffect { collapseProvider = { collapse.value } }
                DisposableEffect(page) { barLink.expand(); onDispose {} }
                GlasmioPageBody(
                    contentPadding = PaddingValues(top = headerTopInset),
                    topBarBlurProgress = { edge.value },
                    modifier = Modifier.fillMaxSize(),
                    backgroundColor = PureBlack,
                    backdrop = pageBackdrop,
                ) { padding ->
                    val top = maxOf(headerTopInset, padding.calculateTopPadding())
                    when (page) {
                        AudioPage.Recommended -> RecommendedPage(
                            addLocal = addLocal,
                            barLink = barLink,
                            list = list,
                            inset = top,
                            vm = vm,
                            onOpenSources = onOpenSources,
                            onOpenCollection = onOpenCollection,
                            onPlay = playAndOpen,
                            collapseProgress = { collapse.value },
                        )
                        AudioPage.Explore -> ExplorePage(
                            onOpenCollection = onOpenCollection,
                            barLink = barLink,
                            list = list,
                            inset = top,
                            vm = vm,
                            onPlay = playAndOpen,
                            collapseProgress = { collapse.value },
                        )
                        AudioPage.Library -> LibraryPage(
                            barLink = barLink,
                            list = list,
                            inset = top,
                            vm = vm,
                            onOpenSources = onOpenSources,
                            onOpenCollection = onOpenCollection,
                            onOpenList = onOpenList,
                            onPlay = playAndOpen,
                            collapseProgress = { collapse.value },
                        )
                    }
                }
            }
            val topBarModifier = Modifier.align(Alignment.TopCenter).fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars)
            CompositionLocalProvider(LocalGlassBackdrop provides pageBackdrop) {
                GlasmioTopBar(
                    title = page.label,
                    modifier = topBarModifier,
                    collapseProgressProvider = { collapseProvider?.invoke() ?: 0f },
                    navigation = { MusicSourceButton(vm, addLocal, onOpenSources) },
                    actions = {
                        AudioPageSwitchButton(
                            current = page,
                            onSelect = { page = it },
                            onLongPress = { page = page.next() },
                        )
                        OrbisIconButton(SfSymbol.Settings, "设置", onOpenSettings)
                    },
                    navigationStyle = GlasmioToolbarActionStyle.Separated,
                    actionsStyle = GlasmioToolbarActionStyle.Separated,
                )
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
                systemName = current.symbolName,
                contentDescription = "切换页面（长按循环）",
                onClick = open,
                onLongClick = onLongPress,
                buttonSize = 44.dp,
                iconSize = 19.dp,
            )
        },
    ) { backdrop, close ->
        AudioPage.entries.forEach { entry ->
            GlasmioMenuItem(
                entry.label + if (entry == current) "  ✓" else "",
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

@Composable
private fun MusicSourceButton(vm: AudioViewModel, addLocal: () -> Unit, manage: () -> Unit) {
    val id by vm.selected.collectAsStateWithLifecycle()
    val all by vm.sources.collectAsStateWithLifecycle()
    val options = all.filter { it.enabled }
    val selected = options.find { it.id == id }
    val login by vm.account.signedInIds.collectAsStateWithLifecycle()
    var showAccount by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    val target = selected?.takeIf { it.oauth != null || it.qrLogin != null || it.id in login } ?: options.find { it.id in login }
    if (showAccount && target != null) MusicAccountDialog(target, vm.account) { showAccount = false }
    var expanded by remember { mutableStateOf(false) }
    val choices = listOf("" to "全部音源", LOCAL_MUSIC to "本地音乐") + options.map { it.id to it.name }
    val title = choices.find { it.first == id }?.second ?: "全部音源"
    GlasmioMenu(expanded = expanded, onExpandedChange = { expanded = it },
        itemCount = choices.size + 2 + (if (target != null) 1 else 0),
        anchor = { open ->
            GlasmioButton(onClick = open) {
                Text(title, Modifier.widthIn(max = 130.dp), color = LabelPrimary, fontSize = 15.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.width(6.dp))
                SfIcon("chevron.down", "选择音源", tint = LabelSecondary, size = 11.dp)
            }
        }) { backdrop, close ->
        choices.forEach { (key, name) ->
            GlasmioMenuItem(name, { close(); vm.select(key) }, systemName = if (id == key) "checkmark" else "music.note", backdrop = backdrop)
        }
        if (target != null) {
            val label = if (target.id in login) "管理账号" else "登录"
            GlasmioMenuItem("$label · ${target.name}", { close(); showAccount = true },
                systemName = "person", backdrop = backdrop)
        }
        GlasmioMenuItem("添加本地音乐", { close(); addLocal() }, systemName = "plus", backdrop = backdrop)
        GlasmioMenuItem("管理音源", { close(); manage() }, systemName = "gearshape", backdrop = backdrop)
    }
}
