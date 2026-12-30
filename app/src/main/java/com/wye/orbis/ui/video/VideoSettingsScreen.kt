package com.wye.orbis.ui.video

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.wye.orbis.OrbisApplication
import com.wye.orbis.data.video.VideoDefaultOrientation
import com.wye.orbis.data.video.VideoPlayKernel
import com.wye.orbis.data.video.VideoPlayerPrefs
import com.wye.orbis.data.video.VideoSourceConfig
import com.wye.orbis.ui.components.OrbisGlassPage
import com.wye.orbis.ui.theme.LabelPrimary
import com.wye.orbis.ui.theme.LabelSecondary
import com.wye.orbis.ui.theme.LabelTertiary
import com.wye.orbis.ui.theme.SurfaceElevated
import com.wye.orbis.ui.theme.SystemBlue
import com.wye.orbis.ui.theme.SystemRed
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class VideoSettingsUiState(
    val loaded: Boolean = false,
    val serverUrl: String = VideoSourceConfig.DEFAULT_SERVER_URL,
    val imageBase: String = VideoSourceConfig.DEFAULT_IMAGE_BASE,
    val officialMode: Boolean = false,
    val apiKey: String = "",
    val message: String? = null,
    val isError: Boolean = false,
    val playerPrefs: VideoPlayerPrefs = VideoPlayerPrefs(),
)

class VideoSettingsViewModel(app: Application) : AndroidViewModel(app) {
    private val store = (app as OrbisApplication).container.videoSettingsStore
    private val _uiState = MutableStateFlow(VideoSettingsUiState())
    val uiState: StateFlow<VideoSettingsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            store.playerPrefs.collect { prefs ->
                _uiState.update { it.copy(playerPrefs = prefs) }
            }
        }
        viewModelScope.launch {
            val cfg = store.settings.first()
            _uiState.update {
                it.copy(
                    loaded = true,
                    serverUrl = cfg.serverUrl,
                    imageBase = cfg.imageBase,
                    officialMode = cfg.officialMode,
                    apiKey = cfg.apiKey,
                )
            }
        }
    }

    private fun updatePlayerPrefs(transform: (VideoPlayerPrefs) -> VideoPlayerPrefs) {
        val next = transform(_uiState.value.playerPrefs)
        _uiState.update { it.copy(playerPrefs = next) }
        viewModelScope.launch { store.savePlayerPrefs(next) }
    }

    fun onSkipIntroChange(value: Boolean) = updatePlayerPrefs { it.copy(skipIntro = value) }
    fun onAutoNextChange(value: Boolean) = updatePlayerPrefs { it.copy(autoNext = value) }
    fun onRememberProgressChange(value: Boolean) = updatePlayerPrefs { it.copy(rememberProgress = value) }
    fun onDefaultResizeModeChange(value: Int) = updatePlayerPrefs { it.copy(defaultResizeMode = value.coerceIn(0, 2)) }
    fun onDefaultOrientationChange(value: String) = updatePlayerPrefs {
        it.copy(
            defaultOrientation = when (value) {
                VideoDefaultOrientation.LANDSCAPE -> VideoDefaultOrientation.LANDSCAPE
                VideoDefaultOrientation.PORTRAIT -> VideoDefaultOrientation.PORTRAIT
                else -> VideoDefaultOrientation.AUTO
            },
        )
    }
    fun onSkipIntroSecChange(value: Int) = updatePlayerPrefs { it.copy(skipIntroSec = value) }
    fun onSkipOutroSecChange(value: Int) = updatePlayerPrefs { it.copy(skipOutroSec = value) }
    fun onDefaultSpeedChange(value: Float) = updatePlayerPrefs { it.copy(defaultSpeed = value) }
    fun onPlayKernelChange(value: String) = updatePlayerPrefs { it.copy(playKernel = value) }
    fun onAutoFallbackKernelChange(value: Boolean) = updatePlayerPrefs { it.copy(autoFallbackKernel = value) }
    fun onDisableBackgroundServiceChange(value: Boolean) = updatePlayerPrefs {
        it.copy(disableBackgroundService = value)
    }
    /** 自动画中画与后台听视频互斥：打开一个就关掉另一个（优先 PiP） */
    fun onAutoPipChange(value: Boolean) = updatePlayerPrefs {
        if (value) it.copy(autoPip = true, backgroundAudio = false) else it.copy(autoPip = false)
    }
    fun onBackgroundAudioChange(value: Boolean) = updatePlayerPrefs {
        if (value) it.copy(backgroundAudio = true, autoPip = false) else it.copy(backgroundAudio = false)
    }

    fun onServerChange(value: String) = _uiState.update { it.copy(serverUrl = value, message = null) }
    fun onImageBaseChange(value: String) = _uiState.update { it.copy(imageBase = value, message = null) }
    fun onOfficialChange(value: Boolean) = _uiState.update { it.copy(officialMode = value, message = null) }
    fun onApiKeyChange(value: String) = _uiState.update { it.copy(apiKey = value, message = null) }

    fun save() {
        val s = _uiState.value
        val server = s.serverUrl.trim()
        val image = s.imageBase.trim()
        val key = s.apiKey.trim()
        val isHttp: (String) -> Boolean = { it.startsWith("http://") || it.startsWith("https://") }
        when {
            !s.officialMode && !isHttp(server) -> {
                _uiState.update { it.copy(message = "服务地址需以 http:// 或 https:// 开头", isError = true) }
                return
            }
            !isHttp(image) -> {
                _uiState.update { it.copy(message = "图片域名需以 http:// 或 https:// 开头", isError = true) }
                return
            }
            s.officialMode && key.isBlank() -> {
                _uiState.update { it.copy(message = "开启官方 API 需要填写 API Key", isError = true) }
                return
            }
        }
        viewModelScope.launch {
            store.save(server, image, s.officialMode, key)
            _uiState.update { it.copy(message = "已保存", isError = false) }
        }
    }

    fun resetDefaults() {
        _uiState.update {
            it.copy(
                serverUrl = VideoSourceConfig.DEFAULT_SERVER_URL,
                imageBase = VideoSourceConfig.DEFAULT_IMAGE_BASE,
                officialMode = false,
                apiKey = "",
                message = "已恢复默认，点击保存后生效",
                isError = false,
            )
        }
    }
}

