package com.wye.orbis.ui.video

import android.app.Application
import androidx.compose.foundation.background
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
    fun onAutoPipChange(value: Boolean) = updatePlayerPrefs { it.copy(autoPip = value) }
    fun onBackgroundAudioChange(value: Boolean) = updatePlayerPrefs { it.copy(backgroundAudio = value) }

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

/** 影库数据源设置（影库内部页面，不动全局设置）：服务地址 / 图片域名 / 填 Key 切官方（Key 加密存本机） */
@Composable
fun VideoSettingsScreen(onBack: () -> Unit) {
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
                    text = "影视数据源",
                    color = LabelPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(8.dp))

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

            // 播放设置（即时生效、默认开启；后台听视频与自动画中画互斥，优先画中画）
            Text(
                text = "播放设置",
                color = LabelPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 20.dp, top = 18.dp, bottom = 4.dp),
            )
            PlayerPrefSwitch("跳过片头", "播放开始 3 分钟内右下角显示「跳过片头 +85s」", state.playerPrefs.skipIntro, vm::onSkipIntroChange)
            PlayerPrefSwitch("自动连播", "播完自动播放下一集，结束前 5 秒倒计时可取消", state.playerPrefs.autoNext, vm::onAutoNextChange)
            PlayerPrefSwitch(
                label = "切后台自动画中画",
                desc = if (state.playerPrefs.backgroundAudio) "已开启后台听视频，优先听视频，不自动进入画中画" else "离开 App 时自动进入系统小窗继续播放",
                checked = state.playerPrefs.autoPip && !state.playerPrefs.backgroundAudio,
                enabled = !state.playerPrefs.backgroundAudio,
                onChange = vm::onAutoPipChange,
            )
            PlayerPrefSwitch(
                label = "后台听视频",
                desc = "切后台/锁屏后画面暂停、声音继续，通知栏可控制（与画中画二选一，优先画中画）",
                checked = state.playerPrefs.backgroundAudio,
                onChange = { if (it) { vm.onAutoPipChange(false) }; vm.onBackgroundAudioChange(it) },
            )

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
            Spacer(Modifier.height(36.dp))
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