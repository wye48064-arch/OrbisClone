package com.wye.orbis.data.video

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private val Context.videoSettingsDataStore by preferencesDataStore(name = "orbis_video_settings")

/** 播放内核取值（MPV 暂不支持，仅设置页展示「即将支持」占位） */
object VideoPlayKernel {
    const val SYSTEM = "system"
    const val EXTERNAL = "external"
}

/** 播放页默认屏幕方向 */
object VideoDefaultOrientation {
    const val PORTRAIT = "portrait"
}

/**
 * 影库播放器可配置项（全局设置里可关/切换）：
 * - 跳过片头 / 自动连播默认开；
 * - 后台音频播放默认开，自动画中画默认关，两者互斥，开启自动画中画会优先走 PiP；
 * - 默认画面比例 / 记住播放进度 / 片头片尾时长 / 默认播放速度 / 默认播放内核 / 失败自动切换内核
 */
data class VideoPlayerPrefs(
    val skipIntro: Boolean = true,
    val keepStatus: Boolean = false,
    val autoSwitchSource: Boolean = true,
    val autoNext: Boolean = true,
    val autoPip: Boolean = false,
    val backgroundAudio: Boolean = true,
    val defaultResizeMode: Int = 0,
    val rememberProgress: Boolean = true,
    val skipIntroSec: Int = 85,
    val skipOutroSec: Int = 90,
    val defaultSpeed: Float = 1f,
    val playKernel: String = VideoPlayKernel.SYSTEM,
    val autoFallbackKernel: Boolean = true,
    /** 仅允许手动全屏切横屏。旧版自动和横屏偏好不再控制入场方向。 */
    val defaultOrientation: String = VideoDefaultOrientation.PORTRAIT,
    /** 调试开关：打开后不启动影视后台播放服务，仅用 ExoPlayer 播放 */
    val disableBackgroundService: Boolean = false,
)

/**
 * 影视数据源设置（DataStore）：
 * - 服务地址（默认免 key 代理 https://tmdb.quswer.com/）
 * - 图片域名（默认 https://image.tmdb.org/t/p/）
 * - 官方 API 开关 + TMDB API Key（AES-GCM 加密后保存，密钥进 Android Keystore，不落明文、不硬编码）
 */
class VideoSettingsStore(private val context: Context) {

    private object Keys {
        val SERVER_URL = stringPreferencesKey("server_url")
        val IMAGE_BASE = stringPreferencesKey("image_base")
        val OFFICIAL_MODE = booleanPreferencesKey("official_mode")
        val API_KEY_ENC = stringPreferencesKey("api_key_enc")
        val SKIP_INTRO = booleanPreferencesKey("player_skip_intro")
        val KEEP_STATUS = booleanPreferencesKey("player_keepStatus")
        val AUTO_SWITCH_SOURCE = booleanPreferencesKey("player_autoSwitchSource")
        val AUTO_NEXT = booleanPreferencesKey("player_auto_next")
        val AUTO_PIP = booleanPreferencesKey("player_auto_pip")
        val BACKGROUND_AUDIO = booleanPreferencesKey("player_background_audio")
        val DEFAULT_RESIZE_MODE = intPreferencesKey("player_default_resize_mode")
        val REMEMBER_PROGRESS = booleanPreferencesKey("player_remember_progress")
        val SKIP_INTRO_SEC = intPreferencesKey("player_skip_intro_sec")
        val SKIP_OUTRO_SEC = intPreferencesKey("player_skip_outro_sec")
        val DEFAULT_SPEED = floatPreferencesKey("player_default_speed")
        val PLAY_KERNEL = stringPreferencesKey("player_play_kernel")
        val AUTO_FALLBACK_KERNEL = booleanPreferencesKey("player_auto_fallback_kernel")
        val DEFAULT_ORIENTATION = stringPreferencesKey("player_default_orientation")
        val DISABLE_BACKGROUND_SERVICE = booleanPreferencesKey("player_disable_background_service_debug")
    }