/**
 * 影库设置页（同一份页面两处复用，不写重复实现）：
 * - showDataSource = true：影库数据源设置（服务地址 / 图片域名 / 填 Key 切官方），下面保留播放设置；
 * - showDataSource = false：全局设置-影视播放，只展示完整播放设置项（全部即时持久化到同一份 VideoSettingsStore）。
 */
@Composable
fun VideoSettingsScreen(onBack: () -> Unit, showDataSource: Boolean = true) {
    val vm: VideoSettingsViewModel = viewModel()
    val state by vm.uiState.collectAsStateWithLifecycle()

    OrbisGlassPage {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .imePadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                VideoGlassIconButton(
                    systemName = "chevron.backward",
                    contentDescription = "返回",
                    onClick = onBack,
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = if (showDataSource) "影视数据源" else "影视播放",
                    color = LabelPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(8.dp))

            if (showDataSource) {
                // 官方 API 开关
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("使用 TMDB 官方 API", color = LabelPrimary, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.height(3.dp))
                        Text("关闭时走免密钥代理；开启后使用你填写的 Key", color = LabelSecondary, fontSize = 12.sp)
                    }
                    Switch(
                        checked = state.officialMode,
                        onCheckedChange = vm::onOfficialChange,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = SystemBlue,
                            uncheckedThumbColor = Color.White,
                            uncheckedTrackColor = Color.White.copy(alpha = 0.22f),
                            uncheckedBorderColor = Color.Transparent,
                        ),
                    )
                }

                if (!state.officialMode) {
                    SettingField(
                        label = "服务地址（免密钥代理）",
                        value = state.serverUrl,
                        onValueChange = vm::onServerChange,
                        placeholder = VideoSourceConfig.DEFAULT_SERVER_URL,
                        keyboardType = KeyboardType.Uri,
                    )
                } else {
                    SettingField(
                        label = "官方接口地址",
                        value = VideoSourceConfig.OFFICIAL_BASE,
                        onValueChange = {},
                        enabled = false,
                        keyboardType = KeyboardType.Uri,
                    )
                    SettingField(
                        label = "TMDB API Key（仅加密保存在本机）",
                        value = state.apiKey,
                        onValueChange = vm::onApiKeyChange,
                        placeholder = "API Key 或 Read Access Token",
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardType = KeyboardType.Password,
                    )
                }

                SettingField(
                    label = "图片域名",
                    value = state.imageBase,
                    onValueChange = vm::onImageBaseChange,
                    placeholder = VideoSourceConfig.DEFAULT_IMAGE_BASE,
                    keyboardType = KeyboardType.Uri,
                )
            }

            // 播放设置（即时生效、持久化；后台音频播放与自动画中画互斥，优先画中画）
            Text(
                text = "播放设置",
                color = LabelPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 20.dp, top = 18.dp, bottom = 4.dp),
            )
            PlayerOptionRow(
                label = "默认播放内核",
                options = listOf(
                    "系统播放器（ExoPlayer/Media3）" to VideoPlayKernel.SYSTEM,
                    "外部播放器" to VideoPlayKernel.EXTERNAL,
                ),
                selected = state.playerPrefs.playKernel,
                onSelect = vm::onPlayKernelChange,
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "MPV 内核",
                    color = LabelTertiary,
                    fontSize = 13.sp,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "即将支持",
                    color = LabelTertiary,
                    fontSize = 12.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(SurfaceElevated.copy(alpha = 0.6f))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
            PlayerPrefSwitch(
                label = "播放失败自动尝试其他内核",
                desc = "内置播放器报错时提示「播放失败，是否用外部播放器打开」，不卡死在错误页",
                checked = state.playerPrefs.autoFallbackKernel,
                onChange = vm::onAutoFallbackKernelChange,
            )
            PlayerOptionRow(
                label = "默认画面比例",
                options = listOf("适应" to 0, "裁切铺满" to 1, "拉伸" to 2),
                selected = state.playerPrefs.defaultResizeMode,
                onSelect = vm::onDefaultResizeModeChange,
            )
            PlayerOptionRow(
                label = "默认屏幕方向",
                options = listOf(
                    "自动（按视频比例）" to VideoDefaultOrientation.AUTO,
                    "横屏" to VideoDefaultOrientation.LANDSCAPE,
                    "竖屏" to VideoDefaultOrientation.PORTRAIT,
                ),
                selected = state.playerPrefs.defaultOrientation,
                onSelect = vm::onDefaultOrientationChange,
            )
            PlayerOptionRow(
                label = "默认播放速度",
                options = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f).map { speed ->
                    "${formatSpeedOption(speed)}" to speed
                },
                selected = state.playerPrefs.defaultSpeed,
                onSelect = vm::onDefaultSpeedChange,
            )
            PlayerPrefSwitch("跳过片头", "播放开始 3 分钟内右下角显示「跳过片头」胶囊，可跳过设定时长", state.playerPrefs.skipIntro, vm::onSkipIntroChange)
            PlayerOptionRow(
                label = "片头时长",
                options = listOf(30, 60, 85, 120).map { "$it 秒" to it },
                selected = state.playerPrefs.skipIntroSec,
                onSelect = vm::onSkipIntroSecChange,
                enabled = state.playerPrefs.skipIntro,
            )
            PlayerOptionRow(
                label = "片尾时长",
                options = listOf(30, 60, 90, 120).map { "$it 秒" to it },
                selected = state.playerPrefs.skipOutroSec,
                onSelect = vm::onSkipOutroSecChange,
            )
            PlayerPrefSwitch("自动播放下一集", "播完自动播放下一集，结束前 5 秒倒计时可取消", state.playerPrefs.autoNext, vm::onAutoNextChange)
            PlayerPrefSwitch("记住播放进度", "退出后保存观看进度，下次继续播放并从继续观看进入", state.playerPrefs.rememberProgress, vm::onRememberProgressChange)
            PlayerPrefSwitch(
                label = "自动画中画",
                desc = if (state.playerPrefs.backgroundAudio) "当前为后台音频播放模式，开启后优先进入系统小窗" else "离开 App 时自动进入系统小窗继续播放",
                checked = state.playerPrefs.autoPip,
                onChange = vm::onAutoPipChange,
            )
            PlayerPrefSwitch(
                label = "后台音频播放",
                desc = "切后台/锁屏后画面暂停、声音继续，通知栏可控制（与自动画中画互斥）",
                checked = state.playerPrefs.backgroundAudio,
                onChange = vm::onBackgroundAudioChange,
            )
            PlayerPrefSwitch(
                label = "禁用后台播放服务（调试）",
                desc = "开启后点播放不启动影视前台服务，只用 ExoPlayer 播放，用于排查服务导致的闪退",
                checked = state.playerPrefs.disableBackgroundService,
                onChange = vm::onDisableBackgroundServiceChange,
            )

            if (showDataSource) {
                val message = state.message
                if (message != null) {
                    Text(
                        text = message,
                        color = if (state.isError) SystemRed else SystemBlue,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp),
                    )
                }

                Spacer(Modifier.height(14.dp))
                WhiteCapsuleButton(
                    text = "保存",
                    onClick = vm::save,
                    modifier = Modifier.padding(horizontal = 20.dp),
                    enabled = state.loaded,
                )
                Spacer(Modifier.height(10.dp))
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "恢复默认",
                        color = SystemBlue,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .scaleClickable(onClick = vm::resetDefaults)
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                    )
                }
            }
            Spacer(Modifier.height(36.dp))
        }
    }
}

