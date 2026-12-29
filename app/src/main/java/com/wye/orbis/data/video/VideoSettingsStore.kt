package com.wye.orbis.data.video

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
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