    val playerPrefs: Flow<VideoPlayerPrefs> = context.videoSettingsDataStore.data.map { prefs ->
        VideoPlayerPrefs(
            skipIntro = prefs[Keys.SKIP_INTRO] ?: true,
            keepStatus = prefs[Keys.KEEP_STATUS] ?: false,
            autoSwitchSource = prefs[Keys.AUTO_SWITCH_SOURCE] ?: true,
            autoNext = prefs[Keys.AUTO_NEXT] ?: true,
            autoPip = prefs[Keys.AUTO_PIP] ?: false,
            backgroundAudio = prefs[Keys.BACKGROUND_AUDIO] ?: true,
            defaultResizeMode = (prefs[Keys.DEFAULT_RESIZE_MODE] ?: 0).coerceIn(0, 2),
            rememberProgress = prefs[Keys.REMEMBER_PROGRESS] ?: true,
            skipIntroSec = (prefs[Keys.SKIP_INTRO_SEC] ?: 85).coerceIn(5, 300),
            skipOutroSec = (prefs[Keys.SKIP_OUTRO_SEC] ?: 90).coerceIn(5, 300),
            defaultSpeed = (prefs[Keys.DEFAULT_SPEED] ?: 1f).coerceIn(0.5f, 3f),
            playKernel = prefs[Keys.PLAY_KERNEL]?.takeIf { it == VideoPlayKernel.EXTERNAL } ?: VideoPlayKernel.SYSTEM,
            autoFallbackKernel = prefs[Keys.AUTO_FALLBACK_KERNEL] ?: true,
            defaultOrientation = VideoDefaultOrientation.PORTRAIT,
            disableBackgroundService = prefs[Keys.DISABLE_BACKGROUND_SERVICE] ?: false,
        )
    }

    suspend fun savePlayerPrefs(prefs: VideoPlayerPrefs) {
        context.videoSettingsDataStore.edit { p ->
            p[Keys.SKIP_INTRO] = prefs.skipIntro
            p[Keys.KEEP_STATUS] = prefs.keepStatus
            p[Keys.AUTO_SWITCH_SOURCE] = prefs.autoSwitchSource
            p[Keys.AUTO_NEXT] = prefs.autoNext
            p[Keys.AUTO_PIP] = prefs.autoPip
            p[Keys.BACKGROUND_AUDIO] = prefs.backgroundAudio
            p[Keys.DEFAULT_RESIZE_MODE] = prefs.defaultResizeMode.coerceIn(0, 2)
            p[Keys.REMEMBER_PROGRESS] = prefs.rememberProgress
            p[Keys.SKIP_INTRO_SEC] = prefs.skipIntroSec.coerceIn(5, 300)
            p[Keys.SKIP_OUTRO_SEC] = prefs.skipOutroSec.coerceIn(5, 300)
            p[Keys.DEFAULT_SPEED] = prefs.defaultSpeed.coerceIn(0.5f, 3f)
            p[Keys.PLAY_KERNEL] = prefs.playKernel
            p[Keys.AUTO_FALLBACK_KERNEL] = prefs.autoFallbackKernel
            p[Keys.DEFAULT_ORIENTATION] = prefs.defaultOrientation
            p[Keys.DISABLE_BACKGROUND_SERVICE] = prefs.disableBackgroundService
        }
    }

    val settings: Flow<VideoSourceConfig> = context.videoSettingsDataStore.data.map { prefs ->
        val encrypted = prefs[Keys.API_KEY_ENC].orEmpty()
        VideoSourceConfig(
            serverUrl = prefs[Keys.SERVER_URL]?.takeIf { it.isNotBlank() } ?: VideoSourceConfig.DEFAULT_SERVER_URL,
            imageBase = prefs[Keys.IMAGE_BASE]?.takeIf { it.isNotBlank() } ?: VideoSourceConfig.DEFAULT_IMAGE_BASE,
            officialMode = prefs[Keys.OFFICIAL_MODE] ?: false,
            apiKey = if (encrypted.isBlank()) "" else SecureCipher.decrypt(encrypted),
        )
    }

    suspend fun save(serverUrl: String, imageBase: String, officialMode: Boolean, apiKey: String) {
        context.videoSettingsDataStore.edit { prefs ->
            prefs[Keys.SERVER_URL] = serverUrl.trim().ifBlank { VideoSourceConfig.DEFAULT_SERVER_URL }
            prefs[Keys.IMAGE_BASE] = imageBase.trim().ifBlank { VideoSourceConfig.DEFAULT_IMAGE_BASE }
            prefs[Keys.OFFICIAL_MODE] = officialMode
            prefs[Keys.API_KEY_ENC] = if (apiKey.isBlank()) "" else SecureCipher.encrypt(apiKey.trim())
        }
    }
}

/** Android Keystore AES-GCM 加解密：只用于把用户填写的 TMDB Key 加密后存本地 */
object SecureCipher {
    private const val ALIAS = "orbis_tmdb_api_key"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val IV_LENGTH = 12

    private fun secretKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build(),
        )
        return generator.generateKey()
    }

    fun encrypt(plain: String): String = runCatching {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val iv = cipher.iv
        val encrypted = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        Base64.encodeToString(iv + encrypted, Base64.NO_WRAP)
    }.getOrDefault("")

    fun decrypt(encoded: String): String = runCatching {
        val bytes = Base64.decode(encoded, Base64.NO_WRAP)
        if (bytes.size <= IV_LENGTH) {
            ""
        } else {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, bytes.copyOfRange(0, IV_LENGTH)))
            String(cipher.doFinal(bytes, IV_LENGTH, bytes.size - IV_LENGTH), Charsets.UTF_8)
        }
    }.getOrDefault("")
}