private fun formatSpeedOption(speed: Float): String {
    val raw = if (speed == speed.toInt().toFloat()) "${speed.toInt()}.0" else speed.toString().trimEnd('0').trimEnd('.')
    return "${raw}x"
}

@Composable
private fun <T> PlayerOptionRow(
    label: String,
    options: List<Pair<String, T>>,
    selected: T,
    onSelect: (T) -> Unit,
    enabled: Boolean = true,
) {
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Text(
            text = label,
            color = if (enabled) LabelPrimary else LabelPrimary.copy(alpha = 0.45f),
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 20.dp),
        )
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            options.forEach { (text, value) ->
                val isSelected = value == selected && enabled
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (isSelected) SystemBlue else SurfaceElevated)
                        .then(if (enabled) Modifier.clickable { onSelect(value) } else Modifier)
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                ) {
                    Text(
                        text = text,
                        color = when {
                            isSelected -> Color.White
                            enabled -> LabelPrimary
                            else -> LabelSecondary.copy(alpha = 0.5f)
                        },
                        fontSize = 13.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                    )
                }
            }
        }
    }
}

@Composable
private fun PlayerPrefSwitch(
    label: String,
    desc: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = label,
                color = if (enabled) LabelPrimary else LabelPrimary.copy(alpha = 0.45f),
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
            )
            Spacer(Modifier.height(2.dp))
            Text(text = desc, color = LabelSecondary, fontSize = 12.sp, lineHeight = 16.sp)
        }
        Spacer(Modifier.width(10.dp))
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = SystemBlue,
                uncheckedThumbColor = Color.White,
                uncheckedTrackColor = Color.White.copy(alpha = 0.22f),
                uncheckedBorderColor = Color.Transparent,
            ),
        )
    }
}

@Composable
private fun SettingField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String = "",
    enabled: Boolean = true,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardType: KeyboardType = KeyboardType.Text,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
        Text(
            text = label,
            color = LabelSecondary,
            fontSize = 13.sp,
            modifier = Modifier.padding(start = 4.dp, bottom = 6.dp),
        )
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled,
            singleLine = true,
            textStyle = TextStyle(
                color = if (enabled) LabelPrimary else LabelSecondary,
                fontSize = 15.sp,
            ),
            cursorBrush = SolidColor(SystemBlue),
            visualTransformation = visualTransformation,
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
            modifier = Modifier.fillMaxWidth(),
            decorationBox = { inner ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(SurfaceElevated)
                        .padding(horizontal = 14.dp, vertical = 13.dp),
                ) {
                    if (value.isEmpty() && placeholder.isNotEmpty()) {
                        Text(placeholder, color = LabelTertiary, fontSize = 15.sp)
                    }
                    inner()
                }
            },
        )
    }
}